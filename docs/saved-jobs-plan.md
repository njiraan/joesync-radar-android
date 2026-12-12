# Saved Jobs — Feature Plan

## Status

Planning only. This document does not mark Phase 2 complete, start Phase 6, or authorize runtime/UI acceptance testing. Implementation is sequenced after the current foundation and backend-integration acceptance gates. The first application-assistance capability to implement in the product is Saved Jobs.

## Product outcome

A signed-in user can save a discovered opportunity, revisit it later, understand why it was saved, and move it through a user-controlled application pipeline. The feature must never submit an application or contact an employer automatically.

## Existing backend — reuse, do not duplicate

The live Supabase project already contains the required domain tables:

- `job_listings`: normalized opportunity source of truth, including source URL, title, company, description, location/country, work arrangement, employment type, salary, posting date, legitimacy assessment, candidate-fit score, qualification status, and evidence payload.
- `saved_jobs`: the user's saved relationship to a listing, with `stage`, `saved_at`, `applied_at`, `last_activity_at`, `closed_at`, `notes`, and `outcome_notes`.
- `job_application_drafts`: versioned user-owned drafts linked to a saved job; existing types include application email, cover letter, LinkedIn/recruiter message, follow-up, and custom.
- `job_feedback_events`: user actions and outcomes for preference learning.

No new Saved Jobs, Applications, or application-tracking tables should be created unless a later schema audit proves a genuine missing requirement.

## Data ownership and integrity

- Use the active Clerk session JWT through the existing Supabase Kotlin client.
- Let Supabase RLS remain authoritative. Existing policies scope these tables to the current app user and workspace membership.
- Preserve the composite foreign keys that tie saved records and drafts to the same listing, workspace, and user.
- Reuse the unique constraint on `(workspace_id, user_id, job_listing_id)` to prevent duplicate saves. Saving twice should return the existing saved record rather than create another.
- Never accept a client-supplied user or workspace identity as authority. Obtain ownership through the authenticated backend identity and RLS.
- Do not expose service-role credentials in the Android app.

## User journey

1. A qualified opportunity appears in the assistant's results.
2. The user opens its details and sees the original listing link, employer, location and country eligibility evidence, legitimacy status/reasons, candidate-fit reasons, and uncertainty.
3. The user explicitly selects **Save job**.
4. The app creates or retrieves the user's `saved_jobs` row and records a `saved` feedback event without duplicating the listing.
5. The opportunity appears in **Saved Jobs**, newest activity first.
6. The user can add notes, open the original listing, change its stage, or request an application/cover-letter draft later.
7. The user reviews and edits any draft and sends/submits it manually outside the app. The app only records an outcome when the user says it happened.

## Saved Jobs screen

The first version should include:

- Loading, empty, error/retry, and populated states.
- Search/filter by title or company and filter by pipeline stage.
- Opportunity cards showing title, company, location/work arrangement, source, saved date, legitimacy status, and candidate-fit score/reasons where available.
- Detail view with source URL and evaluation evidence.
- Actions: open original listing, edit notes, change stage, and remove from saved list (with confirmation).
- Clear warning for suspicious, confirmed-scam, or country-ineligible listings; fit score must never override a legitimacy warning.

## Pipeline contract

Reuse the existing database stage values exactly:

- `saved`
- `ready_to_apply`
- `applied`
- `contacted`
- `response_received`
- `interview`
- `offer`
- `hired`
- `rejected`
- `closed`

The UI may display friendlier labels, but persisted values must match the database check constraint. Set `applied_at` only when the user explicitly records that an application was submitted. Update `last_activity_at` on a successful stage/note change. Set `closed_at` only for terminal closed/rejected outcomes according to the agreed transition rules.

## Application assistance boundary

- Draft generation is a later, explicit user action associated with a saved job.
- Store drafts in the existing `job_application_drafts` table with increasing versions.
- Draft statuses must use the existing values: `draft`, `reviewed`, `approved`, `sent_manually`, or `superseded`.
- `approved` means the user approved the text, not that it was sent.
- Only mark `sent_manually` after the user confirms they sent/submitted it.
- No automatic email, social message, form submission, or job application.

## Android architecture plan

Keep the current Kotlin + Jetpack Compose architecture and add only the feature-specific pieces when implementation is scheduled:

- `savedjobs/SavedJobsRepository.kt`: authenticated reads, idempotent save, stage/note updates, and removal.
- `savedjobs/SavedJobsViewModel.kt`: immutable screen state, loading/retry, filtering, and user actions.
- `savedjobs/SavedJobsPanel.kt`: Compose list, empty/error states, and opportunity detail presentation.
- Reuse existing shared Supabase client and existing domain/database records. Do not create a second Supabase client or a parallel application model.
- Add repository mapping/unit tests for database stage values, missing optional fields, and duplicate-save handling.
- Add instrumentation tests only in the later runtime acceptance session, which remains deferred.

## Dependencies and sequencing

Before implementation:
1. Finish the current Phase 2 acceptance gaps without changing the seven-phase roadmap.
2. Complete Phase 3 authenticated backend integration and verify ownership/session behavior.
3. Complete the Phase 4 discovery data contract so result cards consistently reference persisted `job_listings` records.
4. Implement Saved Jobs as the first user-facing feature in Phase 6, then extend the same saved record into application drafts and pipeline tracking.

## Acceptance criteria for the feature

- A user can save a real persisted listing once; repeated save attempts do not duplicate it.
- Saved Jobs reloads from Supabase after app restart.
- User A cannot read, update, or delete User B's saved records or drafts.
- Stage values always satisfy the database constraint.
- Notes and stage changes persist and update activity timestamps.
- Listing source/evaluation evidence remains available from the saved record.
- Suspicious listings remain visibly flagged.
- Drafts are linked to the correct saved job and user/workspace.
- Nothing is sent or submitted automatically.
- Loading, empty, error/retry, and stale/deleted-listing states are handled.
