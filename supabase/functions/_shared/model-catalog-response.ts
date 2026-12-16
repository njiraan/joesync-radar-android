import {
  isVerifiedFreeModel,
  type AgentModelRoute,
  type RegistryModel,
} from "./model-registry.ts";

export interface CatalogModel extends RegistryModel {
  display_name: string;
  api_protocol: string;
  evaluation_sample_count: number;
}

export interface PublicCatalogModel {
  id: string;
  provider_id: string;
  model_id: string;
  display_name: string;
  api_protocol: string;
  capabilities: string[];
  input_price_per_million: number;
  output_price_per_million: number;
  pricing_evidence_url: string;
  verified_at: string;
  verification_expires_at: string;
  quality_score: number | null;
  latency_score: number | null;
  evaluation_sample_count: number;
}

export interface PublicCatalogRoute {
  task_key: AgentModelRoute["task_key"];
  primary_model_id: string | null;
  fallback_model_id: string | null;
}

export function buildModelCatalogResponse(args: {
  models: CatalogModel[];
  routes: AgentModelRoute[];
  configuredProviders: ReadonlySet<string>;
  now?: Date;
}) {
  const { models, routes, configuredProviders, now = new Date() } = args;
  const eligible = models.filter((model) => isVerifiedFreeModel(model, configuredProviders, now));
  const eligibleIds = new Set(eligible.map((model) => model.id));

  const publicModels: PublicCatalogModel[] = eligible.map((model) => ({
    id: model.id,
    provider_id: model.provider_id,
    model_id: model.model_id,
    display_name: model.display_name,
    api_protocol: model.api_protocol,
    capabilities: [...model.capabilities],
    input_price_per_million: 0,
    output_price_per_million: 0,
    pricing_evidence_url: model.pricing_evidence_url!,
    verified_at: model.verified_at!,
    verification_expires_at: model.verification_expires_at!,
    quality_score: model.quality_score,
    latency_score: model.latency_score,
    evaluation_sample_count: model.evaluation_sample_count,
  }));

  const publicRoutes: PublicCatalogRoute[] = routes
    .filter((route) => route.is_active)
    .map((route) => ({
      task_key: route.task_key,
      primary_model_id: route.primary_model_id && eligibleIds.has(route.primary_model_id)
        ? route.primary_model_id
        : null,
      fallback_model_id: route.fallback_model_id && eligibleIds.has(route.fallback_model_id)
        ? route.fallback_model_id
        : null,
    }))
    .filter((route) => route.primary_model_id !== null || route.fallback_model_id !== null);

  return {
    models: publicModels,
    routes: publicRoutes,
    configured_providers: [...configuredProviders],
    policy: {
      inference_cost: "zero_only",
      local_models: false,
      paid_fallback: false,
    },
  };
}
