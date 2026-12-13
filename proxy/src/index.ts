import { Hono } from "hono";
import { cors } from "hono/cors";
import { redactErrorMessage, resolveCluster, usdcMintForCluster } from "./constants.js";
import { fiatRoutes } from "./routes/fiat.js";
import { posRoutes } from "./routes/pos.js";
import { pulseRoutes } from "./routes/pulse.js";
import { rpcRoutes } from "./routes/rpc.js";
import { wellKnownRoutes } from "./routes/wellKnown.js";
import { xrayRoutes } from "./routes/xray.js";
import type { Env } from "./types.js";

export const app = new Hono<{ Bindings: Env }>();

app.use("*", cors());

app.onError((err, c) => {
  const message = redactErrorMessage(err, [
    c.env?.COINGECKO_API_KEY,
    c.env?.JUPITER_API_KEY,
    c.env?.SOLANA_MAINNET_RPC_URL,
    c.env?.SOLANA_DEVNET_RPC_URL,
  ]);
  return c.json({ error: message }, 500);
});

app.get("/health", (c) => {
  const defaultCluster = resolveCluster(c.env?.DEFAULT_CLUSTER);
  return c.json({
    ok: true,
    service: "solvelt-proxy",
    defaultCluster,
    usdcMint: usdcMintForCluster(defaultCluster),
  });
});

app.route("/", wellKnownRoutes);
app.route("/", rpcRoutes);
app.route("/", fiatRoutes);
app.route("/", posRoutes);
app.route("/", xrayRoutes);
app.route("/", pulseRoutes);

export default app;
