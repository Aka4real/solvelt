import { Hono } from "hono";
import {
  ATTRIBUTION,
  SOL_DECIMALS,
  SOL_MINT,
  USDC_DECIMALS,
  USDC_MINT_DEVNET,
  USDC_MINT_MAINNET,
  explorerTxUrl,
  isValidBase58Address,
  isValidBase58Signature,
  redactErrorMessage,
  resolveCluster,
  usdcMintForCluster,
} from "../constants.js";
import {
  CoinGeckoApiError,
  fetchFiatRates,
  fetchMainnetLiquidTokens,
  fetchSolanaTokenMarketInfo,
  rawToDecimalString,
  type LiquidTokenItem,
  type LiquidTokensResult,
} from "../services/coingecko.js";
import { SkrDomainError, resolveMerchantInput } from "../services/identity.js";
import { executeJupiterV2Order, getJupiterV2Order } from "../services/jupiter.js";
import { evaluateTransactionReceipt } from "../services/receiptVerifier.js";
import {
  broadcastSignedTransaction,
  getLatestBlockhash,
  getMerchantUsdcBalanceRaw,
  getParsedTransaction,
  getSolBalanceLamports,
} from "../services/solanaRpc.js";
import { buildSolDirectTxBase64, buildUsdcDirectTxBase64 } from "../services/txBuilder.js";
import type { Env, RouteMode } from "../types.js";

export const posRoutes = new Hono<{ Bindings: Env }>();

const LIQUID_TOKENS_DEVNET_TTL_SECONDS = 30;

interface QuoteBody {
  invoiceId?: string;
  taker?: string;
  merchantInput?: string;
  targetUsdcAtomic?: string;
  inputMint?: string;
  slippageBps?: number;
  cluster?: string;
}

interface ExecuteBody {
  signedTxBase64?: string;
  requestId?: string | null;
  routeMode?: RouteMode;
  cluster?: string;
}

interface VerifyReceiptBody {
  signature?: string;
  merchantPubkey?: string;
  expectedMint?: string;
  minExpectedAtomic?: string;
  cluster?: string;
}

function estimateInputAmountAtomic(params: {
  targetUsdcAtomic: bigint;
  usdcUsd: number;
  inputPriceUsd: number;
  inputDecimals: number;
  slippageBps: number;
}): bigint {
  const targetUsd = (Number(params.targetUsdcAtomic) / 10 ** USDC_DECIMALS) * params.usdcUsd;
  const bufferMultiplier = 1 + Math.max(0, params.slippageBps) / 10_000 + 0.015;
  const rawUnits = Math.ceil(
    (targetUsd / params.inputPriceUsd) * bufferMultiplier * 10 ** params.inputDecimals,
  );
  return BigInt(Math.max(1, rawUnits));
}

