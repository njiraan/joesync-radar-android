-- Run after 20261215103000_cv_workspace_and_private_assets.sql and private bucket setup.
DO $$
DECLARE
  policy_count integer;
  bucket_public boolean;
BEGIN
  IF NOT (SELECT relrowsecurity FROM pg_class WHERE oid = 'public.job_cv_documents'::regclass) THEN
    RAISE EXCEPTION 'RLS is not enabled on job_cv_documents';
  END IF;
  IF NOT (SELECT relrowsecurity FROM pg_class WHERE oid = 'public.job_cv_versions'::regclass) THEN
    RAISE EXCEPTION 'RLS is not enabled on job_cv_versions';
  END IF;

  IF has_table_privilege('anon', 'public.job_cv_documents', 'SELECT')
     OR has_table_privilege('anon', 'public.job_cv_versions', 'SELECT')
     OR has_table_privilege('PUBLIC', 'public.job_cv_documents', 'SELECT') THEN
    RAISE EXCEPTION 'Anonymous/public access to CV data is not revoked';
  END IF;

  IF NOT has_table_privilege('authenticated', 'public.job_cv_documents', 'SELECT')
     OR NOT has_table_privilege('authenticated', 'public.job_cv_versions', 'INSERT') THEN
    RAISE EXCEPTION 'Authenticated role is missing expected CV table privileges';
  END IF;

  SELECT count(*) INTO policy_count
  FROM pg_policies
  WHERE schemaname = 'storage'
    AND tablename = 'objects'
    AND policyname = 'joesync_user_assets_access_own'
    AND cmd = 'ALL';
  IF policy_count <> 1 THEN
    RAISE EXCEPTION 'Private user-assets Storage policy is missing';
  END IF;

  SELECT public INTO bucket_public
  FROM storage.buckets
  WHERE id = 'joesync-user-assets';
  IF bucket_public IS DISTINCT FROM false THEN
    RAISE EXCEPTION 'joesync-user-assets bucket must exist and remain private';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public'
      AND table_name = 'job_application_drafts'
      AND column_name = 'cv_version_id'
  ) THEN
    RAISE EXCEPTION 'Application drafts are not linked to CV versions';
  END IF;

  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public'
      AND table_name = 'job_application_drafts'
      AND column_name = 'saved_job_id'
      AND is_nullable = 'NO'
  ) THEN
    RAISE EXCEPTION 'Standalone cover-letter drafts still require a saved job';
  END IF;
END;
$$;
