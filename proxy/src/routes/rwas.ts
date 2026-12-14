import { Hono } from "hono";
import { redactErrorMessage } from "../constants.js";
import {
  CoinGeckoApiError,
  fetchSolanaRwaMarkets,
} from "../services/coingecko.js";
import type { Env } from "../types.js";

export const rwasRoutes = new Hono<{ Bindings: Env }>();

rwasRoutes.get("/v1/rwas/solana", async (c) => {
  try {
    const payload = await fetchSolanaRwaMarkets(c.env);
    return c.json(payload);
  } catch (err) {
    if (err instanceof CoinGeckoApiError) {
      const status = err.status === 429 ? 429 : 502;
      return c.json(
        {
          error: "COINGECKO_RWA_ERROR",
          message: err.message,
        },
        status,
      );
    }
    return c.json(
      {
        error: "RWA_MARKETS_ERROR",
        message: redactErrorMessage(err, [c.env.COINGECKO_API_KEY]),
      },
      500,
    );
  }
});
