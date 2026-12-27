import { Hono } from "hono";
import {
  ATTRIBUTION,
  getRegulatedStablecoinIssuer,
  isValidBase58Address,
} from "../constants.js";
import {
  CoinGeckoApiError,
  extractAnomalousTradeTimestamps,
  fetchPoolOhlcvSeries,
  fetchTokenXrayInputs,
  lookupRwaBySymbolOrMint,
  searchSolanaTokens,
} from "../services/coingecko.js";
import type { Env } from "../types.js";

export const xrayRoutes = new Hono<{ Bindings: Env }>();

const XRAY_CACHE_TTL_SECONDS = 60;
const XRAY_DISCLAIMER = "Risk Indicators (Not Financial Advice)";

function isAuthorityEnabled(value: string | null | undefined): boolean {
  if (!value) return false;
  const trimmed = value.trim();
  if (!trimmed) return false;
  const normalized = trimmed.toLowerCase();
  if (
    normalized === "no" ||
    normalized === "false" ||
    normalized === "none" ||
    normalized === "disabled" ||
    normalized === "revoked" ||
    normalized === "null"
  ) {
    return false;
  }
  return (
    normalized === "yes" ||
    normalized === "true" ||
    normalized === "enabled" ||
    isValidBase58Address(trimmed)
  );
}

function parseFiniteNumber(val: unknown): number | null {
  if (typeof val === "number" && Number.isFinite(val)) return val;
  if (typeof val === "string" && val.trim().length > 0) {
    const num = Number(val);
    return Number.isFinite(num) ? num : null;
  }
  return null;
}

xrayRoutes.get("/v1/token/search", async (c) => {
  const query = c.req.query("q")?.trim() ?? "";
  if (query.length < 2 || query.length > 64) {
    return c.json({ error: "Query parameter 'q' must be between 2 and 64 characters" }, 400);
  }

  try {
    const results = await searchSolanaTokens(c.env, query);
    return c.json({
      query,
      results,
      attribution: [ATTRIBUTION.geckoterminal, ATTRIBUTION.coingecko],
    });
  } catch (err) {
    if (err instanceof CoinGeckoApiError) {
      const status = err.status === 429 ? 429 : 502;
      return c.json({ error: err.message }, status);
    }
    return c.json({ error: "Failed to search Solana tokens" }, 502);
  }
});

