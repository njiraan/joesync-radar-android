# Supabase Edge Functions

## clerk-account-bootstrap

This function creates a canonical JS-01 account and one private workspace for a first-time Clerk user. Existing mapped users with an existing workspace are returned as ready without modifying their data.

### Trust boundary

- The Android app sends its active Clerk session JWT.
- The Supabase gateway JWT check is disabled for this function because it validates Supabase-issued JWTs, not arbitrary Clerk tokens.
- The function verifies the Clerk JWT signature against the configured Clerk JWKS and validates issuer, session, expiry, status and authenticated-role claims.
- If the JWT contains an `azp` claim, the function also checks it against the configured authorized-party allowlist. Clerk documents that native sessions may omit `azp` when no Origin is present.
- The function fetches the user's profile from the Clerk Backend API and only provisions an account after Clerk confirms a verified email.
- The function uses Supabase's server-side service-role key to call the existing, service-role-only `provision_clerk_account` RPC.
- The service-role key and Clerk secret key are never included in the Android application.

### Required Supabase Function secrets

Configure these in the Supabase Dashboard under **Project Settings → Edge Functions → Secrets** (or the Edge Functions secrets page):

- `CLERK_SECRET_KEY`: Clerk Backend API secret key for the same Clerk instance used by the Android app.
- `CLERK_JWT_ISSUER`: exact HTTPS issuer in the Clerk session JWT, without a trailing slash.
- `CLERK_AUTHORIZED_PARTIES`: comma-separated exact `azp` values. Required when the session JWT includes an `azp` claim; recommended for web-origin sessions.

Supabase injects `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` into the Edge Function environment. Do not copy either value into the Android app or commit them to this repository.

### Deploy

Deploy `clerk-account-bootstrap/index.ts` to project `jnoqajstaozegoxuropz` with `verify_jwt=false`. The function performs its own Clerk JWKS verification and fails closed when required secrets are missing.

### Client behavior

After Clerk sign-in, the Android dashboard invokes this idempotent function first. It then verifies that the current Clerk identity can see its own workspace membership under RLS before loading dashboard metrics.

The function does not accept a user ID, email address, workspace ID, or role from the client.
