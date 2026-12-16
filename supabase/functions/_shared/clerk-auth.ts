import { createRemoteJWKSet, jwtVerify, type JWTPayload } from "npm:jose@6.1.0";

const CLERK_USER_ID = /^user_[A-Za-z0-9]+$/;
const CLERK_SESSION_ID = /^sess_[A-Za-z0-9]+$/;
const MAX_TOKEN_LENGTH = 8192;

export function validateClerkSessionClaims(
  payload: JWTPayload,
  issuer: string,
  allowedParties: readonly string[],
  nowSeconds = Math.floor(Date.now() / 1000),
): { userId: string } {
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
    payload.exp <= nowSeconds ||
    (typeof payload.nbf === "number" && payload.nbf > nowSeconds) ||
    payload.sts === "pending" ||
    payload.role !== "authenticated"
  ) {
    throw new Error("CLERK_SESSION_INVALID");
  }

  return { userId: payload.sub };
}

export async function verifyClerkSession(token: string): Promise<{ userId: string }> {
  if (!token || token.length > MAX_TOKEN_LENGTH || /\s/.test(token)) {
    throw new Error("CLERK_SESSION_INVALID");
  }

  const issuerValue = Deno.env.get("CLERK_JWT_ISSUER")?.trim() ?? "";
  const issuer = issuerValue.replace(/\/$/, "");
  const allowedParties = (Deno.env.get("CLERK_AUTHORIZED_PARTIES") ?? "")
    .split(",")
    .map((value) => value.trim())
    .filter(Boolean);

  if (!issuer.startsWith("https://")) {
    throw new Error("CLERK_AUTH_NOT_CONFIGURED");
  }

  const jwks = createRemoteJWKSet(new URL(`${issuer}/.well-known/jwks.json`));
  const { payload } = await jwtVerify(token, jwks, { issuer, clockTolerance: 0 });
  return validateClerkSessionClaims(payload, issuer, allowedParties);
}
