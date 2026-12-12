-- Chat history is private to Clerk-authenticated users. The anon role must not
-- retain default table privileges on these user-scoped records.
REVOKE ALL PRIVILEGES ON TABLE
  public.job_conversations,
  public.job_messages,
  public.job_search_sessions
FROM anon;
