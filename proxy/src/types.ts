export type Cluster = "devnet" | "mainnet";

export interface Env {
  SOLVELT_KV: KVNamespace;
  ANDROID_PACKAGE_NAME: string;
  DEFAULT_CLUSTER: string;
  COINGECKO_API_KEY?: string;
  /** Set to "demo" when using a CoinGecko Demo key (`x-cg-demo-api-key`); defaults to Pro. */
  COINGECKO_API_TIER?: string;
  JUPITER_API_KEY?: string;
  SOLANA_MAINNET_RPC_URL?: string;
  SOLANA_DEVNET_RPC_URL?: string;
  ANDROID_DEBUG_SHA256?: string;
  ANDROID_RELEASE_SHA256?: string;
}

export interface AttributionLink {
  provider: "coingecko" | "geckoterminal";
  text: string;
  url: string;
}

export interface RwaWhitelistEntry {
  mint: string;
  coinId: string;
  symbol: string;
  name: string;
  issuerId: string;
  issuerName: string;
  assetType?: string;
  rwaId?: string;
}

export interface RwaWhitelistSnapshot {
  updatedAt: string;
  byMint: Record<string, RwaWhitelistEntry>;
  bySymbol: Record<string, RwaWhitelistEntry[]>;
}
