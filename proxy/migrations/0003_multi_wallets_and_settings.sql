-- SolVelt Multi-Wallets, Merchant Tiers & Synced Account Settings

ALTER TABLE merchant_profiles ADD COLUMN merchant_tier TEXT NOT NULL DEFAULT 'commercial';

ALTER TABLE users ADD COLUMN settings_json TEXT NOT NULL DEFAULT '{}';

CREATE TABLE IF NOT EXISTS user_wallets (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  cluster TEXT NOT NULL,
  address TEXT NOT NULL,
  label TEXT NOT NULL DEFAULT '',
  is_active INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  UNIQUE(user_id, cluster, address)
);

CREATE INDEX IF NOT EXISTS idx_user_wallets_user_cluster
  ON user_wallets(user_id, cluster);
