-- Global, evidence-backed model catalogue. No credentials or workspace data.
CREATE TABLE public.ai_model_catalog (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  provider_id text NOT NULL CHECK (provider_id IN ('groq', 'gemini', 'openrouter', 'ollama_cloud')),
  model_id text NOT NULL CHECK (length(btrim(model_id)) > 0),
  display_name text NOT NULL CHECK (length(btrim(display_name)) > 0),
  api_protocol text NOT NULL CHECK (api_protocol IN ('openai_compatible', 'gemini_native', 'anthropic_messages', 'audio_transcription')),
  capabilities text[] NOT NULL DEFAULT '{}',
  input_price_per_million numeric(16,8),
  output_price_per_million numeric(16,8),
  free_verified boolean NOT NULL DEFAULT false,
  free_quota_available boolean NOT NULL DEFAULT false,
  pricing_evidence_url text,
  verified_at timestamptz,
  verification_expires_at timestamptz,
  quality_score numeric(5,2) CHECK (quality_score IS NULL OR quality_score BETWEEN 0 AND 100),
  latency_score numeric(12,2) CHECK (latency_score IS NULL OR latency_score >= 0),
  evaluation_sample_count integer NOT NULL DEFAULT 0 CHECK (evaluation_sample_count >= 0),
  is_active boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ai_model_catalog_prices_nonnegative CHECK (
    (input_price_per_million IS NULL OR input_price_per_million >= 0)
    AND (output_price_per_million IS NULL OR output_price_per_million >= 0)
  ),
  CONSTRAINT ai_model_catalog_capabilities_allowed CHECK (
    capabilities <@ ARRAY[
      'text_generation', 'job_discovery', 'job_qualification', 'cv_writing',
      'job_research', 'speech_to_text', 'reasoning', 'structured_output'
    ]::text[]
  ),
  CONSTRAINT ai_model_catalog_evidence_order CHECK (
    verification_expires_at IS NULL OR verified_at IS NULL
    OR verification_expires_at > verified_at
  ),
  CONSTRAINT ai_model_catalog_free_evidence CHECK (
    NOT free_verified OR (
      input_price_per_million IS NOT NULL
      AND output_price_per_million IS NOT NULL
      AND input_price_per_million = 0
      AND output_price_per_million IS NOT NULL
      AND output_price_per_million = 0
      AND pricing_evidence_url IS NOT NULL
      AND pricing_evidence_url LIKE 'https://%'
      AND verified_at IS NOT NULL
      AND verification_expires_at IS NOT NULL
    )
  ),
  CONSTRAINT ai_model_catalog_active_is_verified_free CHECK (
    NOT is_active OR (
      free_verified
      AND input_price_per_million = 0
      AND output_price_per_million IS NOT NULL
      AND output_price_per_million = 0
    )
  ),
  CONSTRAINT ai_model_catalog_provider_model_unique UNIQUE (provider_id, model_id)
);

CREATE INDEX ai_model_catalog_active_provider_idx
  ON public.ai_model_catalog (provider_id, verification_expires_at)
  WHERE is_active = true;
CREATE INDEX ai_model_catalog_capabilities_idx
  ON public.ai_model_catalog USING gin (capabilities);

CREATE TABLE public.ai_agent_model_routes (
  task_key text PRIMARY KEY CHECK (task_key IN (
    'job_assistant', 'job_discovery', 'job_qualification',
    'cv_application', 'job_research', 'speech_to_text'
  )),
  primary_model_id uuid REFERENCES public.ai_model_catalog(id) ON DELETE RESTRICT,
  fallback_model_id uuid REFERENCES public.ai_model_catalog(id) ON DELETE RESTRICT,
  is_active boolean NOT NULL DEFAULT false,
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ai_agent_model_routes_active_primary CHECK (
    NOT is_active OR primary_model_id IS NOT NULL
  ),
  CONSTRAINT ai_agent_model_routes_distinct_models CHECK (
    fallback_model_id IS NULL OR fallback_model_id <> primary_model_id
  )
);

-- These tables are accessed only by authenticated Edge Functions using service_role.
-- Do not expose global catalogue writes or reads directly to public clients.
ALTER TABLE public.ai_model_catalog ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ai_agent_model_routes ENABLE ROW LEVEL SECURITY;

REVOKE ALL PRIVILEGES ON TABLE public.ai_model_catalog, public.ai_agent_model_routes
  FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.ai_model_catalog, public.ai_agent_model_routes
  TO service_role;

COMMENT ON TABLE public.ai_model_catalog IS
  'Global cloud model catalogue. Active models must have evidence-backed zero input and output prices.';
COMMENT ON TABLE public.ai_agent_model_routes IS
  'Curated task-to-model routing. Runtime validates speciality, current pricing evidence and provider quota.';
