# JoeSync Radar — Android

**Discover. Qualify. Pursue.**

Native Android opportunity-intelligence application. This repository is the native Android client; the existing JS-01 repository remains the reference for current workflows and backend behavior.

## Current status

Phase 1 is in progress. The native Kotlin/Compose scaffold, Clerk authentication flow, and Clerk-session-backed Supabase Data API client have been implemented. The remaining acceptance work is CI/build verification, live authentication and database authorization tests, and user/workspace isolation checks.

## Stack

- Kotlin and Jetpack Compose with Material 3
- Android Gradle Plugin 9.5.0
- Gradle 9.6.0
- JDK 17; compile SDK 37, target SDK 36, minimum SDK 26
- Clerk Android API SDK
- Supabase Kotlin client with PostgREST
- GitHub Actions for lint, tests, and debug APK builds

## Identity

- App name: JoeSync Radar
- Application ID: com.joesync.radar
- Clerk owns user authentication.
- Supabase receives the active Clerk session JWT for Data API authorization.
- Only publishable/client configuration belongs in the Android app. Secret keys and privileged operations remain server-side.

## Build

Open the project in a compatible Android Studio release and allow Gradle sync. Install Android SDK Platform 37 and Build Tools 36.0.0, with JDK 17:

    ./gradlew lintDebug testDebugUnitTest assembleDebug

Debug APK: app/build/outputs/apk/debug/app-debug.apk. On Windows use gradlew.bat.

## Branch policy

- main: stable baseline.
- feature/android-foundation: Phase 1 development.

Test development work before merging. Do not merge until the phase acceptance checks pass and the product owner approves.

## Security

Never commit Clerk secret keys, Supabase service-role keys, Apify tokens, Gemini API keys, signing keys, or real user data. Privileged credentials and operations remain on the trusted backend.

See docs/architecture.md and docs/phase-1-checklist.md.
