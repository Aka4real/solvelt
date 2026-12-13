import { Hono } from "hono";
import { sanitizeFiatCurrencies } from "../constants.js";
import { CoinGeckoApiError, fetchFiatRates } from "../services/coingecko.js";
import type { Env } from "../types.js";

export const fiatRoutes = new Hono<{ Bindings: Env }>();

fiatRoutes.get("/v1/fiat/rates", async (c) => {
  const currencies = sanitizeFiatCurrencies(c.req.query("currencies"));
  try {
    const payload = await fetchFiatRates(c.env, currencies);
    return c.json(payload, 200, {
      "Cache-Control": "public, max-age=30",
    });
  } catch (err) {
    if (err instanceof CoinGeckoApiError) {
      return c.json({ error: err.message }, err.status as 502);
    }
    return c.json({ error: "Failed to fetch fiat rates" }, 502);
  }
});
