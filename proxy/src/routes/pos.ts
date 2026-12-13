import { Hono } from "hono";
import {
  ATTRIBUTION,
  SOL_DECIMALS,
  SOL_MINT,
  SUPPORTED_FIAT_CURRENCIES,
  USDC_DECIMALS,
  isValidBase58Address,
  isValidBase58Signature,
  redactErrorMessage,
  resolveCluster,
  usdcMintForCluster,
  type SupportedFiat,
} from "../constants.js";
import { fetchFiatRates, rawToDecimalString } from "../services/coingecko.js";
import { executeJupiterV2Order, getJupiterV2Order } from "../services/jupiter.js";
import {
  broadcastSignedTransaction,
  getMerchantUsdcBalanceRaw,
  isSignatureConfirmed,
} from "../services/solanaRpc.js";
import type { Env } from "../types.js";

export const posRoutes = new Hono<{ Bindings: Env }>();

interface QuoteBody {
  cluster?: string;
  merchantAddress?: string;
  payerAddress?: string;
  inputMint?: string;
  inputAmountRaw?: string;
  fiatCurrency?: string;
  fiatAmount?: number;
  expectedUsdcRaw?: string;
  slippageBps?: number;
}

interface ExecuteBody {
  cluster?: string;
  mode?: "direct_usdc" | "jupiter_v2";
  signedTransaction?: string;
  requestId?: string;
  lastValidBlockHeight?: string;
}

interface VerifyBody {
  cluster?: string;
  signature?: string;
  merchantAddress?: string;
  merchantPreBalanceRaw?: string;
  expectedMinUsdcRaw?: string;
}

