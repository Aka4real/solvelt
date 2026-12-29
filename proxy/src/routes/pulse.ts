import { Hono } from "hono";
import { ATTRIBUTION, isValidBase58Address } from "../constants.js";
import {
  CoinGeckoApiError,
  enrichHoldings24hChanges,
  fetchCatalystInsight,
  fetchTopRwaMover,
  fetchWalletPulse,
  getRwaWhitelist,
  type NormalizedWalletHolding,
} from "../services/coingecko.js";
import { getPrimarySkrHandle } from "../services/identity.js";
import type { Env } from "../types.js";

export const pulseRoutes = new Hono<{ Bindings: Env }>();

const PULSE_CACHE_TTL_SECONDS = 300;
const DUST_VALUE_USD_THRESHOLD = 0.01;

function selectTopCryptoMover(
  holdings: NormalizedWalletHolding[],
  rwaByMint: Record<string, unknown> | null,
): {
  mint: string;
  symbol: string;
  name: string;
  change24hPct: number;
  priceUsd: string | null;
  valueUsd: string | null;
} | null {
  const candidates: Array<{
    holding: NormalizedWalletHolding;
    pct: number;
    isNonDust: boolean;
    isRwa: boolean;
  }> = [];

  for (const h of holdings) {
    if (h.h24PriceChangePercentage === null || h.h24PriceChangePercentage.trim() === "") {
      continue;
    }
    const pct = Number(h.h24PriceChangePercentage);
    if (!Number.isFinite(pct)) continue;

    const valNum = h.valueUsd !== null && h.valueUsd.trim() !== "" ? Number(h.valueUsd) : NaN;
    const isNonDust = Number.isFinite(valNum) && valNum >= DUST_VALUE_USD_THRESHOLD;
    const isRwa = Boolean(rwaByMint && Object.prototype.hasOwnProperty.call(rwaByMint, h.mint));
    candidates.push({ holding: h, pct, isNonDust, isRwa });
  }

  if (candidates.length === 0) return null;

  const nonDust = candidates.filter((c) => c.isNonDust);
  const valuePool = nonDust.length > 0 ? nonDust : candidates;
  const cryptoPool = valuePool.filter((c) => !c.isRwa);
  const pool = cryptoPool.length > 0 ? cryptoPool : valuePool;

  let best = pool[0];
  for (let i = 1; i < pool.length; i++) {
    if (Math.abs(pool[i].pct) > Math.abs(best.pct)) {
      best = pool[i];
    }
  }

  return {
    mint: best.holding.mint,
    symbol: best.holding.symbol,
    name: best.holding.name,
    change24hPct: best.pct,
    priceUsd: best.holding.priceUsd,
    valueUsd: best.holding.valueUsd,
  };
}

pulseRoutes.get("/v1/wallet/:addr/pulse", async (c) => {
  const addr = c.req.param("addr")?.trim() ?? "";
  if (!isValidBase58Address(addr)) {
    return c.json({ error: "Invalid Solana wallet address" }, 400);
  }

  const cacheKey = `pulse:solana:v3:${addr}`;
  try {
    const cached = await c.env.SOLVELT_KV?.get<Record<string, unknown>>(cacheKey, "json");
    if (cached && cached.walletAddress) {
      return c.json({ ...cached, cached: true });
    }
  } catch {
    // Fall through to live aggregation.
  }

  try {
    const [pulse, skrHandle, topRwaMover] = await Promise.all([
      fetchWalletPulse(c.env, addr),
      getPrimarySkrHandle(c.env, addr),
      fetchTopRwaMover(c.env),
    ]);

    const [enrichedHoldings, rwaWhitelist] = await Promise.all([
      enrichHoldings24hChanges(c.env, pulse.holdings),
      getRwaWhitelist(c.env).catch(() => null),
    ]);

    const topCryptoMover = selectTopCryptoMover(
      enrichedHoldings,
      rwaWhitelist?.byMint ?? null,
    );

    const coinIds = enrichedHoldings
      .map((h) => h.coingeckoCoinId)
      .filter((id): id is string => Boolean(id));
    const catalyst = await fetchCatalystInsight(c.env, coinIds);

    const payload = {
      ...pulse,
      holdings: enrichedHoldings,
      skrHandle,
      topCryptoMover,
      topRwaMover,
      catalyst,
      cached: false,
      updatedAt: new Date().toISOString(),
      attribution: [ATTRIBUTION.coingecko, ATTRIBUTION.geckoterminal],
    };

    try {
      await c.env.SOLVELT_KV?.put(cacheKey, JSON.stringify(payload), {
        expirationTtl: PULSE_CACHE_TTL_SECONDS,
      });
    } catch {
      // Non-fatal.
    }

    return c.json(payload);
  } catch (err) {
    if (err instanceof CoinGeckoApiError) {
      return c.json(
        {
          error:
            err.status === 401 || err.status === 403
              ? "CoinGecko Analyst+ API key required for wallet balance/PnL endpoints"
              : err.message,
        },
        err.status as 502,
      );
    }
    return c.json({ error: "Failed to fetch wallet pulse" }, 502);
  }
});
