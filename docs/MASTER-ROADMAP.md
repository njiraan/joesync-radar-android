# JoeSync Radar — Master Delivery Roadmap

This is the single source of truth for delivery phases. The project has **seven permanent phases**. Subtasks use decimal numbering (for example, 4.2); they do not create new phases. Do not renumber phases when new work is discovered.

## Product objective

Build a native Android application that acts as a conversational personal job-search assistant. A user describes the work they want; the assistant clarifies only missing details, searches supported sources, evaluates opportunities, and helps organize applications. Users retain control over paid discovery approval, saving opportunities, contacting employers, and submitting applications.

This is an installable Android app, not a hosted web app or a job board. Kotlin and Jetpack Compose power the client; Clerk handles identity; Supabase provides data, RLS and trusted Edge Functions; Apify and configured AI providers power discovery and qualification. Never expose service-role keys, Apify tokens, provider secrets or signing credentials in the APK.

## Phase 1 — Foundation and identity

**Scope**
- Native Android project, application identity and baseline architecture.
- Clerk authentication and session lifecycle.
- Supabase client using the active Clerk session JWT.
- First-time account/workspace provisioning.
- Database ownership model and RLS.

**Acceptance criteria**
- Sign-up, verification, sign-in and sign-out work with the configured Clerk instance.
- A first-time authenticated user receives exactly one private account/workspace.
- Existing users can sign in without duplicate provisioning.
- Supabase access is scoped to the authenticated user's workspace.
- No privileged credentials are embedded in the client.

## Phase 2 — Android application shell and CI

**Scope**
- Chat-first Compose experience and supporting navigation.
- Workspace onboarding, discovery-source registry and supporting workspace navigation.
- Loading, empty, error and retry states.
- Lint, unit tests, emulator UI tests and debug APK artifact.

**Acceptance criteria**
- CI lint, unit tests and debug APK assembly pass.
- Emulator UI tests pass and required preview screenshots are uploaded.
- Debug APK artifact exists and installs.
- Chat is the default signed-in experience; supporting screens remain secondary.
- Search intent is generated from conversation; no manual Query Library is required.
- App navigation and state behave correctly across configuration changes and returning to the app.

## Phase 3 — Authenticated backend integration

**Scope**
- Connect Android to Clerk account bootstrap and Supabase Edge Functions.
- Verify authenticated requests and session refresh behavior.
- Persist and reload conversations and messages.
- Create and retrieve search sessions.
- Verify workspace ownership and RLS isolation.

**Acceptance criteria**
- A real signed-in Android session can bootstrap and access only its own workspace.
- Chat requests persist user and assistant messages and return a stable conversation ID.
- Conversation history survives app restarts and can be resumed.
- Search sessions are tied to the correct user, workspace and conversation.
- Cross-user access attempts are denied.
- No privileged server credential is sent by the app.

## Phase 4 — Job discovery engine

**Scope**
- Validate Apify actor registry entries against live actor schemas.
- Correct platform/source classification and country coverage.
- Build country-specific input previews from the structured search plan.
- Normalize and deduplicate results while preserving original listing/post URLs.
- Enforce per-run, per-actor and per-approval spend limits.
- Keep source validation, cost approval, execution and collection as separate actions.

**Acceptance criteria**
- Every source shown as ready has a successful live schema validation and a valid input preview.
- Blocked/unverified sources are clearly identified and cannot be approved.
- Source/platform labels accurately identify each provider.
- No paid actor run starts during planning or validation.
- Execution requires a separate, unexpired, exact-cost user approval.
- Results are collected, normalized and deduplicated into the user's workspace.
- No paid run is initiated during development without explicit owner approval.

## Phase 5 — AI intelligence and opportunity qualification

**Scope**
- Conversational intent detection and search planning.
- Candidate profile and explicit preference awareness.
- Configurable AI provider selection and safe fallback behavior.
- Job-quality/legitimacy assessment separate from candidate-fit scoring.
- Scam signals, location eligibility and evidence/uncertainty explanations.
- Transparent preference learning with correction and reset controls.

**Acceptance criteria**
- The assistant asks only for information that materially changes the search.
- Explicit preferences override inferred preferences.
- Unsupported claims of live search, verification or application submission are never made.
- Suspicious opportunities are not made safe by a high candidate-fit score.
- Remote eligibility is not inferred from the word “remote” alone.
- AI provider credentials remain server-side and provider usage limits are enforced.

## Phase 6 — Opportunities and application management