posRoutes.post("/v1/pos/quote", async (c) => {
  let body: QuoteBody;
  try {
    body = await c.req.json<QuoteBody>();
  } catch {
    return c.json({ error: "Invalid JSON body" }, 400);
  }

  const cluster = resolveCluster(body.cluster, c.env.DEFAULT_CLUSTER);
  const usdcMint = usdcMintForCluster(cluster);
  const merchantAddress = body.merchantAddress?.trim() ?? "";

  if (!isValidBase58Address(merchantAddress)) {
    return c.json({ error: "Invalid merchantAddress" }, 400);
  }
  const payerAddress = body.payerAddress?.trim();
  if (payerAddress && !isValidBase58Address(payerAddress)) {
    return c.json({ error: "Invalid payerAddress" }, 400);
  }

  const inputMint = body.inputMint?.trim() || usdcMint;
  if (!isValidBase58Address(inputMint)) {
    return c.json({ error: "Invalid inputMint" }, 400);
  }

  // Resolve target USDC amount in 6-decimal base units.
  let targetUsdcRaw = body.expectedUsdcRaw?.trim();
  let fiatMeta: { currency: SupportedFiat; amount: number; usdcRate: number } | null = null;
  let cachedRates: Awaited<ReturnType<typeof fetchFiatRates>> | null = null;

  if (!targetUsdcRaw) {
    const currency = body.fiatCurrency?.trim().toLowerCase() as SupportedFiat | undefined;
    const fiatAmount = body.fiatAmount;
    if (
      !currency ||
      !SUPPORTED_FIAT_CURRENCIES.includes(currency) ||
      typeof fiatAmount !== "number" ||
      !Number.isFinite(fiatAmount) ||
      fiatAmount <= 0
    ) {
      return c.json(
        { error: "Provide positive expectedUsdcRaw or valid fiatCurrency (ngn/usd/eur/gbp) + fiatAmount" },
        400,
      );
    }
    try {
      cachedRates = await fetchFiatRates(c.env);
    } catch (err) {
      return c.json(
        { error: redactErrorMessage(err, [c.env.COINGECKO_API_KEY]) },
        502,
      );
    }
    const usdcRate = cachedRates.rates.usdc[currency];
    if (typeof usdcRate !== "number" || usdcRate <= 0) {
      return c.json({ error: `Missing CoinGecko rate for USDC/${currency.toUpperCase()}` }, 502);
    }
    const rawUnits = BigInt(Math.max(1, Math.ceil((fiatAmount / usdcRate) * 10 ** USDC_DECIMALS)));
    targetUsdcRaw = rawUnits.toString();
    fiatMeta = { currency, amount: fiatAmount, usdcRate };
  } else if (!/^\d+$/.test(targetUsdcRaw) || BigInt(targetUsdcRaw) <= 0n) {
    return c.json({ error: "expectedUsdcRaw must be a positive integer string" }, 400);
  }

  // Snapshot merchant USDC balance before signing so `/v1/pos/verify` can prove settlement delta.
  let merchantPreBalanceRaw: string | null = null;
  try {
    merchantPreBalanceRaw = (await getMerchantUsdcBalanceRaw(c.env, cluster, merchantAddress)).toString();
  } catch {
    merchantPreBalanceRaw = null;
  }

  // Direct USDC path (works identically on Devnet Sandbox and Mainnet).
  if (inputMint === usdcMint) {
    return c.json({
      status: "QUOTED",
      mode: "direct_usdc",
      cluster,
      usdcMint,
      inputMint,
      outputMint: usdcMint,
      merchantAddress,
      payerAddress: payerAddress ?? null,
      inAmountRaw: targetUsdcRaw,
      expectedOutRaw: targetUsdcRaw,
      guaranteedMinUsdcOut: targetUsdcRaw,
      guaranteedMinUsdcFormatted: rawToDecimalString(targetUsdcRaw, USDC_DECIMALS),
      fiat: fiatMeta,
      merchantPreBalanceRaw,
      attribution: [ATTRIBUTION.coingecko],
    });
  }

  // Non-USDC settlement uses Jupiter Swap V2 (`ExactIn` + `receiver`) on Mainnet only.
  if (cluster !== "mainnet") {
    return c.json(
      {
        error: "Non-USDC Jupiter Swap V2 settlement is only available on mainnet; use Devnet USDC on devnet.",
        cluster,
        usdcMint,
      },
      400,
    );
  }

  let inputAmountRaw = body.inputAmountRaw?.trim();
  if (!inputAmountRaw) {
    if (inputMint === SOL_MINT && fiatMeta) {
      const rates = cachedRates ?? (await fetchFiatRates(c.env));
      const solRate = rates.rates.sol[fiatMeta.currency];
      if (typeof solRate !== "number" || solRate <= 0) {
        return c.json({ error: `Missing CoinGecko SOL/${fiatMeta.currency.toUpperCase()} rate` }, 502);
      }
      // Small buffer (+1%) for SOL-priced fiat invoices under ExactIn slippage.
      const lamports = BigInt(
        Math.max(1, Math.ceil((fiatMeta.amount / solRate) * 1.01 * 10 ** SOL_DECIMALS)),
      );
      inputAmountRaw = lamports.toString();
    } else {
      return c.json(
        { error: "inputAmountRaw is required for non-USDC mainnet swaps" },
        400,
      );
    }
  } else if (!/^\d+$/.test(inputAmountRaw) || BigInt(inputAmountRaw) <= 0n) {
    return c.json({ error: "inputAmountRaw must be a positive integer string" }, 400);
  }

  const orderRes = await getJupiterV2Order(c.env, {
    inputMint,
    outputMint: usdcMint,
    amount: inputAmountRaw,
    taker: payerAddress,
    receiver: merchantAddress,
    slippageBps: body.slippageBps,
  });

  if (!orderRes.ok) {
    return c.json(
      {
        error: orderRes.errorMessage,
        router: orderRes.router ?? null,
        errorCode: orderRes.errorCode ?? null,
      },
      orderRes.status as 422,
    );
  }

  const order = orderRes.order;
  const guaranteedMinUsdcOut = order.otherAmountThreshold ?? order.outAmount ?? "0";

  return c.json({
    status: "QUOTED",
    mode: "jupiter_v2",
    cluster,
    usdcMint,
    inputMint,
    outputMint: usdcMint,
    merchantAddress,
    payerAddress: payerAddress ?? null,
    inAmountRaw: order.inAmount ?? inputAmountRaw,
    expectedOutRaw: order.outAmount ?? null,
    guaranteedMinUsdcOut,
    guaranteedMinUsdcFormatted: rawToDecimalString(guaranteedMinUsdcOut, USDC_DECIMALS),
    slippageBps: order.slippageBps ?? body.slippageBps ?? null,
    priceImpact: order.priceImpact ?? null,
    router: order.router ?? "metis",
    transaction: order.transaction ?? null,
    transactionVersion: order.transactionVersion ?? 0,
    lastValidBlockHeight: order.lastValidBlockHeight ?? null,
    requestId: order.requestId ?? null,
    gasless: order.gasless ?? false,
    fiat: fiatMeta,
    merchantPreBalanceRaw,
    attribution: [ATTRIBUTION.coingecko],
  });
});

