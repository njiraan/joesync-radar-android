import { decryptProviderCredential, decryptProviderCredentialWithLegacyFallback, encryptProviderCredential } from "./provider-credential-vault.ts";

const ROOT = "test-only-credential-vault-key-material-32-bytes-minimum";

Deno.test("provider credential vault round-trips a secret without exposing plaintext in ciphertext", async () => {
  const secret = "provider-test-secret-123456";
  const encrypted = await encryptProviderCredential(secret, ROOT);
  if (encrypted.startsWith("v1.") !== true) throw new Error("Version marker missing");
  if (encrypted.includes(secret)) throw new Error("Plaintext leaked into ciphertext");
  const decrypted = await decryptProviderCredential(encrypted, ROOT);
  if (decrypted !== secret) throw new Error("Credential round-trip mismatch");
});

Deno.test("provider credential vault uses a fresh nonce for each encryption", async () => {
  const first = await encryptProviderCredential("same-secret", ROOT);
  const second = await encryptProviderCredential("same-secret", ROOT);
  if (first === second) throw new Error("Ciphertext unexpectedly repeated");
});

Deno.test("provider credential vault rejects a different root key", async () => {
  const encrypted = await encryptProviderCredential("secret", ROOT);
  let rejected = false;
  try {
    await decryptProviderCredential(encrypted, "another-test-only-vault-key-material-32-bytes");
  } catch {
    rejected = true;
  }
  if (!rejected) throw new Error("Wrong root key was accepted");
});

Deno.test("provider credential vault rejects malformed ciphertext", async () => {
  let rejected = false;
  try {
    await decryptProviderCredential("not-a-vault-value", ROOT);
  } catch {
    rejected = true;
  }
  if (!rejected) throw new Error("Malformed ciphertext was accepted");
});

Deno.test("provider credential vault rejects short root keys", async () => {
  let rejected = false;
  try {
    await encryptProviderCredential("secret", "too-short");
  } catch {
    rejected = true;
  }
  if (!rejected) throw new Error("Short root key was accepted");
});


Deno.test("legacy provider credentials decrypt with the legacy key and report migration", async () => {
  const legacyRoot = "legacy-test-only-service-role-key-material-32-bytes";
  const dedicatedRoot = "dedicated-test-only-vault-key-material-32-bytes";
  const encrypted = await encryptProviderCredential("legacy-secret", legacyRoot);
  const result = await decryptProviderCredentialWithLegacyFallback(encrypted, dedicatedRoot, legacyRoot);
  if (result.plaintext !== "legacy-secret" || !result.usedLegacyKey) {
    throw new Error("Legacy credential was not identified for migration");
  }
});

Deno.test("provider credentials prefer the dedicated key without using legacy fallback", async () => {
  const dedicatedRoot = "dedicated-test-only-vault-key-material-32-bytes";
  const legacyRoot = "legacy-test-only-service-role-key-material-32-bytes";
  const encrypted = await encryptProviderCredential("new-secret", dedicatedRoot);
  const result = await decryptProviderCredentialWithLegacyFallback(encrypted, dedicatedRoot, legacyRoot);
  if (result.plaintext !== "new-secret" || result.usedLegacyKey) {
    throw new Error("Dedicated vault key was not preferred");
  }
});
