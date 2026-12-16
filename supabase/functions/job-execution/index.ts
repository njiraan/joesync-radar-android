import { createClient } from "npm:@supabase/supabase-js@2";
import { verifyClerkSession } from "../_shared/clerk-auth.ts";
import { filterExcludedSearchTerms } from "../job-assistant/search-context.ts";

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
function str(v: unknown, max = 500): string {
  return typeof v === "string" ? v.trim().slice(0, max) : "";
}
function arr(v: unknown, max = 20): string[] {
  if (!Array.isArray(v)) return [];
  return [...new Set(v.filter((x): x is string => typeof x === "string").map(x => x.trim()).filter(Boolean))].slice(0, max);
}
function num(v: unknown, fallback = 0): number {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}
function round4(n: number): number { return Math.round(n * 10000) / 10000; }
function actorApiId(v: string): string { return v.replace("/", "~"); }
function countryName(code: string): string {
  const names: Record<string,string> = {
    US:"United States",GB:"United Kingdom",UK:"United Kingdom",DE:"Germany",FR:"France",
    NL:"Netherlands",AU:"Australia",NG:"Nigeria",CA:"Canada",IN:"India",IE:"Ireland",
    ES:"Spain",IT:"Italy",
  };
  return names[code.toUpperCase()] || code;
}
function countryCode(v: unknown): string | null {
  if (typeof v !== "string") return null;
  const s = v.trim().toUpperCase();
  const map: Record<string,string> = {
    "UNITED STATES":"US","USA":"US","UNITED STATES OF AMERICA":"US",
    "UNITED KINGDOM":"GB","UK":"GB","GREAT BRITAIN":"GB",
    "GERMANY":"DE","FRANCE":"FR","NETHERLANDS":"NL","THE NETHERLANDS":"NL",
    "AUSTRALIA":"AU","NIGERIA":"NG","CANADA":"CA","INDIA":"IN","IRELAND":"IE",
  };
  if (/^[A-Z]{2}$/.test(s)) return s === "UK" ? "GB" : s;
  return map[s] || null;
}
async function sha256(v: string): Promise<string> {
  const bytes = new TextEncoder().encode(v);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest)).map(x => x.toString(16).padStart(2,"0")).join("");
}
async function verifyClerk(token: string): Promise<string> {
  return (await verifyClerkSession(token)).userId;
}
export function resolveCountryRuns(actor: Record<string,any>, requestedCountries: string[]) {
  const countryFilter = actor.apify_actor_id !== "panix/remote-jobs-scraper" &&
    (Boolean(actor.input_schema?.fieldMapping?.countriesField) ||
      (actor.apify_actor_id === "valig/glassdoor-jobs-scraper" && Boolean(actor.input_schema?.fields?.location)));
  if (!countryFilter) {
    return { countryFilter: false, countries: [] as string[], missingTargetCountries: false, unsupportedTargetCountries: false };
  }
  const supported = arr(actor.supported_countries, 30).map((country:string) => country.toUpperCase());
  const countries = requestedCountries.filter((country:string) => supported.includes(country.toUpperCase()));
  return {
    countryFilter: true,
    countries,
    missingTargetCountries: requestedCountries.length === 0,
    unsupportedTargetCountries: requestedCountries.length > 0 && countries.length === 0,
  };
}