posRoutes.post("/v1/pos/execute", async (c) => {
  let body: ExecuteBody;
  try {
    body = await c.req.json<ExecuteBody>();
  } catch {
    return c.json({ error: "Invalid JSON body" }, 400);
  }

  const cluster = resolveCluster(body.cluster, c.env.DEFAULT_CLUSTER);
  const mode = body.mode;
  const signedTransaction = body.signedTransaction?.trim();
  if (!signedTransaction) {
    return c.json({ error: "signedTransaction (base64) is required" }, 400);
  }
  if (mode !== "direct_usdc" && mode !== "jupiter_v2") {
    return c.json({ error: "mode must be 'direct_usdc' or 'jupiter_v2'" }, 400);
  }

  if (mode === "jupiter_v2") {
    if (cluster !== "mainnet") {
      return c.json({ error: "jupiter_v2 execution is only supported on mainnet" }, 400);
    }
    const requestId = body.requestId?.trim();
    if (!requestId) {
      return c.json({ error: "requestId is required for jupiter_v2 execute" }, 400);
    }
    const res = await executeJupiterV2Order(c.env, {
      signedTransaction,
      requestId,
      lastValidBlockHeight: body.lastValidBlockHeight,
    });
    if (!res.ok) {
      return c.json({ status: "FAILED", verifiedPaid: false, error: res.error }, res.status as 502);
    }
    if (res.data.status !== "Success" || !res.data.signature) {
      return c.json(
        {
          status: "FAILED",
          verifiedPaid: false,
          signature: res.data.signature ?? null,
          code: res.data.code ?? null,
          error: res.data.error ?? "Jupiter execute did not succeed",
        },
        422,
      );
    }
    // IMPORTANT: Never mark an invoice PAID on execute; `/v1/pos/verify` verifies on-chain USDC delta.
    return c.json({
      status: "SUBMITTED",
      verifiedPaid: false,
      mode: "jupiter_v2",
      cluster,
      signature: res.data.signature,
      slot: res.data.slot ?? null,
      totalOutputAmount: res.data.totalOutputAmount ?? null,
      message: "Submitted via Jupiter Swap V2; call /v1/pos/verify to confirm merchant USDC delta.",
    });
  }

  try {
    const signature = await broadcastSignedTransaction(c.env, cluster, signedTransaction);
    return c.json({
      status: "SUBMITTED",
      verifiedPaid: false,
      mode: "direct_usdc",
      cluster,
      signature,
      message: "Submitted to Solana RPC; call /v1/pos/verify to confirm merchant USDC delta.",
    });
  } catch (err) {
    return c.json(
      {
        status: "FAILED",
        verifiedPaid: false,
        error: redactErrorMessage(err, [c.env.SOLANA_MAINNET_RPC_URL, c.env.SOLANA_DEVNET_RPC_URL]),
      },
      502,
    );
  }
});

