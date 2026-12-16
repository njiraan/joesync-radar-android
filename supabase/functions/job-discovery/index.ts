import { createClient } from "npm:@supabase/supabase-js@2";
import { filterExcludedSearchTerms } from "../job-assistant/search-context.ts";
import { verifyClerkSession } from "../_shared/clerk-auth.ts";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}
function str(value: unknown, max = 500): string {
  return typeof value === "string" ? value.trim().slice(0, max) : "";
}
function stringArray(value: unknown, max = 20): string[] {
  if (!Array.isArray(value)) return [];
  return [...new Set(value.filter((x): x is string => typeof x === "string").map(x => x.trim()).filter(Boolean))].slice(0, max);
}
function countryName(code: string): string {
  const names: Record<string, string> = {
    US: "United States", GB: "United Kingdom", UK: "United Kingdom", DE: "Germany",
    FR: "France", NL: "Netherlands", AU: "Australia", NG: "Nigeria", CA: "Canada",
    IN: "India", IE: "Ireland", ES: "Spain", IT: "Italy",
  };
  return names[code.toUpperCase()] ?? code;
}
function actorApiId(value: string): string { return value.replace("/", "~"); }

async function verifyClerk(token: string): Promise<string> {
  return (await verifyClerkSession(token)).userId;
}
function makeInput(actor: Record<string, any>, plan: Record<string, any>, countryOverride?: string) {
  const schema = actor.input_schema && typeof actor.input_schema === "object" ? actor.input_schema : {};
  const fields = schema.fields && typeof schema.fields === "object" ? schema.fields : {};
  const mapping = schema.fieldMapping && typeof schema.fieldMapping === "object" ? schema.fieldMapping : {};
  const excluded = stringArray(plan.excluded_categories, 20);
  const keywords = filterExcludedSearchTerms(stringArray(plan.keywords, 12), excluded);
  const categories = filterExcludedSearchTerms(stringArray(plan.job_categories, 8), excluded);
  const countries = countryOverride ? [countryOverride] : stringArray(plan.countries, 12);
  const input: Record<string, unknown> = actor.input_config && typeof actor.input_config === "object"
    ? structuredClone(actor.input_config) : {};
  const maxField = str(mapping.maxItemsField);
  if (maxField && fields[maxField]) {
    const cap = Number(fields[maxField].max ?? actor.max_items_per_run ?? 25);
    const floor = Number(fields[maxField].min ?? 1);
    input[maxField] = Math.max(floor, Math.min(25, Number(actor.max_items_per_run) || 25, cap));
  }
  const keywordField = str(mapping.keywordsField);
  if (keywordField && fields[keywordField] && keywords.length) {
    input[keywordField] = fields[keywordField].type === "string" ? keywords.join(" OR ") : keywords;
  }
  const countryField = str(mapping.countriesField);
  if (actor.apify_actor_id !== "panix/remote-jobs-scraper" && countryField && fields[countryField] && countries.length) {
    const code = countries[0].toUpperCase();
    const value = schema.countryFormat === "country_name" ? countryName(code)
      : schema.countryFormat === "iso2" ? (code === "GB" ? "uk" : code.toLowerCase())
      : countryName(code);
    input[countryField] = fields[countryField].type === "string_array"
      ? countries.map(c => schema.countryFormat === "country_name" ? countryName(c)
        : schema.countryFormat === "iso2" ? (c.toUpperCase() === "GB" ? "uk" : c.toLowerCase())
        : c)
      : value;
  }
  // Glassdoor exposes a location field and a dedicated remote-only switch.
  // Search each requested country separately while retaining the remote-only filter.
  if (actor.apify_actor_id === "valig/glassdoor-jobs-scraper") {
    if (fields.location && countries.length) input.location = "Remote, " + countryName(countries[0]);
    if (fields.remoteWorkType) input.remoteWorkType = true;
  } else if (actor.apify_actor_id === "valig/indeed-jobs-scraper") {
    if (fields.location) input.location = "Remote";
  } else if (actor.apify_actor_id === "bebity/linkedin-jobs-scraper" && fields.workTypes) {
    input.workTypes = ["Remote"];
  }
  for (const [field, value] of [["titles", categories.length ? categories : keywords], ["jobTypes", categories], ["workTypes", stringArray(plan.work_arrangements, 5)]] as const) {
    if (fields[field] && !input[field] && value.length) input[field] = value;
  }
  if (actor.apify_actor_id === "apidojo/twitter-scraper-lite" && keywords.length) {
    input.searchTerms = keywords.slice(0, 8).map(k => countries.length ? k + " " + countries.map(countryName).join(" OR ") : k);
  }
  const missingRequired = Object.entries(fields)
    .filter(([key, definition]: [string, any]) => definition?.required === true &&
      (input[key] === undefined || input[key] === null || input[key] === "" || (Array.isArray(input[key]) && input[key].length === 0)))
    .map(([key]) => key);
  return { input, missingRequired };
}
function classify(
  actor: Record<string, any>,
  apifyReady: boolean,
  metadata: any,
  schemaValidation: any,
  missingRequired: string[],
  scopeBlockers: string[] = [],
) {
  const blockers: string[] = [...scopeBlockers];
  if (!actor.is_enabled) blockers.push("Actor is disabled in the registry.");
  if (actor.config_validation_status !== "Valid") blockers.push("Registry input configuration is not validated.");
  if (actor.apify_actor_id === "automation-lab/freelancer-jobs-scraper") {
    blockers.push("This Actor has no remote-only filter; it cannot be used for remote-only discovery.");
  }
  if (!["Free Tier Ready", "Tested - Pass"].includes(actor.test_status)) blockers.push("Actor has not passed a live test.");
  if (!apifyReady) blockers.push("APIFY_API_TOKEN is not configured in Supabase Edge Function secrets.");
  if (metadata?.status !== "reachable") blockers.push("Live Apify actor metadata has not been verified.");
  if (schemaValidation?.status !== "valid") blockers.push("The generated input preview has not passed live Apify schema validation.");
  if (missingRequired.length) blockers.push("Required actor inputs are missing: " + missingRequired.join(", "));
  if (Number(actor.max_run_cost_usd) <= 0 || Number(actor.max_actor_spend_usd) <= 0) blockers.push("Actor spend limits are zero or invalid.");
  return { readiness: blockers.length === 0 ? "ready_for_explicit_approval" : "blocked", blockers };
}
async function fetchActorMetadata(actorId: string, token: string) {
  try {
    const endpoint = "https://api.apify.com/v2/actors/" + encodeURIComponent(actorApiId(actorId));
    const response = await fetch(endpoint, {
      headers: {
        Authorization: "Bearer " + token,
        Accept: "application/json",
        "x-apify-integration-platform": "joesync-radar",
        "x-apify-integration-origin": "apify-integration-development-skill",
      },
      signal: AbortSignal.timeout(12000),
    });
    if (!response.ok) return { status: "unreachable", http_status: response.status };
    const body = await response.json().catch(() => ({}));
    const data = body?.data ?? {};
    return {
      status: "reachable",
      actor_id: str(data.id, 100),
      title: str(data.title || data.name, 160),
      username: str(data.username, 100),
      example_input_available: Boolean(data.exampleRunInput?.body),
    };
  } catch {
    return { status: "unreachable", error: "APIFY_METADATA_REQUEST_FAILED" };
  }
}

