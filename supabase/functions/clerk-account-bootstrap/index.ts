import { createClient } from "npm:@supabase/supabase-js@2";
import { createRemoteJWKSet, jwtVerify } from "npm:jose@6.1.0";

const CLERK_USER_ID = /^user_[A-Za-z0-9]+$/;
const CLERK_SESSION_ID = /^sess_[A-Za-z0-9]+$/;
const MAX_TOKEN_LENGTH = 8192;

type ClerkProfile = {
  id: string;
  email: string | null;
  emailVerified: boolean;
  displayName: string;
};

function json(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": "no-store",
    },
  });
}

function normalizedEmail(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const email = value.trim().toLowerCase();
  return email.length > 0 && email.length <= 320 ? email : null;
}

function parseClerkProfile(value: unknown, expectedId: string): ClerkProfile {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new Error("CLERK_PROFILE_INVALID");
  }

  const profile = value as Record<string, unknown>;
  if (profile.id !== expectedId || !CLERK_USER_ID.test(expectedId)) {
    throw new Error("CLERK_PROFILE_INVALID");
  }

  const addresses = Array.isArray(profile.email_addresses)
    ? profile.email_addresses.filter(
        (item): item is Record<string, unknown> =>
          Boolean(item) && typeof item === "object" && !Array.isArray(item),
      )
    : [];

  const verified = addresses
    .filter((item) =>
      Boolean(item.verification) &&
      typeof item.verification === "object" &&
      (item.verification as Record<string, unknown>).status === "verified"
    )
    .map((item) => normalizedEmail(item.email_address))
    .filter((email): email is string => Boolean(email));

  const primaryId = typeof profile.primary_email_address_id === "string"
    ? profile.primary_email_address_id
    : null;
  const primary = addresses.find((item) => item.id === primaryId);
  const primaryVerified = primary &&
      Boolean(primary.verification) &&
      typeof primary.verification === "object" &&
      (primary.verification as Record<string, unknown>).status === "verified"
    ? normalizedEmail(primary.email_address)
    : null;
  const email = primaryVerified ?? verified[0] ?? null;

  const firstName = typeof profile.first_name === "string" ? profile.first_name.trim() : "";
  const lastName = typeof profile.last_name === "string" ? profile.last_name.trim() : "";
  const username = typeof profile.username === "string" ? profile.username.trim() : "";
  const displayName = [firstName, lastName].filter(Boolean).join(" ") ||
    username ||
    email?.split("@")[0] ||
    "Member";

  return {
    id: expectedId,
    email,
    emailVerified: email !== null,
    displayName: displayName.slice(0, 60),
  };
}

async function verifyClerkSession(token: string): Promise<{ userId: string }> {
  const issuer = Deno.env.get("CLERK_JWT_ISSUER")?.trim().replace(/\/$/, "");
  const allowedParties = (Deno.env.get("CLERK_AUTHORIZED_PARTIES") ?? "")
    .split(",")
    .map((value) => value.trim())
    .filter(Boolean);

  if (!issuer || !issuer.startsWith("https://")) {
    throw new Error("CLERK_AUTH_NOT_CONFIGURED");
  }

  const jwks = createRemoteJWKSet(new URL(`${issuer}/.well-known/jwks.json`));
  const { payload } = await jwtVerify(token, jwks, {
    issuer,
    clockTolerance: 0,
  });

  const now = Math.floor(Date.now() / 1000);
  if (
    typeof payload.sub !== "string" ||
    !CLERK_USER_ID.test(payload.sub) ||
    typeof payload.sid !== "string" ||
    !CLERK_SESSION_ID.test(payload.sid) ||
    payload.iss !== issuer ||
    (payload.azp !== undefined &&
      (typeof payload.azp !== "string" ||
        allowedParties.length === 0 ||
        !allowedParties.includes(payload.azp))) ||
    typeof payload.exp !== "number" ||
    payload.exp <= now ||
    (typeof payload.nbf === "number" && payload.nbf > now) ||
    payload.sts === "pending" ||
    payload.role !== "authenticated"
  ) {
    throw new Error("CLERK_SESSION_INVALID");
  }

  return { userId: payload.sub };
}

