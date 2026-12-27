-- SolVelt Replay Protection & Authenticated Cloud Receipts

CREATE TABLE IF NOT EXISTS claimed_receipts (
  signature TEXT PRIMARY KEY,
  cluster TEXT NOT NULL,
  invoice_id TEXT NOT NULL,
  merchant_pubkey TEXT NOT NULL,
  expected_mint TEXT NOT NULL,
  received_atomic TEXT NOT NULL,
  claimed_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS merchant_receipts (
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  signature TEXT NOT NULL,
  invoice_id TEXT NOT NULL,
  cluster TEXT NOT NULL,
  fiat_display TEXT NOT NULL DEFAULT '',
  subtotal_fiat_display TEXT NOT NULL DEFAULT '',
  tax_label TEXT NOT NULL DEFAULT 'VAT',
  tax_rate_bps INTEGER NOT NULL DEFAULT 0,
  tax_fiat_display TEXT NOT NULL DEFAULT '',
  received_display TEXT NOT NULL,
  received_usdc_equivalent REAL NOT NULL DEFAULT 0,
  settlement_symbol TEXT NOT NULL DEFAULT 'USDC',
  received_atomic TEXT NOT NULL,
  merchant_label TEXT NOT NULL DEFAULT '',
  merchant_pubkey TEXT NOT NULL,
  explorer_url TEXT NOT NULL DEFAULT '',
  slot INTEGER,
  tip_percent INTEGER NOT NULL DEFAULT 0,
  split_count INTEGER NOT NULL DEFAULT 1,
  item_note TEXT NOT NULL DEFAULT '',
  verified_at_epoch_ms INTEGER NOT NULL,
  created_at TEXT NOT NULL,
  PRIMARY KEY (user_id, signature)
);

CREATE INDEX IF NOT EXISTS idx_merchant_receipts_user_time
  ON merchant_receipts(user_id, verified_at_epoch_ms DESC);
