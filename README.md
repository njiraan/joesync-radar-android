# JoeSync Radar — Android

**Discover. Qualify. Pursue.**

Native Android opportunity-intelligence application. Users install and open the APK; they do not visit a hosted website. The existing JS-01 repository remains the reference for product workflows and backend behavior while capabilities are migrated.

## Current status

Phase 1 is in progress. The native Kotlin/Compose app includes Clerk sign-in/sign-up/email verification, a Clerk-session-backed Supabase client, first-time workspace bootstrap through a Supabase Edge Function, and a live workspace metrics dashboard. Remaining acceptance work includes CI/build verification, real-device authentication, live RLS authorization, and multi-account isolation tests.

## Stack

- Kotlin and Jetpack Compose with Material 3
- Android Gradle Plugin 9.5.0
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

Open the project in a compatible Android Studio release and allow Gradle sync. Install Android SDK Platform 37 and Build Tools 36.0.0, with JDK 17:

    ./gradlew lintDebug testDebugUnitTest assembleDebug

Debug APK: app/build/outputs/apk/debug/app-debug.apk. On Windows use gradlew.bat.

## Branch policy

- main: stable baseline.
- feature/android-foundation: Phase 1 development.

Test development work before merging. Do not merge until the phase acceptance checks pass and the product owner approves.

See docs/architecture.md, docs/phase-1-checklist.md, and supabase/functions/README.md.
