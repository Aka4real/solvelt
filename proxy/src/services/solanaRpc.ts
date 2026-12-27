import { redactErrorMessage, usdcMintForCluster } from "../constants.js";
import type { Cluster, Env } from "../types.js";

const DEFAULT_MAINNET_RPC = "https://api.mainnet-beta.solana.com";
const DEFAULT_DEVNET_RPC = "https://api.devnet.solana.com";
const FALLBACK_DEVNET_RPCS = [
  "https://devnet.rpcpool.com",
  "https://solana-devnet.api.onfinality.io/public",
];

export const ALLOWED_RPC_METHODS = new Set<string>([
  "getLatestBlockhash",
  "sendTransaction",
  "getSignatureStatuses",
  "getTransaction",
  "getTokenAccountsByOwner",
  "getBalance",
  "getAccountInfo",
  "simulateTransaction",
  "getSlot",
  "getBlockHeight",
  "isBlockhashValid",
]);

export function rpcUrlsForCluster(env: Env, cluster: Cluster): string[] {
  if (cluster === "mainnet-beta") {
    return [env.SOLANA_MAINNET_RPC_URL?.trim() || DEFAULT_MAINNET_RPC];
  }
  const configured = env.SOLANA_DEVNET_RPC_URL?.trim();
  if (configured) {
    return [configured];
  }
  return [DEFAULT_DEVNET_RPC, ...FALLBACK_DEVNET_RPCS];
}

export function rpcUrlForCluster(env: Env, cluster: Cluster): string {
  return rpcUrlsForCluster(env, cluster)[0];
}

export interface JsonRpcRequest {
  jsonrpc?: string;
  id?: string | number | null;
  method?: string;
  params?: unknown;
}

export interface JsonRpcResponse<T = unknown> {
  jsonrpc: string;
  id: string | number | null;
  result?: T;
  error?: { code: number; message: string; data?: unknown };
}

export interface ParsedTokenBalanceEntry {
  accountIndex?: number;
  mint?: string;
  owner?: string;
  uiTokenAmount?: {
    amount?: string;
    decimals?: number;
  };
}

export interface SignatureForAddressInfo {
  signature: string;
  slot?: number;
  err?: unknown;
  memo?: string | null;
  blockTime?: number | null;
  confirmationStatus?: string | null;
}

export interface ParsedSolanaTransaction {
  slot?: number;
  blockTime?: number | null;
  meta?: {
    err?: unknown;
    preBalances?: Array<number | string>;
    postBalances?: Array<number | string>;
    preTokenBalances?: ParsedTokenBalanceEntry[] | null;
    postTokenBalances?: ParsedTokenBalanceEntry[] | null;
    loadedAddresses?: {
      writable?: string[];
      readonly?: string[];
    };
  } | null;
  transaction?: {
    message?: {
      accountKeys?: Array<string | { pubkey?: string }>;
    };
  };
}

async function executeRpcFetch(
  env: Env,
  cluster: Cluster,
  serializedBody: string,
  reqId: string | number | null,
): Promise<{ status: number; body: unknown }> {
  const rpcUrls = rpcUrlsForCluster(env, cluster);
  const secrets = [env.SOLANA_MAINNET_RPC_URL, env.SOLANA_DEVNET_RPC_URL];

  for (let i = 0; i < rpcUrls.length; i++) {
    const rpcUrl = rpcUrls[i];
    const hasFallback = i < rpcUrls.length - 1;
    try {
      const res = await fetch(rpcUrl, {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "application/json" },
        body: serializedBody,
      });
      const text = await res.text();
      let parsed: JsonRpcResponse | null = null;
      try {
        parsed = JSON.parse(text) as JsonRpcResponse;
      } catch {
        parsed = null;
      }

      const isTransientOrBlocked =
        res.status === 403 ||
        res.status === 429 ||
        res.status >= 500 ||
        parsed?.error?.code === 403;

      if (isTransientOrBlocked && hasFallback) {
        continue;
      }

      if (parsed !== null) {
        return { status: res.status, body: parsed };
      }

      return {
        status: res.ok ? 502 : res.status,
        body: {
          jsonrpc: "2.0",
          id: reqId,
          error: {
            code: -32000,
            message: redactErrorMessage(`Upstream RPC HTTP ${res.status}`, secrets),
          },
        },
      };
    } catch (err) {
      if (hasFallback) {
        continue;
      }
      return {
        status: 502,
        body: {
          jsonrpc: "2.0",
          id: reqId,
          error: {
            code: -32000,
            message: redactErrorMessage(err, secrets),
          },
        },
      };
    }
  }

  return {
    status: 502,
    body: {
      jsonrpc: "2.0",
      id: reqId,
      error: { code: -32000, message: "No RPC upstream available" },
    },
  };
}