export function buildInput(actor: Record<string,any>, plan: Record<string,any>, countryOverride?: string) {
  const schema = actor.input_schema && typeof actor.input_schema === "object" ? actor.input_schema : {};
  const fields = schema.fields && typeof schema.fields === "object" ? schema.fields : {};
  const mapping = schema.fieldMapping && typeof schema.fieldMapping === "object" ? schema.fieldMapping : {};
  const excluded = arr(plan.excluded_categories,20);
  const keywords = filterExcludedSearchTerms(arr(plan.keywords,12), excluded);
  const categories = filterExcludedSearchTerms(arr(plan.job_categories,8), excluded);
  // Category-only plans are valid search briefs too. Use categories as keyword
  // fallback for actors whose required input is a free-text keyword field.
  const searchTerms = keywords.length ? keywords : categories;
  const countries = (countryOverride ? [countryOverride] : arr(plan.countries,12)).map((c:string)=>countryCode(c)||c.toUpperCase());
  const input: Record<string,unknown> = actor.input_config && typeof actor.input_config === "object"
    ? structuredClone(actor.input_config) : {};
  const maxField = str(mapping.maxItemsField);
  if (maxField && fields[maxField]) {
    const cap = num(fields[maxField].max, num(actor.max_items_per_run,25));
    const floor = num(fields[maxField].min,1);
    input[maxField] = Math.max(floor,Math.min(25,num(actor.max_items_per_run,25),cap));
  }
  const keywordField = str(mapping.keywordsField);
  if (keywordField && fields[keywordField] && searchTerms.length) {
    input[keywordField] = fields[keywordField].type === "string" ? searchTerms.join(" OR ") : searchTerms;
  }
  const countryField = str(mapping.countriesField);
  if (actor.apify_actor_id !== "panix/remote-jobs-scraper" && countryField && fields[countryField] && countries.length) {
    const code = countries[0].toUpperCase();
    const value = schema.countryFormat === "country_name" ? countryName(code)
      : schema.countryFormat === "iso2" ? (code === "GB" ? "uk" : code.toLowerCase())
      : countryName(code);
    input[countryField] = fields[countryField].type === "string_array"
      ? countries.map((c:string) => schema.countryFormat === "country_name" ? countryName(c) : (c === "GB" ? "uk" : c.toLowerCase()))
      : value;
  }
  // These are the only currently registered sources with an explicit,
  // enforceable remote-only input in their registered schemas.
  if (actor.apify_actor_id === "valig/glassdoor-jobs-scraper") {
    if (fields.location && countries.length) input.location = "Remote, " + countryName(countries[0]);
    if (fields.remoteWorkType) input.remoteWorkType = true;
  } else if (actor.apify_actor_id === "valig/indeed-jobs-scraper") {
    if (fields.location) input.location = "Remote";
  }
  const mappings: Array<[string,unknown[]]> = [
    ["titles",categories.length ? categories : keywords],
    ["jobTypes",arr(plan.employment_types,8)],
    ["workTypes",arr(plan.work_arrangements,5)],
    ["experienceLevels",plan.experience_level?[str(plan.experience_level,80)]:[]],
  ];
  for (const [field,value] of mappings) {
    if (fields[field] && !input[field] && value.length) input[field] = value;
  }
  if (actor.apify_actor_id === "bebity/linkedin-jobs-scraper" && fields.workTypes) {
    input.workTypes = ["Remote"];
  }
  if (actor.apify_actor_id === "apidojo/twitter-scraper-lite" && searchTerms.length) {
    input.searchTerms = searchTerms.slice(0,8).map(k => countries.length ? k + " " + countries.map(countryName).join(" OR ") : k);
  }
  const missing = Object.entries(fields)
    .filter(([key,def]:[string,any]) => def?.required === true &&
      (input[key] === undefined || input[key] === null || input[key] === "" || (Array.isArray(input[key]) && input[key].length === 0)))
    .map(([key]) => key);
  return {input,missing};
}
function findLiveInputSchema(doc: any, registryFields: string[]) {
  let best: any = null;
  let bestScore = -1;
  const seen = new Set<any>();
  function walk(node:any, depth:number) {
    if (!node || typeof node !== "object" || depth > 12 || seen.has(node)) return;
    seen.add(node);
    if (node.properties && typeof node.properties === "object" && !Array.isArray(node.properties)) {
      const keys = Object.keys(node.properties);
      const overlap = registryFields.filter(k => keys.includes(k)).length;
      const score = overlap * 10 + (Array.isArray(node.required) ? node.required.length : 0);
      if (score > bestScore) { best = node; bestScore = score; }
    }
    for (const value of Object.values(node)) walk(value,depth+1);
  }
  walk(doc,0);
  return best;
}
function validateLiveSchema(actor:any, input:Record<string,unknown>, live:any) {
  const errors:string[] = [];
  const local = actor.input_schema && typeof actor.input_schema === "object" ? actor.input_schema : {};
  const fields = local.fields && typeof local.fields === "object" ? local.fields : {};
  const mapping = local.fieldMapping && typeof local.fieldMapping === "object" ? local.fieldMapping : {};
  const liveProps = live?.properties && typeof live.properties === "object" ? live.properties : null;
  if (!liveProps) return {valid:false,errors:["Live OpenAPI document did not expose an input object schema."]};
  const required = Array.isArray(live.required) ? live.required.filter((x:any)=>typeof x==="string") : [];
  for (const key of Object.keys(input)) {
    if (!(key in liveProps) && live.additionalProperties === false) errors.push("Input field is not accepted by live build: " + key);
  }
  for (const key of Object.keys(fields)) {
    if (!(key in liveProps)) errors.push("Registered input field is missing from live build: " + key);
  }
  for (const key of [mapping.keywordsField,mapping.maxItemsField,mapping.countriesField].filter((x:any)=>typeof x==="string")) {
    if (!(key in liveProps)) errors.push("Field mapping points to a field absent from live build: " + key);
  }
  for (const key of required) {
    const value = input[key];
    if (value === undefined || value === null || value === "" || (Array.isArray(value) && value.length === 0)) {
      errors.push("Live build requires an input not supplied by the search plan: " + key);
    }
  }
  for (const [key,value] of Object.entries(input)) {
    const spec:any = liveProps[key];
    if (!spec) continue;
    const type = spec.type;
    if (type === "string" && typeof value !== "string") errors.push("Expected string for " + key);
    if ((type === "integer" || type === "number") && typeof value !== "number") errors.push("Expected number for " + key);
    if (type === "boolean" && typeof value !== "boolean") errors.push("Expected boolean for " + key);
    if (type === "array" && !Array.isArray(value)) errors.push("Expected array for " + key);
    if (Array.isArray(spec.enum)) {
      const values = Array.isArray(value) ? value : [value];
      if (values.some(v => !spec.enum.includes(v))) errors.push("Value is outside the live enum for " + key);
    }
  }
  return {valid:errors.length===0,errors:[...new Set(errors)]};
}
async function apifyGet(url:string, token?:string):Promise<{ok:boolean,status:number,body:any,raw:string}> {
  try {
    const headers:Record<string,string> = {Accept:"application/json"};
    if (token) headers.Authorization = "Bearer " + token;
    const response = await fetch(url,{headers,signal:AbortSignal.timeout(15000)});
    const raw = await response.text();
    let body:any = null;
    try { body = JSON.parse(raw); } catch { body = null; }
    return {ok:response.ok,status:response.status,body,raw};
  } catch {
    return {ok:false,status:0,body:null,raw:""};
  }
}
async function getContext(db:any, clerkUserId:string, sessionId:string) {
  const {data:user,error:userError} = await db.from("app_users").select("id").eq("clerk_user_id",clerkUserId).maybeSingle();
  if (userError || !user?.id) throw new Error("ACCOUNT_NOT_FOUND");
  const {data:session,error:sessionError} = await db.from("job_search_sessions")
    .select("id,workspace_id,user_id,original_request,search_plan,status,source_summary")
    .eq("id",sessionId).eq("user_id",user.id).maybeSingle();
  if (sessionError || !session) throw new Error("SEARCH_SESSION_NOT_FOUND");
  const {data:member,error:memberError} = await db.from("workspace_members")
    .select("workspace_id").eq("workspace_id",session.workspace_id).eq("user_id",user.id).maybeSingle();
  if (memberError || !member) throw new Error("WORKSPACE_ACCESS_DENIED");
  return {userId:user.id as string,workspaceId:session.workspace_id as string,session};
}
async function getApifyToken(db:any):Promise<{token:string,envName:string}> {
  const {data:credential} = await db.from("apify_credentials")
    .select("env_var_name,is_enabled").eq("id","env-apify-default").maybeSingle();
  const envName = str(credential?.env_var_name,80) || "APIFY_API_TOKEN";
  const token = credential?.is_enabled ? (Deno.env.get(envName) || "") : "";
  return {token:token.length>20 ? token : "",envName};
}
async function validateSources(db:any,ctx:any,apifyToken:string,envName:string, options:{persist?:boolean;planOverride?:Record<string,any>} = {}) {
  const sessionPlan = ctx.session?.search_plan;
  const plan = options.planOverride ?? (sessionPlan && typeof sessionPlan === "object" ? sessionPlan : {});
  const excluded = arr(plan.excluded_categories,20);
  const keywords = filterExcludedSearchTerms(arr(plan.keywords,12), excluded);
  const categories = filterExcludedSearchTerms(arr(plan.job_categories,8), excluded);
  const countries = arr(plan.countries,12).map((c:string)=>countryCode(c)||c.toUpperCase());
  if (!keywords.length && !categories.length) throw new Error("SEARCH_TERMS_REQUIRED");
  const {data:actors,error} = await db.from("apify_actor_registry")
    .select("id,actor_name,apify_actor_id,platform,purpose,supported_countries,credential_id,input_config,input_schema,max_items_per_run,pricing_model,max_run_cost_usd,max_actor_spend_usd,total_spent_usd,require_manual_cost_approval,config_validation_status,test_status,is_enabled,capabilities,signal_classification_note")
    .eq("is_enabled",true).order("actor_name");
  if (error) throw new Error("ACTOR_REGISTRY_LOAD_FAILED");
  const validated = await Promise.all((actors||[]).map(async(actor:any)=>{
    const countryPlan = resolveCountryRuns(actor,countries);
    const countryFilter = countryPlan.countryFilter;
    const applicableCountries = countryPlan.countries;
    const built = buildInput(actor,plan);
    const countryInputs = countryFilter
      ? applicableCountries.map((c:string)=>({country:c,...buildInput(actor,plan,c)}))
      : [];
    const actorId = actorApiId(actor.apify_actor_id);
    const meta = await apifyGet("https://api.apify.com/v2/actors/"+encodeURIComponent(actorId),apifyToken||undefined);
    const metadata = meta.ok ? (meta.body?.data || {}) : null;
    const buildId = str(metadata?.taggedBuilds?.latest?.buildId,100) || "default";
    const openapi = await apifyGet("https://api.apify.com/v2/actors/"+encodeURIComponent(actorId)+"/builds/"+encodeURIComponent(buildId)+"/openapi.json",apifyToken||undefined);
    const registryFields = Object.keys(actor.input_schema?.fields || {});
    const liveSchema = openapi.ok ? findLiveInputSchema(openapi.body,registryFields) : null;
    const schemaCheck = liveSchema ? validateLiveSchema(actor,built.input,liveSchema)
      : {valid:false,errors:[openapi.ok ? "Live OpenAPI response did not contain a recognizable input schema." : "Live Actor build schema could not be retrieved (HTTP "+openapi.status+")."]};
    const checkedAt = new Date().toISOString();
    const schemaStatus = schemaCheck.valid ? "validated" : liveSchema ? "invalid" : "unavailable";
    const hash = openapi.ok ? await sha256(openapi.raw) : null;
    await db.from("apify_actor_registry").update({
      live_schema_status:schemaStatus,
      live_schema_checked_at:checkedAt,
      live_schema_build_id:buildId,
      live_schema_hash:hash,
      config_validation_status:schemaCheck.valid ? "Valid" : (liveSchema ? "Invalid" : "Unvalidated"),
      config_validation_errors:schemaCheck.errors,
    }).eq("id",actor.id);
    const missing = [...new Set([...built.missing,...(countryInputs.flatMap((x:any)=>x.missing||[]))])];
    const blockers:string[] = [];
    if (actor.test_status === "Tested - Failed" || actor.test_status === "Disabled") blockers.push("Actor is marked as failed or disabled after testing.");
    if (!meta.ok) blockers.push("Actor metadata is unreachable (HTTP "+meta.status+").");
    if (metadata?.isDeprecated === true) blockers.push("Actor is deprecated on Apify.");
    if (!schemaCheck.valid) blockers.push(...schemaCheck.errors);
    if (missing.length) blockers.push("Required registered inputs are missing: "+missing.join(", "));
    if (!apifyToken) blockers.push("APIFY_API_TOKEN is not available to the Edge Function.");
    const maxRun = num(actor.max_run_cost_usd);
    const remaining = Math.max(0,num(actor.max_actor_spend_usd)-num(actor.total_spent_usd));
    const plannedRunCount = countryFilter ? countryInputs.length : 1;
    const plannedActorSpend = round4(maxRun * plannedRunCount);
    if (maxRun<=0 || remaining<=0) blockers.push("Actor spend cap or remaining actor budget is zero.");
    else if (plannedActorSpend > remaining) blockers.push("Remaining actor budget is below the maximum cost for all requested country runs.");
    if (countryPlan.missingTargetCountries) blockers.push("Target countries are required for this actor; refusing to use an actor default country.");
    if (countryPlan.unsupportedTargetCountries) blockers.push("Actor does not support any requested target country.");
    if (!countryFilter) blockers.push("Actor cannot strictly filter the requested target countries.");
    if (actor.apify_actor_id === "automation-lab/freelancer-jobs-scraper") {
      blockers.push("Actor has no remote-only input; remote-only discovery cannot use it.");
    } else if (actor.apify_actor_id === "valig/glassdoor-jobs-scraper" &&
      !(actor.input_schema?.fields?.remoteWorkType && built.input.remoteWorkType === true)) {
      blockers.push("Glassdoor remote-only filter is not enabled in the generated input.");
    } else if (actor.apify_actor_id === "valig/indeed-jobs-scraper" &&
      built.input.location !== "Remote") {
      blockers.push("Indeed location must be explicitly set to Remote.");
    } else if (actor.apify_actor_id === "bebity/linkedin-jobs-scraper" &&
      (!Array.isArray(built.input.workTypes) || !built.input.workTypes.includes("Remote"))) {
      blockers.push("LinkedIn workTypes must explicitly include Remote.");
    }
    const countryScope = actor.apify_actor_id === "panix/remote-jobs-scraper"
      ? "Nigeria applicant eligibility; not a target-country filter"
      : countryFilter ? "one bounded run per supported requested country" : "actor cannot strictly filter target country; country must come from returned listing evidence";
    return {
      actor_registry_id:actor.id,actor_name:actor.actor_name,actor_id:actor.apify_actor_id,platform:actor.platform,
      is_enabled:actor.is_enabled,registry_validation:schemaCheck.valid?"Valid":"Invalid",
      live_schema_status:schemaStatus,live_schema_build_id:buildId,live_schema_checked_at:checkedAt,
      test_status:actor.test_status,readiness:blockers.length===0?"ready_for_explicit_approval":"blocked",
      blockers:[...new Set(blockers)],metadata:{status:meta.ok?"reachable":"unreachable",title:str(metadata?.title||metadata?.name,160),deprecated:metadata?.isDeprecated===true},
      country_filter_supported:countryFilter,country_scope:countryScope,
      input_preview:built.input,
      input_preview_by_country:countryInputs.length?countryInputs.map((x:any)=>({country:x.country,input:x.input,missing_required_inputs:x.missing})):null,
      missing_required_inputs:missing,max_run_cost_usd:round4(maxRun),
      planned_run_count:plannedRunCount,approval_cost_if_selected_usd:plannedActorSpend,
      remaining_actor_budget_usd:round4(remaining),manual_cost_approval_required:actor.require_manual_cost_approval,
      pricing_model:actor.pricing_model,capabilities:actor.capabilities||[],
      signal_classification_note:actor.signal_classification_note||"",
      first_paid_run_is_test:actor.test_status==="Not Tested",
    };
  }));
  const ready = validated.filter((x:any)=>x.readiness==="ready_for_explicit_approval").length;
  const approvalPreview = {run_count:validated.filter((x:any)=>x.readiness==="ready_for_explicit_approval").reduce((n:number,x:any)=>n+num(x.planned_run_count,1),0),total_cap_usd:round4(validated.filter((x:any)=>x.readiness==="ready_for_explicit_approval").reduce((n:number,x:any)=>n+num(x.approval_cost_if_selected_usd),0)),currency:"USD"};
  const summary = {
    prepared_at:new Date().toISOString(),mode:options.persist===false?"registry_inspection":"live_schema_validated",search_session_id:ctx.session?.id??null,approval_preview:approvalPreview,
    requested_keywords:keywords,requested_categories:categories,requested_countries:countries,
    source_count:validated.length,sources_ready_for_approval:ready,sources_blocked:validated.length-ready,
    apify_credential_configured:Boolean(apifyToken),apify_credential_source:envName,
    paid_execution_started:false,paid_execution_allowed:false,sources:validated,
  };
  if(options.persist!==false){
    const {error:updateError}=await db.from("job_search_sessions").update({source_summary:summary})
      .eq("id",ctx.session.id).eq("workspace_id",ctx.workspaceId).eq("user_id",ctx.userId);
    if(updateError) throw new Error("SOURCE_VALIDATION_SAVE_FAILED");
  }
  return summary;
}
function maxItemsFromInput(actor:any,input:any):number {
  const field = str(actor.input_schema?.fieldMapping?.maxItemsField);
  const n = field ? num(input[field],num(actor.max_items_per_run,25)) : num(actor.max_items_per_run,25);
  return Math.max(1,Math.min(2000,Math.floor(n)));
}
async function approve(db:any,ctx:any,body:any) {
  const summary = ctx.session.source_summary;
  if (!summary || summary.mode !== "live_schema_validated" || !Array.isArray(summary.sources)) throw new Error("LIVE_SCHEMA_VALIDATION_REQUIRED");
  const selected = arr(body.actor_registry_ids,11);
  if (!selected.length) throw new Error("ACTORS_REQUIRED");
  const sources = summary.sources.filter((s:any)=>selected.includes(s.actor_registry_id));
  if (sources.length !== selected.length) throw new Error("ACTOR_SELECTION_INVALID");
  const notReady = sources.filter((s:any)=>s.readiness!=="ready_for_explicit_approval");
  if (notReady.length) throw new Error("ACTOR_NOT_READY_FOR_APPROVAL");
  const {data:registry,error:registryError}=await db.from("apify_actor_registry")
    .select("id,apify_actor_id,platform,is_enabled,live_schema_status,test_status,max_run_cost_usd,max_actor_spend_usd,total_spent_usd,require_manual_cost_approval,pricing_model,input_schema")
    .in("id",selected);
  if(registryError || !registry || registry.length!==selected.length) throw new Error("ACTOR_REGISTRY_CHANGED");
  const items:any[]=[];
  for(const source of sources){
    const actor=registry.find((a:any)=>a.id===source.actor_registry_id);
    if(!actor || !actor.is_enabled || actor.live_schema_status!=="validated" ||
       actor.test_status==="Tested - Failed" || actor.test_status==="Disabled" ||
       actor.require_manual_cost_approval!==true) throw new Error("ACTOR_REGISTRY_CHANGED");
    const maxRun=round4(num(actor.max_run_cost_usd));
    const remaining=round4(num(actor.max_actor_spend_usd)-num(actor.total_spent_usd));
    const perRunCap=Math.min(maxRun,remaining);
    if(perRunCap<=0) throw new Error("ACTOR_BUDGET_EXHAUSTED");
    const previews=Array.isArray(source.input_preview_by_country)&&source.input_preview_by_country.length
      ? source.input_preview_by_country.map((x:any)=>({country:x.country||null,input:x.input}))
      : [{country:null,input:source.input_preview}];
    if(previews.some((x:any)=>!x.input || typeof x.input!=="object")) throw new Error("ACTOR_INPUT_PREVIEW_MISSING");
    const actorTotal=round4(perRunCap*previews.length);
    if(actorTotal>remaining) throw new Error("ACTOR_BUDGET_EXHAUSTED");
    for(const preview of previews){
      items.push({
        workspace_id:ctx.workspaceId,user_id:ctx.userId,search_session_id:ctx.session.id,
        actor_registry_id:actor.id,apify_actor_id:actor.apify_actor_id,
        country_code:preview.country?String(preview.country).toUpperCase():null,
        input_snapshot:preview.input,max_total_charge_usd:perRunCap,
        max_items:maxItemsFromInput(actor,preview.input),
      });
    }
  }
  const total=round4(items.reduce((sum:number,x:any)=>sum+num(x.max_total_charge_usd),0));
  const supplied=round4(num(body.approved_total_cap_usd,-1));
  if(supplied!==total) {
    return {mismatch:true,required_approval_usd:total,items:items.map(x=>({actor_registry_id:x.actor_registry_id,apify_actor_id:x.apify_actor_id,country_code:x.country_code,max_total_charge_usd:x.max_total_charge_usd,max_items:x.max_items}))};
  }
  const expiresAt=new Date(Date.now()+15*60*1000).toISOString();
  const snapshot={actor_registry_ids:selected,run_count:items.length,total_cap_usd:total,currency:"USD",approved_by_app_user_id:ctx.userId,approval_method:"explicit_in_app_confirmation"};
  const {data:approval,error:approvalError}=await db.from("job_actor_approvals").insert({
    workspace_id:ctx.workspaceId,user_id:ctx.userId,search_session_id:ctx.session.id,
    approved_total_cap_usd:total,status:"approved",approval_snapshot:snapshot,expires_at:expiresAt,
  }).select("id,approved_total_cap_usd,approved_at,expires_at").single();
  if(approvalError || !approval) throw new Error("APPROVAL_CREATE_FAILED");
  const rows=items.map(x=>({...x,approval_id:approval.id}));
  const {error:itemError}=await db.from("job_actor_approval_items").insert(rows);
  if(itemError) {
    await db.from("job_actor_approvals").update({status:"failed"}).eq("id",approval.id);
    throw new Error("APPROVAL_ITEMS_CREATE_FAILED");
  }
  return {approval_id:approval.id,approved_total_cap_usd:total,currency:"USD",run_count:items.length,approved_at:approval.approved_at,expires_at:approval.expires_at,execution_started:false,items:items.map(x=>({actor_registry_id:x.actor_registry_id,apify_actor_id:x.apify_actor_id,country_code:x.country_code,max_total_charge_usd:x.max_total_charge_usd,max_items:x.max_items}))};
}
async function execute(db:any,ctx:any,approvalId:string,apifyToken:string) {
  if(!apifyToken) throw new Error("APIFY_CREDENTIAL_NOT_AVAILABLE");
  const {data:approval,error:approvalError}=await db.from("job_actor_approvals").select("*")
    .eq("id",approvalId).eq("workspace_id",ctx.workspaceId).eq("user_id",ctx.userId)
    .eq("search_session_id",ctx.session.id).maybeSingle();
  if(approvalError || !approval) throw new Error("APPROVAL_NOT_FOUND");
  if(approval.status!=="approved") throw new Error("APPROVAL_NOT_EXECUTABLE");
  if(new Date(approval.expires_at).getTime()<=Date.now()) {
    await db.from("job_actor_approvals").update({status:"expired"}).eq("id",approval.id);
    throw new Error("APPROVAL_EXPIRED");
  }
  const {data:items,error:itemError}=await db.from("job_actor_approval_items").select("*").eq("approval_id",approval.id).order("created_at");
  if(itemError || !items?.length) throw new Error("APPROVAL_ITEMS_NOT_FOUND");
  const actorIds=[...new Set(items.map((x:any)=>x.actor_registry_id))];
  const {data:actors,error:actorError}=await db.from("apify_actor_registry")
    .select("id,apify_actor_id,platform,is_enabled,live_schema_status,test_status,pricing_model,max_run_cost_usd,max_actor_spend_usd,total_spent_usd")
    .in("id",actorIds);
  if(actorError || !actors || actors.length!==actorIds.length) throw new Error("ACTOR_REGISTRY_CHANGED");
  const computedApprovalCap=round4(items.reduce((sum:number,x:any)=>sum+num(x.max_total_charge_usd),0));
  if(computedApprovalCap>num(approval.approved_total_cap_usd)+0.00005) throw new Error("APPROVAL_CAP_EXCEEDED");
  for(const actorId of actorIds){
    const actorItems=items.filter((x:any)=>x.actor_registry_id===actorId);
    const actor=actors.find((a:any)=>a.id===actorId);
    const requestedSpend=round4(actorItems.reduce((sum:number,x:any)=>sum+num(x.max_total_charge_usd),0));
    const remaining=round4(num(actor?.max_actor_spend_usd)-num(actor?.total_spent_usd));
    if(!actor || requestedSpend>remaining+0.00005) throw new Error("ACTOR_BUDGET_EXHAUSTED");
  }
  for(const item of items){
    const actor=actors.find((a:any)=>a.id===item.actor_registry_id);
    if(!actor || !actor.is_enabled || actor.live_schema_status!=="validated" ||
       actor.test_status==="Tested - Failed" || actor.test_status==="Disabled" ||
       actor.apify_actor_id!==item.apify_actor_id) throw new Error("ACTOR_REGISTRY_CHANGED");
  }
  await db.from("job_actor_approvals").update({status:"executing",consumed_at:new Date().toISOString()}).eq("id",approval.id);
  const started:any[]=[];
  for(const item of items){
    const key=approval.id+":"+item.id;
    const {data:existing}=await db.from("job_actor_runs").select("id,apify_run_id,status,provider_status")
      .eq("idempotency_key",key).maybeSingle();
    if(existing){started.push(existing);continue;}
    const {data:runRow,error:insertError}=await db.from("job_actor_runs").insert({
      approval_id:approval.id,approval_item_id:item.id,workspace_id:ctx.workspaceId,user_id:ctx.userId,
      search_session_id:ctx.session.id,actor_registry_id:item.actor_registry_id,apify_actor_id:item.apify_actor_id,
      country_code:item.country_code,idempotency_key:key,status:"submitting",
      input_snapshot:item.input_snapshot,max_total_charge_usd:item.max_total_charge_usd,
      submitted_at:new Date().toISOString(),
    }).select("id").single();
    if(insertError || !runRow){started.push({approval_item_id:item.id,status:"submission_unknown"});continue;}
    const actor=actors.find((a:any)=>a.id===item.actor_registry_id);
    const params=new URLSearchParams();
    params.set("maxTotalChargeUsd",String(item.max_total_charge_usd));
    if(actor.pricing_model==="per_result") params.set("maxItems",String(item.max_items));
    const endpoint="https://api.apify.com/v2/acts/"+encodeURIComponent(actorApiId(item.apify_actor_id))+"/runs?"+params.toString();
    try{
      const response=await fetch(endpoint,{
        method:"POST",
        headers:{Authorization:"Bearer "+apifyToken,"Content-Type":"application/json",Accept:"application/json"},
        body:JSON.stringify(item.input_snapshot),
        signal:AbortSignal.timeout(25000),
      });
      const raw=await response.text();
      let payload:any=null;try{payload=JSON.parse(raw)}catch{payload=null}
      if(!response.ok){
        const uncertain=response.status>=500;
        const errorText=str(payload?.error?.message||payload?.message,500)||("Apify rejected run with HTTP "+response.status);
        await db.from("job_actor_runs").update({status:uncertain?"submission_unknown":"failed",provider_status:String(response.status),error_message:errorText,updated_at:new Date().toISOString()}).eq("id",runRow.id);
        started.push({id:runRow.id,status:uncertain?"submission_unknown":"failed",error:errorText});
        continue;
      }
      const data=payload?.data||payload||{};
      const apifyRunId=str(data.id,100);
      if(!apifyRunId){
        await db.from("job_actor_runs").update({status:"submission_unknown",error_message:"Apify returned no run ID; automatic retry is disabled to prevent duplicate charges.",updated_at:new Date().toISOString()}).eq("id",runRow.id);
        started.push({id:runRow.id,status:"submission_unknown"});
        continue;
      }
      const providerStatus=str(data.status,40).toUpperCase();
      const mapped=providerStatus==="READY"?"ready":providerStatus==="RUNNING"?"running":"running";
      await db.from("job_actor_runs").update({
        apify_run_id:apifyRunId,dataset_id:str(data.defaultDatasetId,100)||null,status:mapped,
        provider_status:providerStatus,started_at:data.startedAt||new Date().toISOString(),updated_at:new Date().toISOString(),
      }).eq("id",runRow.id);
      await db.from("apify_actor_registry").update({last_execution_at:new Date().toISOString(),last_execution_status:providerStatus||"RUNNING"}).eq("id",actor.id);
      started.push({id:runRow.id,apify_run_id:apifyRunId,status:mapped,actor_registry_id:actor.id,country_code:item.country_code});
    }catch{
      await db.from("job_actor_runs").update({status:"submission_unknown",error_message:"Network outcome is unknown. This item will not be resubmitted automatically.",updated_at:new Date().toISOString()}).eq("id",runRow.id);
      started.push({id:runRow.id,status:"submission_unknown"});
    }
  }
  await db.from("job_search_sessions").update({status:"searching",started_at:new Date().toISOString()})
    .eq("id",ctx.session.id).eq("workspace_id",ctx.workspaceId).eq("user_id",ctx.userId);
  return {approval_id:approval.id,execution_started:started.some((x:any)=>Boolean(x.apify_run_id)),run_count:started.length,runs:started,total_approved_cap_usd:approval.approved_total_cap_usd};
}
function pick(item:any,keys:string[]):any {
  for(const key of keys){
    const value=key.split(".").reduce((o:any,k:string)=>o&&typeof o==="object"?o[k]:undefined,item);
    if(value!==undefined&&value!==null&&String(value).trim()!=="") return value;
  }
  return null;
}
function httpUrl(v:any):string|null {
  if(typeof v!=="string") return null;
  try{const u=new URL(v.trim());if(u.protocol!=="http:"&&u.protocol!=="https:")return null;u.hash="";return u.toString()}catch{return null}
}
function numeric(v:any):number|null {
  if(typeof v==="number"&&Number.isFinite(v)&&v>=0)return v;
  if(typeof v==="string"){
    const cleaned=v.replace(/[, ]/g,"").match(/\d+(?:\.\d+)?/);
    if(cleaned){const n=Number(cleaned[0]);if(Number.isFinite(n)&&n>=0)return n;}
  }
  return null;
}
export function arrangement(item:any):string {
  const raw=String(pick(item,["workArrangement","workType","workplaceType","remoteType","locationType","remoteWorkType","location"])??"").toLowerCase();
  if(raw.includes("hybrid"))return "hybrid";
  if(raw.includes("onsite")||raw.includes("on-site")||raw.includes("office"))return "onsite";
  if(item?.isRemote===true||item?.remote===true||raw.includes("remote"))return "remote";
  return "unknown";
}
export function isRemoteListing(item:any):boolean {
  return arrangement(item)==="remote";
}

