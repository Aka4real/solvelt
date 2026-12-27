import { Hono } from "hono";
import { resolveCluster } from "../constants.js";
import { checkRateLimit, extractClientIp } from "../services/rateLimit.js";
import { forwardRpcCall } from "../services/solanaRpc.js";
import type { Env } from "../types.js";

export const rpcRoutes = new Hono<{ Bindings: Env }>();

const RPC_RATE_LIMIT = 120;
const RPC_RATE_WINDOW_SEC = 60;

rpcRoutes.post("/rpc", async (c) => {
  const clientIp = extractClientIp(c.req.raw);
  if (clientIp) {
    const rl = await checkRateLimit(c.env, "rpc", clientIp, RPC_RATE_LIMIT, RPC_RATE_WINDOW_SEC);
    if (!rl.allowed) {
      return c.json(
        {
          jsonrpc: "2.0",
          id: null,
          error: { code: -32005, message: "Rate limit exceeded. Please try again shortly." },
        },
        429,
        { "Retry-After": String(rl.retryAfterSec) },
      );
    }
  }

  const cluster = resolveCluster(
    c.req.query("cluster") ?? c.req.header("x-solvelt-cluster"),
    c.env.DEFAULT_CLUSTER,
  );

  let payload: unknown;
  try {
    payload = await c.req.json();
  } catch {
    return c.json(
      {
        jsonrpc: "2.0",
        id: null,
        error: { code: -32700, message: "Parse error: invalid JSON body" },
      },
      400,
    );
  }

  const { status, body } = await forwardRpcCall(c.env, cluster, payload);
  return c.json(body, status as 200);
});
