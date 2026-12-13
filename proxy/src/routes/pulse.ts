import { Hono } from "hono";
import { ATTRIBUTION, isValidBase58Address } from "../constants.js";
import {
  CoinGeckoApiError,
  fetchCatalystInsight,
  fetchTopRwaMover,
  fetchWalletPulse,
} from "../services/coingecko.js";
import { getPrimarySkrHandle } from "../services/identity.js";
import type { Env } from "../types.js";

export const pulseRoutes = new Hono<{ Bindings: Env }>();

const PULSE_CACHE_TTL_SECONDS = 300;

pulseRoutes.get("/v1/wallet/:addr/pulse", async (c) => {
  const addr = c.req.param("addr")?.trim() ?? "";
  if (!isValidBase58Address(addr)) {
    return c.json({ error: "Invalid Solana wallet address" }, 400);
  }

  const cacheKey = `pulse:solana:v2:${addr}`;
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

    let topCryptoMover: {
      mint: string;
      symbol: string;
      name: string;
      change24hPct: number;
      priceUsd: string | null;
      valueUsd: string | null;
    } | null = null;

    for (const h of pulse.holdings) {
      const pct = h.h24PriceChangePercentage ? Number(h.h24PriceChangePercentage) : NaN;
      if (!Number.isFinite(pct)) continue;
      if (!topCryptoMover || Math.abs(pct) > Math.abs(topCryptoMover.change24hPct)) {
        topCryptoMover = {
          mint: h.mint,
          symbol: h.symbol,
          name: h.name,
          change24hPct: pct,
          priceUsd: h.priceUsd,
          valueUsd: h.valueUsd,
        };
      }
    }

    const coinIds = pulse.holdings
      .map((h) => h.coingeckoCoinId)
      .filter((id): id is string => Boolean(id));
    const catalyst = await fetchCatalystInsight(c.env, coinIds);

    const payload = {
      ...pulse,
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