export function collectionCompletionStatus(persistenceSucceeded:boolean):"collected"|"succeeded" {
  // Keep succeeded runs retryable when dataset rows could not be persisted.
  return persistenceSucceeded ? "collected" : "succeeded";
}

export function shouldSettleApifyCost(providerStatus:string, terminalObservedAt:string|null, nowMs=Date.now()):boolean {
  const terminal = ["SUCCEEDED","FAILED","ABORTED","TIMED-OUT"].includes(providerStatus.toUpperCase());
  if (!terminal || !terminalObservedAt) return false;
  const observedMs = Date.parse(terminalObservedAt);
  return Number.isFinite(observedMs) && nowMs - observedMs >= 10_000;
}
function employment(item:any):string {
  const raw=String(pick(item,["employmentType","jobType","contractType","type"])??"").toLowerCase();
  if(raw.includes("full"))return "full_time";
  if(raw.includes("part"))return "part_time";
  if(raw.includes("contract")||raw.includes("freelance"))return "contract";
  if(raw.includes("intern"))return "internship";
  return "unknown";
}
async function normalizeJob(item:any,ctx:any,sessionId:string,actor:any):Promise<any|null>{
  // Discovery is remote-only: do not save hybrid, on-site, or ambiguous listings.
  if(!isRemoteListing(item)) return null;
  const title=str(pick(item,["title","jobTitle","position","headline","role","name"]),300);
  const url=httpUrl(pick(item,["url","jobUrl","job_url","link","jobLink","applyUrl","applicationUrl","sourceUrl","jobPostingUrl"]));
  if(!title||!url)return null;
  const company=str(pick(item,["company","companyName","employer","organization","company_name","company.name"]),250);
  const location=str(pick(item,["location","jobLocation","locationName","formattedLocation","city","place"]),250);
  const description=str(pick(item,["description","jobDescription","summary","descriptionText","text","body"]),12000);
  const explicitCountry=pick(item,["countryCode","country_code","country","countryName","jobCountry","locationCountry","location.country"]);
  const code=countryCode(explicitCountry);
  const external=pick(item,["id","jobId","job_id","externalId","jobKey","sourceId"]);
  const externalId=external===null?null:String(external).slice(0,250);
  const salaryMin=numeric(pick(item,["salaryMin","salary_min","salary.min","minSalary","salaryFrom"]));
  const salaryMax=numeric(pick(item,["salaryMax","salary_max","salary.max","maxSalary","salaryTo"]));
  const currency=str(pick(item,["salaryCurrency","currency","salary.currency"]),12)||null;
  const posted=pick(item,["postedAt","publishedAt","datePosted","postedDate","createdAt"]);
  const postedAt=posted?new Date(String(posted)).toString()!=="Invalid Date"?new Date(String(posted)).toISOString():null:null;
  const canonical=new URL(url);canonical.searchParams.forEach((_,k)=>{if(/^utm_/i.test(k)||["ref","source","trk"].includes(k.toLowerCase()))canonical.searchParams.delete(k)});
  const duplicateHash=await sha256(canonical.toString().toLowerCase());
  return {
    workspace_id:ctx.workspaceId,user_id:ctx.userId,search_session_id:sessionId,
    source_platform:actor.platform,source_external_id:externalId,source_url:url,canonical_url:canonical.toString(),
    title,company_name:company,company_website:httpUrl(pick(item,["companyWebsite","companyUrl","company.website"])),
    description,location,country_code:code,work_arrangement:arrangement(item),employment_type:employment(item),
    experience_level:str(pick(item,["experienceLevel","seniority","seniorityLevel"]),80)||"unspecified",
    salary_min:salaryMin,salary_max:salaryMax,salary_currency:currency,posted_at:postedAt,
    raw_payload:item,duplicate_hash:duplicateHash,legitimacy_status:"unassessed",
    legitimacy_reasons:[],match_reasons:[],ai_evaluation:{},qualification_status:"pending",
  };
}
async function collect(db:any,ctx:any,apifyToken:string){
  if(!apifyToken)throw new Error("APIFY_CREDENTIAL_NOT_AVAILABLE");
  const {data:runs,error:runError}=await db.from("job_actor_runs").select("*")
    .eq("workspace_id",ctx.workspaceId).eq("user_id",ctx.userId).eq("search_session_id",ctx.session.id)
    .in("status",["ready","running","succeeded","failed","aborted","timed_out","collected"]).order("created_at");
  if(runError)throw new Error("RUN_LEDGER_LOAD_FAILED");
  const actorIds=[...new Set((runs||[]).map((r:any)=>r.actor_registry_id))];
  const {data:actors}=await db.from("apify_actor_registry").select("id,platform").in("id",actorIds.length?actorIds:["00000000-0000-0000-0000-000000000000"]);
  const results:any[]=[];
  for(const run of runs||[]){
    if(["failed","aborted","timed_out","collected"].includes(run.status)&&run.cost_settled_at){
      results.push({run_id:run.id,status:run.status,cost_settled:true});
      continue;
    }
    if(!run.apify_run_id)continue;
    const poll=await apifyGet("https://api.apify.com/v2/actor-runs/"+encodeURIComponent(run.apify_run_id),apifyToken);
    if(!poll.ok){results.push({run_id:run.id,status:run.status,poll_error:"HTTP "+poll.status});continue;}
    const data=poll.body?.data||poll.body||{};
    const providerStatus=str(data.status,40).toUpperCase();
    const statusMap:Record<string,string>={READY:"ready",RUNNING:"running",SUCCEEDED:"succeeded",FAILED:"failed",ABORTED:"aborted","TIMED-OUT":"timed_out","TIMING-OUT":"running",ABORTING:"running"};
    const mapped=run.status==="collected"&&providerStatus==="SUCCEEDED"
      ? "collected" : statusMap[providerStatus]||run.status;
    const update:any={status:mapped,provider_status:providerStatus,last_polled_at:new Date().toISOString(),updated_at:new Date().toISOString()};
    if(data.finishedAt)update.finished_at=data.finishedAt;
    if(data.defaultDatasetId)update.dataset_id=data.defaultDatasetId;
    if(providerStatus==="FAILED"||providerStatus==="ABORTED"||providerStatus==="TIMED-OUT")update.error_message=str(data.statusMessage,1000)||providerStatus;
    await db.from("job_actor_runs").update(update).eq("id",run.id);
    const terminalStatuses=["SUCCEEDED","FAILED","ABORTED","TIMED-OUT"];
    const terminalObservedAt=typeof run.usage_details?.terminal_cost_observed_at==="string"
      ? run.usage_details.terminal_cost_observed_at : null;
    if(terminalStatuses.includes(providerStatus)){
      if(!terminalObservedAt){
        const priorDetails=run.usage_details&&typeof run.usage_details==="object"&&!Array.isArray(run.usage_details)
          ? run.usage_details : {};
        await db.from("job_actor_runs").update({
          usage_details:{...priorDetails,terminal_cost_observed_at:new Date().toISOString()},
          updated_at:new Date().toISOString(),
        }).eq("id",run.id);
      }else if(shouldSettleApifyCost(providerStatus,terminalObservedAt)){
        if(data.usageTotalUsd!==null && data.usageTotalUsd!==undefined &&
           Number.isFinite(Number(data.usageTotalUsd)) && Number(data.usageTotalUsd)>=0){
          const usage=Number(data.usageTotalUsd);
          const settlement=await db.rpc("settle_job_actor_run_cost",{
            p_run_id:run.id,
            p_actual_cost_usd:round4(usage),
            p_usage_details:{...(data.usageUsd&&typeof data.usageUsd==="object"?data.usageUsd:{}),usageTotalUsd:usage},
          });
          if(settlement.error){
            await db.from("job_actor_runs").update({
              error_message:"Apify run finished, but final cost settlement failed. Reconcile this run before closing the spend ledger: "+str(settlement.error.message,400),
              updated_at:new Date().toISOString(),
            }).eq("id",run.id);
          }
        }
      }
    }
    let inserted=0,received=0;
    if(run.status==="collected"&&providerStatus==="SUCCEEDED"){
      results.push({run_id:run.id,status:"collected",cost_settlement_checked:true});
      continue;
    }
    if(providerStatus==="SUCCEEDED"&&str(data.defaultDatasetId||run.dataset_id,100)){
      const datasetId=str(data.defaultDatasetId||run.dataset_id,100);
      const dataset=await apifyGet("https://api.apify.com/v2/datasets/"+encodeURIComponent(datasetId)+"/items?format=json&clean=true&limit=500",apifyToken);
      if(dataset.ok&&Array.isArray(dataset.body)){
        received=dataset.body.length;
        const actor=(actors||[]).find((a:any)=>a.id===run.actor_registry_id)||{platform:"Unknown"};
        const normalized=[];
        for(const item of dataset.body){
          if(item&&typeof item==="object"&&!Array.isArray(item)){
            const row=await normalizeJob(item,ctx,ctx.session.id,actor);
            if(row)normalized.push(row);
          }
        }
        let persistenceSucceeded=true;
        let persistenceError="";
        if(normalized.length){
          const {data:saved,error:saveError}=await db.from("job_listings")
            .upsert(normalized,{onConflict:"workspace_id,user_id,duplicate_hash",ignoreDuplicates:false})
            .select("id");
          if(!saveError)inserted=(saved||[]).length;
          else {
            persistenceSucceeded=false;
            persistenceError=str(saveError.message,500)||"Job listing persistence failed.";
          }
        }
        const completionStatus=collectionCompletionStatus(persistenceSucceeded);
        await db.from("job_actor_runs").update({
          status:completionStatus,
          records_collected:received,
          records_inserted:inserted,
          error_message:persistenceSucceeded?null:"Dataset normalized, but saving job listings failed: "+persistenceError,
          updated_at:new Date().toISOString(),
        }).eq("id",run.id);
        results.push(persistenceSucceeded
          ? {run_id:run.id,status:"collected",records_collected:received,records_inserted:inserted}
          : {run_id:run.id,status:"succeeded",records_collected:received,records_inserted:0,collection_error:"Dataset rows could not be saved; collection can be retried."});
      }else{
        results.push({run_id:run.id,status:"succeeded",dataset_error:"Dataset retrieval failed; retry collection later."});
      }
    }else{
      results.push({run_id:run.id,status:mapped,provider_status:providerStatus});
    }
  }
  const {count:found}=await db.from("job_listings").select("id",{count:"exact",head:true})
    .eq("workspace_id",ctx.workspaceId).eq("user_id",ctx.userId).eq("search_session_id",ctx.session.id);
  const {data:allRuns}=await db.from("job_actor_runs").select("status,approval_id,cost_settled_at")
    .eq("workspace_id",ctx.workspaceId).eq("user_id",ctx.userId).eq("search_session_id",ctx.session.id);
  if(!allRuns || allRuns.length===0){
    return {session_id:ctx.session.id,status:"not_started",results_found:found||0,run_results:results};
  }
  const statuses=(allRuns||[]).map((x:any)=>x.status);
  const terminalStatuses=["collected","failed","aborted","timed_out","submission_unknown"];
  const terminal=statuses.length>0&&statuses.every((s:string)=>terminalStatuses.includes(s));
  const succeeded=statuses.some((s:string)=>s==="collected");
  const failed=statuses.some((s:string)=>["failed","aborted","timed_out","submission_unknown"].includes(s));
  const costSettlementPending=(allRuns||[]).filter((x:any)=>terminalStatuses.includes(x.status)&&!x.cost_settled_at).length;
  const sessionStatus=terminal?(succeeded?(failed?"partial":"completed"):"failed"):"searching";
  await db.from("job_search_sessions").update({
    results_found:found||0,status:sessionStatus,
    completed_at:terminal?new Date().toISOString():null,
  }).eq("id",ctx.session.id).eq("workspace_id",ctx.workspaceId).eq("user_id",ctx.userId);
  if(terminal){
    const approvalIds=[...new Set((allRuns||[]).map((x:any)=>x.approval_id))];
    for(const approvalId of approvalIds){
      const {data:approvalRuns}=await db.from("job_actor_runs").select("status,cost_settled_at").eq("approval_id",approvalId);
      const approvalTerminal=(approvalRuns||[]).length>0&&approvalRuns.every((x:any)=>terminalStatuses.includes(x.status));
      const approvalCostsSettled=(approvalRuns||[]).every((x:any)=>Boolean(x.cost_settled_at));
      if(approvalTerminal&&approvalCostsSettled){
        await db.from("job_actor_approvals").update({
          status:approvalRuns.some((x:any)=>x.status==="collected")?"completed":"failed"
        }).eq("id",approvalId);
      }
    }
  }
  return {
    session_id:ctx.session.id,
    status:sessionStatus,
    results_found:found||0,
    cost_settlement_pending:costSettlementPending,
    run_results:results,
  };
}

