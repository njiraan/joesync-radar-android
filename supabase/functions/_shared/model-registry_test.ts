import {
  isVerifiedFreeModel,
  selectFreeModelCandidatesForTask,
  selectFreeModelForTask,
  type RegistryModel,
} from "./model-registry.ts";

const now = new Date("2026-12-14T12:00:00.000Z");

function model(overrides: Partial<RegistryModel> = {}): RegistryModel {
  return {
    id: "gemini-cv",
    provider_id: "gemini",
    model_id: "gemini-free-candidate",
    capabilities: ["cv_writing"],
    is_active: true,
    free_verified: true,
    input_price_per_million: 0,
    output_price_per_million: 0,
    free_quota_available: true,
    pricing_evidence_url: "https://provider.example/pricing",
    verified_at: "2026-12-14T00:00:00.000Z",
    verification_expires_at: "2026-12-15T00:00:00.000Z",
    quality_score: null,
    latency_score: null,
    ...overrides,
  };
}

Deno.test("accepts a verified, active, zero-cost cloud model with a configured provider", () => {
  if (!isVerifiedFreeModel(model(), new Set(["gemini"]), now)) {
    throw new Error("Expected eligible free model");
  }
});

Deno.test("rejects a model when either inference price is unknown or non-zero", () => {
  const unknownPrice = model({ output_price_per_million: null });
  const paidPrice = model({ input_price_per_million: 0.01 });
  if (isVerifiedFreeModel(unknownPrice, new Set(["gemini"]), now)) {
    throw new Error("Unknown pricing must not pass free-only verification");
  }
  if (isVerifiedFreeModel(paidPrice, new Set(["gemini"]), now)) {
    throw new Error("Paid pricing must not pass free-only verification");
  }
});

Deno.test("rejects stale verification, exhausted quota, and unconfigured providers", () => {
  const stale = model({ verification_expires_at: "2026-12-14T11:59:59.000Z" });
  const exhausted = model({ free_quota_available: false });
  if (isVerifiedFreeModel(stale, new Set(["gemini"]), now)) throw new Error("Stale verification accepted");
  if (isVerifiedFreeModel(exhausted, new Set(["gemini"]), now)) throw new Error("Exhausted free quota accepted");
  if (isVerifiedFreeModel(model(), new Set(), now)) throw new Error("Unconfigured provider accepted");
});

Deno.test("selects the configured primary model for its assigned speciality", () => {
  const primary = model();
  const result = selectFreeModelForTask({
    task: "cv_application",
    route: { task_key: "cv_application", primary_model_id: primary.id, fallback_model_id: null, is_active: true },
    models: [primary],
    configuredProviders: new Set(["gemini"]),
    now,
  });
  if (result?.model.id !== primary.id || result.route !== "primary") {
    throw new Error("Expected primary CV model");
  }
});

Deno.test("uses fallback only when the primary is not eligible", () => {
  const primary = model({ id: "primary", free_quota_available: false });
  const fallback = model({ id: "fallback", provider_id: "openrouter", model_id: "router-free-candidate" });
  const result = selectFreeModelForTask({
    task: "cv_application",
    route: { task_key: "cv_application", primary_model_id: primary.id, fallback_model_id: fallback.id, is_active: true },
    models: [primary, fallback],
    configuredProviders: new Set(["gemini", "openrouter"]),
    now,
  });
  if (result?.model.id !== fallback.id || result.route !== "fallback") {
    throw new Error("Expected eligible fallback CV model");
  }
});

Deno.test("does not route a model to a speciality it does not support", () => {
  const textOnly = model({ capabilities: ["text_generation"] });
  const result = selectFreeModelForTask({
    task: "speech_to_text",
    route: { task_key: "speech_to_text", primary_model_id: textOnly.id, fallback_model_id: null, is_active: true },
    models: [textOnly],
    configuredProviders: new Set(["gemini"]),
    now,
  });
  if (result !== null) throw new Error("Incompatible model was selected for transcription");
});

Deno.test("does not route through a disabled specialist route", () => {
  const primary = model();
  const result = selectFreeModelForTask({
    task: "cv_application",
    route: { task_key: "cv_application", primary_model_id: primary.id, fallback_model_id: null, is_active: false },
    models: [primary],
    configuredProviders: new Set(["gemini"]),
    now,
  });
  if (result !== null) throw new Error("Disabled agent route was selected");
});


Deno.test("returns primary then fallback so quota exhaustion can fail over without paid inference", () => {
  const primary = model({ id: "primary" });
  const fallback = model({ id: "fallback", provider_id: "openrouter", model_id: "router-free-candidate" });
  const candidates = selectFreeModelCandidatesForTask({
    task: "cv_application",
    route: { task_key: "cv_application", primary_model_id: primary.id, fallback_model_id: fallback.id, is_active: true },
    models: [primary, fallback],
    configuredProviders: new Set(["gemini", "openrouter"]),
    now,
  });
  if (candidates.length !== 2 || candidates[0].route !== "primary" || candidates[1].route !== "fallback") {
    throw new Error("Expected ordered primary and fallback candidates");
  }
});

Deno.test("does not return the same model twice when primary and fallback IDs match", () => {
  const primary = model({ id: "same" });
  const candidates = selectFreeModelCandidatesForTask({
    task: "cv_application",
    route: { task_key: "cv_application", primary_model_id: primary.id, fallback_model_id: primary.id, is_active: true },
    models: [primary],
    configuredProviders: new Set(["gemini"]),
    now,
  });
  if (candidates.length !== 1 || candidates[0].route !== "primary") {
    throw new Error("Duplicate model route must be removed");
  }
});

Deno.test("rejects free claims without an HTTPS pricing evidence source", () => {
  const missingEvidence = model({ pricing_evidence_url: null });
  const insecureEvidence = model({ pricing_evidence_url: "http://provider.example/pricing" });
  if (isVerifiedFreeModel(missingEvidence, new Set(["gemini"]), now)) {
    throw new Error("Missing pricing evidence was accepted");
  }
  if (isVerifiedFreeModel(insecureEvidence, new Set(["gemini"]), now)) {
    throw new Error("Non-HTTPS pricing evidence was accepted");
  }
});


Deno.test("routes job qualification only to models with qualification capability", () => {
  const qualificationModel = model({ id: "qualification", capabilities: ["job_qualification"] });
  const textOnly = model({ id: "text-only", capabilities: ["text_generation"] });
  const result = selectFreeModelCandidatesForTask({
    task: "job_qualification",
    route: {
      task_key: "job_qualification",
      primary_model_id: textOnly.id,
      fallback_model_id: qualificationModel.id,
      is_active: true,
    },
    models: [textOnly, qualificationModel],
    configuredProviders: new Set(["gemini"]),
    now,
  });
  if (result.length !== 1 || result[0].model.id !== qualificationModel.id || result[0].route !== "fallback") {
    throw new Error("Job qualification must use a model explicitly registered for that speciality");
  }
});
