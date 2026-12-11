# JoeSync Radar Android Architecture

## Product shape

JoeSync Radar is a native Android application distributed as an APK. Users do not visit a hosted website to use it. The app uses Supabase cloud services for identity-linked data and trusted server-side operations.

## Current implementation

- Native Android launcher and Jetpack Compose UI.
- Clerk email/password sign-in, sign-up, email verification and sign-out.
- Supabase Kotlin client authenticated with the active Clerk session JWT.
- A workspace dashboard that reads live opportunity, discovery and search-run counts.
- A Supabase Edge Function for first-time Clerk account/workspace provisioning.

## Target boundaries

As features are introduced, keep responsibilities separate:

- Presentation: Compose screens, ViewModels, immutable UI state, and user events.
- Domain: product models, repository contracts, and use cases.
- Data: Supabase repositories, remote data sources, DTOs, and mapping.
- Core: shared authentication, networking, navigation, configuration, and utilities.
- Supabase Edge Functions: trusted operations that require server-side credentials.

Add a layer only when a real feature needs it. Avoid empty packages and speculative abstractions.

## Authentication and workspace access

1. Clerk authenticates the user in the Android app.
2. The Supabase Kotlin client obtains the active Clerk session JWT from the Clerk SDK.
3. Supabase Third-Party Auth validates the Clerk issuer and the JWT role claim.
4. PostgREST applies the existing RLS policies. The private identity helper maps the Clerk subject to the canonical JS-01 app user and workspace membership.
5. If the signed-in identity has no workspace membership, the app calls the `clerk-account-bootstrap` Edge Function.
6. The Edge Function verifies the Clerk JWT against Clerk JWKS, fetches the verified Clerk profile server-side, and calls the existing service-role-only `provision_clerk_account` database RPC.
7. The app retries its membership query and only then loads workspace metrics.

The Edge Function's gateway `verify_jwt` setting is false because the gateway validator accepts Supabase-issued JWTs, while this function receives Clerk-issued JWTs. The function performs its own signature, issuer, session, role, expiry and authorized-party verification. It fails closed if its Clerk configuration is missing.

## Backend trust boundary

The Android application is an untrusted public client. It may hold a Clerk publishable key, Supabase publishable key and non-secret project configuration. It must never contain Clerk secret keys, Supabase service-role keys, Apify tokens, AI provider keys, or signing credentials.

Normal workspace reads and permitted writes use the caller's Clerk JWT and RLS. Privileged account provisioning, discovery execution, provider credentials and AI operations belong behind trusted Supabase Edge Functions or other explicitly approved server-side services.

No Render or Vercel application server is required for the native app. Internet access is required for cloud authentication, workspace data, and remote discovery/AI capabilities.

## Existing product

The existing JS-01 repository remains the reference for current product workflows until each capability is inspected and deliberately migrated. Do not copy its web UI or assume backend contracts without verification.