async function fetchVerifiedClerkProfile(userId: string): Promise<ClerkProfile> {
  const secretKey = Deno.env.get("CLERK_SECRET_KEY");
  if (!secretKey) throw new Error("CLERK_SERVER_NOT_CONFIGURED");

  const response = await fetch(
    `https://api.clerk.com/v1/users/${encodeURIComponent(userId)}`,
    {
      headers: {
        Authorization: `Bearer ${secretKey}`,
        Accept: "application/json",
      },
      signal: AbortSignal.timeout(5000),
    },
  );

  if (!response.ok) throw new Error("CLERK_PROFILE_UNAVAILABLE");
  return parseClerkProfile(await response.json(), userId);
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") {
    return json({ error: "Method not allowed." }, 405);
  }

  const authorization = request.headers.get("Authorization") ?? "";
  const match = /^Bearer ([^\s]+)$/.exec(authorization);
  if (!match || match[1].length > MAX_TOKEN_LENGTH) {
    return json({ error: "A valid Clerk session is required.", code: "CLERK_SESSION_REQUIRED" }, 401);
  }

  try {
    const { userId } = await verifyClerkSession(match[1]);

    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!supabaseUrl || !serviceRoleKey) {
      return json({ error: "Account provisioning is not configured.", code: "SUPABASE_SERVER_NOT_CONFIGURED" }, 503);
    }

    const admin = createClient(supabaseUrl, serviceRoleKey, {
      auth: {
        persistSession: false,
        autoRefreshToken: false,
        detectSessionInUrl: false,
      },
    });

    const { data: existing, error: lookupError } = await admin
      .from("app_users")
      .select("id")
      .eq("clerk_user_id", userId)
      .maybeSingle();

    if (lookupError) {
      return json({ error: "Unable to resolve this account.", code: "ACCOUNT_LOOKUP_FAILED" }, 503);
    }

    if (existing?.id) {
      const { data: membership, error: membershipError } = await admin
        .from("workspace_members")
        .select("workspace_id, role")
        .eq("user_id", existing.id)
        .maybeSingle();

      if (membershipError) {
        return json({ error: "Unable to verify workspace membership.", code: "WORKSPACE_LOOKUP_FAILED" }, 503);
      }

      if (membership?.workspace_id) {
        return json({ ready: true, accountCreated: false, workspaceCreated: false });
      }
    }

    const profile = await fetchVerifiedClerkProfile(userId);
    if (!profile.emailVerified || !profile.email) {
      return json({
        error: "Verify an email address with Clerk before creating your workspace.",
        code: "CLERK_EMAIL_VERIFICATION_REQUIRED",
      }, 403);
    }

    const { data, error } = await admin.rpc("provision_clerk_account", {
      p_clerk_user_id: profile.id,
      p_email: profile.email,
      p_email_verified: profile.emailVerified,
      p_display_name: profile.displayName,
    });

    if (error) {
      const detail = typeof error.message === "string" ? error.message : "";
      if (detail.includes("legacy_account_link_required")) {
        return json({
          error: "An existing JS-01 account uses this email. Secure account linking is required.",
          code: "CLERK_LEGACY_LINK_REQUIRED",
        }, 409);
      }
      if (detail.includes("verified_email_already_in_use") || error.code === "23505") {
        return json({
          error: "This verified email is already linked to another account.",
          code: "CLERK_EMAIL_ALREADY_IN_USE",
        }, 409);
      }
      if (detail.includes("verified_email_required")) {
        return json({
          error: "Verify an email address with Clerk before creating your workspace.",
          code: "CLERK_EMAIL_VERIFICATION_REQUIRED",
        }, 403);
      }
      return json({
        error: "Unable to create your private workspace. Please retry.",
        code: "CLERK_ACCOUNT_PROVISIONING_FAILED",
      }, 503);
    }

    const row = Array.isArray(data) ? data[0] : data;
    if (!row || typeof row.app_user_id !== "string" || typeof row.workspace_id !== "string") {
      return json({
        error: "The workspace setup response was invalid.",
        code: "CLERK_ACCOUNT_PROVISIONING_INVALID",
      }, 503);
    }

    return json({
      ready: true,
      accountCreated: row.account_created === true,
      workspaceCreated: true,
    });
  } catch (error) {
    const code = error instanceof Error ? error.message : "CLERK_SESSION_INVALID";
    if (code === "CLERK_AUTH_NOT_CONFIGURED" || code === "CLERK_SERVER_NOT_CONFIGURED") {
      return json({ error: "Clerk account provisioning is not configured.", code }, 503);
    }
    if (code === "CLERK_PROFILE_UNAVAILABLE") {
      return json({ error: "Unable to verify your Clerk profile. Please retry.", code }, 503);
    }
    return json({ error: "The Clerk session is invalid or expired.", code: "CLERK_SESSION_INVALID" }, 401);
  }
});
