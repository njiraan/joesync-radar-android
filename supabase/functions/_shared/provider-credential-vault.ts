function bytes(value: string): Uint8Array<ArrayBuffer> {
  const encoded = new TextEncoder().encode(value);
  const output = new Uint8Array(new ArrayBuffer(encoded.byteLength));
  output.set(encoded);
  return output;
}

function decode(value: string): Uint8Array<ArrayBuffer> {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  const binary = atob(normalized + "=".repeat((4 - normalized.length % 4) % 4));
  const output = new Uint8Array(new ArrayBuffer(binary.length));
  for (let index = 0; index < binary.length; index++) output[index] = binary.charCodeAt(index);
  return output;
}

function encode(value: Uint8Array): string {
  let binary = "";
  for (const byte of value) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

async function derivedKey(root: string, usage: KeyUsage[]): Promise<CryptoKey> {
  if (root.length < 32) throw new Error("CREDENTIAL_VAULT_KEY_TOO_SHORT");
  const hmac = await crypto.subtle.importKey(
    "raw",
    bytes(root),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const raw = await crypto.subtle.sign(
    "HMAC",
    hmac,
    bytes("joesync-js01-workspace-provider-credentials:v1"),
  );
  return await crypto.subtle.importKey("raw", raw, { name: "AES-GCM" }, false, usage);
}

/** Encrypt a provider API key using the versioned workspace credential vault format. */
export async function encryptProviderCredential(value: string, root: string): Promise<string> {
  if (!value || value.length > 4096) throw new Error("PROVIDER_CREDENTIAL_INVALID");
  const iv = new Uint8Array(new ArrayBuffer(12));
  crypto.getRandomValues(iv);
  const key = await derivedKey(root, ["encrypt"]);
  const encrypted = new Uint8Array(await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, tagLength: 128 },
    key,
    bytes(value),
  ));
  return `v1.${encode(iv)}.${encode(encrypted.slice(-16))}.${encode(encrypted.slice(0, -16))}`;
}

/** Decrypt only inside a trusted server-side Edge Function. Never return this value to clients. */
export async function decryptProviderCredential(value: string, root: string): Promise<string> {
  const parts = value.split(".");
  if (parts.length !== 4 || parts[0] !== "v1") throw new Error("PROVIDER_CREDENTIAL_FORMAT_UNSUPPORTED");
  const iv = decode(parts[1]);
  const tag = decode(parts[2]);
  const encrypted = decode(parts[3]);
  if (iv.length !== 12 || tag.length !== 16 || encrypted.length === 0) {
    throw new Error("PROVIDER_CREDENTIAL_FORMAT_UNSUPPORTED");
  }
  const combined = new Uint8Array(new ArrayBuffer(encrypted.length + tag.length));
  combined.set(encrypted);
  combined.set(tag, encrypted.length);
  const key = await derivedKey(root, ["decrypt"]);
  const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv, tagLength: 128 }, key, combined);
  return new TextDecoder().decode(plain);
}


/**
 * Decrypt with the dedicated vault key first. The legacy key is read-only
 * compatibility for credentials encrypted before the dedicated key existed.
 */
export async function decryptProviderCredentialWithLegacyFallback(
  value: string,
  primaryRoot: string,
  legacyRoot?: string,
): Promise<{ plaintext: string; usedLegacyKey: boolean }> {
  try {
    return {
      plaintext: await decryptProviderCredential(value, primaryRoot),
      usedLegacyKey: false,
    };
  } catch (primaryError) {
    if (!legacyRoot || legacyRoot === primaryRoot) throw primaryError;
    return {
      plaintext: await decryptProviderCredential(value, legacyRoot),
      usedLegacyKey: true,
    };
  }
}
