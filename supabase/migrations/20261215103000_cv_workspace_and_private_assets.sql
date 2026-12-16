-- Phase 5 CV extension: CV workspace, versioned CV content, and private user assets.
-- Apply only after reviewing the matching private Storage bucket setup in docs/cv-workspace.md.

ALTER TABLE public.job_candidate_profiles
  ADD COLUMN IF NOT EXISTS avatar_storage_path text,
  ADD COLUMN IF NOT EXISTS cv_photo_storage_path text;

COMMENT ON COLUMN public.job_candidate_profiles.avatar_storage_path IS
  'Private Supabase Storage object path for the account profile picture; never a public URL.';
COMMENT ON COLUMN public.job_candidate_profiles.cv_photo_storage_path IS
  'Optional private Storage object path for a CV portrait; users choose per CV whether to include it.';

CREATE TABLE IF NOT EXISTS public.job_cv_documents (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  workspace_id uuid NOT NULL REFERENCES public.workspaces(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE CASCADE,
  title text NOT NULL DEFAULT 'My CV' CHECK (char_length(title) BETWEEN 1 AND 160),
  is_master boolean NOT NULL DEFAULT false,
  status text NOT NULL DEFAULT 'active'
    CHECK (status IN ('active', 'archived')),
  source_file_name text,
  source_file_mime_type text
    CHECK (source_file_mime_type IS NULL OR source_file_mime_type IN (
      'application/pdf',
      'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
    )),
  source_storage_path text,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT job_cv_documents_id_workspace_user_unique
    UNIQUE (id, workspace_id, user_id),
  CONSTRAINT job_cv_documents_source_path_shape
    CHECK (source_storage_path IS NULL OR
      source_storage_path ~ '^[0-9a-f-]{36}/cv/[A-Za-z0-9._/-]+$')
);

CREATE UNIQUE INDEX IF NOT EXISTS job_cv_documents_one_master_per_user
  ON public.job_cv_documents (workspace_id, user_id)
  WHERE is_master = true AND status = 'active';

CREATE INDEX IF NOT EXISTS job_cv_documents_user_updated_idx
  ON public.job_cv_documents (workspace_id, user_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS public.job_cv_versions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  workspace_id uuid NOT NULL REFERENCES public.workspaces(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE CASCADE,
  cv_document_id uuid NOT NULL,
  source_version_id uuid,
  saved_job_id uuid,
  version_number integer NOT NULL CHECK (version_number > 0),
  version_label text NOT NULL DEFAULT 'Original'
    CHECK (char_length(version_label) BETWEEN 1 AND 160),
  is_tailored boolean NOT NULL DEFAULT false,
  content jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(content) = 'object'),
  tailoring_summary jsonb NOT NULL DEFAULT '{}'::jsonb
    CHECK (jsonb_typeof(tailoring_summary) = 'object'),
  source_job_title text,
  source_company_name text,
  source_job_description_hash text,
  includes_cv_photo boolean NOT NULL DEFAULT false,
  pdf_storage_path text,
  docx_storage_path text,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT job_cv_versions_id_workspace_user_unique
    UNIQUE (id, workspace_id, user_id),
  CONSTRAINT job_cv_versions_document_owner_fk
    FOREIGN KEY (cv_document_id, workspace_id, user_id)
    REFERENCES public.job_cv_documents (id, workspace_id, user_id)
    ON DELETE CASCADE,
  CONSTRAINT job_cv_versions_source_version_owner_fk
    FOREIGN KEY (source_version_id, workspace_id, user_id)
    REFERENCES public.job_cv_versions (id, workspace_id, user_id)
    ON DELETE SET NULL (source_version_id),
  CONSTRAINT job_cv_versions_saved_job_owner_fk
    FOREIGN KEY (saved_job_id, workspace_id, user_id)
    REFERENCES public.saved_jobs (id, workspace_id, user_id)
    ON DELETE SET NULL (saved_job_id),
  CONSTRAINT job_cv_versions_pdf_path_shape
    CHECK (pdf_storage_path IS NULL OR
      pdf_storage_path ~ '^[0-9a-f-]{36}/cv/[A-Za-z0-9._/-]+\.pdf$'),
  CONSTRAINT job_cv_versions_docx_path_shape
    CHECK (docx_storage_path IS NULL OR
      docx_storage_path ~ '^[0-9a-f-]{36}/cv/[A-Za-z0-9._/-]+\.docx$')
);

CREATE UNIQUE INDEX IF NOT EXISTS job_cv_versions_document_number_unique
  ON public.job_cv_versions (cv_document_id, version_number);

CREATE INDEX IF NOT EXISTS job_cv_versions_user_created_idx
  ON public.job_cv_versions (workspace_id, user_id, created_at DESC);

ALTER TABLE public.job_application_drafts
  ALTER COLUMN saved_job_id DROP NOT NULL,
  ADD COLUMN IF NOT EXISTS cv_version_id uuid;

ALTER TABLE public.job_application_drafts
  ADD CONSTRAINT job_application_drafts_cv_version_owner_fk
  FOREIGN KEY (cv_version_id, workspace_id, user_id)
  REFERENCES public.job_cv_versions (id, workspace_id, user_id)
  ON DELETE SET NULL (cv_version_id);

COMMENT ON COLUMN public.job_application_drafts.cv_version_id IS
  'Optional CV version used to create this application draft or cover letter.';

ALTER TABLE public.job_cv_documents ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.job_cv_versions ENABLE ROW LEVEL SECURITY;

REVOKE ALL PRIVILEGES ON TABLE public.job_cv_documents, public.job_cv_versions
  FROM PUBLIC, anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.job_cv_documents, public.job_cv_versions
  TO authenticated;

CREATE POLICY job_cv_documents_select_own
  ON public.job_cv_documents FOR SELECT TO authenticated
  USING (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

CREATE POLICY job_cv_documents_insert_own
  ON public.job_cv_documents FOR INSERT TO authenticated
  WITH CHECK (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

CREATE POLICY job_cv_documents_update_own
  ON public.job_cv_documents FOR UPDATE TO authenticated
  USING (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  )
  WITH CHECK (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

CREATE POLICY job_cv_documents_delete_own
  ON public.job_cv_documents FOR DELETE TO authenticated
  USING (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

CREATE POLICY job_cv_versions_select_own
  ON public.job_cv_versions FOR SELECT TO authenticated
  USING (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

CREATE POLICY job_cv_versions_insert_own
  ON public.job_cv_versions FOR INSERT TO authenticated
  WITH CHECK (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

CREATE POLICY job_cv_versions_update_own
  ON public.job_cv_versions FOR UPDATE TO authenticated
  USING (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  )
  WITH CHECK (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

CREATE POLICY job_cv_versions_delete_own
  ON public.job_cv_versions FOR DELETE TO authenticated
  USING (
    user_id = (SELECT private.current_app_user_id())
    AND is_workspace_member(workspace_id)
  );

-- The bucket is private. Create it through Supabase Storage (not by mutating
-- storage.buckets in SQL); see docs/cv-workspace.md for exact settings.
-- All object paths begin with the internal app_users UUID, not a client-supplied
-- Clerk ID or workspace ID. The helper resolves the verified Clerk JWT to app_users.id.
CREATE POLICY joesync_user_assets_access_own
  ON storage.objects FOR ALL TO authenticated
  USING (
    bucket_id = 'joesync-user-assets'
    AND (storage.foldername(name))[1] = (SELECT private.current_app_user_id())::text
  )
  WITH CHECK (
    bucket_id = 'joesync-user-assets'
    AND (storage.foldername(name))[1] = (SELECT private.current_app_user_id())::text
  );