xrayRoutes.get("/v1/token/:mint/xray", async (c) => {
  const mint = c.req.param("mint")?.trim() ?? "";
  if (!isValidBase58Address(mint)) {
    return c.json({ error: "Invalid Solana token mint address" }, 400);
  }

  const cacheKey = `xray:solana:v5:${mint}`;
  try {
    const cached = await c.env.SOLVELT_KV?.get<Record<string, unknown>>(cacheKey, "json");
    if (cached && cached.mint === mint) {
      return c.json({ ...cached, cached: true });
    }
  } catch {
    // Fall through to live CoinGecko calls.
  }

  const raw = await fetchTokenXrayInputs(c.env, mint);
  const dataAttrs = raw.tokenData?.data?.attributes;
  const infoAttrs = raw.tokenInfo?.data?.attributes;

  if (!dataAttrs && !infoAttrs) {
    const status = raw.tokenDataError?.status === 404 ? 404 : raw.tokenDataError?.status || 404;
    return c.json(
      {
        error: raw.tokenDataError?.message ?? "Token not found on Solana",
        mint,
      },
      status as 404,
    );
  }

  const symbol = infoAttrs?.symbol ?? dataAttrs?.symbol ?? null;
  const name = infoAttrs?.name ?? dataAttrs?.name ?? null;
  const coingeckoCoinId = infoAttrs?.coingecko_coin_id ?? dataAttrs?.coingecko_coin_id ?? null;

  // CRITICAL: Check exact canonical-mint regulated stablecoin registry AND 6h KV-cached
  // CoinGecko RWA whitelist BEFORE penalizing mint_authority or freeze_authority. Never match by symbol!
  const regulatedIssuer = getRegulatedStablecoinIssuer(mint);
  const rwaMatch = regulatedIssuer
    ? null
    : await lookupRwaBySymbolOrMint(c.env, mint, symbol, coingeckoCoinId);
  const isRegulatedStablecoin = regulatedIssuer !== null;
  const isVerifiedRwa = isRegulatedStablecoin || rwaMatch !== null;

  const mintAuthorityRaw = infoAttrs?.mint_authority ?? null;
  const freezeAuthorityRaw = infoAttrs?.freeze_authority ?? null;
  const mintAuthorityEnabled = isAuthorityEnabled(mintAuthorityRaw);
  const freezeAuthorityEnabled = isAuthorityEnabled(freezeAuthorityRaw);

  const reserveUsd = parseFiniteNumber(dataAttrs?.total_reserve_in_usd);
  const gtScore = parseFiniteNumber(infoAttrs?.gt_score);
  const top10Pct = parseFiniteNumber(infoAttrs?.holders?.distribution_percentage?.top_10);
  const isNsfw = infoAttrs?.is_nsfw === true;

  // Read unique_traders from top pools included in tokenData and fetch 24H + 7D OHLCV series in parallel.
  const pools = raw.tokenData?.included ?? [];
  let topPoolAddress: string | null = null;
  let topPoolReserveUsd = -1;
  for (const pool of pools) {
    const rawId = typeof pool.id === "string" ? pool.id : "";
    const candidateAddr =
      pool.attributes?.address?.trim() ||
      (rawId.startsWith("solana_") ? rawId.slice("solana_".length) : "");
    if (!candidateAddr) continue;
    const poolReserveUsd = parseFiniteNumber(pool.attributes?.reserve_in_usd) ?? 0;
    if (poolReserveUsd > topPoolReserveUsd) {
      topPoolReserveUsd = poolReserveUsd;
      topPoolAddress = candidateAddr;
    }
  }
  const [ohlcv24hRes, ohlcv7dRes] = topPoolAddress
    ? await Promise.allSettled([
        fetchPoolOhlcvSeries(c.env, topPoolAddress, mint, 1, 24),
        fetchPoolOhlcvSeries(c.env, topPoolAddress, mint, 4, 42),
      ])
    : [null, null];
  const ohlcv24h = ohlcv24hRes && ohlcv24hRes.status === "fulfilled" ? ohlcv24hRes.value : null;
  const ohlcv7d = ohlcv7dRes && ohlcv7dRes.status === "fulfilled" ? ohlcv7dRes.value : null;
  let maxPoolUniqueTraders24h: number | null = null;
  let sumUniqueTraders24h = 0;
  let sawPoolUniqueTraders = false;
  for (const pool of pools) {
    const u = pool.attributes?.transactions?.h24?.unique_traders;
    if (typeof u === "number" && Number.isFinite(u)) {
      sawPoolUniqueTraders = true;
      sumUniqueTraders24h += u;
      maxPoolUniqueTraders24h =
        maxPoolUniqueTraders24h === null ? u : Math.max(maxPoolUniqueTraders24h, u);
    }
  }

  // Analyze recent trades for anomalous activity (/trades?include_anomalous=true&per_page=100).
  const tradeList = raw.trades?.data ?? [];
  const totalTradesChecked = tradeList.length;
  const anomalousTradesCount = tradeList.filter((t) => t.attributes?.is_anomalous === true).length;
  const anomalousTradesPct =
    totalTradesChecked > 0
      ? Number(((anomalousTradesCount / totalTradesChecked) * 100).toFixed(1))
      : 0;

  let riskScore = 0;
  const indicators: Array<{
    code: string;
    severity: "info" | "warning" | "high";
    message: string;
  }> = [];

  if (isRegulatedStablecoin) {
    indicators.push({
      code: "VERIFIED_REGULATED_ISSUER",
      severity: "info",
      message: `Verified regulated stablecoin issuer (${regulatedIssuer.issuerName}) — regulated mint and freeze authorities are exempt from rug-pull penalties.`,
    });
  } else if (rwaMatch) {
    indicators.push({
      code: "VERIFIED_RWA_ISSUER",
      severity: "info",
      message: `Verified RWA asset (${rwaMatch.issuerName}) — regulated mint and freeze authorities are exempt from rug-pull penalties.`,
    });
  } else {
    if (mintAuthorityEnabled) {
      riskScore += 30;
      indicators.push({
        code: "MINT_AUTHORITY_ENABLED",
        severity: "high",
        message: "Token mint authority is active; additional supply can be minted.",
      });
    }
    if (freezeAuthorityEnabled) {
      riskScore += 35;
      indicators.push({
        code: "FREEZE_AUTHORITY_ENABLED",
        severity: "high",
        message: "Token freeze authority is active; holder accounts can be frozen.",
      });
    }
  }

  if (reserveUsd !== null) {
    if (reserveUsd < 10_000) {
      riskScore += 25;
      indicators.push({
        code: "CRITICAL_LOW_LIQUIDITY",
        severity: "high",
        message: `Pool liquidity is very low ($${reserveUsd.toFixed(0)}).`,
      });
    } else if (reserveUsd < 50_000) {
      riskScore += 10;
      indicators.push({
        code: "LOW_LIQUIDITY",
        severity: "warning",
        message: `Pool liquidity is modest ($${reserveUsd.toFixed(0)}).`,
      });
    }
  }

  if (top10Pct !== null) {
    if (top10Pct > 50) {
      riskScore += 20;
      indicators.push({
        code: "HIGH_HOLDER_CONCENTRATION",
        severity: "high",
        message: `Top 10 holders control ${top10Pct.toFixed(1)}% of supply.`,
      });
    } else if (top10Pct > 30) {
      riskScore += 10;
      indicators.push({
        code: "MODERATE_HOLDER_CONCENTRATION",
        severity: "warning",
        message: `Top 10 holders control ${top10Pct.toFixed(1)}% of supply.`,
      });
    }
  }

  if (totalTradesChecked > 0 && anomalousTradesCount > 0) {
    if (anomalousTradesPct >= 15) {
      riskScore += 20;
      indicators.push({
        code: "HIGH_ANOMALOUS_TRADES",
        severity: "high",
        message: `${anomalousTradesCount} of ${totalTradesChecked} recent trades (${anomalousTradesPct}%) were flagged as anomalous.`,
      });
    } else {
      riskScore += 10;
      indicators.push({
        code: "ANOMALOUS_TRADES_DETECTED",
        severity: "warning",
        message: `${anomalousTradesCount} of ${totalTradesChecked} recent trades (${anomalousTradesPct}%) were flagged as anomalous.`,
      });
    }
  }

  if (!isVerifiedRwa && sawPoolUniqueTraders && (maxPoolUniqueTraders24h ?? 0) < 10) {
    riskScore += 10;
    indicators.push({
      code: "LOW_UNIQUE_TRADERS_24H",
      severity: "warning",
      message: `Top pool had only ${maxPoolUniqueTraders24h} unique traders in the last 24 hours.`,
    });
  }

  if (!isVerifiedRwa && gtScore !== null && gtScore < 40) {
    riskScore += 15;
    indicators.push({
      code: "LOW_GT_SCORE",
      severity: "warning",
      message: `Low GeckoTerminal score (${gtScore.toFixed(1)}/100).`,
    });
  }

  if (isNsfw) {
    riskScore += 20;
    indicators.push({
      code: "NSFW_METADATA",
      severity: "warning",
      message: "Token flagged for NSFW metadata.",
    });
  }

  riskScore = Math.min(100, riskScore);
  const verdict = isVerifiedRwa
    ? "VERIFIED_RWA"
    : riskScore >= 60
      ? "DANGER"
      : riskScore >= 25
        ? "CAUTION"
        : "SAFE";

  const rwaAuthorityExplainer = isRegulatedStablecoin
    ? `${symbol || name || regulatedIssuer.symbol} is a regulated stablecoin issued by ${regulatedIssuer.issuerName}. Regulated issuers retain mint and freeze authorities to back reserves 1:1 and enforce compliance controls — these controls are expected and exempt from rug-pull penalties.`
    : rwaMatch
      ? `${symbol || name || "This token"} is a CoinGecko-verified Real-World Asset issued by ${rwaMatch.issuerName}. Regulated issuers retain mint and freeze authorities to back shares 1:1 with custody reserves and enforce compliance controls — these controls are expected and exempt from rug-pull penalties.`
      : null;

  const rwaVerification = isRegulatedStablecoin
    ? {
        verified: true,
        badge: "VERIFIED REGULATED ISSUER",
        issuerId: regulatedIssuer.issuerId,
        issuerName: regulatedIssuer.issuerName,
        coinId: regulatedIssuer.coinId,
        rwaId: regulatedIssuer.coinId,
        rwaSymbol: regulatedIssuer.symbol,
        assetType: "stablecoin",
      }
    : rwaMatch
      ? {
          verified: true,
          badge: "VERIFIED RWA ISSUER",
          issuerId: rwaMatch.issuerId,
          issuerName: rwaMatch.issuerName,
          coinId: rwaMatch.coinId,
          rwaId: rwaMatch.rwaId,
          rwaSymbol: rwaMatch.rwaSymbol,
          assetType: rwaMatch.assetType ?? null,
        }
      : {
          verified: false,
          badge: null,
        };

  const payload = {
    mint,
    network: "solana",
    verdict,
    riskScore,
    disclaimer: XRAY_DISCLAIMER,
    rwaAuthorityExplainer,
    token: {
      name,
      symbol,
      decimals: dataAttrs?.decimals ?? null,
      imageUrl: infoAttrs?.image_url ?? dataAttrs?.image_url ?? null,
      coingeckoCoinId,
      gtVerified: infoAttrs?.gt_verified ?? false,
      gtScore,
    },
    market: {
      priceUsd: dataAttrs?.price_usd ?? null,
      fdvUsd: dataAttrs?.fdv_usd ?? null,
      marketCapUsd: dataAttrs?.market_cap_usd ?? null,
      volume24hUsd: dataAttrs?.volume_usd?.h24 ?? null,
      totalReserveInUsd: dataAttrs?.total_reserve_in_usd ?? null,
      uniqueTraders24hTopPool: maxPoolUniqueTraders24h,
      uniqueTraders24hTopPoolsSum: sawPoolUniqueTraders ? sumUniqueTraders24h : null,
      topPoolAddress,
      priceChange24hPct: ohlcv24h?.priceChangePct ?? null,
      priceChange7dPct: ohlcv7d?.priceChangePct ?? null,
      sparkline24h: ohlcv24h?.prices ?? [],
      ohlcv24h: ohlcv24h?.candles ?? [],
      ohlcv7d: ohlcv7d?.candles ?? [],
    },
    security: {
      mintAuthority: mintAuthorityRaw,
      freezeAuthority: freezeAuthorityRaw,
      mintAuthorityEnabled,
      freezeAuthorityEnabled,
      authoritiesExempted: isVerifiedRwa,
      isNsfw,
    },
    rwaVerification,
    holders: {
      count: infoAttrs?.holders?.count ?? null,
      distributionPercentage: infoAttrs?.holders?.distribution_percentage ?? null,
      topHolders: raw.topHolders?.data?.attributes?.holders?.slice(0, 20) ?? null,
    },
    trades: {
      totalChecked: totalTradesChecked,
      anomalousCount: anomalousTradesCount,
      anomalousPct: anomalousTradesPct,
      anomalousTimestampsSec: extractAnomalousTradeTimestamps(raw.trades),
    },
    indicators,
    flags: indicators,
    cached: false,
    attribution: [ATTRIBUTION.geckoterminal, ATTRIBUTION.coingecko],
  };

  try {
    await c.env.SOLVELT_KV?.put(cacheKey, JSON.stringify(payload), {
      expirationTtl: XRAY_CACHE_TTL_SECONDS,
    });
  } catch {
    // Non-fatal.
  }

  return c.json(payload);
});
