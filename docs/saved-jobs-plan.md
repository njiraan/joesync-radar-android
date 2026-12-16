# Saved Jobs and Application Assistance — Feature Plan

## Status

Planning and product-contract update only. This does not mark Phase 2 complete, start Phase 6, or authorize runtime/UI acceptance testing. Implementation is sequenced after the current foundation and backend-integration acceptance gates. Saved Jobs is the first application-assistance capability.

## Product outcome

For every opportunity, the user can ask the assistant to:
- **Save this.**
- **Explain the requirements.**
- **Help tailor my CV.**
- **Draft an application.**
- **Track this as applied.**

These are conversational actions available from the opportunity context, not merely static buttons. The assistant should understand natural-language equivalents and resolve references such as “this job” to the correct opportunity. It must confirm the target when ambiguous.

Drafting is assistance. Sending, messaging, and submitting always remain under the user's control.

## Existing backend — reuse, do not duplicate

The live Supabase project already contains the required domain tables:

- `job_listings`: normalized opportunity source of truth, including source URL, title, company, description, location/country, work arrangement, employment type, salary, posting date, legitimacy assessment, candidate-fit score, qualification status, and evidence payload.
- `saved_jobs`: the user's saved relationship to a listing, with `stage`, `saved_at`, `applied_at`, `last_activity_at`, `closed_at`, `notes`, and `outcome_notes`.
- `job_application_drafts`: versioned user-owned drafts linked to a saved job; existing types include application email, cover letter, LinkedIn/recruiter message, follow-up, and custom.
- `job_feedback_events`: user actions and outcomes for preference learning.

No new Saved Jobs, Applications, CV-tailoring, or application-tracking tables should be created unless a later schema audit proves a genuine missing requirement. Reuse the existing candidate profile/CV storage contract after inspecting it; do not invent a parallel CV profile.

## Conversational opportunity actions

### 1. “Save this.”

- Resolve the referenced opportunity to its persisted `job_listings.id`.
- Create or retrieve the user's `saved_jobs` row idempotently.
- Record the `saved` feedback event without duplicating either the saved record or the event on retries.
- Confirm the saved opportunity by title/company and expose it in Saved Jobs.
- If the opportunity has not yet been persisted, explain that and use the established result-persistence path rather than saving a transient UI-only object.

### 2. “Explain the requirements.”

- Explain required qualifications, responsibilities, experience, tools/skills, location and applicant-country eligibility, work arrangement, and any stated application instructions or deadline.
- Separate explicit requirements from inferred expectations.
- Quote or summarize evidence from the actual listing and identify missing or ambiguous details.
- Explain unfamiliar terms in plain language and relate requirements to the candidate profile without inventing experience.
- Distinguish must-haves from preferences only when the listing supports that distinction.

### 3. “Help tailor my CV.”

- Use the user's existing candidate profile and uploaded/selected CV as the source of truth.
- Compare the CV against the selected job's evidenced requirements.
- Suggest truthful, role-specific changes to the summary, skills ordering, and relevant experience/project bullet points.
- Never fabricate employers, qualifications, dates, metrics, responsibilities, tools, certifications, or achievements.
- Show proposed edits and their rationale; preserve the original CV and require the user to review/approve changes before any revised document replaces or is exported from the original.
- If no CV is available, ask the user to upload or select one; do not fabricate a CV from profile assumptions.

### 4. “Draft an application.”

- Generate a job-specific application draft using the listing, candidate profile, and user-approved CV content.
- Support the appropriate existing draft types, initially application email and cover letter; recruiter message/follow-up drafts can use the same existing model.
- Make the draft editable and show which candidate facts and job requirements informed it.
- Save versioned drafts in `job_application_drafts` linked to the correct saved job, user, and workspace.
- Clearly label generated text as a draft requiring review. Never send an email, social message, or application form automatically.

### 5. “Track this as applied.”

- Require an explicit user instruction/confirmation that the application was actually submitted.
- Ensure the opportunity is saved first (or save it as part of the same user-confirmed action).
- Move its existing `saved_jobs.stage` to `applied`, set `applied_at`, and update `last_activity_at`.
- Record the corresponding feedback event idempotently.
- Do not infer that an application was submitted merely because a draft was created, approved, copied, or opened.
- Ask for the application date or optional notes only if materially needed; otherwise use the current server timestamp for the confirmed event.

## Data ownership and integrity

