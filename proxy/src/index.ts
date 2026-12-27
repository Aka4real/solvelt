import { Hono } from "hono";
import { cors } from "hono/cors";
import { redactErrorMessage, resolveCluster, usdcMintForCluster } from "./constants.js";
import { authRoutes } from "./routes/auth.js";
import { fiatRoutes } from "./routes/fiat.js";
import { identityRoutes } from "./routes/identity.js";
import { rwasRoutes } from "./routes/rwas.js";
import { posRoutes } from "./routes/pos.js";
import { profileRoutes } from "./routes/profile.js";
import { pulseRoutes } from "./routes/pulse.js";
import { receiptsRoutes } from "./routes/receipts.js";
import { rpcRoutes } from "./routes/rpc.js";
import { wellKnownRoutes } from "./routes/wellKnown.js";
import { xrayRoutes } from "./routes/xray.js";
import { getCachedRwaWhitelistCount } from "./services/coingecko.js";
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

app.get("/healthz", async (c) => {
  const rwaWhitelistCount = await getCachedRwaWhitelistCount(c.env);
  return c.json({
    ok: true,
    clusters: ["devnet", "mainnet-beta"],
    rwaWhitelistCount,
    d1Configured: Boolean(c.env?.SOLVELT_DB),
    timestamp: new Date().toISOString(),
  });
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
app.route("/", identityRoutes);
app.route("/", rwasRoutes);
app.route("/", authRoutes);
app.route("/", profileRoutes);
app.route("/", receiptsRoutes);

export default app;