posRoutes.post("/v1/pos/verify", async (c) => {
  let body: VerifyBody;
  try {
    body = await c.req.json<VerifyBody>();
  } catch {
    return c.json({ error: "Invalid JSON body" }, 400);
  }

  const cluster = resolveCluster(body.cluster, c.env.DEFAULT_CLUSTER);
  const usdcMint = usdcMintForCluster(cluster);
  const signature = body.signature?.trim() ?? "";
  const merchantAddress = body.merchantAddress?.trim() ?? "";
  const preRawStr = body.merchantPreBalanceRaw?.trim() ?? "";
  const expectedMinStr = body.expectedMinUsdcRaw?.trim() ?? "";

  if (!isValidBase58Signature(signature)) {
    return c.json({ error: "Invalid transaction signature" }, 400);
  }
  if (!isValidBase58Address(merchantAddress)) {
    return c.json({ error: "Invalid merchantAddress" }, 400);
  }
  if (!/^\d+$/.test(preRawStr) || !/^\d+$/.test(expectedMinStr) || BigInt(expectedMinStr) <= 0n) {
    return c.json(
      { error: "merchantPreBalanceRaw (>= 0) and expectedMinUsdcRaw (> 0) integer strings are required" },
      400,
    );
  }

  const preRaw = BigInt(preRawStr);
  const expectedMinRaw = BigInt(expectedMinStr);

  try {
    const [sigStatus, currentRaw] = await Promise.all([
      isSignatureConfirmed(c.env, cluster, signature),
      getMerchantUsdcBalanceRaw(c.env, cluster, merchantAddress),
    ]);

    const observedDeltaRaw = currentRaw - preRaw;
    const observedDeltaFormatted = rawToDecimalString(observedDeltaRaw.toString(), USDC_DECIMALS);
    const deltaSufficient = observedDeltaRaw >= expectedMinRaw;

    if (sigStatus.err != null) {
      return c.json({
        status: "FAILED",
        verifiedPaid: false,
        confirmed: false,
        confirmationStatus: sigStatus.confirmationStatus,
        cluster,
        usdcMint,
        signature,
        merchantAddress,
        merchantPreBalanceRaw: preRawStr,
        currentBalanceRaw: currentRaw.toString(),
        observedDeltaRaw: observedDeltaRaw.toString(),
        observedDeltaUsdc: observedDeltaFormatted,
        expectedMinUsdcRaw: expectedMinStr,
        reason: "Transaction failed on-chain.",
      });
    }

    if (sigStatus.confirmed && deltaSufficient) {
      return c.json({
        status: "PAID",
        verifiedPaid: true,
        confirmed: true,
        confirmationStatus: sigStatus.confirmationStatus,
        cluster,
        usdcMint,
        signature,
        merchantAddress,
        merchantPreBalanceRaw: preRawStr,
        currentBalanceRaw: currentRaw.toString(),
        observedDeltaRaw: observedDeltaRaw.toString(),
        observedDeltaUsdc: observedDeltaFormatted,
        expectedMinUsdcRaw: expectedMinStr,
      });
    }

    if (sigStatus.confirmed) {
      return c.json({
        status: "CONFIRMED",
        verifiedPaid: false,
        confirmed: true,
        confirmationStatus: sigStatus.confirmationStatus,
        cluster,
        usdcMint,
        signature,
        merchantAddress,
        merchantPreBalanceRaw: preRawStr,
        currentBalanceRaw: currentRaw.toString(),
        observedDeltaRaw: observedDeltaRaw.toString(),
        observedDeltaUsdc: observedDeltaFormatted,
        expectedMinUsdcRaw: expectedMinStr,
        reason: "Transaction confirmed on-chain, but merchant USDC delta is below expected target.",
      });
    }

    return c.json({
      status: "SUBMITTED",
      verifiedPaid: false,
      confirmed: false,
      confirmationStatus: sigStatus.confirmationStatus,
      cluster,
      usdcMint,
      signature,
      merchantAddress,
      merchantPreBalanceRaw: preRawStr,
      currentBalanceRaw: currentRaw.toString(),
      observedDeltaRaw: observedDeltaRaw.toString(),
      observedDeltaUsdc: observedDeltaFormatted,
      expectedMinUsdcRaw: expectedMinStr,
      reason: "Transaction is not yet confirmed on-chain.",
    });
  } catch (err) {
    return c.json(
      { error: redactErrorMessage(err, [c.env.SOLANA_MAINNET_RPC_URL, c.env.SOLANA_DEVNET_RPC_URL]) },
      502,
    );
  }
});