if (import.meta.main) Deno.serve(async(req:Request)=>{
  if(req.method==="OPTIONS")return new Response("ok",{headers:CORS});
  if(req.method!=="POST")return json({error:"Method not allowed."},405);
  const auth=req.headers.get("Authorization")||"";
  const token=auth.startsWith("Bearer ")?auth.slice(7):"";
  if(!token||token.length>8192||token.includes(" "))return json({error:"A valid Clerk session is required.",code:"CLERK_SESSION_REQUIRED"},401);
  try{
    const clerkUserId=await verifyClerk(token);
    const url=Deno.env.get("SUPABASE_URL");
    const serviceKey=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if(!url||!serviceKey)return json({error:"Server configuration is incomplete.",code:"SERVER_NOT_CONFIGURED"},503);
    const db=createClient(url,serviceKey,{auth:{persistSession:false,autoRefreshToken:false,detectSessionInUrl:false}});
    const body=await req.json().catch(()=>null) as Record<string,unknown>|null;
    if(!body||typeof body!=="object")return json({error:"A JSON request body is required."},400);
    const mode=str(body.mode,30);
    const credential=await getApifyToken(db);
    if(mode==="inspect_registry"){
      const {data:appUser,error:userError}=await db.from("app_users").select("id").eq("clerk_user_id",clerkUserId).maybeSingle();
      if(userError||!appUser?.id)return json({error:"JoeSync account not found.",code:"ACCOUNT_NOT_FOUND"},403);
      const {data:admin,error:adminError}=await db.from("platform_admins").select("user_id").eq("user_id",appUser.id).maybeSingle();
      if(adminError||!admin)return json({error:"Platform administrator access is required for registry inspection.",code:"PLATFORM_ADMIN_REQUIRED"},403);
      const {data:member,error:memberError}=await db.from("workspace_members").select("workspace_id").eq("user_id",appUser.id).maybeSingle();
      if(memberError||!member?.workspace_id)return json({error:"Private workspace not found.",code:"WORKSPACE_NOT_FOUND"},403);
      const plan={keywords:["virtual assistant","data entry","customer support"],job_categories:["Virtual Assistant","Data Entry","Customer Support"],countries:["US","GB","DE","FR","NL"],work_arrangements:["remote"],employment_types:["full-time","part-time","contract"]};
      const ctx={userId:appUser.id as string,workspaceId:member.workspace_id as string,session:{id:null,search_plan:plan}};
      const summary=await validateSources(db,ctx,credential.token,credential.envName,{persist:false,planOverride:plan});
      return json({success:true,status:"registry_inspected",...summary,paid_execution_started:false,paid_execution_allowed:false});
    }
    const sessionId=str(body.search_session_id,80);
    if(!/^[0-9a-f-]{36}$/i.test(sessionId))return json({error:"A valid search_session_id is required.",code:"SEARCH_SESSION_REQUIRED"},400);
    const ctx=await getContext(db,clerkUserId,sessionId);
    if(mode==="validate"){
      const summary=await validateSources(db,ctx,credential.token,credential.envName);
      return json({success:true,status:"validated",search_session_id:sessionId,source_count:summary.source_count,sources_ready_for_approval:summary.sources_ready_for_approval,sources_blocked:summary.sources_blocked,approval_preview:summary.approval_preview,paid_execution_started:false,sources:summary.sources});
    }
    if(mode==="approve"){
      const result=await approve(db,ctx,body);
      if((result as any).mismatch)return json({error:"Approval amount does not match the computed maximum spend. Review the per-run caps and approve the exact total.",code:"APPROVAL_AMOUNT_MISMATCH",...result},409);
      return json({success:true,status:"approved",...result});
    }
    if(mode==="execute"){
      const approvalId=str(body.approval_id,80);
      if(!/^[0-9a-f-]{36}$/i.test(approvalId))return json({error:"A valid approval_id is required.",code:"APPROVAL_ID_REQUIRED"},400);
      const result=await execute(db,ctx,approvalId,credential.token);
      return json({success:true,status:"execution_submitted",...result});
    }
    if(mode==="collect"){
      const result=await collect(db,ctx,credential.token);
      return json({success:true,...result});
    }
    return json({error:"Unsupported mode. Use validate, approve, execute or collect.",code:"MODE_NOT_SUPPORTED"},400);
  }catch(error){
    const code=error instanceof Error?error.message:"INTERNAL_ERROR";
    const map:Record<string,{status:number,message:string}>={
      CLERK_AUTH_NOT_CONFIGURED:{status:503,message:"Clerk authentication is not configured."},
      CLERK_SESSION_INVALID:{status:401,message:"The Clerk session is invalid or expired."},
      ACCOUNT_NOT_FOUND:{status:403,message:"JoeSync account not found."},
      SEARCH_SESSION_NOT_FOUND:{status:404,message:"Search session not found."},
      WORKSPACE_ACCESS_DENIED:{status:403,message:"The search session is not accessible from this workspace."},
      SEARCH_TERMS_REQUIRED:{status:422,message:"The search plan needs at least one keyword or job category."},
      ACTOR_REGISTRY_LOAD_FAILED:{status:503,message:"Unable to load discovery actors."},
      SOURCE_VALIDATION_SAVE_FAILED:{status:503,message:"Live schema validation completed but could not be saved."},
      LIVE_SCHEMA_VALIDATION_REQUIRED:{status:409,message:"Validate live actor schemas before requesting cost approval."},
      ACTORS_REQUIRED:{status:422,message:"Select at least one ready actor."},
      ACTOR_SELECTION_INVALID:{status:422,message:"The actor selection contains an unknown source."},
      ACTOR_NOT_READY_FOR_APPROVAL:{status:409,message:"One or more selected actors are not ready for approval."},
      ACTOR_REGISTRY_CHANGED:{status:409,message:"An actor's readiness or configuration changed. Validate sources again."},
      ACTOR_BUDGET_EXHAUSTED:{status:409,message:"An actor's remaining spend budget is insufficient for this search."},
      ACTOR_INPUT_PREVIEW_MISSING:{status:422,message:"A selected actor is missing a valid input preview."},
      APPROVAL_CREATE_FAILED:{status:503,message:"Unable to save the cost approval."},
      APPROVAL_ITEMS_CREATE_FAILED:{status:503,message:"Unable to save the approved actor list."},
      APIFY_CREDENTIAL_NOT_AVAILABLE:{status:503,message:"Apify credentials are not available to the Edge Function."},
      APPROVAL_NOT_FOUND:{status:404,message:"Cost approval not found."},
      APPROVAL_NOT_EXECUTABLE:{status:409,message:"This approval is not in an executable state."},
      APPROVAL_EXPIRED:{status:409,message:"The cost approval expired. Validate and approve again."},
      APPROVAL_ITEMS_NOT_FOUND:{status:409,message:"No actor runs are attached to this approval."},
      APPROVAL_CAP_EXCEEDED:{status:409,message:"The approved total cap is lower than the actor run caps stored in the approval."},
      RUN_LEDGER_LOAD_FAILED:{status:503,message:"Unable to load actor run records."},
    };
    const mapped=map[code]||{status:500,message:"The job discovery operation could not be completed."};
    console.error("job-execution",code);
    return json({error:mapped.message,code},mapped.status);
  }
});