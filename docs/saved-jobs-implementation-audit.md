# Saved Jobs Implementation Audit

Audit date: 2026-12-12
Branch: `feature/chat-first-job-assistant`
Scope: read-only inspection of the Android source and live Supabase schema/functions. No runtime testing, schema changes, or function deployments were performed.

## Confirmed Android architecture

- Native Kotlin + Jetpack Compose.
- `MainActivity` owns the current page state and creates ViewModels with activity-scoped delegates.
- `JobChatViewModel` owns conversational state and calls the `job-assistant` and `job-execution` Edge Functions.
- `JobConversationRepository` restores the latest conversation and messages.
- `SupabaseClientProvider` exposes one Supabase client that obtains the active Clerk session token. The Android client uses a publishable key; privileged keys remain server-side.
- The current chat page supports search planning, source validation, cost approval, paid execution after explicit approval, and result collection. It does not currently render persisted job listing cards or a Saved Jobs screen.
- No `savedjobs` Android package or listing/application repository was present in the inspected source tree.

## Confirmed live database contract

Existing tables are sufficient for the first Saved Jobs implementation; do not create parallel tables.

### `job_listings`
Contains normalized listing identity and evidence: title, company, source URL, description, location/country, work arrangement, employment type, experience level, salary, raw payload, legitimacy status/reasons, candidate match score/reasons, AI evaluation, and qualification status.

### `saved_jobs`
Contains `workspace_id`, `user_id`, `job_listing_id`, `stage`, `saved_at`, `applied_at`, `last_activity_at`, `closed_at`, `notes`, and `outcome_notes`.

- Unique key: `(workspace_id, user_id, job_listing_id)`; use it for retry-safe save/upsert behavior.
- Pipeline stages are constrained to: `saved`, `ready_to_apply`, `applied`, `contacted`, `response_received`, `interview`, `offer`, `hired`, `rejected`, `closed`.
- A separate unique key also exists on `(id, workspace_id, user_id)`, supporting ownership-safe foreign keys.

### `job_application_drafts`
Contains `workspace_id`, `user_id`, `saved_job_id`, `draft_type`, `subject`, `body`, `version`, `status`, `generated_by`, and timestamps.

- Existing draft types: `application_email`, `cover_letter`, `linkedin_message`, `recruiter_message`, `follow_up`, `custom`.
- Existing statuses: `draft`, `reviewed`, `approved`, `sent_manually`, `superseded`.
- Drafts must reference an existing saved job.
- The current schema has an index by saved job and creation time, but the audit did not find a uniqueness constraint that safely allocates the next version under concurrent requests. Version allocation needs a transaction/RPC or another atomic server-side strategy before draft writes are implemented.

### `job_feedback_events`
Already records user actions/outcomes. The inspected indexes did not show an idempotency uniqueness key, so retries must not blindly insert duplicate feedback events. Define an idempotency mechanism before recording action events.

### Candidate CV/profile
`job_candidate_profiles` already contains candidate facts and a non-null `resume_text` field (default empty), alongside name, headline, summary, location, skills, experience level, years of experience, preferences, and availability.

The inspected public schema contained no dedicated resume/CV/document table, and the Storage bucket query returned no buckets. Therefore:
- Use the existing profile and `resume_text` as the initial CV source where the user has supplied content.
- Do not imply file upload/selection is implemented.
- A later file-upload capability requires a deliberate Storage bucket, ownership policies, metadata/selection contract, and tests. Do not add this during the current audit.

## Confirmed access controls

RLS policies exist on `job_listings`, `saved_jobs`, `job_application_drafts`, `job_feedback_events`, and `job_candidate_profiles`. Their ownership predicates use the current app user and workspace membership. Keep the existing Clerk session → Supabase client path and do not accept client-provided user/workspace IDs as authority.

This schema inspection is not proof of authenticated Android-session behavior or multi-user isolation; those remain later runtime acceptance items.

## Edge Function behavior and source-control gap

Live Supabase currently has:
- `job-assistant` v3
- `job-discovery` v3
- `job-execution` v4
- `clerk-account-bootstrap` v5

The live `job-assistant` v3:
- Verifies Clerk JWTs itself (the function's gateway JWT verification is disabled).
- Resolves the app user and private workspace server-side.
- Persists user/assistant chat messages and uses the candidate profile and preferences as context.
- Uses the configured Groq provider.
- Supports only `job_search`, `clarification`, and `general` intents.
- Creates a search session for a complete job-search plan.
- Explicitly describes itself as chat and search planning only; it does not implement save, requirements explanation, CV tailoring, application draft creation, or applied tracking.

The inspected Git branch contained only the `clerk-account-bootstrap` function source, despite the other three functions being deployed. This is source-control drift. The deployed versions are being copied into the development branch as baseline snapshots only; this does not deploy or alter the live functions. Future changes must be made against tracked source and reviewed before deployment.

## Implementation sequence

1. Preserve the fixed seven-phase roadmap and current phase acceptance gates. Phase 2 remains incomplete; no runtime test has been claimed.
2. Establish source-controlled baselines for all deployed Edge Functions.
3. Complete the persisted listing-to-UI contract so an opportunity can be selected by its real `job_listings.id`.
4. Add the Saved Jobs repository, ViewModel, screen, and unit tests using existing tables and RLS.
5. Add explicit, context-bound assistant actions in the existing conversation flow; do not create a second assistant.
6. Add requirement explanation from listing evidence.
7. Add truthful CV suggestions using existing `resume_text`; file upload is a separate capability.
8. Add versioned application drafts with atomic version allocation and explicit review/approval.
9. Add applied tracking only after the user confirms actual submission.

## Guardrails

- Never auto-send employer messages or submit applications.
- Never mark a job applied because a draft was generated, edited, approved, copied, or opened.
- Never fabricate candidate history, qualifications, dates, metrics, or skills.
- Preserve original CV text; proposed edits remain reviewable.
- No paid discovery without explicit approval.
- No schema duplication, main-branch merge, GitHub Release, or runtime test in this audit.


## Additional opportunity handoff finding

The current collection path persists normalized listings, but does not hand them to the Android UI:

- `job-execution` normalizes successful actor dataset records and upserts them into `job_listings`.
- `JobChatViewModel.collectSearchResults()` currently reads only `results_found`, session status, and actor-run summaries from the Edge Function response.
- The current Android chat UI therefore reports how many listings were found but does not load/render the actual `job_listings` rows.
- The deployed `job-discovery` function prepares and saves source-validation metadata; it does not itself insert job listings.

This means Saved Jobs cannot be correctly wired to a selected opportunity yet. The next implementation dependency is a persisted-opportunity read/selection path that exposes the real `job_listings.id` and listing evidence to the existing chat flow. Only after that ID is available should the user action “Save this” call the existing `saved_jobs` contract.

## Revised first implementation slice

The first code slice should be limited to the missing opportunity handoff:
1. Add a repository that reads only the current user's persisted listings for the active search session using the existing authenticated Supabase client and RLS.
2. Map listing identity, title/company, source URL, location, description, legitimacy evidence, match evidence, and qualification state without inventing missing values.
3. Add immutable ViewModel state and unit tests for mapping, null/unknown fields, and correct listing-ID preservation.
4. Expose the results in the existing chat flow (or a small dedicated opportunities view) without creating a second assistant.
5. Then add idempotent Save to the existing `saved_jobs` table and confirm the saved record only after persistence succeeds.

This sequencing prevents a transient UI object or an actor-run count from being mistaken for a persisted opportunity.