posRoutes.get("/v1/pos/liquid-tokens", async (c) => {
  const wallet = c.req.query("wallet")?.trim() ?? "";
  if (!isValidBase58Address(wallet)) {
    return c.json({ error: "Invalid Solana wallet address" }, 400);
  }
  const cluster = resolveCluster(c.req.query("cluster"), c.env.DEFAULT_CLUSTER);

  if (cluster === "mainnet-beta") {
    try {
      const payload = await fetchMainnetLiquidTokens(c.env, wallet);
      return c.json(payload);
    } catch (err) {
      if (err instanceof CoinGeckoApiError) {
        return c.json({ error: err.message }, err.status as 502);
      }
      return c.json({ error: "Failed to fetch Mainnet liquid tokens" }, 502);
    }
  }

  // Devnet: query Devnet RPC balances + price with live CoinGecko USD rates.
  const cacheKey = `liquid-tokens:devnet:${wallet}`;
  try {
    const cached = await c.env.SOLVELT_KV?.get<LiquidTokensResult>(cacheKey, "json");
    if (cached && Array.isArray(cached.tokens)) {
      return c.json({ ...cached, cached: true });
    }
  } catch {
    // Fall through.
  }

  try {
    const [lamports, usdcRaw, rates] = await Promise.all([
      getSolBalanceLamports(c.env, "devnet", wallet),
      getMerchantUsdcBalanceRaw(c.env, "devnet", wallet),
      fetchFiatRates(c.env, ["usd"]),
    ]);

    const solUsd = rates.usdcRates.usd && rates.solRates.usd ? rates.solRates.usd : null;
    const usdcUsd = rates.usdcRates.usd ?? 1.0;

    const solBalanceStr = rawToDecimalString(lamports.toString(), SOL_DECIMALS);
    const usdcBalanceStr = rawToDecimalString(usdcRaw.toString(), USDC_DECIMALS);

    const solValueUsd =
      solUsd !== null ? ((Number(lamports) / 10 ** SOL_DECIMALS) * solUsd).toFixed(4) : null;
    const usdcValueUsd = ((Number(usdcRaw) / 10 ** USDC_DECIMALS) * usdcUsd).toFixed(4);

    const tokens: LiquidTokenItem[] = [
      {
        mint: USDC_MINT_DEVNET,
        tokenType: "spl",
        name: "USD Coin (Devnet)",
        symbol: "USDC",
        decimals: USDC_DECIMALS,
        balance: usdcBalanceStr,
        balanceRaw: usdcRaw.toString(),
        priceUsd: usdcUsd.toString(),
        valueUsd: usdcValueUsd,
        totalReserveInUsd: null,
        coingeckoCoinId: "usd-coin",
      },
      {
        mint: SOL_MINT,
        tokenType: "native",
        name: "Solana (Devnet)",
        symbol: "SOL",
        decimals: SOL_DECIMALS,
        balance: solBalanceStr,
        balanceRaw: lamports.toString(),
        priceUsd: solUsd !== null ? solUsd.toString() : null,
        valueUsd: solValueUsd,
        totalReserveInUsd: null,
        coingeckoCoinId: "solana",
      },
    ].sort((a, b) => Number(b.valueUsd ?? 0) - Number(a.valueUsd ?? 0));

    const payload: LiquidTokensResult = {
      wallet,
      cluster: "devnet",
      tokens,
      cached: false,
      updatedAt: new Date().toISOString(),
      attribution: [ATTRIBUTION.coingecko],
    };

    try {
      await c.env.SOLVELT_KV?.put(cacheKey, JSON.stringify(payload), {
        expirationTtl: LIQUID_TOKENS_DEVNET_TTL_SECONDS,
      });
    } catch {
      // Non-fatal.
    }

    return c.json(payload);
  } catch (err) {
    return c.json(
      {
        error: redactErrorMessage(err, [c.env.COINGECKO_API_KEY, c.env.SOLANA_DEVNET_RPC_URL]),
      },
      502,
    );
  }
});

