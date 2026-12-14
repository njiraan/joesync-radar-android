export const SUPPORTED_CLOUD_PROVIDERS = [
  "groq",
  "gemini",
  "openrouter",
  "ollama_cloud",
] as const;

export type CloudProviderId = (typeof SUPPORTED_CLOUD_PROVIDERS)[number];

export type AgentTask =
  | "job_assistant"
  | "job_discovery"
  | "job_qualification"
  | "cv_application"
  | "job_research"
  | "speech_to_text";

export type ModelCapability =
  | "text_generation"
  | "job_discovery"
  | "job_qualification"
  | "cv_writing"
  | "job_research"
  | "speech_to_text"
  | "reasoning"
  | "structured_output";

export interface RegistryModel {
  id: string;
  provider_id: string;
  model_id: string;
  capabilities: string[];
  is_active: boolean;
  free_verified: boolean;
  input_price_per_million: number | null;
  output_price_per_million: number | null;
  free_quota_available: boolean;
  pricing_evidence_url: string | null;
  verified_at: string | null;
  verification_expires_at: string | null;
  quality_score: number | null;
  latency_score: number | null;
}

export interface AgentModelRoute {
  task_key: AgentTask;
  primary_model_id: string | null;
  fallback_model_id: string | null;
  is_active: boolean;
}

export interface ModelSelection {
  model: RegistryModel;
  route: "primary" | "fallback";
  reason: "preferred_free_model" | "primary_not_eligible";
}

const TASK_CAPABILITY: Record<AgentTask, ModelCapability> = {
  job_assistant: "text_generation",
  job_discovery: "job_discovery",
  job_qualification: "job_qualification",
  cv_application: "cv_writing",
  job_research: "job_research",
  speech_to_text: "speech_to_text",
};

export function isVerifiedFreeModel(
  model: RegistryModel,
  configuredProviders: ReadonlySet<string>,
  now = new Date(),
): boolean {
  if (!SUPPORTED_CLOUD_PROVIDERS.includes(model.provider_id as CloudProviderId)) return false;
  if (!configuredProviders.has(model.provider_id)) return false;
  if (!model.is_active || !model.free_verified || !model.free_quota_available) return false;
  // Unknown pricing is deliberately ineligible. Never infer a free tier from a provider label.
  if (model.input_price_per_million !== 0 || model.output_price_per_million !== 0) return false;
  if (!model.pricing_evidence_url?.startsWith("https://")) return false;
  if (!model.verified_at || !model.verification_expires_at) return false;

  const verifiedAt = Date.parse(model.verified_at);
  const expiresAt = Date.parse(model.verification_expires_at);
  const nowMs = now.getTime();
  if (!Number.isFinite(verifiedAt) || !Number.isFinite(expiresAt)) return false;
  if (verifiedAt > nowMs || expiresAt <= nowMs) return false;
  return true;
}

/**
 * Returns eligible models in configured route order. Callers can attempt the fallback
 * after a provider-specific quota reservation fails; they must never invent another model.
 */
export function selectFreeModelCandidatesForTask(args: {
  task: AgentTask;
  route: AgentModelRoute | null;
  models: RegistryModel[];
  configuredProviders: ReadonlySet<string>;
  now?: Date;
}): ModelSelection[] {
  const { task, route, models, configuredProviders, now = new Date() } = args;
  if (!route || !route.is_active || route.task_key !== task) return [];

  const byId = new Map(models.map((model) => [model.id, model]));
  const capability = TASK_CAPABILITY[task];
  const selected: ModelSelection[] = [];
  const seen = new Set<string>();

  const add = (id: string | null, routeType: "primary" | "fallback") => {
    if (!id || seen.has(id)) return;
    seen.add(id);
    const model = byId.get(id);
    if (!model || !model.model_id.trim() || !model.capabilities.includes(capability)) return;
    if (!isVerifiedFreeModel(model, configuredProviders, now)) return;
    selected.push({
      model,
      route: routeType,
      reason: routeType === "primary" ? "preferred_free_model" : "primary_not_eligible",
    });
  };

  add(route.primary_model_id, "primary");
  add(route.fallback_model_id, "fallback");
  return selected;
}

export function selectFreeModelForTask(args: {
  task: AgentTask;
  route: AgentModelRoute | null;
  models: RegistryModel[];
  configuredProviders: ReadonlySet<string>;
  now?: Date;
}): ModelSelection | null {
  return selectFreeModelCandidatesForTask(args)[0] ?? null;
}
