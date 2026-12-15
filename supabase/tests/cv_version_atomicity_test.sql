-- Atomic version numbering, ownership, and immutability regression checks.
DO $$
DECLARE
  v_user uuid := '11111111-1111-4111-8111-111111111111';
  v_workspace uuid := '22222222-2222-4222-8222-222222222222';
  v_document uuid := '33333333-3333-4333-8333-333333333333';
  v_first uuid;
  v_second uuid;
  v_direct uuid := '55555555-5555-4555-8555-555555555555';
  v_first_number integer;
  v_second_number integer;
  v_direct_number integer;
BEGIN
  IF NOT has_function_privilege('authenticated',
      'public.save_job_cv_version(uuid,uuid,text,jsonb,boolean,jsonb,uuid,boolean)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Authenticated role cannot save a CV version';
  END IF;
  IF has_function_privilege('anon',
      'public.save_job_cv_version(uuid,uuid,text,jsonb,boolean,jsonb,uuid,boolean)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Anonymous role can execute the CV version RPC';
  END IF;
  IF has_column_privilege('authenticated', 'public.job_cv_versions', 'content', 'UPDATE')
     OR has_column_privilege('authenticated', 'public.job_cv_versions', 'version_number', 'UPDATE')
     OR has_table_privilege('authenticated', 'public.job_cv_versions', 'DELETE') THEN
    RAISE EXCEPTION 'Authenticated clients can mutate or delete immutable CV versions';
  END IF;
  IF NOT has_column_privilege('authenticated', 'public.job_cv_versions', 'pdf_storage_path', 'UPDATE')
     OR NOT has_column_privilege('authenticated', 'public.job_cv_versions', 'docx_storage_path', 'UPDATE') THEN
    RAISE EXCEPTION 'Authenticated clients cannot attach completed private export paths';
  END IF;

  INSERT INTO public.workspaces(id) VALUES (v_workspace);
  INSERT INTO public.app_users(id) VALUES (v_user);
  INSERT INTO public.job_cv_documents(id, workspace_id, user_id, title, status)
    VALUES (v_document, v_workspace, v_user, 'Atomicity test', 'active');

  v_first := public.save_job_cv_version(
    v_document, v_workspace, 'Original',
    '{"personal":{"name":"Test Candidate"}}'::jsonb,
    false, '{}'::jsonb, NULL, false
  );
  v_second := public.save_job_cv_version(
    v_document, v_workspace, 'Tailored',
    '{"personal":{"name":"Test Candidate"},"summary":"Role-focused"}'::jsonb,
    true, '{"reason":"Test"}'::jsonb, NULL, false
  );

  SELECT version_number INTO v_first_number FROM public.job_cv_versions WHERE id = v_first;
  SELECT version_number INTO v_second_number FROM public.job_cv_versions WHERE id = v_second;

  IF v_first_number <> 1 OR v_second_number <> 2 THEN
    RAISE EXCEPTION 'Atomic version allocation failed: first %, second %',
      v_first_number, v_second_number;
  END IF;
  IF (SELECT source_version_id FROM public.job_cv_versions WHERE id = v_second) <> v_first THEN
    RAISE EXCEPTION 'CV version lineage was not preserved';
  END IF;

  -- Even a direct table insert cannot forge a version number or source lineage.
  INSERT INTO public.job_cv_versions (
    id, workspace_id, user_id, cv_document_id, version_number,
    version_label, content
  ) VALUES (
    v_direct, v_workspace, v_user, v_document, 99,
    'Direct insert', '{"personal":{"name":"Test Candidate"}}'::jsonb
  );
  SELECT version_number INTO v_direct_number
    FROM public.job_cv_versions WHERE id = v_direct;
  IF v_direct_number <> 3
     OR (SELECT source_version_id FROM public.job_cv_versions WHERE id = v_direct) <> v_second THEN
    RAISE EXCEPTION 'Direct insert bypassed enforced version sequencing';
  END IF;

  INSERT INTO public.job_application_drafts (
    id, workspace_id, user_id, saved_job_id, cv_version_id,
    draft_type, subject, body, generated_by
  ) VALUES (
    '44444444-4444-4444-8444-444444444444',
    v_workspace, v_user, NULL, v_second,
    'cover_letter', 'Application for role', 'Reviewed cover-letter draft', 'ai'
  );

  IF NOT EXISTS (
    SELECT 1 FROM public.job_application_drafts
     WHERE id = '44444444-4444-4444-8444-444444444444'
       AND saved_job_id IS NULL
       AND cv_version_id = v_second
       AND draft_type = 'cover_letter'
       AND status = 'draft'
  ) THEN
    RAISE EXCEPTION 'Standalone cover letter was not linked to its CV version';
  END IF;
END;
$$;