posRoutes.post("/v1/pos/quote", async (c) => {
  let body: QuoteBody;
  try {
    body = await c.req.json<QuoteBody>();
  } catch {
    return c.json({ error: "Invalid JSON body" }, 400);
  }

  const cluster = resolveCluster(body.cluster, c.env.DEFAULT_CLUSTER);
  const usdcMint = usdcMintForCluster(cluster);
  const invoiceId = body.invoiceId?.trim() || null;
  const taker = body.taker?.trim() ?? "";

  if (!isValidBase58Address(taker)) {
    return c.json({ error: "Invalid taker Solana address" }, 400);
  }

  let resolvedMerchant: { merchantPubkey: string; skrDomain: string | null };
  try {
    resolvedMerchant = await resolveMerchantInput(c.env, body.merchantInput ?? "");
  } catch (err) {
    if (err instanceof SkrDomainError) {
      return c.json({ error: err.message }, err.status as 400);
    }
    return c.json({ error: "Failed to resolve merchantInput" }, 502);
  }

  const targetStr = body.targetUsdcAtomic?.trim() ?? "";
  if (!/^\d+$/.test(targetStr) || BigInt(targetStr) <= 0n) {
    return c.json({ error: "targetUsdcAtomic must be a positive integer string" }, 400);
  }
  const targetUsdcAtomic = BigInt(targetStr);

  const inputMint = body.inputMint?.trim() || usdcMint;
  if (!isValidBase58Address(inputMint)) {
    return c.json({ error: "Invalid inputMint address" }, 400);
  }

  const slippageBps =
    typeof body.slippageBps === "number" &&
    Number.isInteger(body.slippageBps) &&
    body.slippageBps >= 0 &&
    body.slippageBps <= 5000
      ? body.slippageBps
      : 50;

  // Route 1: USDC_DIRECT (works identically on Devnet and Mainnet with cluster USDC mint)
  if (inputMint === usdcMint) {
    try {
      const { blockhash, lastValidBlockHeight } = await getLatestBlockhash(c.env, cluster);
      const unsignedTxBase64 = await buildUsdcDirectTxBase64({
        payer: taker,
        merchant: resolvedMerchant.merchantPubkey,
        usdcMint,
        amountAtomic: targetUsdcAtomic,
        blockhash,
        lastValidBlockHeight,
      });
      return c.json({
        invoiceId,
        cluster,
        routeMode: "USDC_DIRECT" satisfies RouteMode,
        taker,
        merchantInput: body.merchantInput?.trim() ?? resolvedMerchant.merchantPubkey,
        merchantPubkey: resolvedMerchant.merchantPubkey,
        skrDomain: resolvedMerchant.skrDomain,
        inputMint,
        outputMint: usdcMint,
        inAmountAtomic: targetUsdcAtomic.toString(),
        expectedUsdcAtomic: targetUsdcAtomic.toString(),
        minGuaranteedUsdcAtomic: targetUsdcAtomic.toString(),
        unsignedTxBase64,
        lastValidBlockHeight: lastValidBlockHeight.toString(),
        requestId: null,
        router: "spl-token-direct",
        priceImpactPct: 0,
        attribution: [ATTRIBUTION.coingecko],
      });
    } catch (err) {
      return c.json(
        {
          error: redactErrorMessage(err, [c.env.SOLANA_MAINNET_RPC_URL, c.env.SOLANA_DEVNET_RPC_URL]),
        },
        502,
      );
    }
  }

  // Route 2: SOL_DIRECT_DEVNET (Devnet Sandbox fallback for SOL-only Fake Wallet judges)
  if (cluster === "devnet") {
    if (inputMint !== SOL_MINT) {
      return c.json(
        {
          error: "Devnet Sandbox supports Devnet USDC or native SOL only.",
          cluster,
          usdcMint,
        },
        400,
      );
    }

    try {
      const rates = await fetchFiatRates(c.env, ["usd"]);
      const solUsd = rates.solRates.usd;
      const usdcUsd = rates.usdcRates.usd ?? 1.0;
      if (typeof solUsd !== "number" || solUsd <= 0) {
        return c.json({ error: "Missing live CoinGecko SOL/USD rate" }, 502);
      }

      const targetUsd = (Number(targetUsdcAtomic) / 10 ** USDC_DECIMALS) * usdcUsd;
      const lamports = BigInt(Math.max(1, Math.ceil((targetUsd / solUsd) * 10 ** SOL_DECIMALS)));

      const { blockhash, lastValidBlockHeight } = await getLatestBlockhash(c.env, "devnet");
      const unsignedTxBase64 = buildSolDirectTxBase64({
        payer: taker,
        merchant: resolvedMerchant.merchantPubkey,
        lamports,
        blockhash,
        lastValidBlockHeight,
      });

      return c.json({
        invoiceId,
        cluster: "devnet",
        routeMode: "SOL_DIRECT_DEVNET" satisfies RouteMode,
        taker,
        merchantInput: body.merchantInput?.trim() ?? resolvedMerchant.merchantPubkey,
        merchantPubkey: resolvedMerchant.merchantPubkey,
        skrDomain: resolvedMerchant.skrDomain,
        inputMint: SOL_MINT,
        outputMint: SOL_MINT,
        inAmountAtomic: lamports.toString(),
        expectedUsdcAtomic: targetUsdcAtomic.toString(),
        minGuaranteedUsdcAtomic: targetUsdcAtomic.toString(),
        minGuaranteedLamports: lamports.toString(),
        solUsdRate: solUsd,
        unsignedTxBase64,
        lastValidBlockHeight: lastValidBlockHeight.toString(),
        requestId: null,
        router: "system-sol-devnet",
        priceImpactPct: 0,
        attribution: [ATTRIBUTION.coingecko],
      });
    } catch (err) {
      return c.json(
        {
          error: redactErrorMessage(err, [c.env.COINGECKO_API_KEY, c.env.SOLANA_DEVNET_RPC_URL]),
        },
        502,
      );
    }
  }

  // Route 3: JUP_V2_EXACT_IN (Mainnet multi-token swap to Mainnet USDC with 1 auto top-up re-quote)
  let inAmount: bigint;
  try {
    const rates = await fetchFiatRates(c.env, ["usd"]);
    const usdcUsd = rates.usdcRates.usd ?? 1.0;

    if (inputMint === SOL_MINT) {
      const solUsd = rates.solRates.usd;
      if (typeof solUsd !== "number" || solUsd <= 0) {
        return c.json({ error: "Missing live CoinGecko SOL/USD rate" }, 502);
      }
      inAmount = estimateInputAmountAtomic({
        targetUsdcAtomic,
        usdcUsd,
        inputPriceUsd: solUsd,
        inputDecimals: SOL_DECIMALS,
        slippageBps,
      });
    } else {
      const tokenInfo = await fetchSolanaTokenMarketInfo(c.env, inputMint);
      inAmount = estimateInputAmountAtomic({
        targetUsdcAtomic,
        usdcUsd,
        inputPriceUsd: tokenInfo.priceUsd,
        inputDecimals: tokenInfo.decimals,
        slippageBps,
      });
    }
  } catch (err) {
    if (err instanceof CoinGeckoApiError) {
      return c.json({ error: err.message }, err.status as 502);
    }
    return c.json({ error: "Failed to estimate swap input amount" }, 502);
  }

  const firstOrderRes = await getJupiterV2Order(c.env, {
    inputMint,
    outputMint: USDC_MINT_MAINNET,
    amount: inAmount.toString(),
    taker,
    receiver: resolvedMerchant.merchantPubkey,
    slippageBps,
  });

  if (!firstOrderRes.ok) {
    return c.json(
      {
        error: firstOrderRes.errorMessage,
        router: firstOrderRes.router ?? null,
        errorCode: firstOrderRes.errorCode ?? null,
      },
      firstOrderRes.status as 422,
    );
  }

  let finalOrder = firstOrderRes.order;
  let topUpRequoted = false;
  let minGuaranteed = BigInt(finalOrder.otherAmountThreshold ?? finalOrder.outAmount ?? "0");

  // If min guaranteed USDC output is below targetUsdcAtomic, do ONE automatic top-up re-quote.
  if (minGuaranteed > 0n && minGuaranteed < targetUsdcAtomic) {
    topUpRequoted = true;
    const baseIn = BigInt(finalOrder.inAmount ?? inAmount.toString());
    const scaledIn =
      (baseIn * targetUsdcAtomic * 101n + (minGuaranteed * 100n - 1n)) /
      (minGuaranteed * 100n);

    const secondOrderRes = await getJupiterV2Order(c.env, {
      inputMint,
      outputMint: USDC_MINT_MAINNET,
      amount: scaledIn.toString(),
      taker,
      receiver: resolvedMerchant.merchantPubkey,
      slippageBps,
    });

    if (!secondOrderRes.ok) {
      return c.json(
        {
          error: secondOrderRes.errorMessage,
          router: secondOrderRes.router ?? null,
          errorCode: secondOrderRes.errorCode ?? null,
          topUpRequoted: true,
        },
        secondOrderRes.status as 422,
      );
    }

    finalOrder = secondOrderRes.order;
    minGuaranteed = BigInt(finalOrder.otherAmountThreshold ?? finalOrder.outAmount ?? "0");
  }

  if (minGuaranteed < targetUsdcAtomic) {
    return c.json(
      {
        error: `Jupiter guaranteed minimum output (${minGuaranteed.toString()}) is below invoice target (${targetUsdcAtomic.toString()}).`,
        router: finalOrder.router ?? null,
        errorCode: finalOrder.errorCode ?? null,
        topUpRequoted,
      },
      422,
    );
  }

  return c.json({
    invoiceId,
    cluster: "mainnet-beta",
    routeMode: "JUP_V2_EXACT_IN" satisfies RouteMode,
    taker,
    merchantInput: body.merchantInput?.trim() ?? resolvedMerchant.merchantPubkey,
    merchantPubkey: resolvedMerchant.merchantPubkey,
    skrDomain: resolvedMerchant.skrDomain,
    inputMint,
    outputMint: USDC_MINT_MAINNET,
    inAmountAtomic: finalOrder.inAmount ?? inAmount.toString(),
    expectedUsdcAtomic: finalOrder.outAmount ?? minGuaranteed.toString(),
    minGuaranteedUsdcAtomic: minGuaranteed.toString(),
    unsignedTxBase64: finalOrder.transaction ?? null,
    lastValidBlockHeight: finalOrder.lastValidBlockHeight ?? null,
    requestId: finalOrder.requestId ?? null,
    router: finalOrder.router ?? "metis",
    priceImpactPct: finalOrder.priceImpact ?? null,
    topUpRequoted,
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
  const signedTxBase64 = body.signedTxBase64?.trim();
  const routeMode = body.routeMode;

  if (!signedTxBase64) {
    return c.json({ error: "signedTxBase64 is required" }, 400);
  }
  if (
    routeMode !== "USDC_DIRECT" &&
    routeMode !== "SOL_DIRECT_DEVNET" &&
    routeMode !== "JUP_V2_EXACT_IN"
  ) {
    return c.json(
      { error: "routeMode must be 'USDC_DIRECT', 'SOL_DIRECT_DEVNET', or 'JUP_V2_EXACT_IN'" },
      400,
    );
  }

  if (routeMode === "JUP_V2_EXACT_IN") {
    if (cluster !== "mainnet-beta") {
      return c.json({ error: "JUP_V2_EXACT_IN execute is only supported on mainnet-beta" }, 400);
    }
    const requestId = body.requestId?.trim();
    if (!requestId) {
      return c.json({ error: "requestId is required for JUP_V2_EXACT_IN execute" }, 400);
    }

    const res = await executeJupiterV2Order(c.env, {
      signedTransaction: signedTxBase64,
      requestId,
    });
    if (!res.ok) {
      return c.json({ error: res.error }, res.status as 502);
    }
    if (res.data.status !== "Success" || !res.data.signature) {
      return c.json(
        {
          error: res.data.error ?? "Jupiter execute did not succeed",
          code: res.data.code ?? null,
          signature: res.data.signature ?? null,
        },
        422,
      );
    }

    return c.json({
      signature: res.data.signature,
      explorerUrl: explorerTxUrl(res.data.signature, cluster),
      routeMode,
      cluster,
      slot: res.data.slot ?? null,
      totalOutputAmount: res.data.totalOutputAmount ?? null,
    });
  }

  try {
    const signature = await broadcastSignedTransaction(c.env, cluster, signedTxBase64);
    return c.json({
      signature,
      explorerUrl: explorerTxUrl(signature, cluster),
      routeMode,
      cluster,
    });
  } catch (err) {
    return c.json(
      {
        error: redactErrorMessage(err, [c.env.SOLANA_MAINNET_RPC_URL, c.env.SOLANA_DEVNET_RPC_URL]),
      },
      502,
    );
  }
});

posRoutes.post("/v1/pos/verify-receipt", async (c) => {
  let body: VerifyReceiptBody;
  try {
    body = await c.req.json<VerifyReceiptBody>();
  } catch {
    return c.json({ error: "Invalid JSON body" }, 400);
  }

  const cluster = resolveCluster(body.cluster, c.env.DEFAULT_CLUSTER);
  const signature = body.signature?.trim() ?? "";
  const merchantPubkey = body.merchantPubkey?.trim() ?? "";
  const expectedMint = body.expectedMint?.trim() || usdcMintForCluster(cluster);
  const minExpectedAtomic = body.minExpectedAtomic?.trim() ?? "";

  if (!isValidBase58Signature(signature)) {
    return c.json({ error: "Invalid Solana transaction signature" }, 400);
  }
  if (!isValidBase58Address(merchantPubkey)) {
    return c.json({ error: "Invalid merchantPubkey" }, 400);
  }
  if (!isValidBase58Address(expectedMint)) {
    return c.json({ error: "Invalid expectedMint" }, 400);
  }
  if (!/^\d+$/.test(minExpectedAtomic) || BigInt(minExpectedAtomic) <= 0n) {
    return c.json({ error: "minExpectedAtomic must be a positive integer string" }, 400);
  }

  try {
    const tx = await getParsedTransaction(c.env, cluster, signature);
    const receipt = evaluateTransactionReceipt(tx, {
      signature,
      merchantPubkey,
      expectedMint,
      minExpectedAtomic,
      cluster,
    });
    return c.json(receipt);
  } catch (err) {
    return c.json(
      {
        error: redactErrorMessage(err, [c.env.SOLANA_MAINNET_RPC_URL, c.env.SOLANA_DEVNET_RPC_URL]),
      },
      502,
    );
  }
});

interface SwapQuoteBody {
  inputMint?: string;
  outputMint?: string;
  inAmountAtomic?: string;
  taker?: string | null;
  slippageBps?: number;
}

posRoutes.post("/v1/swap/quote", async (c) => {
  let body: SwapQuoteBody;
  try {
    body = await c.req.json<SwapQuoteBody>();
  } catch {
    return c.json({ error: "Invalid JSON body" }, 400);
  }

  const inputMint = body.inputMint?.trim() || USDC_MINT_MAINNET;
  const outputMint = body.outputMint?.trim() ?? "";
  const inAmountAtomic = body.inAmountAtomic?.trim() ?? "";
  const takerRaw = body.taker?.trim() || undefined;

  if (!isValidBase58Address(inputMint)) {
    return c.json({ error: "Invalid inputMint address" }, 400);
  }
  if (!isValidBase58Address(outputMint)) {
    return c.json({ error: "Invalid outputMint address" }, 400);
  }
  if (inputMint === outputMint) {
    return c.json({ error: "inputMint and outputMint must differ" }, 400);
  }
  if (!/^\d+$/.test(inAmountAtomic) || BigInt(inAmountAtomic) <= 0n) {
    return c.json({ error: "inAmountAtomic must be a positive integer string" }, 400);
  }
  if (takerRaw && !isValidBase58Address(takerRaw)) {
    return c.json({ error: "Invalid taker address" }, 400);
  }

  const slippageBps =
    typeof body.slippageBps === "number" &&
    Number.isInteger(body.slippageBps) &&
    body.slippageBps >= 1 &&
    body.slippageBps <= 300
      ? body.slippageBps
      : 100;

  const orderRes = await getJupiterV2Order(c.env, {
    inputMint,
    outputMint,
    amount: inAmountAtomic,
    taker: takerRaw,
    receiver: takerRaw,
    slippageBps,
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
  return c.json({
    inputMint,
    outputMint,
    inAmountAtomic: order.inAmount ?? inAmountAtomic,
    expectedOutAtomic: order.outAmount ?? "0",
    minOutAtomic: order.otherAmountThreshold ?? order.outAmount ?? "0",
    slippageBps: order.slippageBps ?? slippageBps,
    priceImpactPct: order.priceImpact ?? null,
    router: order.router ?? "metis",
    unsignedTxBase64: order.transaction ?? null,
    lastValidBlockHeight: order.lastValidBlockHeight ?? null,
    requestId: order.requestId ?? null,
    previewOnly: !takerRaw,
    attribution: [ATTRIBUTION.coingecko],
  });
});
