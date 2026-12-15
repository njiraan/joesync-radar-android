-- Phase 5 CV hardening: serialize version creation and make saved versions immutable.
-- Apply after 20261215103000_cv_workspace_and_private_assets.sql.

CREATE OR REPLACE FUNCTION public.save_job_cv_version(
  p_document_id uuid,
  p_workspace_id uuid,
  p_version_label text,
  p_content jsonb,
  p_is_tailored boolean DEFAULT false,
  p_tailoring_summary jsonb DEFAULT '{}'::jsonb,
  p_saved_job_id uuid DEFAULT NULL,
  p_includes_cv_photo boolean DEFAULT false
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = pg_catalog, public, private
AS $$
DECLARE
  v_user_id uuid;
  v_document_id uuid;
  v_next_number integer;
  v_source_version_id uuid;
  v_version_id uuid := gen_random_uuid();
BEGIN
  v_user_id := private.current_app_user_id();
  IF v_user_id IS NULL THEN
    RAISE EXCEPTION 'Authenticated JoeSync account is required'
      USING ERRCODE = '42501';
  END IF;
  IF p_content IS NULL OR jsonb_typeof(p_content) <> 'object'
     OR p_content = '{}'::jsonb THEN
    RAISE EXCEPTION 'CV content must be a non-empty JSON object'
      USING ERRCODE = '22023';
  END IF;
  IF p_version_label IS NOT NULL AND char_length(btrim(p_version_label)) > 160 THEN
    RAISE EXCEPTION 'CV version label is too long'
      USING ERRCODE = '22023';
  END IF;
  IF NOT public.is_workspace_member(p_workspace_id) THEN
    RAISE EXCEPTION 'Workspace membership is required'
      USING ERRCODE = '42501';
  END IF;

  -- Lock the parent CV so simultaneous saves receive distinct version numbers.
  SELECT d.id
    INTO v_document_id
    FROM public.job_cv_documents AS d
   WHERE d.id = p_document_id
     AND d.workspace_id = p_workspace_id
     AND d.user_id = v_user_id
     AND d.status = 'active'
   FOR UPDATE;

  IF v_document_id IS NULL THEN
    RAISE EXCEPTION 'CV document is not available to this account'
      USING ERRCODE = '42501';
  END IF;

  SELECT v.id, v.version_number + 1
    INTO v_source_version_id, v_next_number
    FROM public.job_cv_versions AS v
   WHERE v.cv_document_id = p_document_id
     AND v.workspace_id = p_workspace_id
     AND v.user_id = v_user_id
   ORDER BY v.version_number DESC
   LIMIT 1;

  IF v_next_number IS NULL THEN
    v_next_number := 1;
  END IF;

  INSERT INTO public.job_cv_versions (
    id, workspace_id, user_id, cv_document_id, source_version_id,
    saved_job_id, version_number, version_label, is_tailored,
    content, tailoring_summary, includes_cv_photo, created_at
  ) VALUES (
    v_version_id, p_workspace_id, v_user_id, p_document_id, v_source_version_id,
    p_saved_job_id, v_next_number,
    COALESCE(NULLIF(btrim(p_version_label), ''),
      CASE WHEN p_is_tailored THEN 'Tailored version ' ELSE 'Version ' END || v_next_number::text),
    COALESCE(p_is_tailored, false),
    p_content,
    COALESCE(p_tailoring_summary, '{}'::jsonb),
    COALESCE(p_includes_cv_photo, false),
    now()
  );

  UPDATE public.job_cv_documents
     SET updated_at = now()
   WHERE id = p_document_id
     AND workspace_id = p_workspace_id
     AND user_id = v_user_id;

  RETURN v_version_id;
END;
$$;

REVOKE ALL ON FUNCTION public.save_job_cv_version(
  uuid, uuid, text, jsonb, boolean, jsonb, uuid, boolean
) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_job_cv_version(
  uuid, uuid, text, jsonb, boolean, jsonb, uuid, boolean
) TO authenticated;

-- A saved version cannot be edited or deleted through the client.
-- Only export object paths may be attached after the immutable content is saved.
DROP POLICY IF EXISTS job_cv_versions_update_own ON public.job_cv_versions;
DROP POLICY IF EXISTS job_cv_versions_delete_own ON public.job_cv_versions;
REVOKE UPDATE, DELETE ON TABLE public.job_cv_versions FROM authenticated;
GRANT UPDATE (pdf_storage_path, docx_storage_path)
  ON TABLE public.job_cv_versions TO authenticated;

CREATE POLICY job_cv_versions_export_update_own
  ON public.job_cv_versions FOR UPDATE TO authenticated
  USING (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  )
  WITH CHECK (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );


-- Enforce sequencing for every insert path, not only the app's RPC. The parent
-- document lock serializes concurrent inserts and prevents clients from
-- supplying duplicate or forged version numbers/source lineage directly.
CREATE OR REPLACE FUNCTION private.enforce_job_cv_version_sequence()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = pg_catalog, public, private
AS $cv_version$
DECLARE
  v_user_id uuid;
  v_document_id uuid;
  v_next_number integer;
  v_source_version_id uuid;
BEGIN
  v_user_id := private.current_app_user_id();
  IF v_user_id IS NULL OR NEW.user_id IS DISTINCT FROM v_user_id THEN
    RAISE EXCEPTION 'Authenticated JoeSync account ownership is required'
      USING ERRCODE = '42501';
  END IF;
  IF NOT public.is_workspace_member(NEW.workspace_id) THEN
    RAISE EXCEPTION 'Workspace membership is required'
      USING ERRCODE = '42501';
  END IF;

  SELECT d.id
    INTO v_document_id
    FROM public.job_cv_documents AS d
   WHERE d.id = NEW.cv_document_id
     AND d.workspace_id = NEW.workspace_id
     AND d.user_id = v_user_id
     AND d.status = 'active'
   FOR UPDATE;

  IF v_document_id IS NULL THEN
    RAISE EXCEPTION 'CV document is not available to this account'
      USING ERRCODE = '42501';
  END IF;

  SELECT v.id, v.version_number + 1
    INTO v_source_version_id, v_next_number
    FROM public.job_cv_versions AS v
   WHERE v.cv_document_id = NEW.cv_document_id
     AND v.workspace_id = NEW.workspace_id
     AND v.user_id = v_user_id
   ORDER BY v.version_number DESC
   LIMIT 1;

  NEW.version_number := COALESCE(v_next_number, 1);
  NEW.source_version_id := v_source_version_id;
  RETURN NEW;
END;
$cv_version$;

DROP TRIGGER IF EXISTS job_cv_versions_enforce_sequence ON public.job_cv_versions;
CREATE TRIGGER job_cv_versions_enforce_sequence
  BEFORE INSERT ON public.job_cv_versions
  FOR EACH ROW
  EXECUTE FUNCTION private.enforce_job_cv_version_sequence();

COMMENT ON FUNCTION public.save_job_cv_version(
  uuid, uuid, text, jsonb, boolean, jsonb, uuid, boolean
) IS
  'Atomically allocates a per-document CV version number and inserts immutable user-owned content.';
