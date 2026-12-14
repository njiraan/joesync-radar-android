# JoeSync Radar — Android

**Discover. Qualify. Pursue.**

Native Android opportunity-intelligence application. Users install and open the APK; they do not visit a hosted website. The existing JS-01 repository remains the reference for product workflows and backend behavior while capabilities are migrated.

## Product experience

The signed-in home screen is a conversational AI job-search assistant. Users describe the work they want, the assistant clarifies missing details, creates a structured search plan, and checks discovery-source readiness. Paid discovery requires a separate, explicit cost approval and execution action. Users save opportunities, review application drafts, send applications manually, and track outcomes themselves.

Initial discovery sources include X, LinkedIn, Reddit, Facebook, Instagram, Indeed, Glassdoor, Upwork and PANIX Remote. The source registry determines actual readiness; a source is never presented as working merely because it is listed.

See [docs/product-experience.md](docs/product-experience.md) for the product workflow and [docs/MASTER-ROADMAP.md](docs/MASTER-ROADMAP.md) for the permanent seven-phase roadmap and acceptance criteria.

## Current implementation

- Clerk sign-in/sign-up/email verification and session handling.
- Supabase Kotlin client authenticated with the active Clerk session JWT.
- First-time workspace provisioning through the existing Supabase Edge Function.
- Chat-first Compose home screen connected to the deployed `job-assistant` function.
- Structured search-session creation and read-only source preparation through `job-discovery`.
- Source readiness cards with blockers and maximum run-cost information.
- Existing workspace overview, discovery-source registry and query library retained as supporting tools.

The current chat flow does not yet execute paid actor runs or display collected job results. The separate approval, execution, collection, saved-job and application-tracking screens remain subsequent milestones. Android lint, unit tests, instrumentation-test compilation and debug APK assembly pass in CI; real-device authentication, token refresh and multi-user RLS isolation still require end-to-end verification.

## Stack

- Kotlin and Jetpack Compose with Material 3
- Android Gradle Plugin 9.4.0
- Gradle 9.6.0
- JDK 17; compile SDK 37, target SDK 36, minimum SDK 26
- Clerk Android API SDK
- Supabase Kotlin client: PostgREST and Edge Functions
- Supabase Database, Row Level Security, and Edge Functions
- GitHub Actions for lint, tests, and debug APK builds

## Architecture

- The APK is the user-facing application.
- Clerk owns authentication.
- Supabase receives the active Clerk session JWT for Data API authorization.
- RLS scopes normal data access to the authenticated workspace.
- Supabase Edge Functions handle trusted operations that require server-side credentials.
- No Render or Vercel application server is required for the native app.
- Internet access is required for cloud authentication, workspace data, discovery providers and AI services.

## Identity and security

- App name: JoeSync Radar
- Application ID: com.joesync.radar
- Only publishable/client configuration belongs in the APK.
- Clerk secret keys, Supabase service-role keys, Apify tokens, AI provider keys and signing credentials remain server-side.
- The `clerk-account-bootstrap` Edge Function verifies Clerk session tokens and calls the existing service-role-only account provisioning RPC. See `supabase/functions/README.md`.

## Build

Open the project in a compatible Android Studio release and allow Gradle sync. Install Android SDK Platform 37 and Build Tools 36.0.0 (the CI workflow also provisions the matching API 37 build tools), with JDK 17:

    ./gradlew lintDebug testDebugUnitTest assembleDebug

Debug APK: app/build/outputs/apk/debug/app-debug.apk. On Windows use gradlew.bat.

## Branch policy

- `main`: stable baseline; do not merge unfinished work.
- `feature/chat-first-job-assistant`: current development branch.

The project has seven permanent delivery phases. Track subtasks within a phase rather than creating new phase numbers. See [docs/MASTER-ROADMAP.md](docs/MASTER-ROADMAP.md) for the single source of truth and acceptance criteria.

Test development work before merging. Do not merge until the relevant phase acceptance checks pass and the product owner approves.

See docs/architecture.md, docs/phase-1-checklist.md, and supabase/functions/README.md.
