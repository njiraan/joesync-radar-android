# JoeSync Radar AI Model Registry

Status: Phase 5 implementation in progress. The pure selector, ordered fallback
candidates, job-assistant runtime integration, and Clerk-authenticated read-only
catalogue endpoint are implemented. The database migration is committed and tested
in CI but has not been applied to the hosted Supabase project.

## Product rule: cloud-only and free-only

- AI inference must run through a hosted cloud API.
- No downloaded models, local inference, or user-managed local Ollama runtime.
- Supported provider identifiers are `groq`, `gemini`, `openrouter`, and
  `ollama_cloud`. Ollama Cloud remains inactive until its zero-cost availability
  is independently verified.
- A model is eligible only when both input and output prices are explicitly
  verified as zero, the verification evidence is current, the model is active,
  its provider has a configured user credential, and its free quota is available.
- Unknown pricing is not free. A trial or promotional credit is not a free model.
- Paid fallback is forbidden. If no eligible free model exists, return a clear
  unavailable/quota-exhausted result instead of spending money.
- Apify remains the only approved paid external service at this stage.

## Database design

Create two tables in a future Supabase migration.

### `public.ai_model_catalog`

Global, provider-neutral model catalogue:

- `id uuid primary key`
- `provider_id text` — constrained to the supported cloud providers
- `model_id text` — exact provider API identifier
- `display_name text`
- `api_protocol text` — adapter identifier, not a user-supplied URL
- `capabilities text[]` — task capabilities verified by provider docs and tests
- `input_price_per_million numeric`
- `output_price_per_million numeric`
- `free_verified boolean`
- `free_quota_available boolean`
- `pricing_evidence_url text`
- `verified_at timestamptz`
- `verification_expires_at timestamptz`
- `quality_score numeric` and `latency_score numeric` — nullable until measured
- `evaluation_sample_count integer not null default 0`
- `is_active boolean not null default false`
- `created_at/updated_at timestamptz`

Enforce a unique provider/model pair. An active model must have explicit zero
input and output pricing, a source URL, a verification timestamp, and a
verification expiry. Never seed a model as active based only on its marketing
description or a prior assistant recommendation.

### `public.ai_agent_model_routes`

Global curated route defaults:

- `task_key text` — one of job_assistant, job_discovery, job_qualification,
  cv_application, job_research, speech_to_text
- `primary_model_id uuid references ai_model_catalog`
- `fallback_model_id uuid references ai_model_catalog`
- `is_active boolean not null default false`
- `updated_at timestamptz`

Use one row per task. Validate primary and fallback capabilities against the task
at selection time. Keep quality scores and measured evidence separate from
provider popularity.

## Access control

Both tables contain public catalogue metadata, never credentials.

- Enable RLS.
- Do not grant direct table access to `anon` or `authenticated`; keep the tables
  unavailable through the public Data API.
- Grant the required SELECT/INSERT/UPDATE/DELETE privileges only to `service_role`.
- Enable RLS as defense in depth; trusted server-side synchronisation is the only
  writer.
- Do not add provider API keys, encrypted provider secrets, workspace IDs, or
  usage records to these global catalogue tables.
- The app reads the catalogue through `GET /functions/v1/ai-model-catalog`, using
  the user's Clerk session as a Bearer token. The function verifies the Clerk JWT
  against Clerk JWKS, resolves the user's app account and workspace membership,
  then returns only active, current, evidence-backed zero-cost models from
  providers configured in that workspace. Provider credentials remain in the
  existing server-only `workspace_provider_credentials` table.

Supabase's 2026 Data API changes mean newly created public tables are not
automatically exposed. This design intentionally keeps both tables server-only,
with no grants to public client roles and RLS enabled.

## Runtime contract

The pure selector in `_shared/model-registry.ts` accepts a task, one route,
catalogue rows, and the set of providers configured by the current workspace.
`selectFreeModelCandidatesForTask` returns the eligible primary and fallback in
route order, allowing the gateway to attempt the fallback after a provider quota
reservation fails. `selectFreeModelForTask` remains a first-choice convenience
wrapper. The candidate list is not permission to bypass the free checks: every
candidate must pass the same current zero-price and evidence checks. It rejects:

- unsupported or unconfigured providers;
- inactive models;
- unverified, expired, unknown-price, or non-zero-price models;
- models with exhausted free quota;
- models missing the required speciality capability.

Provider adapters must enforce the same free-only rule at the final request
boundary. Database metadata alone is not a billing guarantee: provider account
quotas, endpoint pricing and usage limits must be checked before activation.
Never silently retry with a paid model. The job-qualification runtime attempts
its eligible primary and fallback in route order, settling each reservation when
an upstream request fails, returns an empty response, or produces invalid JSON.
It stops only when a candidate returns a schema-valid evaluation or the curated
free candidates are exhausted.

## Catalogue endpoint

`supabase/functions/ai-model-catalog/index.ts` is a read-only GET endpoint.
It returns sanitized model metadata, active routes with eligible model IDs,
configured provider identifiers, and an explicit zero-cost/cloud-only policy.
It does not return provider credentials, encrypted keys, workspace identifiers,
or user identifiers. Responses use `Cache-Control: no-store`.

The function uses the same Clerk issuer, JWKS, authorized-party, session and
claim checks as the existing Clerk-authenticated backend. Its
`verify_jwt = false` setting is paired with in-function Clerk verification;
the endpoint is not public. The function uses the service role only after
verifying the caller and resolving the caller's workspace. Direct Data API
access to the registry remains denied.

The pure projection in `_shared/model-catalog-response.ts` is covered by tests
for expired/paid/unconfigured models, inactive routes, and credential-field
non-disclosure. CI type-checks the Edge Function.

## Evaluation before activation

Maintain task-specific held-out fixtures and record measured quality, structured
output validity, latency, provider errors, and token usage. Do not label a model
"proven" until it passes the relevant evaluation. Speech-to-text models require
audio-capable endpoints and transcription tests; ordinary Llama text models are
not transcription models.

## Delivery sequence

1. Implement and test the pure free-only selector and ordered fallback candidates (done in this change).
2. Add the Supabase migration and RLS grants.
3. Add a read-only, Clerk-authenticated catalogue endpoint (implemented; CI verification pending).
4. Add a server-side provider catalogue synchronizer with source URLs and
   verification expiry.
5. Add model evaluation fixtures for each speciality.
6. Complete provider-specific adapters and verify quota-aware fallback, including
   an audio-specific speech-to-text adapter.
7. Add Settings UI only after the backend contract is stable.

No production schema changes, Edge Function deployment, paid inference, or paid
Apify execution are authorized by this change.
