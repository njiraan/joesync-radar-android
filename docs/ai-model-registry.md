# JoeSync Radar AI Model Registry

Status: Phase 5 implementation in progress. The pure selector and ordered fallback
candidates are implemented, and the job-assistant Edge Function now reads the
registry and fails closed if it is unavailable. The database migration is committed
but has not been applied to the hosted Supabase project.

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
- The app should read the catalogue through a Clerk-authenticated Edge Function
  that returns sanitized model metadata. Provider credentials remain in the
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
Never silently retry with a paid model.

## Evaluation before activation

Maintain task-specific held-out fixtures and record measured quality, structured
output validity, latency, provider errors, and token usage. Do not label a model
"proven" until it passes the relevant evaluation. Speech-to-text models require
audio-capable endpoints and transcription tests; ordinary Llama text models are
not transcription models.

## Delivery sequence

1. Implement and test the pure free-only selector and ordered fallback candidates (done in this change).
2. Add the Supabase migration and RLS grants.
3. Add a read-only, Clerk-authenticated catalogue endpoint.
4. Add a server-side provider catalogue synchronizer with source URLs and
   verification expiry.
5. Add model evaluation fixtures for each speciality.
6. Connect the existing job assistant to task routing and provider-specific
   adapters. Keep this separate from catalogue discovery. The live endpoint still
   selects a single credential today; this integration is not complete.
7. Add Settings UI only after the backend contract is stable.

No production schema changes, Edge Function deployment, paid inference, or paid
Apify execution are authorized by this change.
