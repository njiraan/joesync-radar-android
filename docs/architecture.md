# JoeSync Radar Android Architecture

## Current implementation

The first iteration is intentionally small: one Android application module, one launcher activity, and a Compose entry screen. This keeps the foundation easy to inspect and validate.

## Target boundaries

As features are introduced, keep responsibilities separate:

- Presentation: Compose screens, ViewModels, immutable UI state, and user events.
- Domain: product models, repository contracts, and use cases.
- Data: repository implementations, remote data sources, DTOs, and mapping.
- Core: shared authentication, networking, navigation, configuration, and utilities.

Add a layer only when a real feature needs it. Avoid empty packages and speculative abstractions.

## Backend trust boundary

The Android application is an untrusted public client. It may hold a Clerk publishable key and non-secret project configuration. It must never contain Clerk secret keys, Supabase service-role keys, Apify tokens, Gemini API keys, or signing credentials.

The app will authenticate users with Clerk. Supabase access will be authorized using the user's verified identity and existing Row Level Security policies. Privileged discovery and AI operations belong behind trusted backend functions.

## Existing product

The existing JS-01 repository remains the reference for current product workflows until each capability is inspected and deliberately migrated. Do not copy its web UI or assume backend contracts without verification.
