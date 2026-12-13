import { Hono } from "hono";
import { ATTRIBUTION, isValidBase58Address } from "../constants.js";
import { fetchTokenXrayInputs, lookupRwaBySymbolOrMint } from "../services/coingecko.js";
import type { Env } from "../types.js";

export const xrayRoutes = new Hono<{ Bindings: Env }>();

function isAuthorityEnabled(value: string | null | undefined): boolean {
  if (!value) return false;
  const normalized = value.trim().toLowerCase();
  return normalized === "yes" || normalized === "true" || normalized === "enabled";
}

function parseFiniteNumber(val: unknown): number | null {
  if (typeof val === "number" && Number.isFinite(val)) return val;
  if (typeof val === "string" && val.trim().length > 0) {
    const num = Number(val);
    return Number.isFinite(num) ? num : null;
  }
  return null;
}

xrayRoutes.get("/v1/token/:mint/xray", async (c) => {
  const mint = c.req.param("mint")?.trim() ?? "";
  if (!isValidBase58Address(mint)) {
    return c.json({ error: "Invalid Solana token mint address" }, 400);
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

  // IMPORTANT: Check KV-cached RWA issuer whitelist BEFORE penalizing mint/freeze authority!
  const rwaMatch = await lookupRwaBySymbolOrMint(c.env, mint, symbol, coingeckoCoinId);
  const isVerifiedRwa = rwaMatch !== null;

  const mintAuthorityRaw = infoAttrs?.mint_authority ?? null;
  const freezeAuthorityRaw = infoAttrs?.freeze_authority ?? null;
  const mintAuthorityEnabled = isAuthorityEnabled(mintAuthorityRaw);
  const freezeAuthorityEnabled = isAuthorityEnabled(freezeAuthorityRaw);

  const reserveUsd = parseFiniteNumber(dataAttrs?.total_reserve_in_usd);
  const gtScore = parseFiniteNumber(infoAttrs?.gt_score);
  const top10Pct = parseFiniteNumber(infoAttrs?.holders?.distribution_percentage?.top_10);
  const isNsfw = infoAttrs?.is_nsfw === true;

  let riskScore = 0;
  const flags: Array<{ code: string; severity: "info" | "warning" | "high"; message: string }> = [];

  if (isVerifiedRwa) {
    flags.push({
      code: "VERIFIED_RWA_ISSUER",
      severity: "info",
      message: `Verified RWA token (${rwaMatch.issuerName}) — regulated mint/freeze controls are expected and not penalized.`,
    });
  } else {
    if (mintAuthorityEnabled) {
      riskScore += 30;
      flags.push({
        code: "MINT_AUTHORITY_ENABLED",
        severity: "high",
        message: "Token mint authority is active; additional supply can be minted.",
      });
    }
    if (freezeAuthorityEnabled) {
      riskScore += 35;
      flags.push({
        code: "FREEZE_AUTHORITY_ENABLED",
        severity: "high",
        message: "Token freeze authority is active; holder accounts can be frozen.",
      });
    }
  }

  if (reserveUsd !== null) {
    if (reserveUsd < 10_000) {
      riskScore += 25;
      flags.push({
        code: "CRITICAL_LOW_LIQUIDITY",
        severity: "high",
        message: `Pool liquidity is very low ($${reserveUsd.toFixed(0)}).`,
      });
    } else if (reserveUsd < 50_000) {
      riskScore += 10;
      flags.push({
        code: "LOW_LIQUIDITY",
        severity: "warning",
        message: `Pool liquidity is modest ($${reserveUsd.toFixed(0)}).`,
      });
    }
  }

  if (top10Pct !== null) {
    if (top10Pct > 50) {
      riskScore += 20;
      flags.push({
        code: "HIGH_HOLDER_CONCENTRATION",
        severity: "high",
        message: `Top 10 holders control ${top10Pct.toFixed(1)}% of supply.`,
      });
    } else if (top10Pct > 30) {
      riskScore += 10;
      flags.push({
        code: "MODERATE_HOLDER_CONCENTRATION",
        severity: "warning",
        message: `Top 10 holders control ${top10Pct.toFixed(1)}% of supply.`,
      });
    }
  }

  if (!isVerifiedRwa && gtScore !== null && gtScore < 40) {
    riskScore += 15;
    flags.push({
      code: "LOW_GT_SCORE",
      severity: "warning",
      message: `Low GeckoTerminal score (${gtScore.toFixed(1)}/100).`,
    });
  }

  if (isNsfw) {
    riskScore += 20;
    flags.push({
      code: "NSFW_METADATA",
      severity: "warning",
      message: "Token flagged for NSFW name or symbol.",
    });
  }

  riskScore = Math.min(100, riskScore);
  const riskLevel = isVerifiedRwa
    ? "VERIFIED_RWA"
    : riskScore >= 60
      ? "HIGH"
      : riskScore >= 25
        ? "MEDIUM"
        : "LOW";

  return c.json({
    mint,
    network: "solana",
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
    },
    security: {
      mintAuthority: mintAuthorityRaw,
      freezeAuthority: freezeAuthorityRaw,
      mintAuthorityEnabled,
      freezeAuthorityEnabled,
      isNsfw,
    },
    rwaVerification: isVerifiedRwa
      ? {
          verified: true,
          badge: "VERIFIED RWA ISSUER",
          issuerId: rwaMatch.issuerId,
          issuerName: rwaMatch.issuerName,
          coinId: rwaMatch.coinId,
          rwaId: rwaMatch.rwaId ?? null,
          assetType: rwaMatch.assetType ?? null,
        }
      : {
          verified: false,
          badge: null,
        },
    holders: {
      count: infoAttrs?.holders?.count ?? null,
      distributionPercentage: infoAttrs?.holders?.distribution_percentage ?? null,
      topHolders: raw.topHolders?.data?.attributes?.holders?.slice(0, 10) ?? null,
    },
    riskScore,
    riskLevel,
    flags,
    attribution: [ATTRIBUTION.geckoterminal, ATTRIBUTION.coingecko],
  });
});
