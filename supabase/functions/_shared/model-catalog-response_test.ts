import {
  buildModelCatalogResponse,
  type CatalogModel,
} from "./model-catalog-response.ts";

const now = new Date("2026-12-14T12:00:00.000Z");

function model(overrides: Partial<CatalogModel> = {}): CatalogModel {
  return {
    id: "model-free",
    provider_id: "groq",
    model_id: "groq-free-model",
    display_name: "Free model",
    api_protocol: "openai_compatible",
    capabilities: ["text_generation"],
    is_active: true,
    free_verified: true,
    input_price_per_million: 0,
    output_price_per_million: 0,
    free_quota_available: true,
    pricing_evidence_url: "https://provider.example/pricing",
    verified_at: "2026-12-14T00:00:00.000Z",
    verification_expires_at: "2026-12-15T00:00:00.000Z",
    quality_score: 90,
    latency_score: 120,
    evaluation_sample_count: 8,
    ...overrides,
  };
}

Deno.test("catalogue only exposes configured, active, current verified-free models", () => {
  const result = buildModelCatalogResponse({
    models: [
      model(),
      model({ id: "paid", model_id: "paid-model", output_price_per_million: 0.01 }),
      model({ id: "expired", model_id: "expired-model", verification_expires_at: "2026-12-14T11:59:00.000Z" }),
      model({ id: "unconfigured", provider_id: "gemini", model_id: "gemini-free" }),
    ],
    routes: [],
    configuredProviders: new Set(["groq"]),
    now,
  });
  if (result.models.length !== 1 || result.models[0].id !== "model-free") {
    throw new Error("Catalogue included an ineligible model");
  }
});

Deno.test("catalogue response projects safe fields and never exposes credential-like properties", () => {
  const secretBearing = model({
    encrypted_api_key: "must-not-leak",
    api_key: "must-not-leak",
  } as Partial<CatalogModel>);
  const result = buildModelCatalogResponse({
    models: [secretBearing],
    routes: [],
    configuredProviders: new Set(["groq"]),
    now,
  });
  const serialized = JSON.stringify(result);
  if (serialized.includes("must-not-leak") || serialized.includes("api_key") || serialized.includes("encrypted_api_key")) {
    throw new Error("Private credential field leaked into public catalogue");
  }
});

Deno.test("only active routes with at least one eligible model are returned", () => {
  const result = buildModelCatalogResponse({
    models: [model()],
    routes: [
      { task_key: "job_assistant", primary_model_id: "model-free", fallback_model_id: "missing", is_active: true },
      { task_key: "job_research", primary_model_id: "missing", fallback_model_id: null, is_active: true },
      { task_key: "cv_application", primary_model_id: "model-free", fallback_model_id: null, is_active: false },
    ],
    configuredProviders: new Set(["groq"]),
    now,
  });
  if (result.routes.length !== 1 || result.routes[0].primary_model_id !== "model-free" ||
      result.routes[0].fallback_model_id !== null) {
    throw new Error("Inactive or ineligible route was exposed");
  }
});

Deno.test("response policy explicitly rules out paid inference and local models", () => {
  const result = buildModelCatalogResponse({
    models: [],
    routes: [],
    configuredProviders: new Set(),
    now,
  });
  if (result.policy.inference_cost !== "zero_only" || result.policy.paid_fallback !== false ||
      result.policy.local_models !== false) {
    throw new Error("Catalogue policy does not match cloud-only, free-only requirements");
  }
});
