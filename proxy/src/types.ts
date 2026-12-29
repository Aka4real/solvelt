export type Cluster = "devnet" | "mainnet-beta";

export type RouteMode = "USDC_DIRECT" | "SOL_DIRECT_DEVNET" | "JUP_V2_EXACT_IN";

export type VerifyReceiptStatus = "PAID" | "UNDERPAID" | "PENDING" | "FAILED" | "REPLAYED";

export interface Env {
  SOLVELT_KV: KVNamespace;
  SOLVELT_DB?: D1Database;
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
  rwaId: string;
  rwaSymbol: string;
  rwaName: string;
  assetType?: string;
  issuerId: string;
  issuerName: string;
}

export interface RwaWhitelistSnapshot {
  updatedAt: string;
  byMint: Record<string, RwaWhitelistEntry>;
  bySymbol: Record<string, RwaWhitelistEntry[]>;
}

export type AccountRole = "personal" | "merchant" | "both";

export type AuthProvider = "email" | "wallet" | "both";

export type MerchantTier = "commercial" | "personal";

export type WalletClusterWire = "devnet" | "mainnet-beta";

export interface UserWalletDto {
  id: string;
  cluster: WalletClusterWire;
  address: string;
  label: string;
  isActive: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AccountPreferencesDto {
  defaultCurrency: string;
  defaultSlippageBps: number;
  autoWatchPayments: boolean;
  cloudReceiptsEnabled: boolean;
  requireConfirmHighValue: boolean;
  hideBalancesByDefault: boolean;
  soundboxEnabled: boolean;
  notifyPaymentConfirmed: boolean;
  notifyFraudAlerts: boolean;
  notifyWatchlistMovers: boolean;
  notifySecurityAlerts: boolean;
}

export interface AccountSessionInfoDto {
  id: string;
  deviceLabel: string;
  createdAt: string;
  expiresAt: string;
  isCurrent: boolean;
}

export interface UserProfileDto {
  id: string;
  email: string | null;
  walletAddress: string | null;
  authProvider: AuthProvider;
  hasPassword: boolean;
  accountRole: AccountRole;
  fullName: string;
  displayHandle: string;
  phone: string;
  country: string;
  preferredCurrency: string;
  onboardingCompleted: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface MerchantProfileDto {
  userId: string;
  merchantTier: MerchantTier;
  businessName: string;
  businessCategory: string;
  businessAddress: string;
  businessEmail: string;
  businessPhone: string;
  taxId: string;
  taxRateBps: number;
  taxLabel: string;
  invoicePrefix: string;
  defaultCurrency: string;
  receivingWallet: string;
  receiptFooter: string;
  logoBase64: string;
  isRegistered: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AuthResponseDto {
  token: string;
  expiresAt: string;
  isNewUser: boolean;
  user: UserProfileDto;
  merchant: MerchantProfileDto;
  wallets: UserWalletDto[];
  preferences: AccountPreferencesDto;
}

export interface WalletNonceResponseDto {
  nonce: string;
  domain: string;
  uri: string;
  statement: string;
  issuedAt: string;
  expirationTime: string;
  message: string;
}

export interface CloudReceiptDto {
  invoiceId: string;
  cluster: string;
  fiatDisplay: string;
  subtotalFiatDisplay: string;
  taxLabel: string;
  taxRateBps: number;
  taxFiatDisplay: string;
  receivedDisplay: string;
  receivedUsdcEquivalent: number;
  settlementSymbol: string;
  receivedAtomic: string;
  merchantLabel: string;
  merchantPubkey: string;
  signature: string;
  explorerUrl: string;
  slot: number | null;
  tipPercent: number;
  splitCount: number;
  itemNote: string;
  verifiedAtEpochMs: number;
}