// This endpoint validates a preview against the Actor's current input schema.
// It does not start an Actor run and does not incur execution charges.
async function validateActorInput(actorId: string, input: Record<string, unknown>, token: string) {
  try {
    const endpoint = "https://api.apify.com/v2/actors/" +
      encodeURIComponent(actorApiId(actorId)) + "/validate-input";
    const response = await fetch(endpoint, {
      method: "POST",
      headers: {
        Authorization: "Bearer " + token,
        Accept: "application/json",
        "Content-Type": "application/json",
        "x-apify-integration-platform": "joesync-radar",
        "x-apify-integration-origin": "apify-integration-development-skill",
      },
      body: JSON.stringify(input),
      signal: AbortSignal.timeout(12000),
    });
    const body = await response.json().catch(() => ({}));
    if (response.ok && body?.valid === true) {
      return { status: "valid", checked_at: new Date().toISOString() };
    }
    const error = body?.error ?? {};
    return {
      status: response.status === 400 ? "invalid" : "unreachable",
      http_status: response.status,
      error_type: str(error.type, 80) || "APIFY_INPUT_VALIDATION_FAILED",
      message: str(error.message, 240) || "Apify did not confirm that the input preview is valid.",
    };
  } catch {
    return { status: "unreachable", error_type: "APIFY_INPUT_VALIDATION_REQUEST_FAILED" };
  }
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return json({ error: "Method not allowed." }, 405);
  const auth = req.headers.get("Authorization") ?? "";
  const token = auth.startsWith("Bearer ") ? auth.slice(7) : "";
  if (!token || token.length > 8192 || token.includes(" ")) {
    return json({ error: "A valid Clerk session is required.", code: "CLERK_SESSION_REQUIRED" }, 401);
  }

  try {
    const clerkUserId = await verifyClerk(token);
    const url = Deno.env.get("SUPABASE_URL");
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!url || !serviceKey) return json({ error: "Server configuration is incomplete.", code: "SERVER_NOT_CONFIGURED" }, 503);
    const body = await req.json().catch(() => null) as Record<string, unknown> | null;
    if (!body || typeof body !== "object") return json({ error: "A JSON request body is required." }, 400);
    const mode = str(body.mode, 30) || "prepare";
    if (mode !== "prepare") {
      return json({
        error: "Actor execution is intentionally locked. Preparation and read-only metadata checks are available; paid runs require a separate explicit approval workflow.",
        code: "PAID_EXECUTION_REQUIRES_EXPLICIT_APPROVAL",
        allowed_mode: "prepare",
      }, 409);
    }
    const sessionId = str(body.search_session_id, 80);
    if (!/^[0-9a-f-]{36}$/i.test(sessionId)) return json({ error: "A valid search_session_id is required.", code: "SEARCH_SESSION_REQUIRED" }, 400);

    const db = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false } });
    const { data: appUser, error: userError } = await db.from("app_users").select("id").eq("clerk_user_id", clerkUserId).maybeSingle();
    if (userError || !appUser?.id) return json({ error: "JoeSync account not found.", code: "ACCOUNT_NOT_FOUND" }, 403);
    const { data: member, error: memberError } = await db.from("workspace_members").select("workspace_id").eq("user_id", appUser.id).maybeSingle();
    if (memberError || !member?.workspace_id) return json({ error: "Private workspace not found.", code: "WORKSPACE_NOT_FOUND" }, 403);

    const workspaceId = member.workspace_id as string;
    const userId = appUser.id as string;
    const { data: session, error: sessionError } = await db.from("job_search_sessions")
      .select("id,workspace_id,user_id,original_request,search_plan,status,source_summary")
      .eq("id", sessionId).eq("workspace_id", workspaceId).eq("user_id", userId).maybeSingle();
    if (sessionError || !session) return json({ error: "Search session not found.", code: "SEARCH_SESSION_NOT_FOUND" }, 404);
    if (!["planning", "queued"].includes(session.status)) {
      return json({ error: "This search session is not available for preparation.", code: "SEARCH_SESSION_NOT_PREPARABLE", status: session.status }, 409);
    }
    const plan = session.search_plan && typeof session.search_plan === "object" ? session.search_plan as Record<string, any> : {};
    const excludedCategories = stringArray(plan.excluded_categories, 20);
    const keywords = filterExcludedSearchTerms(stringArray(plan.keywords, 12), excludedCategories);
    const categories = filterExcludedSearchTerms(stringArray(plan.job_categories, 8), excludedCategories);
    const countries = stringArray(plan.countries, 12);
    if (!keywords.length && !categories.length) {
      return json({ error: "The search plan needs at least one job keyword or category before source preparation.", code: "SEARCH_TERMS_REQUIRED" }, 422);
    }

    const { data: actors, error: actorError } = await db.from("apify_actor_registry")
      .select("id,actor_name,apify_actor_id,platform,purpose,supported_countries,credential_id,input_config,input_schema,max_items_per_run,pricing_model,max_run_cost_usd,max_actor_spend_usd,total_spent_usd,require_manual_cost_approval,config_validation_status,test_status,is_enabled,capabilities,signal_classification_note")
      .order("actor_name");
    if (actorError) return json({ error: "Unable to load registered discovery sources.", code: "ACTOR_REGISTRY_LOAD_FAILED" }, 503);

    const { data: credential } = await db.from("apify_credentials")
      .select("id,source_type,env_var_name,is_enabled,last_test_status")
      .eq("id", "env-apify-default").maybeSingle();
    const envName = str(credential?.env_var_name, 80) || "APIFY_API_TOKEN";
    const apifyToken = credential?.is_enabled ? Deno.env.get(envName) : undefined;
    const apifyReady = Boolean(apifyToken && apifyToken.length > 20);

    const orderedActors = (actors ?? []).slice().sort((a: any, b: any) => {
      const rank = (x: any) => x.apify_actor_id === "apidojo/twitter-scraper-lite" ? 0
        : ["LinkedIn", "Indeed", "Glassdoor", "Job Boards", "Freelancer Marketplaces"].some(v => String(x.platform).includes(v) || String(x.actor_name).includes(v)) ? 1
        : ["Reddit", "Facebook", "Instagram"].some(v => String(x.platform).includes(v)) ? 2 : 3;
      return rank(a) - rank(b) || String(a.actor_name).localeCompare(String(b.actor_name));
    });
    const inspect = orderedActors.map((actor: any) => ({ actor, built: makeInput(actor, plan) }));
    const validationTargets = inspect.filter(({ actor, built }: any) =>
      actor.is_enabled &&
      actor.config_validation_status === "Valid" &&
      built.missingRequired.length === 0 &&
      built.input &&
      typeof built.input === "object"
    ).slice(0, 20);
    const checksById: Record<string, { metadata: any; schemaValidation: any; countryValidations: Record<string, any> }> = {};
    if (apifyReady) {
      const checked = await Promise.all(validationTargets.map(async ({ actor, built }: any) => {
        const supportsCountryPreview = Boolean(actor.input_schema?.fieldMapping?.countriesField) ||
          actor.apify_actor_id === "valig/glassdoor-jobs-scraper";
        const countryPreviews = supportsCountryPreview && actor.apify_actor_id !== "panix/remote-jobs-scraper"
          ? countries.map((country: string) => ({ country, ...makeInput(actor, plan, country) }))
          : [];
        const [metadata, schemaValidation, countryResults] = await Promise.all([
          fetchActorMetadata(actor.apify_actor_id, apifyToken!),
          validateActorInput(actor.apify_actor_id, built.input, apifyToken!),
          Promise.all(countryPreviews.map(async (preview: any) => ({
            country: preview.country,
            validation: preview.missingRequired.length
              ? { status: "invalid", error_type: "REQUIRED_INPUTS_MISSING" }
              : await validateActorInput(actor.apify_actor_id, preview.input, apifyToken!),
          }))),
        ]);
        const countryValidations = Object.fromEntries(countryResults.map((item: any) => [item.country, item.validation]));
        const allCountryInputsValid = countryResults.every((item: any) => item.validation.status === "valid");
        const aggregateValidation = schemaValidation.status === "valid" && allCountryInputsValid
          ? schemaValidation
          : {
            ...schemaValidation,
            status: schemaValidation.status === "valid" ? "invalid" : schemaValidation.status,
            country_previews_valid: allCountryInputsValid,
          };
        return { id: actor.id, metadata, schemaValidation: aggregateValidation, countryValidations };
      }));
      for (const item of checked) checksById[item.id] = item;
    }

    const sources = inspect.map(({ actor, built }: any, index: number) => {
      const checks = checksById[actor.id];
      const metadata = checks?.metadata ?? { status: apifyReady ? "not_checked" : "token_missing" };
      const schemaValidation = checks?.schemaValidation ?? { status: apifyReady ? "not_checked" : "token_missing" };
      const countryFilter = (Boolean(actor.input_schema?.fieldMapping?.countriesField) ||
        actor.apify_actor_id === "valig/glassdoor-jobs-scraper") &&
        actor.apify_actor_id !== "panix/remote-jobs-scraper";
      const scopeBlockers: string[] = [];
      if (!countryFilter) scopeBlockers.push("Actor cannot strictly filter the requested target countries.");
      if (actor.apify_actor_id === "automation-lab/freelancer-jobs-scraper") {
        scopeBlockers.push("Actor has no remote-only input; remote-only discovery cannot use it.");
      } else if (actor.apify_actor_id === "valig/glassdoor-jobs-scraper" &&
        !(actor.input_schema?.fields?.remoteWorkType && built.input.remoteWorkType === true)) {
        scopeBlockers.push("Glassdoor remote-only filter is not enabled in the generated input.");
      } else if (actor.apify_actor_id === "valig/indeed-jobs-scraper" && built.input.location !== "Remote") {
        scopeBlockers.push("Indeed location must be explicitly set to Remote.");
      } else if (actor.apify_actor_id === "bebity/linkedin-jobs-scraper" &&
        (!Array.isArray(built.input.workTypes) || !built.input.workTypes.includes("Remote"))) {
        scopeBlockers.push("LinkedIn workTypes must explicitly include Remote.");
      }
      const state = classify(actor, apifyReady, metadata, schemaValidation, built.missingRequired, scopeBlockers);
      const countryInputs = countryFilter ? countries.map((country: string) => ({
        country,
        ...makeInput(actor, plan, country),
        schema_validation: checks?.countryValidations?.[country] ?? { status: apifyReady ? "not_checked" : "token_missing" },
      })) : [];
      return {
        actor_registry_id: actor.id,
        actor_name: actor.actor_name,
        actor_id: actor.apify_actor_id,
        platform: actor.platform,
        priority: index + 1,
        is_enabled: actor.is_enabled,
        registry_validation: actor.config_validation_status,
        test_status: actor.test_status,
        readiness: state.readiness,
        blockers: state.blockers,
        metadata,
        input_schema_validation: schemaValidation,
        country_filter_supported: countryFilter,
        country_scope: actor.apify_actor_id === "panix/remote-jobs-scraper" ? "Nigeria applicant eligibility; not a target-country filter" : countryFilter ? "separate input preview for each requested country" : "not_supported_by_actor",
        input_preview_by_country: countryInputs.length ? countryInputs : null,
        location_evidence_rule: "Do not infer country or remote eligibility unless the listing/post explicitly supports it.",
        input_preview: built.missingRequired.length ? null : built.input,
        missing_required_inputs: built.missingRequired,
        max_run_cost_usd: Number(actor.max_run_cost_usd),
        remaining_actor_budget_usd: Math.max(0, Number(actor.max_actor_spend_usd) - Number(actor.total_spent_usd)),
        manual_cost_approval_required: actor.require_manual_cost_approval,
        capabilities: actor.capabilities ?? [],
        signal_classification_note: actor.signal_classification_note ?? "",
      };
    });

    const readyCount = sources.filter((s: any) => s.readiness === "ready_for_explicit_approval").length;
    const summary = {
      prepared_at: new Date().toISOString(),
      mode: "prepare_only",
      search_session_id: session.id,
      requested_keywords: keywords,
      requested_categories: categories,
      excluded_categories: excludedCategories,
      requested_countries: countries,
      source_count: sources.length,
      sources_ready_for_approval: readyCount,
      sources_blocked: sources.length - readyCount,
      apify_credential_configured: apifyReady,
      apify_credential_source: envName,
      paid_execution_started: false,
      paid_execution_allowed: false,
      note: "Database reads, Apify metadata GETs and input-schema validation POSTs only. No Actor runs are started and no execution charges are incurred.",
      sources,
    };
    const { error: updateError } = await db.from("job_search_sessions")
      .update({ source_summary: summary })
      .eq("id", session.id).eq("workspace_id", workspaceId).eq("user_id", userId);
    if (updateError) return json({ error: "The discovery plan was prepared but could not be saved.", code: "DISCOVERY_PLAN_SAVE_FAILED" }, 503);

    return json({
      success: true,
      status: "prepared",
      search_session_id: session.id,
      source_count: sources.length,
      sources_ready_for_approval: readyCount,
      sources_blocked: sources.length - readyCount,
      apify_credential_configured: apifyReady,
      paid_execution_started: false,
      paid_execution_allowed: false,
      sources,
    });
  } catch (error) {
    const code = error instanceof Error ? error.message : "INTERNAL_ERROR";
    if (code === "CLERK_AUTH_NOT_CONFIGURED") return json({ error: "Clerk authentication is not configured.", code }, 503);
    return json({ error: "The discovery request could not be authenticated or processed.", code: code === "CLERK_SESSION_INVALID" ? code : "JOB_DISCOVERY_INTERNAL_ERROR" }, code === "CLERK_SESSION_INVALID" ? 401 : 500);
  }
});