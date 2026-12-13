import {
  getPrimarySkrDomain,
  getSkrDomains,
  normalizeSkrName,
  resolveSkrDomain,
} from "@solana-mobile/skr-domain";
import { getSeekerGenesisTokens } from "@solana-mobile/skr-genesis-token";
import { address, createSolanaRpc } from "@solana/kit";
import { isValidBase58Address } from "../constants.js";
import type { Env } from "../types.js";
import { rpcUrlForCluster } from "./solanaRpc.js";

const SKR_FORWARD_TTL_SECONDS = 10 * 60;
const SKR_REVERSE_TTL_SECONDS = 10 * 60;

export class SkrDomainError extends Error {
  constructor(
    public readonly status: number,
    message: string,
  ) {
    super(message);
    this.name = "SkrDomainError";
  }
}

function getMainnetRpc(env: Env) {
  // Both .skr domains and Seeker Genesis Tokens live exclusively on Solana Mainnet.
  return createSolanaRpc(rpcUrlForCluster(env, "mainnet-beta"));
}

/**
 * Resolves [merchantInput] as either a raw Solana Base58 pubkey or a `.skr` domain
 * (Mainnet RPC + 10m KV cache).
 */
export async function resolveMerchantInput(
  env: Env,
  merchantInput: string,
): Promise<{ merchantPubkey: string; skrDomain: string | null }> {
  const trimmed = merchantInput.trim();
  if (!trimmed) {
    throw new SkrDomainError(400, "merchantInput is required");
  }

  if (trimmed.toLowerCase().endsWith(".skr")) {
    let label: string;
    try {
      label = normalizeSkrName(trimmed);
    } catch (err) {
      throw new SkrDomainError(400, err instanceof Error ? err.message : "Invalid .skr domain");
    }

    const fullDomain = `${label}.skr`;
    const cacheKey = `skr:forward:v1:${label}`;
    try {
      const cached = await env.SOLVELT_KV?.get<{ owner: string }>(cacheKey, "json");
      if (cached?.owner && isValidBase58Address(cached.owner)) {
        return { merchantPubkey: cached.owner, skrDomain: fullDomain };
      }
    } catch {
      // Fall through to live Mainnet RPC resolution.
    }

    const rpc = getMainnetRpc(env);
    let resolved: Awaited<ReturnType<typeof resolveSkrDomain>>;
    try {
      resolved = await resolveSkrDomain(rpc, label);
    } catch {
      throw new SkrDomainError(503, `Unable to resolve ${fullDomain} against Mainnet RPC`);
    }

    if (!resolved) {
      throw new SkrDomainError(404, `.skr domain not registered or expired: ${fullDomain}`);
    }

    try {
      await env.SOLVELT_KV?.put(cacheKey, JSON.stringify({ owner: resolved.owner }), {
        expirationTtl: SKR_FORWARD_TTL_SECONDS,
      });
    } catch {
      // KV write failures are non-fatal.
    }

    return { merchantPubkey: resolved.owner, skrDomain: fullDomain };
  }

  if (!isValidBase58Address(trimmed)) {
    throw new SkrDomainError(400, "Invalid merchantInput: provide a Solana pubkey or .skr domain");
  }

  return { merchantPubkey: trimmed, skrDomain: null };
}

/** Reverse-resolves a wallet's primary `.skr` handle (Mainnet RPC, 10m KV cache). Non-fatal -> null. */
export async function getPrimarySkrHandle(env: Env, walletAddr: string): Promise<string | null> {
  const cacheKey = `skr:reverse:v1:${walletAddr}`;
  try {
    const cached = await env.SOLVELT_KV?.get<{ domain: string | null }>(cacheKey, "json");
    if (cached && "domain" in cached) {
      return cached.domain;
    }
  } catch {
    // Ignore cache errors.
  }

  try {
    const rpc = getMainnetRpc(env);
    const owner = address(walletAddr);
    const primary = await getPrimarySkrDomain(rpc, owner);
    const domain = primary ?? (await getSkrDomains(rpc, owner))[0] ?? null;

    try {
      await env.SOLVELT_KV?.put(cacheKey, JSON.stringify({ domain }), {
        expirationTtl: SKR_REVERSE_TTL_SECONDS,
      });
    } catch {
      // Non-fatal.
    }
    return domain;
  } catch {
    return null;
  }
}

/** Read-only Seeker Genesis Token check (Mainnet RPC, NO KV write lock). */
export async function checkWalletSgt(
  env: Env,
  walletAddr: string,
): Promise<{ hasSgt: boolean; mintCount: number }> {
  const rpc = getMainnetRpc(env);
  const tokens = await getSeekerGenesisTokens(rpc, address(walletAddr));
  return {
    hasSgt: tokens.length > 0,
    mintCount: tokens.length,
  };
}
