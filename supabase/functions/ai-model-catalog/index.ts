import { createClient } from "npm:@supabase/supabase-js@2";
import { verifyClerkSession } from "../_shared/clerk-auth.ts";
import { buildModelCatalogResponse } from "../_shared/model-catalog-response.ts";
import type { AgentModelRoute } from "../_shared/model-registry.ts";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Max-Age": "86400",
};

function json(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...corsHeaders,
      "Content-Type": "application/json",
      "Cache-Control": "no-store, max-age=0",
      "Vary": "Authorization",
    },
  });
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: corsHeaders });
  }
  if (request.method !== "GET") {
    return json({ error: "Method not allowed.", code: "METHOD_NOT_ALLOWED" }, 405);
  }

  const authorization = request.headers.get("Authorization") ?? "";
  const match = /^Bearer ([^\s]+)$/.exec(authorization);
  if (!match || match[1].length > 8192) {
    return json({ error: "A valid Clerk session is required.", code: "CLERK_SESSION_REQUIRED" }, 401);
  }

  try {
    const { userId: clerkUserId } = await verifyClerkSession(match[1]);
    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!supabaseUrl || !serviceRoleKey) {
      return json({ error: "Server configuration is incomplete.", code: "SERVER_NOT_CONFIGURED" }, 503);
    }

    const admin = createClient(supabaseUrl, serviceRoleKey, {
      auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
    });

    const { data: appUser, error: userError } = await admin
      .from("app_users")
      .select("id")
      .eq("clerk_user_id", clerkUserId)
      .maybeSingle();
    if (userError) {
      console.error("ai-model-catalog account lookup failed", JSON.stringify({ code: userError.code }));
      return json({ error: "Unable to resolve this account.", code: "ACCOUNT_LOOKUP_FAILED" }, 503);
    }
    if (!appUser?.id) {
      return json({ error: "JoeSync account not found.", code: "ACCOUNT_NOT_FOUND" }, 403);
    }

    const { data: membership, error: membershipError } = await admin
      .from("workspace_members")
      .select("workspace_id")
      .eq("user_id", appUser.id)
      .limit(1)
      .maybeSingle();
    if (membershipError) {
      console.error("ai-model-catalog workspace lookup failed", JSON.stringify({ code: membershipError.code }));
      return json({ error: "Unable to verify workspace membership.", code: "WORKSPACE_LOOKUP_FAILED" }, 503);
    }
    if (!membership?.workspace_id) {
      return json({ error: "Private workspace not found.", code: "WORKSPACE_NOT_FOUND" }, 403);
    }

    const workspaceId = membership.workspace_id as string;
    const [credentialResult, modelResult, routeResult] = await Promise.all([
      admin.from("workspace_provider_credentials")
        .select("provider_id")
        .eq("workspace_id", workspaceId)
        .eq("enabled", true)
        .eq("free_tier_confirmed", true)
        .not("encrypted_api_key", "is", null),
      admin.from("ai_model_catalog")
        .select("id,provider_id,model_id,display_name,api_protocol,capabilities,is_active,free_verified,input_price_per_million,output_price_per_million,free_quota_available,pricing_evidence_url,verified_at,verification_expires_at,quality_score,latency_score,evaluation_sample_count")
        .eq("is_active", true),
      admin.from("ai_agent_model_routes")
        .select("task_key,primary_model_id,fallback_model_id,is_active")
        .eq("is_active", true),
    ]);

    if (credentialResult.error || modelResult.error || routeResult.error) {
      console.error("ai-model-catalog registry lookup failed", JSON.stringify({
        credential: credentialResult.error?.code ?? null,
        models: modelResult.error?.code ?? null,
        routes: routeResult.error?.code ?? null,
      }));
      return json({
        error: "The model catalogue is not ready. No model has been enabled for use.",
        code: "AI_MODEL_REGISTRY_UNAVAILABLE",
      }, 503);
    }

    const configuredProviders = new Set((credentialResult.data ?? []).map((row) => row.provider_id));
    const result = buildModelCatalogResponse({
      models: modelResult.data ?? [],
      routes: (routeResult.data ?? []) as AgentModelRoute[],
      configuredProviders,
    });

    return json({
      ...result,
      generated_at: new Date().toISOString(),
    });
  } catch (error) {
    const code = error instanceof Error ? error.message : "CLERK_SESSION_INVALID";
    if (code === "CLERK_AUTH_NOT_CONFIGURED") {
      return json({ error: "Clerk authentication is not configured.", code }, 503);
    }
    return json({ error: "The Clerk session is invalid or expired.", code: "CLERK_SESSION_INVALID" }, 401);
  }
});
