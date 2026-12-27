import { Hono } from "hono";
import {
  explorerTxUrl,
  isValidBase58Address,
  isValidBase58Signature,
  resolveCluster,
} from "../constants.js";
import {
  AccountError,
  requireDb,
  requireSession,
  sanitizeText,
} from "../services/accountDb.js";
import type { CloudReceiptDto, Env } from "../types.js";

export const receiptsRoutes = new Hono<{ Bindings: Env }>();

interface DbMerchantReceiptRow {
  user_id: string;
  signature: string;
  invoice_id: string;
  cluster: string;
  fiat_display: string;
  subtotal_fiat_display: string;
  tax_label: string;
  tax_rate_bps: number;
  tax_fiat_display: string;
  received_display: string;
  received_usdc_equivalent: number;
  settlement_symbol: string;
  received_atomic: string;
  merchant_label: string;
  merchant_pubkey: string;
  explorer_url: string;
  slot: number | null;
  tip_percent: number;
  split_count: number;
  item_note: string;
  verified_at_epoch_ms: number;
  created_at: string;
}

function handleAccountError(err: unknown) {
  if (err instanceof AccountError) {
    return { status: err.status as 400 | 401 | 404 | 409 | 500 | 503, message: err.message };
  }
  return null;
}

function mapReceiptRow(row: DbMerchantReceiptRow): CloudReceiptDto {
  return {
    invoiceId: row.invoice_id,
    cluster: row.cluster,
    fiatDisplay: row.fiat_display ?? "",
    subtotalFiatDisplay: row.subtotal_fiat_display ?? "",
    taxLabel: row.tax_label ?? "VAT",
    taxRateBps: Number(row.tax_rate_bps ?? 0),
    taxFiatDisplay: row.tax_fiat_display ?? "",
    receivedDisplay: row.received_display ?? "",
    receivedUsdcEquivalent: Number(row.received_usdc_equivalent ?? 0),
    settlementSymbol: row.settlement_symbol ?? "USDC",
    receivedAtomic: row.received_atomic ?? "0",
    merchantLabel: row.merchant_label ?? "",
    merchantPubkey: row.merchant_pubkey ?? "",
    signature: row.signature,
    explorerUrl: row.explorer_url ?? "",
    slot: row.slot === null || row.slot === undefined ? null : Number(row.slot),
    tipPercent: Number(row.tip_percent ?? 0),
    splitCount: Number(row.split_count ?? 1),
    itemNote: row.item_note ?? "",
    verifiedAtEpochMs: Number(row.verified_at_epoch_ms ?? 0),
  };
}

function parseBoundedInt(raw: unknown, fallback: number, min: number, max: number): number {
  if (raw === undefined || raw === null) return fallback;
  const num = typeof raw === "number" ? raw : Number(raw);
  if (!Number.isFinite(num) || !Number.isInteger(num) || num < min || num > max) {
    return fallback;
  }
  return num;
}