- Use the active Clerk session JWT through the existing Supabase Kotlin client.
- Let Supabase RLS remain authoritative. Existing policies scope these tables to the current app user and workspace membership.
- Preserve the composite foreign keys that tie saved records and drafts to the same listing, workspace, and user.
- Reuse the unique constraint on `(workspace_id, user_id, job_listing_id)` to prevent duplicate saves. Saving twice should return the existing saved record rather than create another.
- Never accept a client-supplied user or workspace identity as authority. Obtain ownership through the authenticated backend identity and RLS.
- Do not expose service-role credentials in the Android app.
- Make mutating actions retry-safe; use a stable idempotency key or a database uniqueness strategy for feedback events and draft creation where supported.

## User journey

1. A qualified opportunity appears in the assistant's results.
2. The user opens its details and sees the original listing link, employer, location and country eligibility evidence, legitimacy status/reasons, candidate-fit reasons, and uncertainty.
3. The assistant offers relevant contextual actions and also understands the five natural-language requests above.
4. The user explicitly saves the opportunity; the assistant confirms the persisted saved record.
5. The user can ask for requirement explanations, CV-tailoring suggestions, or an application draft in the same conversation.
6. The user reviews and edits suggested CV changes and drafts. Original CV content is preserved.
7. If the user actually submits an application outside the app, they can say “Track this as applied”; the assistant confirms the correct opportunity and records the event.
8. The user manages subsequent progress through the saved opportunity's pipeline.

## Saved Jobs screen

The first version should include:

- Loading, empty, error/retry, and populated states.
- Search/filter by title or company and filter by pipeline stage.
- Opportunity cards showing title, company, location/work arrangement, source, saved date, legitimacy status, and candidate-fit score/reasons where available.
- Detail view with source URL and evaluation evidence.
- Contextual assistant actions: explain requirements, tailor CV, draft application, and track as applied.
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

The UI may display friendlier labels, but persisted values must match the database check constraint. Set `applied_at` only when the user explicitly confirms submission. Update `last_activity_at` on a successful stage/note change. Set `closed_at` only for terminal closed/rejected outcomes according to agreed transition rules.

## Application assistance boundary

- Draft generation is an explicit user action associated with a saved job.
- Store drafts in the existing `job_application_drafts` table with increasing versions.
- Draft statuses must use the existing values: `draft`, `reviewed`, `approved`, `sent_manually`, or `superseded`.
- `approved` means the user approved the text, not that it was sent.
- Only mark `sent_manually` after the user confirms they sent/submitted it.
- CV edits are suggestions until the user approves them.
- No automatic email, social message, form submission, or job application.

## Android architecture plan

Keep the current Kotlin + Jetpack Compose architecture and add only feature-specific pieces when implementation is scheduled:

- `savedjobs/SavedJobsRepository.kt`: authenticated reads, idempotent save, stage/note updates, and removal.
- `savedjobs/SavedJobsViewModel.kt`: immutable screen state, loading/retry, filtering, and user actions.
- `savedjobs/SavedJobsPanel.kt`: Compose list, empty/error states, and opportunity detail presentation.
- Reuse the existing chat assistant context/action routing so the five requests work naturally from a selected opportunity. Do not build a second chat or assistant.
- Reuse existing shared Supabase client and existing domain/database records. Do not create a second Supabase client or a parallel application model.
- Add repository mapping/unit tests for database stage values, missing optional fields, duplicate-save handling, applied timestamp semantics, and action-to-opportunity resolution.
- Add instrumentation tests only in the later runtime acceptance session, which remains deferred.

## Dependencies and sequencing

Before implementation:
1. Finish the current Phase 2 acceptance gaps without changing the seven-phase roadmap.
2. Complete Phase 3 authenticated backend integration and verify ownership/session behavior.
3. Complete the Phase 4 discovery data contract so result cards consistently reference persisted `job_listings` records.
4. Inspect the existing candidate profile and CV upload/storage contracts before implementing CV tailoring.
5. Implement Saved Jobs and these contextual assistance actions as part of Phase 6, then extend the same saved record into application drafts and pipeline tracking.

## Acceptance criteria for the feature

- Each of the five natural-language requests resolves to the correct opportunity and performs the intended action.
- A user can save a real persisted listing once; repeated save attempts do not duplicate it.
- Saved Jobs reloads from Supabase after app restart.
- Requirement explanations are grounded in listing evidence and distinguish facts from inference.
- CV tailoring uses only verified user-provided profile/CV facts and preserves the original.
- Application drafts are editable, versioned, and linked to the correct saved job/user/workspace.
- “Track as applied” changes stage and timestamps only after explicit user confirmation of actual submission.
- User A cannot read, update, or delete User B's saved records, CV assets, or drafts.
- Stage values always satisfy the database constraint.
- Notes and stage changes persist and update activity timestamps.
- Listing source/evaluation evidence remains available from the saved record.
- Suspicious listings remain visibly flagged.
- Nothing is sent or submitted automatically.
- Loading, empty, error/retry, ambiguous-reference, and stale/deleted-listing states are handled.
