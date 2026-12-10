# Phase 1 — Native Foundation and Authentication

## Scaffold
- [x] Create a separate private Android repository.
- [x] Create the development branch.
- [x] Add Kotlin and Compose application scaffold.
- [x] Add Gradle wrapper and CI workflow.
- [ ] Run a clean Gradle build and lint in CI.
- [ ] Install and launch the debug APK on a physical Android device.

## Authentication
- [ ] Inspect the existing Clerk application and Android SDK requirements.
- [ ] Confirm the intended Clerk application and redirect configuration.
- [ ] Integrate native Clerk authentication UI and session handling.
- [ ] Verify sign-up, sign-in, sign-out, and session persistence.
- [ ] Never put Clerk secret credentials in the Android application.

## Supabase access
- [ ] Inspect the existing Supabase project, auth integration, and RLS policies.
- [ ] Define the trusted Clerk-to-Supabase token flow.
- [ ] Verify authenticated requests and user/workspace isolation.
- [ ] Test denied access to another user's records.

## Phase 1 acceptance

Phase 1 is complete only when the app builds, installs, launches, authenticates, preserves sessions, logs out correctly, and can access only the authenticated user's permitted Supabase data. Do not merge into main until the checks pass and the product owner approves.
