import { redactErrorMessage } from "../constants.js";
import type { Env } from "../types.js";

const JUPITER_V2_BASE = "https://api.jup.ag/swap/v2";

export interface JupiterOrderRequest {
  inputMint: string;
  outputMint: string;
  amount: string;
  taker?: string;
  receiver?: string;
  slippageBps?: number;
}

export interface JupiterOrderRawResponse {
  mode?: string;
  inputMint?: string;
  outputMint?: string;
  inAmount?: string;
  outAmount?: string;
  otherAmountThreshold?: string;
  swapMode?: string;
  slippageBps?: number;
  priceImpact?: number;
  inUsdValue?: number;
  outUsdValue?: number;
  swapUsdValue?: number;
  router?: string;
  transactionVersion?: number;
  transaction?: string | null;
  lastValidBlockHeight?: string;
  gasless?: boolean;
  requestId?: string;
  signatureFeeLamports?: number;
  prioritizationFeeLamports?: number;
  rentFeeLamports?: number;
  errorCode?: number;
  errorMessage?: string;
  error?: string;
}

export type JupiterOrderResult =
  | {
      ok: true;
      order: JupiterOrderRawResponse;
    }
  | {
      ok: false;
      status: number;
      router?: string;
      errorCode?: number;
      errorMessage: string;
    };

export interface JupiterExecuteRequest {
  signedTransaction: string;
  requestId: string;
  lastValidBlockHeight?: string;
}

export interface JupiterExecuteResponse {
  status: "Success" | "Failed";
  signature?: string;
  slot?: string;
  error?: string;
  code?: number;
  totalInputAmount?: string;
  totalOutputAmount?: string;
}

/**
 * Queries Jupiter Swap V2 `/order` (`swapMode=ExactIn` + `receiver`) for Mainnet multi-token
 * settlement. Explicitly handles the V2 empty-`transaction` HTTP 200 error contract.
 */
export async function getJupiterV2Order(
  env: Env,
  req: JupiterOrderRequest,
): Promise<JupiterOrderResult> {
  const apiKey = env.JUPITER_API_KEY?.trim();
  if (!apiKey) {
    return {
      ok: false,
      status: 503,
      errorMessage: "Jupiter Swap V2 API key is not configured on proxy.",
    };
  }

  const params = new URLSearchParams({
    inputMint: req.inputMint,
    outputMint: req.outputMint,
    amount: req.amount,
    swapMode: "ExactIn",
    maxSupportedTransactionVersion: "0",
  });
  if (req.taker) params.set("taker", req.taker);
  if (req.receiver) params.set("receiver", req.receiver);
  if (req.slippageBps !== undefined) params.set("slippageBps", String(req.slippageBps));

  let res: Response;
  try {
    res = await fetch(`${JUPITER_V2_BASE}/order?${params.toString()}`, {
      method: "GET",
      headers: {
        "x-api-key": apiKey,
        Accept: "application/json",
      },
    });
  } catch (err) {
    return {
      ok: false,
      status: 502,
      errorMessage: redactErrorMessage(err, [apiKey]),
    };
  }

  const data = (await res.json().catch(() => null)) as JupiterOrderRawResponse | null;
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      router: data?.router,
      errorCode: data?.errorCode,
      errorMessage: redactErrorMessage(
        data?.errorMessage ?? data?.error ?? `Jupiter /order HTTP ${res.status}`,
        [apiKey],
      ),
    };
  }

  if (!data) {
    return {
      ok: false,
      status: 502,
      errorMessage: "Empty JSON response from Jupiter /order.",
    };
  }

  // Jupiter Swap V2 may return HTTP 200 with empty `transaction` when `taker` is supplied
  // but the router could not assemble an executable transaction.
  if (req.taker && !data.transaction?.trim()) {
    return {
      ok: false,
      status: 422,
      router: data.router,
      errorCode: data.errorCode,
      errorMessage:
        data.errorMessage ??
        data.error ??
        `Router ${data.router ?? "unknown"} could not build transaction (code ${data.errorCode ?? "unknown"}).`,
    };
  }

  return { ok: true, order: data };
}

/** Submits a signed Jupiter V2 `/order` transaction via `POST /swap/v2/execute`. */
export async function executeJupiterV2Order(
  env: Env,
  req: JupiterExecuteRequest,
): Promise<{ ok: true; data: JupiterExecuteResponse } | { ok: false; status: number; error: string }> {
  const apiKey = env.JUPITER_API_KEY?.trim();
  if (!apiKey) {
    return { ok: false, status: 503, error: "Jupiter Swap V2 API key is not configured on proxy." };
  }

  let res: Response;
  try {
    res = await fetch(`${JUPITER_V2_BASE}/execute`, {
      method: "POST",
      headers: {
        "x-api-key": apiKey,
        "Content-Type": "application/json",
        Accept: "application/json",
      },
      body: JSON.stringify({
        signedTransaction: req.signedTransaction,
        requestId: req.requestId,
        ...(req.lastValidBlockHeight ? { lastValidBlockHeight: req.lastValidBlockHeight } : {}),
      }),
    });
  } catch (err) {
    return { ok: false, status: 502, error: redactErrorMessage(err, [apiKey]) };
  }

  const data = (await res.json().catch(() => null)) as JupiterExecuteResponse | null;
  if (!res.ok || !data) {
    return {
      ok: false,
      status: res.ok ? 502 : res.status,
      error: redactErrorMessage(data?.error ?? `Jupiter /execute HTTP ${res.status}`, [apiKey]),
    };
  }

  return { ok: true, data };
}
