import { redactErrorMessage, usdcMintForCluster } from "../constants.js";
import type { Cluster, Env } from "../types.js";

const DEFAULT_MAINNET_RPC = "https://api.mainnet-beta.solana.com";
const DEFAULT_DEVNET_RPC = "https://api.devnet.solana.com";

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

export function rpcUrlForCluster(env: Env, cluster: Cluster): string {
  if (cluster === "mainnet") {
    return env.SOLANA_MAINNET_RPC_URL?.trim() || DEFAULT_MAINNET_RPC;
  }
  return env.SOLANA_DEVNET_RPC_URL?.trim() || DEFAULT_DEVNET_RPC;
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

  const rpcUrl = rpcUrlForCluster(env, cluster);
  try {
    const res = await fetch(rpcUrl, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({
        jsonrpc: req.jsonrpc ?? "2.0",
        id: req.id ?? 1,
        method: req.method,
        params: req.params ?? [],
      }),
    });
    const text = await res.text();
    try {
      const json = JSON.parse(text);
      return { status: res.status, body: json };
    } catch {
      return {
        status: res.ok ? 502 : res.status,
        body: {
          jsonrpc: "2.0",
          id: req.id ?? null,
          error: {
            code: -32000,
            message: redactErrorMessage(`Upstream RPC HTTP ${res.status}`, [
              env.SOLANA_MAINNET_RPC_URL,
              env.SOLANA_DEVNET_RPC_URL,
            ]),
          },
        },
      };
    }
  } catch (err) {
    return {
      status: 502,
      body: {
        jsonrpc: "2.0",
        id: req.id ?? null,
        error: {
          code: -32000,
          message: redactErrorMessage(err, [
            env.SOLANA_MAINNET_RPC_URL,
            env.SOLANA_DEVNET_RPC_URL,
          ]),
        },
      },
    };
  }
}

async function internalRpc<T>(env: Env, cluster: Cluster, method: string, params: unknown[]): Promise<T> {
  const { status, body } = await forwardRpcCall(env, cluster, {
    jsonrpc: "2.0",
    id: 1,
    method,
    params,
  });
  const parsed = body as JsonRpcResponse<T>;
  if (status >= 400 || parsed.error) {
    throw new Error(parsed.error?.message ?? `Solana RPC HTTP ${status}`);
  }
  return parsed.result as T;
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

export async function isSignatureConfirmed(
  env: Env,
  cluster: Cluster,
  signature: string,
): Promise<{ confirmed: boolean; err: unknown; confirmationStatus: string | null }> {
  const result = await internalRpc<{
    value?: Array<{
      err: unknown;
      confirmationStatus?: string | null;
    } | null>;
  }>(env, cluster, "getSignatureStatuses", [
    [signature],
    { searchTransactionHistory: true },
  ]);

  const status = result?.value?.[0];
  if (!status) {
    return { confirmed: false, err: null, confirmationStatus: null };
  }
  const confirmationStatus = status.confirmationStatus ?? null;
  const confirmed =
    status.err == null &&
    (confirmationStatus === "confirmed" || confirmationStatus === "finalized");
  return { confirmed, err: status.err, confirmationStatus };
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
