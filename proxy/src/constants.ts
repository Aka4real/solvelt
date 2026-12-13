import type { AttributionLink, Cluster } from "./types.js";

export const USDC_MINT_MAINNET = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
export const USDC_MINT_DEVNET = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU";
export const SOL_MINT = "So11111111111111111111111111111111111111112";
export const USDC_DECIMALS = 6;
export const SOL_DECIMALS = 9;

export const SUPPORTED_FIAT_CURRENCIES = ["ngn", "usd", "eur", "gbp"] as const;
export type SupportedFiat = (typeof SUPPORTED_FIAT_CURRENCIES)[number];

export const ATTRIBUTION = {
  coingecko: {
    provider: "coingecko",
    text: "Price data by CoinGecko",
    url: "https://www.coingecko.com/",
  } satisfies AttributionLink,
  geckoterminal: {
    provider: "geckoterminal",
    text: "On-chain data provided by GeckoTerminal",
    url: "https://www.geckoterminal.com/",
  } satisfies AttributionLink,
} as const;

export function usdcMintForCluster(cluster: Cluster): string {
  return cluster === "mainnet" ? USDC_MINT_MAINNET : USDC_MINT_DEVNET;
}

export function resolveCluster(raw?: string | null, fallback?: string): Cluster {
  const candidate = (raw ?? fallback ?? "devnet").trim().toLowerCase();
  if (candidate === "mainnet" || candidate === "mainnet-beta") {
    return "mainnet";
  }
  return "devnet";
}

const BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
const BASE58_MAP = new Map<string, number>(
  Array.from(BASE58_ALPHABET).map((ch, idx) => [ch, idx]),
);

export function decodeBase58(input: string): Uint8Array | null {
  if (!input || input.length > 128) return null;
  let zeros = 0;
  while (zeros < input.length && input[zeros] === "1") {
    zeros++;
  }
  const bytes: number[] = [];
  for (let i = zeros; i < input.length; i++) {
    const val = BASE58_MAP.get(input[i]);
    if (val === undefined) return null;
    let carry = val;
    for (let j = 0; j < bytes.length; j++) {
      carry += bytes[j] * 58;
      bytes[j] = carry & 0xff;
      carry >>= 8;
    }
    while (carry > 0) {
      bytes.push(carry & 0xff);
      carry >>= 8;
    }
  }
  const out = new Uint8Array(zeros + bytes.length);
  for (let i = 0; i < bytes.length; i++) {
    out[out.length - 1 - i] = bytes[i];
  }
  return out;
}

export function isValidBase58Address(value: string): boolean {
  const decoded = decodeBase58(value);
  return decoded !== null && decoded.length === 32;
}

export function isValidBase58Signature(value: string): boolean {
  const decoded = decodeBase58(value);
  return decoded !== null && decoded.length === 64;
}

export function normalizeSha256Fingerprint(raw?: string): string | null {
  if (!raw) return null;
  const cleaned = raw.trim().toUpperCase().replace(/[^0-9A-F]/g, "");
  if (cleaned.length !== 64) return null;
  return cleaned.match(/.{2}/g)?.join(":") ?? null;
}

export function redactErrorMessage(err: unknown, secrets: Array<string | undefined>): string {
  let msg = err instanceof Error ? err.message : String(err ?? "Unknown upstream error");
  for (const secret of secrets) {
    if (secret && secret.length >= 6) {
      msg = msg.split(secret).join("[REDACTED]");
    }
  }
  // Redact any embedded URL query keys or CG keys just in case.
  msg = msg.replace(/([?&]api[-_]?key=)[^&\s]+/gi, "$1[REDACTED]");
  msg = msg.replace(/\bCG-[A-Za-z0-9_-]{12,}/g, "[REDACTED]");
  return msg;
}
