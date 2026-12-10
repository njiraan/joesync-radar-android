# JoeSync Radar — Android

**Discover. Qualify. Pursue.**

Native Android opportunity-intelligence application. This repository is the new Android client; the existing JS-01 repository remains the reference for current workflows and backend behavior.

## Current status

Phase 1: native foundation and authentication. This commit creates the Android scaffold only. Clerk authentication, Supabase access, discovery, and the final product UI are not implemented yet.

## Stack

- Kotlin and Android built-in Kotlin support
- Jetpack Compose and Material 3
- Android Gradle Plugin 9.5.0
- Gradle 9.6.0
- JDK 17; compile and target SDK 36; minimum SDK 26
- GitHub Actions for lint, tests, and debug APK builds

## Identity

- App name: JoeSync Radar
- Application ID: com.joesync.radar

## Build

Open in Android Studio Rabbit 3 or a compatible release and allow Gradle sync. From a terminal with JDK 17 and Android SDK 37:

    ./gradlew lintDebug testDebugUnitTest assembleDebug

Debug APK: app/build/outputs/apk/debug/app-debug.apk. On Windows use gradlew.bat.

## Branch policy

- main: stable baseline.
- feature/android-foundation: Phase 1 development.

Test development work before merging. Do not merge until the phase acceptance checks pass and the product owner approves.

## Security

Never commit Clerk secret keys, Supabase service-role keys, Apify tokens, Gemini API keys, signing keys, or real user data. Privileged credentials and operations remain on the trusted backend.

See docs/architecture.md and docs/phase-1-checklist.md.
