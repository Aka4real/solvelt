import { SOL_MINT, explorerTxUrl } from "../constants.js";
import type { Cluster, VerifyReceiptStatus } from "../types.js";
import type { ParsedSolanaTransaction, ParsedTokenBalanceEntry } from "./solanaRpc.js";

export interface VerifyReceiptResult {
  status: VerifyReceiptStatus;
  receivedAtomic: string;
  shortfallAtomic: string;
  slot: number | null;
  confirmedAt: string | null;
  explorerUrl: string;
}

function sumMerchantTokenBalances(
  entries: ParsedTokenBalanceEntry[] | null | undefined,
  merchantPubkey: string,
  mint: string,
): bigint {
  let total = 0n;
  for (const entry of entries ?? []) {
    if (entry.owner === merchantPubkey && entry.mint === mint) {
      const amt = entry.uiTokenAmount?.amount;
      if (amt && /^\d+$/.test(amt)) {
        total += BigInt(amt);
      }
    }
  }
  return total;
}

function findAccountIndex(
  accountKeys: Array<string | { pubkey?: string }> | undefined,
  targetPubkey: string,
): number {
  if (!Array.isArray(accountKeys)) return -1;
  return accountKeys.findIndex((entry) =>
    typeof entry === "string" ? entry === targetPubkey : entry?.pubkey === targetPubkey,
  );
}

/**
 * Evaluates a confirmed `getTransaction(..., { encoding: "jsonParsed" })` payload to prove
 * whether [merchantPubkey] actually received >= [minExpectedAtomic] on [expectedMint].
 *
 * Never marks PAID on memo-only or zero/shortfall balance deltas.
 */
export function evaluateTransactionReceipt(
  tx: ParsedSolanaTransaction | null,
  params: {
    signature: string;
    merchantPubkey: string;
    expectedMint: string;
    minExpectedAtomic: string;
    cluster: Cluster;
  },
): VerifyReceiptResult {
  const explorerUrl = explorerTxUrl(params.signature, params.cluster);
  const target = BigInt(params.minExpectedAtomic);

  if (!tx || !tx.meta) {
    return {
      status: "PENDING",
      receivedAtomic: "0",
      shortfallAtomic: target.toString(),
      slot: tx?.slot ?? null,
      confirmedAt: null,
      explorerUrl,
    };
  }

  const slot = typeof tx.slot === "number" ? tx.slot : null;
  const confirmedAt =
    typeof tx.blockTime === "number" && Number.isFinite(tx.blockTime)
      ? new Date(tx.blockTime * 1000).toISOString()
      : null;

  if (tx.meta.err !== null && tx.meta.err !== undefined) {
    return {
      status: "FAILED",
      receivedAtomic: "0",
      shortfallAtomic: target.toString(),
      slot,
      confirmedAt,
      explorerUrl,
    };
  }

  let delta = 0n;
  if (params.expectedMint === SOL_MINT) {
    const idx = findAccountIndex(tx.transaction?.message?.accountKeys, params.merchantPubkey);
    if (idx >= 0) {
      const pre = tx.meta.preBalances?.[idx];
      const post = tx.meta.postBalances?.[idx];
      if (pre !== undefined && post !== undefined) {
        delta = BigInt(post) - BigInt(pre);
      }
    }
  } else {
    const preSum = sumMerchantTokenBalances(
      tx.meta.preTokenBalances,
      params.merchantPubkey,
      params.expectedMint,
    );
    const postSum = sumMerchantTokenBalances(
      tx.meta.postTokenBalances,
      params.merchantPubkey,
      params.expectedMint,
    );
    delta = postSum - preSum;
  }

  const received = delta > 0n ? delta : 0n;
  if (received >= target) {
    return {
      status: "PAID",
      receivedAtomic: received.toString(),
      shortfallAtomic: "0",
      slot,
      confirmedAt,
      explorerUrl,
    };
  }

  return {
    status: "UNDERPAID",
    receivedAtomic: received.toString(),
    shortfallAtomic: (target - received).toString(),
    slot,
    confirmedAt,
    explorerUrl,
  };
}