receiptsRoutes.get("/v1/receipts", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));

    const limitParam = c.req.query("limit");
    const rawLimit = limitParam ? Number(limitParam) : 100;
    const limit = Number.isFinite(rawLimit)
      ? Math.max(1, Math.min(200, Math.floor(rawLimit)))
      : 100;

    const result = await db
      .prepare(
        `SELECT * FROM merchant_receipts
         WHERE user_id = ?
         ORDER BY verified_at_epoch_ms DESC
         LIMIT ?`,
      )
      .bind(session.user.id, limit)
      .all<DbMerchantReceiptRow>();

    const receipts = (result.results ?? []).map(mapReceiptRow);
    return c.json({ receipts }, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

receiptsRoutes.post("/v1/receipts", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));

    let body: Partial<CloudReceiptDto>;
    try {
      body = await c.req.json<Partial<CloudReceiptDto>>();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const signature = typeof body.signature === "string" ? body.signature.trim() : "";
    if (!isValidBase58Signature(signature)) {
      return c.json({ error: "Invalid Solana transaction signature" }, 400);
    }

    const invoiceId = sanitizeText(body.invoiceId, 128);
    if (!invoiceId) {
      return c.json({ error: "invoiceId is required" }, 400);
    }

    const merchantPubkey =
      typeof body.merchantPubkey === "string" ? body.merchantPubkey.trim() : "";
    if (!isValidBase58Address(merchantPubkey)) {
      return c.json({ error: "Invalid merchantPubkey" }, 400);
    }

    const receivedAtomic =
      typeof body.receivedAtomic === "string" ? body.receivedAtomic.trim() : "";
    if (!/^\d+$/.test(receivedAtomic) || receivedAtomic.length > 40) {
      return c.json({ error: "receivedAtomic must be a non-negative integer string" }, 400);
    }

    const receivedDisplay = sanitizeText(body.receivedDisplay, 64);
    if (!receivedDisplay) {
      return c.json({ error: "receivedDisplay is required" }, 400);
    }

    const cluster = resolveCluster(
      typeof body.cluster === "string" ? body.cluster : undefined,
      c.env.DEFAULT_CLUSTER,
    );
    const fiatDisplay = sanitizeText(body.fiatDisplay, 64);
    const subtotalFiatDisplay = sanitizeText(body.subtotalFiatDisplay, 64);
    const taxLabel = sanitizeText(body.taxLabel, 16, "VAT") || "VAT";
    const taxRateBps = parseBoundedInt(body.taxRateBps, 0, 0, 5000);
    const taxFiatDisplay = sanitizeText(body.taxFiatDisplay, 64);
    const rawUsdcEq =
      typeof body.receivedUsdcEquivalent === "number" ? body.receivedUsdcEquivalent : 0;
    const receivedUsdcEquivalent =
      Number.isFinite(rawUsdcEq) && rawUsdcEq >= 0 ? rawUsdcEq : 0;
    const settlementSymbol = sanitizeText(body.settlementSymbol, 16, "USDC") || "USDC";
    const merchantLabel = sanitizeText(body.merchantLabel, 100);
    const rawExplorerUrl = sanitizeText(body.explorerUrl, 256);
    const explorerUrl = rawExplorerUrl.startsWith("https://explorer.solana.com/")
      ? rawExplorerUrl
      : explorerTxUrl(signature, cluster);
    const slot =
      body.slot === null || body.slot === undefined
        ? null
        : typeof body.slot === "number" && Number.isInteger(body.slot) && body.slot >= 0
          ? body.slot
          : null;
    const tipPercent = parseBoundedInt(body.tipPercent, 0, 0, 100);
    const splitCount = parseBoundedInt(body.splitCount, 1, 1, 100);
    const itemNote = sanitizeText(body.itemNote, 200);
    const rawVerifiedAt = body.verifiedAtEpochMs;
    const verifiedAtEpochMs =
      typeof rawVerifiedAt === "number" && Number.isFinite(rawVerifiedAt) && rawVerifiedAt > 0
        ? Math.floor(rawVerifiedAt)
        : Date.now();
    const now = new Date().toISOString();

    await db
      .prepare(
        `INSERT INTO merchant_receipts (
          user_id, signature, invoice_id, cluster, fiat_display, subtotal_fiat_display,
          tax_label, tax_rate_bps, tax_fiat_display, received_display,
          received_usdc_equivalent, settlement_symbol, received_atomic, merchant_label,
          merchant_pubkey, explorer_url, slot, tip_percent, split_count, item_note,
          verified_at_epoch_ms, created_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(user_id, signature) DO UPDATE SET
          invoice_id = excluded.invoice_id,
          cluster = excluded.cluster,
          fiat_display = excluded.fiat_display,
          subtotal_fiat_display = excluded.subtotal_fiat_display,
          tax_label = excluded.tax_label,
          tax_rate_bps = excluded.tax_rate_bps,
          tax_fiat_display = excluded.tax_fiat_display,
          received_display = excluded.received_display,
          received_usdc_equivalent = excluded.received_usdc_equivalent,
          settlement_symbol = excluded.settlement_symbol,
          received_atomic = excluded.received_atomic,
          merchant_label = excluded.merchant_label,
          merchant_pubkey = excluded.merchant_pubkey,
          explorer_url = excluded.explorer_url,
          slot = excluded.slot,
          tip_percent = excluded.tip_percent,
          split_count = excluded.split_count,
          item_note = excluded.item_note,
          verified_at_epoch_ms = excluded.verified_at_epoch_ms`,
      )
      .bind(
        session.user.id,
        signature,
        invoiceId,
        cluster,
        fiatDisplay,
        subtotalFiatDisplay,
        taxLabel,
        taxRateBps,
        taxFiatDisplay,
        receivedDisplay,
        receivedUsdcEquivalent,
        settlementSymbol,
        receivedAtomic,
        merchantLabel,
        merchantPubkey,
        explorerUrl,
        slot,
        tipPercent,
        splitCount,
        itemNote,
        verifiedAtEpochMs,
        now,
      )
      .run();

    const receipt: CloudReceiptDto = {
      invoiceId,
      cluster,
      fiatDisplay,
      subtotalFiatDisplay,
      taxLabel,
      taxRateBps,
      taxFiatDisplay,
      receivedDisplay,
      receivedUsdcEquivalent,
      settlementSymbol,
      receivedAtomic,
      merchantLabel,
      merchantPubkey,
      signature,
      explorerUrl,
      slot,
      tipPercent,
      splitCount,
      itemNote,
      verifiedAtEpochMs,
    };

    return c.json({ ok: true, receipt }, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

receiptsRoutes.delete("/v1/receipts/:signature", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));

    const signature = c.req.param("signature")?.trim() ?? "";
    if (!isValidBase58Signature(signature)) {
      return c.json({ error: "Invalid Solana transaction signature" }, 400);
    }

    await db
      .prepare("DELETE FROM merchant_receipts WHERE user_id = ? AND signature = ?")
      .bind(session.user.id, signature)
      .run();

    return c.json({ ok: true }, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});
