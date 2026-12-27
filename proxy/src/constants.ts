import type { AttributionLink, Cluster } from "./types.js";

export const USDC_MINT_MAINNET = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
export const USDC_MINT_DEVNET = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU";
export const SOL_MINT = "So11111111111111111111111111111111111111112";

export const SYSTEM_PROGRAM_ID = "11111111111111111111111111111111";
export const TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
export const ASSOCIATED_TOKEN_PROGRAM_ID = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL";
export const MEMO_PROGRAM_ID = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr";

export interface RegulatedStablecoinIssuer {
  symbol: string;
  name: string;
  coinId: string;
  issuerId: string;
  issuerName: string;
}

/**
 * Canonical exact-mint registry of regulated Solana Mainnet stablecoin issuers.
 * Always match strictly by exact canonical mint address — never by symbol.
 */
export const REGULATED_STABLECOIN_ISSUERS: Readonly<Record<string, RegulatedStablecoinIssuer>> = {
  [USDC_MINT_MAINNET]: {
    symbol: "USDC",
    name: "USD Coin",
    coinId: "usd-coin",
    issuerId: "circle",
    issuerName: "Circle Internet Financial",
  },
  Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB: {
    symbol: "USDT",
    name: "Tether",
    coinId: "tether",
    issuerId: "tether",
    issuerName: "Tether",
  },
  "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo": {
    symbol: "PYUSD",
    name: "PayPal USD",
    coinId: "paypal-usd",
    issuerId: "paxos",
    issuerName: "Paxos Trust Company",
  },
  HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr: {
    symbol: "EURC",
    name: "EURC",
    coinId: "euro-coin",
    issuerId: "circle",
    issuerName: "Circle Internet Financial",
  },
  USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA: {
    symbol: "USDS",
    name: "USDS",
    coinId: "usds",
    issuerId: "sky",
    issuerName: "Sky Protocol",
  },
  "9zNQRsGLjNKwCUU5Gq5LR8beUCPzQMVMqKAi3SSZh54u": {
    symbol: "FDUSD",
    name: "First Digital USD",
    coinId: "first-digital-usd",
    issuerId: "first-digital",
    issuerName: "First Digital",
  },
};

export function getRegulatedStablecoinIssuer(mint: string): RegulatedStablecoinIssuer | null {
  if (!mint) return null;
  return Object.prototype.hasOwnProperty.call(REGULATED_STABLECOIN_ISSUERS, mint)
    ? REGULATED_STABLECOIN_ISSUERS[mint]
    : null;
}

export const USDC_DECIMALS = 6;
export const SOL_DECIMALS = 9;

export const DEFAULT_FIAT_CURRENCIES = ["ngn", "usd", "eur", "gbp", "php", "myr"] as const;

export const ATTRIBUTION = {
  coingecko: {
    provider: "coingecko",
    text: "Price data by CoinGecko",
    url: "https://www.coingecko.com/?utm_source=solvelt&utm_medium=referral",
  } satisfies AttributionLink,
  geckoterminal: {
    provider: "geckoterminal",
    text: "On-chain data provided by GeckoTerminal",
    url: "https://www.geckoterminal.com/?utm_source=solvelt&utm_medium=referral",
  } satisfies AttributionLink,
} as const;

export function usdcMintForCluster(cluster: Cluster): string {
  return cluster === "mainnet-beta" ? USDC_MINT_MAINNET : USDC_MINT_DEVNET;
}

export function resolveCluster(raw?: string | null, fallback?: string): Cluster {
  const candidate = (raw ?? fallback ?? "devnet").trim().toLowerCase();
  if (candidate === "mainnet" || candidate === "mainnet-beta") {
    return "mainnet-beta";
  }
  return "devnet";
}

export function explorerTxUrl(signature: string, cluster: Cluster): string {
  return cluster === "mainnet-beta"
    ? `https://explorer.solana.com/tx/${signature}`
    : `https://explorer.solana.com/tx/${signature}?cluster=devnet`;
}

export function sanitizeFiatCurrencies(raw?: string | null): string[] {
  if (!raw || !raw.trim()) {
    return [...DEFAULT_FIAT_CURRENCIES];
  }
  const seen = new Set<string>();
  for (const part of raw.split(",")) {
    const code = part.trim().toLowerCase();
    if (/^[a-z]{2,5}$/.test(code) && !seen.has(code)) {
      seen.add(code);
      if (seen.size >= 12) break;
    }
  }
  return seen.size > 0 ? Array.from(seen) : [...DEFAULT_FIAT_CURRENCIES];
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
  msg = msg.replace(/([?&]api[-_]?key=)[^&\s]+/gi, "$1[REDACTED]");
  msg = msg.replace(/\bCG-[A-Za-z0-9_-]{12,}/g, "[REDACTED]");
  return msg;
}