export async function forwardRpcCall(
  env: Env,
  cluster: Cluster,
  payload: unknown,
): Promise<{ status: number; body: unknown }> {
  if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
    return {
      status: 400,
      body: {
        jsonrpc: "2.0",
        id: null,
        error: { code: -32600, message: "Invalid JSON-RPC request object" },
      },
    };
  }

  const req = payload as JsonRpcRequest;
  if (typeof req.method !== "string" || !req.method) {
    return {
      status: 400,
      body: {
        jsonrpc: "2.0",
        id: req.id ?? null,
        error: { code: -32600, message: "Missing RPC method" },
      },
    };
  }

  if (!ALLOWED_RPC_METHODS.has(req.method)) {
    return {
      status: 403,
      body: {
        jsonrpc: "2.0",
        id: req.id ?? null,
        error: { code: -32601, message: `Method '${req.method}' is not allowlisted on SolVelt proxy` },
      },
    };
  }

  const serializedBody = JSON.stringify({
    jsonrpc: req.jsonrpc ?? "2.0",
    id: req.id ?? 1,
    method: req.method,
    params: req.params ?? [],
  });

  return executeRpcFetch(env, cluster, serializedBody, req.id ?? null);
}

async function internalRpc<T>(env: Env, cluster: Cluster, method: string, params: unknown[]): Promise<T> {
  const serializedBody = JSON.stringify({
    jsonrpc: "2.0",
    id: 1,
    method,
    params,
  });
  const { status, body } = await executeRpcFetch(env, cluster, serializedBody, 1);
  const parsed = body as JsonRpcResponse<T>;
  if (status >= 400 || parsed.error) {
    throw new Error(parsed.error?.message ?? `Solana RPC HTTP ${status}`);
  }
  return parsed.result as T;
}

/**
 * Internal helper for bounded incoming payment lookup.
 * Deliberately kept off `ALLOWED_RPC_METHODS` so `/rpc` cannot be abused for unbounded scans.
 */
export async function getSignaturesForAddress(
  env: Env,
  cluster: Cluster,
  targetAddress: string,
  limit = 8,
): Promise<SignatureForAddressInfo[]> {
  const safeLimit = Math.max(1, Math.min(20, Math.floor(limit)));
  const result = await internalRpc<SignatureForAddressInfo[] | null>(
    env,
    cluster,
    "getSignaturesForAddress",
    [targetAddress, { limit: safeLimit, commitment: "confirmed" }],
  );
  return Array.isArray(result) ? result : [];
}

export async function getLatestBlockhash(
  env: Env,
  cluster: Cluster,
): Promise<{ blockhash: string; lastValidBlockHeight: bigint }> {
  const result = await internalRpc<{
    value?: { blockhash?: string; lastValidBlockHeight?: number | string };
  }>(env, cluster, "getLatestBlockhash", [{ commitment: "confirmed" }]);

  const bh = result?.value?.blockhash;
  if (!bh) {
    throw new Error("RPC returned empty blockhash");
  }
  const height = result.value?.lastValidBlockHeight ?? 0;
  return {
    blockhash: bh,
    lastValidBlockHeight: BigInt(height),
  };
}

export async function getSolBalanceLamports(
  env: Env,
  cluster: Cluster,
  ownerAddress: string,
): Promise<bigint> {
  const result = await internalRpc<{ value?: number | string }>(env, cluster, "getBalance", [
    ownerAddress,
    { commitment: "confirmed" },
  ]);
  return BigInt(result?.value ?? 0);
}

/**
 * Sums the merchant's raw USDC base-unit balance across all SPL token accounts for the
 * cluster-specific USDC mint (`EPjFWdd...` on Mainnet, `4zMMC9s...` on Devnet).
 */
export async function getMerchantUsdcBalanceRaw(
  env: Env,
  cluster: Cluster,
  ownerAddress: string,
): Promise<bigint> {
  const mint = usdcMintForCluster(cluster);
  const result = await internalRpc<{
    value?: Array<{
      account?: {
        data?: {
          parsed?: {
            info?: {
              tokenAmount?: { amount?: string };
            };
          };
        };
      };
    }>;
  }>(env, cluster, "getTokenAccountsByOwner", [
    ownerAddress,
    { mint },
    { encoding: "jsonParsed", commitment: "confirmed" },
  ]);

  let total = 0n;
  for (const item of result?.value ?? []) {
    const raw = item.account?.data?.parsed?.info?.tokenAmount?.amount;
    if (raw && /^\d+$/.test(raw)) {
      total += BigInt(raw);
    }
  }
  return total;
}

export async function getParsedTransaction(
  env: Env,
  cluster: Cluster,
  signature: string,
): Promise<ParsedSolanaTransaction | null> {
  const result = await internalRpc<ParsedSolanaTransaction | null>(
    env,
    cluster,
    "getTransaction",
    [
      signature,
      {
        commitment: "confirmed",
        maxSupportedTransactionVersion: 0,
        encoding: "jsonParsed",
      },
    ],
  );
  return result ?? null;
}

export async function broadcastSignedTransaction(
  env: Env,
  cluster: Cluster,
  signedTransactionBase64: string,
): Promise<string> {
  return internalRpc<string>(env, cluster, "sendTransaction", [
    signedTransactionBase64,
    { encoding: "base64", preflightCommitment: "confirmed" },
  ]);
}