**Scope**
- Search results feed with source evidence, fit and legitimacy explanations.
- Saved Jobs and rejected-job feedback.
- Candidate profile and CV support.
- Application/outreach drafting for user review.
- Manual application pipeline and notes.

**Acceptance criteria**
- Users can save, reject and revisit opportunities.
- Users can inspect why a job was recommended and its evidence.
- Application stages can be updated and persisted.
- Drafts are editable and tailored to the selected opportunity.
- The app never sends employer messages or submits applications without a separate explicit user action.

## Phase 7 — End-to-end acceptance and release

**Scope**
- Full new-user and returning-user journeys on real Android devices.
- Multi-user isolation, security and failure-path testing.
- Discovery, qualification, saved jobs and application lifecycle verification.
- Performance, accessibility, reliability and release signing.
- APK release and installation instructions.

**Acceptance criteria**
- A user can sign up, describe a job search, receive real collected opportunities, assess them, save one, draft an application and track it.
- Security and RLS tests pass for multiple independent users.
- Paid discovery and application actions remain explicitly user-controlled.
- Release APK installs and launches on supported Android versions.
- All required CI checks pass.
- Merge to `main` occurs only after acceptance and owner approval.

## Current checkpoint

- **Phase 1:** implementation exists; authenticated real-device and RLS acceptance still needs proof.
- **Phase 2:** lint, unit tests, debug APK assembly, Android 15 emulator UI tests and screenshot/APK artifact uploads passed in CI run #132 and PR validation run #133. The current gap is explicit acceptance coverage for navigation and state retention across configuration changes and app relaunch. Phase 2 is not complete until those behaviors are tested.
- **Phase 3:** conversation/message/latest-search restoration is implemented. A sign-out race was identified and fixed by cancelling the in-flight history load and guarding state updates with a session generation. Authenticated Android end-to-end persistence, token refresh and multi-user RLS isolation tests remain.
- **Phase 5 — current implementation checkpoint (2026-12-14):** conversational intent/search planning and a Clerk-authenticated job-qualification Edge Function exist in the repository. Candidate profile and explicit/learned preference tables exist in the hosted database. The central zero-cost model registry and task-specific route migration are committed in the repository but are **not applied** to the hosted database; the hosted project currently has no `ai_model_catalog` or `ai_agent_model_routes` tables. One enabled, free-confirmed provider credential exists, but there are no verified model catalogue rows or task routes yet. The repository qualification function now uses the central registry with free-only primary/fallback retries and quota settlement. A Clerk-authenticated `provider-credentials` Edge Function now supports sanitized listing, key validation without inference, encrypted save, and disable; credential encryption/decryption is centralized in a versioned AES-GCM vault with round-trip and tamper/key-mismatch tests. The new endpoint and qualification changes are source-only and have not been deployed. CI passed at commit `ca91dc0` including vault tests, Edge Function type-checks, Android lint/unit tests and debug APK build. The Android app now has a Dashboard → AI provider settings screen, a Clerk-session-backed repository/ViewModel, key validation/save/disable actions, sanitized provider status display, and transient password-masked key input. Provider-settings API errors are parsed from the actual Edge Function response shape, and in-flight provider requests are cancelled when the account/session is cleared to prevent stale account data from repopulating the screen. New provider credentials use only the dedicated `CREDENTIAL_VAULT_ENCRYPTION_KEY`; qualification fails closed if it is missing and transparently re-encrypts legacy service-role-key-encrypted rows after a successful read. The integrated changes are awaiting the latest CI run. The hosted `job-qualification` function remains version 1, and the hosted registry tables/routes remain unapplied. Transparent preference controls/learning, candidate-profile editing, real-device credential flow tests, and full device/end-to-end validation remain. The Android opportunity feed now maps and displays the persisted qualification evidence separately for candidate fit and listing legitimacy, including confidence, location eligibility, strengths, gaps, reasons, red flags, positive signals, model metadata and verification limitations; a mapper regression test covers this payload. Do not mark Phase 5 complete until all Phase 5 acceptance criteria pass.
- **Phases 4–7:** implementation and acceptance work remains as detailed above.

## Operating rules

1. Keep these seven phase numbers permanent.
2. Track tasks as 1.1, 1.2, 2.1, etc.
3. A phase is complete only when all its acceptance criteria pass.
4. Fix failures inside the phase where they occur; do not create a new phase for a fix.
5. Do not merge unfinished work into `main`.
6. Do not start paid Apify runs without explicit approval of the exact cost.
7. Do not automatically send applications or employer messages.
8. Use Render only where hosting is actually needed; the user-facing product remains a native Android app. Do not introduce Vercel.
