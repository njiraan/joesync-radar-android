-- Runs after 20261214010756_ai_model_registry_and_agent_routes.sql on an ephemeral PostgreSQL instance.
DO $$
DECLARE
  model_id uuid;
BEGIN
  IF NOT (SELECT relrowsecurity FROM pg_class WHERE oid = 'public.ai_model_catalog'::regclass) THEN
    RAISE EXCEPTION 'RLS is not enabled on ai_model_catalog';
  END IF;
  IF NOT (SELECT relrowsecurity FROM pg_class WHERE oid = 'public.ai_agent_model_routes'::regclass) THEN
    RAISE EXCEPTION 'RLS is not enabled on ai_agent_model_routes';
  END IF;

  IF has_table_privilege('anon', 'public.ai_model_catalog', 'SELECT')
     OR has_table_privilege('authenticated', 'public.ai_model_catalog', 'SELECT')
     OR has_table_privilege('anon', 'public.ai_agent_model_routes', 'SELECT')
     OR has_table_privilege('authenticated', 'public.ai_agent_model_routes', 'SELECT') THEN
    RAISE EXCEPTION 'Public client roles unexpectedly have catalogue access';
  END IF;
  IF NOT has_table_privilege('service_role', 'public.ai_model_catalog', 'SELECT')
     OR NOT has_table_privilege('service_role', 'public.ai_agent_model_routes', 'INSERT') THEN
    RAISE EXCEPTION 'service_role is missing required catalogue privileges';
  END IF;

  INSERT INTO public.ai_model_catalog (
    provider_id, model_id, display_name, api_protocol, capabilities,
    input_price_per_million, output_price_per_million, free_verified,
    free_quota_available, pricing_evidence_url, verified_at,
    verification_expires_at, is_active
  ) VALUES (
    'gemini', 'test-free-model', 'Test Free Model', 'openai_compatible',
    ARRAY['text_generation', 'structured_output'],
    0, 0, true, true, 'https://provider.example/pricing',
    now(), now() + interval '1 day', true
  ) RETURNING id INTO model_id;

  INSERT INTO public.ai_agent_model_routes (
    task_key, primary_model_id, fallback_model_id, is_active
  ) VALUES ('job_assistant', model_id, NULL, true);

  IF NOT EXISTS (
    SELECT 1 FROM public.ai_agent_model_routes
    WHERE task_key = 'job_assistant' AND primary_model_id = model_id AND is_active
  ) THEN
    RAISE EXCEPTION 'Valid job_assistant route could not be stored';
  END IF;

  BEGIN
    INSERT INTO public.ai_model_catalog (
      provider_id, model_id, display_name, api_protocol, capabilities,
      input_price_per_million, output_price_per_million, free_verified,
      pricing_evidence_url, verified_at, verification_expires_at
    ) VALUES (
      'groq', 'test-paid-model', 'Invalid Paid Model', 'openai_compatible',
      ARRAY['text_generation'], 1, 1, true,
      'https://provider.example/pricing', now(), now() + interval '1 day'
    );
    RAISE EXCEPTION 'Paid model was incorrectly accepted as free_verified';
  EXCEPTION WHEN check_violation THEN
    NULL;
  END;

  BEGIN
    INSERT INTO public.ai_model_catalog (
      provider_id, model_id, display_name, api_protocol, capabilities,
      input_price_per_million, output_price_per_million, free_verified,
      pricing_evidence_url, verified_at, verification_expires_at
    ) VALUES (
      'gemini', 'test-unknown-price-model', 'Invalid Unknown Price Model', 'openai_compatible',
      ARRAY['text_generation'], NULL, 0, true,
      'https://provider.example/pricing', now(), now() + interval '1 day'
    );
    RAISE EXCEPTION 'Model with unknown price was incorrectly accepted as free_verified';
  EXCEPTION WHEN check_violation THEN
    NULL;
  END;

  BEGIN
    INSERT INTO public.ai_agent_model_routes (task_key, is_active)
    VALUES ('unknown_speciality', false);
    RAISE EXCEPTION 'Unknown task key was accepted';
  EXCEPTION WHEN check_violation THEN
    NULL;
  END;
END;
$$;
