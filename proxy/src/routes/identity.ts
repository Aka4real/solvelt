import { Hono } from "hono";
import { isValidBase58Address } from "../constants.js";
import { checkWalletSgt } from "../services/identity.js";
import type { Env } from "../types.js";

export const identityRoutes = new Hono<{ Bindings: Env }>();

/** Read-only Seeker Genesis Token check. Never writes KV claim locks. */
identityRoutes.get("/v1/identity/check-sgt", async (c) => {
  const wallet = c.req.query("wallet")?.trim() ?? "";
  if (!isValidBase58Address(wallet)) {
    return c.json({ error: "Invalid Solana wallet address" }, 400);
  }

  try {
    const result = await checkWalletSgt(c.env, wallet);
    return c.json({
      wallet,
      hasSgt: result.hasSgt,
      mintCount: result.mintCount,
    });
  } catch {
    return c.json(
      { error: "Unable to query Seeker Genesis Tokens on Solana Mainnet RPC" },
      503,
    );
  }
});
