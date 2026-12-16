-- Minimal PostgreSQL harness for the CV migrations. This is not a replacement
-- for testing against the deployed Supabase project; it verifies SQL syntax,
-- ownership constraints, RLS and required Storage policy wiring in CI.
CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE SCHEMA IF NOT EXISTS private;
CREATE SCHEMA IF NOT EXISTS storage;

CREATE OR REPLACE FUNCTION private.current_app_user_id()
RETURNS uuid LANGUAGE sql STABLE AS $$
  SELECT '11111111-1111-4111-8111-111111111111'::uuid
$$;
CREATE OR REPLACE FUNCTION public.is_workspace_member(uuid)
RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT true $$;
CREATE OR REPLACE FUNCTION storage.foldername(object_name text)
RETURNS text[] LANGUAGE sql IMMUTABLE AS $$ SELECT string_to_array(object_name, '/') $$;

GRANT USAGE ON SCHEMA private, storage TO authenticated;
GRANT EXECUTE ON FUNCTION private.current_app_user_id() TO authenticated;
GRANT EXECUTE ON FUNCTION public.is_workspace_member(uuid) TO authenticated;

CREATE TABLE public.workspaces (id uuid PRIMARY KEY);
CREATE TABLE public.app_users (id uuid PRIMARY KEY);
CREATE TABLE public.saved_jobs (
  id uuid NOT NULL,
  workspace_id uuid NOT NULL,
  user_id uuid NOT NULL,
  UNIQUE (id, workspace_id, user_id)
);
CREATE TABLE public.job_candidate_profiles (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  workspace_id uuid NOT NULL,
  user_id uuid NOT NULL,
  UNIQUE (workspace_id, user_id)
);
CREATE TABLE public.job_application_drafts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  workspace_id uuid NOT NULL,
  user_id uuid NOT NULL,
  saved_job_id uuid NOT NULL,
  draft_type text NOT NULL,
  subject text NOT NULL DEFAULT '',
  body text NOT NULL,
  version integer NOT NULL DEFAULT 1,
  status text NOT NULL DEFAULT 'draft',
  generated_by text NOT NULL DEFAULT 'ai',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE storage.buckets (
  id text PRIMARY KEY,
  public boolean NOT NULL DEFAULT false
);
CREATE TABLE storage.objects (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  bucket_id text NOT NULL,
  name text NOT NULL
);
ALTER TABLE storage.objects ENABLE ROW LEVEL SECURITY;
INSERT INTO storage.buckets (id, public) VALUES ('joesync-user-assets', false);
