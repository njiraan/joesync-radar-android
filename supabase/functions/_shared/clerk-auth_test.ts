import { validateClerkSessionClaims } from "./clerk-auth.ts";

const issuer = "https://clerk.example.test";
const now = 2_000_000_000;
const validClaims = {
  sub: "user_123abc",
  sid: "sess_123abc",
  iss: issuer,
  exp: now + 60,
  nbf: now - 60,
  role: "authenticated",
};

function expectInvalid(payload: Record<string, unknown>, allowedParties: string[] = []) {
  let caught: unknown;
  try {
    validateClerkSessionClaims(payload, issuer, allowedParties, now);
  } catch (error) {
    caught = error;
  }
  if (!(caught instanceof Error) || caught.message !== "CLERK_SESSION_INVALID") {
    throw new Error("Expected CLERK_SESSION_INVALID.");
  }
}

Deno.test("accepts a valid authenticated Clerk session", () => {
  const result = validateClerkSessionClaims(validClaims, issuer, [], now);
  if (result.userId !== "user_123abc") throw new Error("Unexpected Clerk user ID.");
});

Deno.test("rejects a non-Clerk subject", () => {
  expectInvalid({ ...validClaims, sub: "someone-else" });
});

Deno.test("rejects a malformed session ID", () => {
  expectInvalid({ ...validClaims, sid: "session_123" });
});

Deno.test("rejects a token from another issuer", () => {
  expectInvalid({ ...validClaims, iss: "https://attacker.example.test" });
});

Deno.test("rejects expired sessions", () => {
  expectInvalid({ ...validClaims, exp: now });
});

Deno.test("rejects sessions that are not active yet", () => {
  expectInvalid({ ...validClaims, nbf: now + 1 });
});

Deno.test("rejects pending Clerk sessions", () => {
  expectInvalid({ ...validClaims, sts: "pending" });
});

Deno.test("rejects tokens without the Supabase authenticated role", () => {
  expectInvalid({ ...validClaims, role: "anon" });
});

Deno.test("rejects an authorized-party claim not on the allowlist", () => {
  expectInvalid({ ...validClaims, azp: "https://untrusted.example.test" }, ["https://app.example.test"]);
});

Deno.test("rejects an authorized-party claim when no allowlist is configured", () => {
  expectInvalid({ ...validClaims, azp: "https://app.example.test" });
});

Deno.test("accepts an authorized-party claim on the allowlist", () => {
  const result = validateClerkSessionClaims(
    { ...validClaims, azp: "https://app.example.test" },
    issuer,
    ["https://app.example.test"],
    now,
  );
  if (result.userId !== "user_123abc") throw new Error("Unexpected Clerk user ID.");
});
