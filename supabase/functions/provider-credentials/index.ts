import { createClient } from "npm:@supabase/supabase-js@2";
import { verifyClerkSession } from "../_shared/clerk-auth.ts";
import { encryptProviderCredential } from "../_shared/provider-credential-vault.ts";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Max-Age": "86400",
};
const PROVIDERS: Record<string, { name: string; baseUrl: string }> = {
  groq: { name: "Groq", baseUrl: "https://api.groq.com/openai/v1" },
  gemini: { name: "Google Gemini", baseUrl: "https://generativelanguage.googleapis.com/v1beta/openai" },
  openrouter: { name: "OpenRouter", baseUrl: "https://openrouter.ai/api/v1" },
  ollama_cloud: { name: "Ollama Cloud", baseUrl: "https://ollama.com/v1" },
};

function json(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store, max-age=0", Vary: "Authorization" },
  });
}
function clean(value: unknown, max: number): string {
  return typeof value === "string" ? value.trim().slice(0, max) : "";
}
async function resolveAccount(token: string) {
  const { userId } = await verifyClerkSession(token);
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceKey) throw new Error("SERVER_NOT_CONFIGURED");
  const db = createClient(supabaseUrl, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: appUser, error: userError } = await db.from("app_users").select("id").eq("clerk_user_id", userId).maybeSingle();
  if (userError || !appUser?.id) throw new Error("ACCOUNT_NOT_FOUND");
  const { data: membership, error: membershipError } = await db.from("workspace_members")
    .select("workspace_id").eq("user_id", appUser.id).limit(1).maybeSingle();
  if (membershipError || !membership?.workspace_id) throw new Error("WORKSPACE_NOT_FOUND");
  return { db, workspaceId: membership.workspace_id as string };
}
async function verifyProviderKey(providerId: string, apiKey: string): Promise<string[]> {
  const provider = PROVIDERS[providerId];
  if (!provider) throw new Error("PROVIDER_UNSUPPORTED");
  let response: Response;
  try {
    response = await fetch(provider.baseUrl + "/models", {
      method: "GET",
      headers: { Authorization: "Bearer " + apiKey, Accept: "application/json" },
      signal: AbortSignal.timeout(12000),
    });
  } catch {
    throw new Error("PROVIDER_CONNECTION_FAILED");
  }
  if (!response.ok) {
    if (response.status === 401 || response.status === 403) throw new Error("PROVIDER_KEY_REJECTED");
    if (response.status === 429) throw new Error("PROVIDER_RATE_LIMITED");
    throw new Error("PROVIDER_VALIDATION_FAILED");
  }
  const payload = await response.json().catch(() => null) as Record<string, unknown> | null;
  const models = Array.isArray(payload?.data) ? payload.data : [];
  return models.map((item) => item && typeof item === "object" ? clean((item as Record<string, unknown>).id, 200) : "")
    .filter(Boolean).slice(0, 2000);
}
function publicError(error: unknown): Response {
  const code = error instanceof Error ? error.message : "INTERNAL_ERROR";
  const known: Record<string, { status: number; message: string }> = {
    CLERK_AUTH_NOT_CONFIGURED: { status: 503, message: "Clerk authentication is not configured." },
    CLERK_SESSION_INVALID: { status: 401, message: "The Clerk session is invalid or expired." },
    SERVER_NOT_CONFIGURED: { status: 503, message: "Server configuration is incomplete." },
    ACCOUNT_NOT_FOUND: { status: 403, message: "JoeSync account not found." },
    WORKSPACE_NOT_FOUND: { status: 403, message: "Private workspace not found." },
    PROVIDER_UNSUPPORTED: { status: 400, message: "That AI provider is not supported." },
    PROVIDER_CONNECTION_FAILED: { status: 502, message: "Could not reach the provider. Check the connection and try again." },
    PROVIDER_KEY_REJECTED: { status: 400, message: "The provider rejected this API key." },
    PROVIDER_RATE_LIMITED: { status: 429, message: "The provider is rate-limiting key validation. Try again later." },
    PROVIDER_VALIDATION_FAILED: { status: 502, message: "The provider key could not be validated." },
    CREDENTIAL_ENCRYPTION_NOT_CONFIGURED: { status: 503, message: "Credential encryption is not configured on the server." },
  };
  const match = known[code];
  return json({ error: match?.message ?? "The provider settings request could not be completed.", code: match ? code : "PROVIDER_SETTINGS_INTERNAL_ERROR" }, match?.status ?? 500);
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });
  if (request.method !== "GET" && request.method !== "POST") return json({ error: "Method not allowed.", code: "METHOD_NOT_ALLOWED" }, 405);
  const match = /^Bearer ([^\s]+)$/.exec(request.headers.get("Authorization") ?? "");
  if (!match || match[1].length > 8192) return json({ error: "A valid Clerk session is required.", code: "CLERK_SESSION_REQUIRED" }, 401);

  try {
    const { db, workspaceId } = await resolveAccount(match[1]);
    if (request.method === "GET") {
      const { data, error } = await db.from("workspace_provider_credentials")
        .select("provider_id,display_name,model,enabled,free_tier_confirmed,priority,daily_request_cap,daily_token_cap,requests_per_minute_cap,input_tokens_per_minute_cap,api_protocol,updated_at,encrypted_api_key")
        .eq("workspace_id", workspaceId).order("priority", { ascending: true });
      if (error) return json({ error: "Could not load provider settings.", code: "PROVIDER_SETTINGS_READ_FAILED" }, 503);
      return json({
        providers: (data ?? []).map((item) => ({
          provider_id: item.provider_id,
          display_name: item.display_name,
          model: item.model,
          enabled: item.enabled,
          free_tier_confirmed: item.free_tier_confirmed,
          priority: item.priority,
          daily_request_cap: item.daily_request_cap,
          daily_token_cap: item.daily_token_cap,
          requests_per_minute_cap: item.requests_per_minute_cap,
          input_tokens_per_minute_cap: item.input_tokens_per_minute_cap,
          api_protocol: item.api_protocol,
          updated_at: item.updated_at,
          has_key: Boolean(item.encrypted_api_key),
        })),
        supported_providers: Object.entries(PROVIDERS).map(([id, provider]) => ({ provider_id: id, display_name: provider.name })),
      });
    }

    const body = await request.json().catch(() => null) as Record<string, unknown> | null;
    if (!body) return json({ error: "A valid JSON body is required.", code: "INVALID_BODY" }, 400);
    const action = clean(body.action, 20);
    const providerId = clean(body.provider_id, 40);
    if (action === "list") {
      const { data, error } = await db.from("workspace_provider_credentials")
        .select("provider_id,display_name,model,enabled,free_tier_confirmed,priority,daily_request_cap,daily_token_cap,requests_per_minute_cap,input_tokens_per_minute_cap,api_protocol,updated_at,encrypted_api_key")
        .eq("workspace_id", workspaceId).order("priority", { ascending: true });
      if (error) return json({ error: "Could not load provider settings.", code: "PROVIDER_SETTINGS_READ_FAILED" }, 503);
      return json({
        providers: (data ?? []).map((item) => ({
          provider_id: item.provider_id,
          display_name: item.display_name,
          model: item.model,
          enabled: item.enabled,
          free_tier_confirmed: item.free_tier_confirmed,
          priority: item.priority,
          daily_request_cap: item.daily_request_cap,
          daily_token_cap: item.daily_token_cap,
          requests_per_minute_cap: item.requests_per_minute_cap,
          input_tokens_per_minute_cap: item.input_tokens_per_minute_cap,
          api_protocol: item.api_protocol,
          updated_at: item.updated_at,
          has_key: Boolean(item.encrypted_api_key),
        })),
        supported_providers: Object.entries(PROVIDERS).map(([id, provider]) => ({ provider_id: id, display_name: provider.name })),
      });
    }
    if (!PROVIDERS[providerId]) return json({ error: "That AI provider is not supported.", code: "PROVIDER_UNSUPPORTED" }, 400);

    if (action === "disable") {
      const { error } = await db.from("workspace_provider_credentials").update({ enabled: false, updated_at: new Date().toISOString() })
        .eq("workspace_id", workspaceId).eq("provider_id", providerId);
      if (error) return json({ error: "Could not disable this provider.", code: "PROVIDER_SETTINGS_WRITE_FAILED" }, 503);
      return json({ provider_id: providerId, enabled: false });
    }
    if (action !== "test" && action !== "save") return json({ error: "Action must be test, save, or disable.", code: "INVALID_ACTION" }, 400);

    const apiKey = clean(body.api_key, 4096);
    if (apiKey.length < 12 || /\s/.test(apiKey)) return json({ error: "Enter a valid provider API key.", code: "INVALID_PROVIDER_KEY" }, 400);
    const availableModelIds = await verifyProviderKey(providerId, apiKey);
    if (action === "test") {
      return json({ provider_id: providerId, valid: true, available_model_count: availableModelIds.length, message: "The provider accepted the key. No model inference was run." });
    }

    const { data: freeModels, error: registryError } = await db.from("ai_model_catalog")
      .select("model_id,free_quota_available,verification_expires_at")
      .eq("provider_id", providerId).eq("is_active", true).eq("free_verified", true)
      .eq("api_protocol", "openai_compatible")
      .eq("input_price_per_million", 0).eq("output_price_per_million", 0)
      .eq("free_quota_available", true);
    const now = Date.now();
    const matchingFreeModel = !registryError
      ? (freeModels ?? []).find((item) => availableModelIds.includes(item.model_id) &&
        (!item.verification_expires_at || Date.parse(item.verification_expires_at) > now))
      : null;
    const freeConfirmed = Boolean(matchingFreeModel);
    const root = Deno.env.get("CREDENTIAL_VAULT_ENCRYPTION_KEY");
    if (!root || root.length < 32) return json({ error: "Credential encryption is not configured with a sufficiently strong server key.", code: "CREDENTIAL_ENCRYPTION_NOT_CONFIGURED" }, 503);
    const displayName = clean(body.display_name, 80) || PROVIDERS[providerId].name;
    if (displayName.length < 2) return json({ error: "Provider display name must contain at least two characters.", code: "INVALID_DISPLAY_NAME" }, 400);
    const encryptedKey = await encryptProviderCredential(apiKey, root);
    const { error: saveError } = await db.from("workspace_provider_credentials").upsert({
      workspace_id: workspaceId,
      provider_id: providerId,
      display_name: displayName,
      api_base_url: null,
      model: matchingFreeModel?.model_id ?? "",
      encrypted_api_key: encryptedKey,
      enabled: freeConfirmed,
      free_tier_confirmed: freeConfirmed,
      api_protocol: "openai_compatible",
      priority: 50,
      daily_request_cap: 10,
      daily_token_cap: 50000,
      requests_per_minute_cap: 5,
      input_tokens_per_minute_cap: 10000,
      updated_at: new Date().toISOString(),
    }, { onConflict: "workspace_id,provider_id" });
    if (saveError) return json({ error: "The provider key was validated but could not be saved.", code: "PROVIDER_SETTINGS_WRITE_FAILED" }, 503);

    return json({
      provider_id: providerId,
      saved: true,
      enabled: freeConfirmed,
      free_tier_confirmed: freeConfirmed,
      matched_free_model: matchingFreeModel?.model_id ?? null,
      message: freeConfirmed
        ? "Key saved and matched to an available, verified zero-cost model."
        : "Key saved securely but left disabled for AI routing because no currently verified zero-cost model was confirmed for this provider.",
    });
  } catch (error) {
    return publicError(error);
  }
});
