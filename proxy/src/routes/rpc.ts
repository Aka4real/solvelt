import { Hono } from "hono";
import { resolveCluster } from "../constants.js";
import { forwardRpcCall } from "../services/solanaRpc.js";
import type { Env } from "../types.js";

export const rpcRoutes = new Hono<{ Bindings: Env }>();

rpcRoutes.post("/rpc", async (c) => {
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
