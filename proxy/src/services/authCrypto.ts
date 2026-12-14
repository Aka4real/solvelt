import { decodeBase58, isValidBase58Address } from "../constants.js";

const PBKDF2_ITERATIONS = 100_000;
const SALT_BYTES = 16;
const HASH_BYTES = 32;

function asPlainBuffer(bytes: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  return copy.buffer;
}

export function bytesToHex(bytes: Uint8Array): string {
  let hex = "";
  for (let i = 0; i < bytes.length; i++) {
    hex += bytes[i].toString(16).padStart(2, "0");
  }
  return hex;
}

export function hexToBytes(hex: string): Uint8Array | null {
  const clean = hex.trim().toLowerCase();
  if (clean.length === 0 || clean.length % 2 !== 0 || !/^[0-9a-f]+$/.test(clean)) {
    return null;
  }
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(clean.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

export function toBase64Url(bytes: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function decodeBase64(input: string): Uint8Array | null {
  const trimmed = input.trim();
  if (!trimmed) return null;
  const normalized = trimmed.replace(/-/g, "+").replace(/_/g, "/");
  const mod = normalized.length % 4;
  const padded = mod === 0 ? normalized : normalized + "=".repeat(4 - mod);
  if (!/^[A-Za-z0-9+/]+={0,2}$/.test(padded)) {
    return null;
  }
  try {
    const raw = atob(padded);
    const out = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) {
      out[i] = raw.charCodeAt(i);
    }
    return out;
  } catch {
    return null;
  }
}

export function constantTimeEqualHex(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export async function sha256Hex(value: string): Promise<string> {
  const encoded = new TextEncoder().encode(value);
  const digest = await crypto.subtle.digest("SHA-256", asPlainBuffer(encoded));
  return bytesToHex(new Uint8Array(digest));
}

export function generateNonceHex(byteLength = 16): string {
  const bytes = crypto.getRandomValues(new Uint8Array(byteLength));
  return bytesToHex(bytes);
}

export function generateUserId(): string {
  return `usr_${crypto.randomUUID().replace(/-/g, "")}`;
}

export async function hashPassword(
  password: string,
  saltHexOverride?: string,
): Promise<{ hashHex: string; saltHex: string }> {
  const saltBytes = saltHexOverride
    ? hexToBytes(saltHexOverride)
    : crypto.getRandomValues(new Uint8Array(SALT_BYTES));
  if (!saltBytes || saltBytes.length !== SALT_BYTES) {
    throw new Error("Invalid password salt");
  }

  const keyMaterial = await crypto.subtle.importKey(
    "raw",
    asPlainBuffer(new TextEncoder().encode(password)),
    "PBKDF2",
    false,
    ["deriveBits"],
  );

  const derived = await crypto.subtle.deriveBits(
    {
      name: "PBKDF2",
      salt: asPlainBuffer(saltBytes),
      iterations: PBKDF2_ITERATIONS,
      hash: "SHA-256",
    },
    keyMaterial,
    HASH_BYTES * 8,
  );

  return {
    hashHex: bytesToHex(new Uint8Array(derived)),
    saltHex: bytesToHex(saltBytes),
  };
}

export async function verifyPassword(
  password: string,
  saltHex: string,
  expectedHashHex: string,
): Promise<boolean> {
  try {
    const { hashHex } = await hashPassword(password, saltHex);
    return constantTimeEqualHex(hashHex, expectedHashHex.toLowerCase());
  } catch {
    return false;
  }
}

export async function generateSessionToken(): Promise<{
  rawToken: string;
  tokenHash: string;
}> {
  const randomBytes = crypto.getRandomValues(new Uint8Array(32));
  const rawToken = `svs_${toBase64Url(randomBytes)}`;
  const tokenHash = await sha256Hex(rawToken);
  return { rawToken, tokenHash };
}

export async function verifySolanaEd25519Signature(
  walletBase58: string,
  signedMessageBase64: string,
  signatureBase64: string,
): Promise<{ ok: boolean; decodedText?: string; reason?: string }> {
  const trimmedWallet = walletBase58.trim();
  if (!isValidBase58Address(trimmedWallet)) {
    return { ok: false, reason: "Invalid Solana wallet address" };
  }
  const pubkeyBytes = decodeBase58(trimmedWallet);
  if (!pubkeyBytes || pubkeyBytes.length !== 32) {
    return { ok: false, reason: "Invalid Solana public key bytes" };
  }

  const messageBytes = decodeBase64(signedMessageBase64);
  if (!messageBytes || messageBytes.length === 0 || messageBytes.length > 8192) {
    return { ok: false, reason: "Invalid signedMessageBase64" };
  }

  const sigBytes = decodeBase64(signatureBase64);
  if (!sigBytes || sigBytes.length !== 64) {
    return { ok: false, reason: "Invalid Ed25519 signatureBase64 (expected 64 bytes)" };
  }

  let decodedText: string;
  try {
    decodedText = new TextDecoder("utf-8", { fatal: true }).decode(messageBytes);
  } catch {
    return { ok: false, reason: "Signed message is not valid UTF-8" };
  }

  try {
    const key = await crypto.subtle.importKey(
      "raw",
      asPlainBuffer(pubkeyBytes),
      { name: "Ed25519" },
      false,
      ["verify"],
    );
    const verified = await crypto.subtle.verify(
      "Ed25519",
      key,
      asPlainBuffer(sigBytes),
      asPlainBuffer(messageBytes),
    );
    if (!verified) {
      return { ok: false, reason: "Ed25519 signature verification failed" };
    }
    return { ok: true, decodedText };
  } catch {
    return { ok: false, reason: "Unable to verify Ed25519 signature" };
  }
}
