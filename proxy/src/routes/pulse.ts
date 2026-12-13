import { Hono } from "hono";
import { ATTRIBUTION, isValidBase58Address } from "../constants.js";
import { CoinGeckoApiError, fetchWalletPulse } from "../services/coingecko.js";
import type { Env } from "../types.js";

export const pulseRoutes = new Hono<{ Bindings: Env }>();

pulseRoutes.get("/v1/wallet/:addr/pulse", async (c) => {
  const addr = c.req.param("addr")?.trim() ?? "";
  if (!isValidBase58Address(addr)) {
    return c.json({ error: "Invalid Solana wallet address" }, 400);
  }

  try {
    const pulse = await fetchWalletPulse(c.env, addr);
    return c.json({
      ...pulse,
      attribution: [ATTRIBUTION.coingecko, ATTRIBUTION.geckoterminal],
    });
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
