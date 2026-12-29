import { DEFAULT_FIAT_CURRENCIES, isValidBase58Address } from "../constants.js";
import type {
  AccountPreferencesDto,
  AccountRole,
  AccountSessionInfoDto,
  AuthProvider,
  Env,
  MerchantProfileDto,
  MerchantTier,
  UserProfileDto,
  UserWalletDto,
  WalletClusterWire,
} from "../types.js";
import { generateSessionToken, sha256Hex } from "./authCrypto.js";

const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000;
const SKR_DOMAIN_REGEX = /^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.skr$/i;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const INVOICE_PREFIX_REGEX = /^[A-Z0-9]{2,6}$/;
const LOGO_DATA_URI_REGEX = /^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/;
const MAX_LOGO_LENGTH = 130_000;

export class AccountError extends Error {
  constructor(
    public readonly status: number,
    message: string,
  ) {
    super(message);
    this.name = "AccountError";
  }
}

export interface DbUserRow {
  id: string;
  email: string | null;
  password_hash: string | null;
  password_salt: string | null;
  wallet_address: string | null;
  auth_provider: string;
  account_role: string;
  full_name: string;
  display_handle: string;
  phone: string;
  country: string;
  preferred_currency: string;
  onboarding_completed: number;
  settings_json?: string | null;
  created_at: string;
  updated_at: string;
}

export interface DbMerchantRow {
  user_id: string;
  merchant_tier?: string | null;
  business_name: string;
  business_category: string;
  business_address: string;
  business_email: string;
  business_phone: string;
  tax_id: string;
  tax_rate_bps: number;
  tax_label: string;
  invoice_prefix: string;
  default_currency: string;
  receiving_wallet: string;
  receipt_footer: string;
  logo_base64: string;
  is_registered: number;
  created_at: string;
  updated_at: string;
}

export interface DbUserWalletRow {
  id: string;
  user_id: string;
  cluster: string;
  address: string;
  label: string;
  is_active: number;
  created_at: string;
  updated_at: string;
}

export interface DbWalletNonceRow {
  nonce: string;
  wallet_address: string | null;
  domain: string;
  message: string;
  expires_at: string;
  used_at: string | null;
  created_at: string;
}

export const DEFAULT_ACCOUNT_PREFERENCES: AccountPreferencesDto = {
  defaultCurrency: "ngn",
  defaultSlippageBps: 100,
  autoWatchPayments: true,
  cloudReceiptsEnabled: true,
  requireConfirmHighValue: true,
  hideBalancesByDefault: false,
  soundboxEnabled: true,
  notifyPaymentConfirmed: true,
  notifyFraudAlerts: true,
  notifyWatchlistMovers: true,
  notifySecurityAlerts: true,
};

const PREFERENCE_BOOLEAN_KEYS = [
  "autoWatchPayments",
  "cloudReceiptsEnabled",
  "requireConfirmHighValue",
  "hideBalancesByDefault",
  "soundboxEnabled",
  "notifyPaymentConfirmed",
  "notifyFraudAlerts",
  "notifyWatchlistMovers",
  "notifySecurityAlerts",
] as const;

export function requireDb(env: Env): D1Database {
  if (!env.SOLVELT_DB) {
    throw new AccountError(503, "Account database (SOLVELT_DB) is not configured");
  }
  return env.SOLVELT_DB;
}

export function extractBearerToken(authHeader?: string | null): string | null {
  if (!authHeader) return null;
  const match = /^Bearer\s+(.+)$/i.exec(authHeader.trim());
  const token = match?.[1]?.trim();
  return token && token.length >= 16 ? token : null;
}

export function normalizeEmail(raw: unknown): string {
  if (typeof raw !== "string") {
    throw new AccountError(400, "Email is required");
  }
  const email = raw.trim().toLowerCase();
  if (!email || email.length > 254 || !EMAIL_REGEX.test(email)) {
    throw new AccountError(400, "Enter a valid email address");
  }
  return email;
}

export function normalizeOptionalEmail(raw: unknown): string | null {
  if (raw === null || raw === undefined) return null;
  if (typeof raw !== "string") {
    throw new AccountError(400, "Email must be a string");
  }
  const trimmed = raw.trim().toLowerCase();
  if (!trimmed) return null;
  if (trimmed.length > 254 || !EMAIL_REGEX.test(trimmed)) {
    throw new AccountError(400, "Enter a valid email address");
  }
  return trimmed;
}

export function validatePassword(raw: unknown, fieldLabel = "Password"): string {
  if (typeof raw !== "string" || raw.length < 8 || raw.length > 128) {
    throw new AccountError(400, `${fieldLabel} must be between 8 and 128 characters`);
  }
  return raw;
}

export function validateAccountRole(raw: unknown): AccountRole {
  if (typeof raw !== "string") {
    throw new AccountError(400, "accountRole must be personal, merchant, or both");
  }
  const clean = raw.trim().toLowerCase();
  if (clean === "personal" || clean === "merchant" || clean === "both") {
    return clean;
  }
  throw new AccountError(400, "accountRole must be personal, merchant, or both");
}

export function validateMerchantTier(raw: unknown): MerchantTier {
  if (raw === undefined || raw === null) return "commercial";
  if (typeof raw !== "string") {
    throw new AccountError(400, "merchantTier must be commercial or personal");
  }
  const clean = raw.trim().toLowerCase();
  if (clean === "commercial" || clean === "personal") {
    return clean;
  }
  throw new AccountError(400, "merchantTier must be commercial or personal");
}

export function validateWalletCluster(
  raw: unknown,
  fallback?: WalletClusterWire,
): WalletClusterWire {
  if (raw === undefined || raw === null || (typeof raw === "string" && !raw.trim())) {
    if (fallback) return fallback;
    throw new AccountError(400, "cluster must be devnet or mainnet-beta");
  }
  if (typeof raw !== "string") {
    throw new AccountError(400, "cluster must be devnet or mainnet-beta");
  }
  const clean = raw.trim().toLowerCase();
  if (clean === "devnet" || clean === "mainnet-beta") {
    return clean;
  }
  throw new AccountError(400, "cluster must be devnet or mainnet-beta");
}

export function validateCurrency(raw: unknown, fallback = "ngn"): string {
  if (raw === undefined || raw === null) return fallback;
  if (typeof raw !== "string") {
    throw new AccountError(400, "Currency code must be a string");
  }
  const code = raw.trim().toLowerCase();
  if (!code) return fallback;
  if (!(DEFAULT_FIAT_CURRENCIES as readonly string[]).includes(code)) {
    throw new AccountError(
      400,
      `Unsupported currency '${code}'. Allowed: ${DEFAULT_FIAT_CURRENCIES.join(", ")}`,
    );
  }
  return code;
}

export function parsePreferencesJson(
  raw: string | null | undefined,
  fallbackCurrency?: string,
): AccountPreferencesDto {
  const safeCurrency =
    fallbackCurrency &&
    (DEFAULT_FIAT_CURRENCIES as readonly string[]).includes(fallbackCurrency.trim().toLowerCase())
      ? fallbackCurrency.trim().toLowerCase()
      : DEFAULT_ACCOUNT_PREFERENCES.defaultCurrency;

  const base: AccountPreferencesDto = {
    ...DEFAULT_ACCOUNT_PREFERENCES,
    defaultCurrency: safeCurrency,
  };

  if (!raw || typeof raw !== "string") return base;
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return base;
  }
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    return base;
  }

  const obj = parsed as Record<string, unknown>;
  const rawCurrency = obj.defaultCurrency;
  const defaultCurrency =
    typeof rawCurrency === "string" &&
    (DEFAULT_FIAT_CURRENCIES as readonly string[]).includes(rawCurrency.trim().toLowerCase())
      ? rawCurrency.trim().toLowerCase()
      : base.defaultCurrency;

  const rawSlippage = obj.defaultSlippageBps;
  const defaultSlippageBps =
    typeof rawSlippage === "number" &&
    Number.isInteger(rawSlippage) &&
    rawSlippage >= 1 &&
    rawSlippage <= 500
      ? rawSlippage
      : base.defaultSlippageBps;

  const result: AccountPreferencesDto = {
    ...base,
    defaultCurrency,
    defaultSlippageBps,
  };

  for (const key of PREFERENCE_BOOLEAN_KEYS) {
    if (typeof obj[key] === "boolean") {
      result[key] = obj[key];
    }
  }

  return result;
}

export function sanitizePreferencesPatch(
  raw: unknown,
  current: AccountPreferencesDto,
): AccountPreferencesDto {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) {
    throw new AccountError(400, "Preferences payload must be a JSON object");
  }
  const obj = raw as Record<string, unknown>;
  const next: AccountPreferencesDto = { ...current };

  if (obj.defaultCurrency !== undefined) {
    next.defaultCurrency = validateCurrency(obj.defaultCurrency, current.defaultCurrency);
  }
  if (obj.defaultSlippageBps !== undefined) {
    if (
      typeof obj.defaultSlippageBps !== "number" ||
      !Number.isInteger(obj.defaultSlippageBps) ||
      obj.defaultSlippageBps < 1 ||
      obj.defaultSlippageBps > 500
    ) {
      throw new AccountError(400, "defaultSlippageBps must be an integer between 1 and 500");
    }
    next.defaultSlippageBps = obj.defaultSlippageBps;
  }

  for (const key of PREFERENCE_BOOLEAN_KEYS) {
    if (obj[key] !== undefined) {
      if (typeof obj[key] !== "boolean") {
        throw new AccountError(400, `${key} must be a boolean`);
      }
      next[key] = obj[key];
    }
  }

  return next;
}

export function sanitizeText(raw: unknown, maxLen: number, fallback = ""): string {
  if (raw === undefined || raw === null) return fallback;
  if (typeof raw !== "string") {
    throw new AccountError(400, "Expected text value");
  }
  return raw.trim().slice(0, maxLen);
}

export function validateTaxRateBps(raw: unknown): number {
  if (raw === undefined || raw === null) return 0;
  if (typeof raw !== "number" || !Number.isInteger(raw) || raw < 0 || raw > 5000) {
    throw new AccountError(400, "taxRateBps must be an integer between 0 and 5000 (0% to 50%)");
  }
  return raw;
}

export function validateInvoicePrefix(raw: unknown): string {
  if (raw === undefined || raw === null) return "SV";
  if (typeof raw !== "string") {
    throw new AccountError(400, "invoicePrefix must be a string");
  }
  const clean = raw.trim().toUpperCase();
  if (!clean) return "SV";
  if (!INVOICE_PREFIX_REGEX.test(clean)) {
    throw new AccountError(400, "invoicePrefix must be 2 to 6 alphanumeric characters (e.g. SV, CAFE)");
  }
  return clean;
}

export function validateReceivingWallet(raw: unknown): string {
  if (raw === undefined || raw === null) return "";
  if (typeof raw !== "string") {
    throw new AccountError(400, "receivingWallet must be a string");
  }
  const trimmed = raw.trim();
  if (!trimmed) return "";
  if (SKR_DOMAIN_REGEX.test(trimmed)) {
    return trimmed.toLowerCase();
  }
  if (isValidBase58Address(trimmed)) {
    return trimmed;
  }
  throw new AccountError(
    400,
    "receivingWallet must be a valid Solana Base58 address or .skr domain",
  );
}

export function validateLogoBase64(raw: unknown): string {
  if (raw === undefined || raw === null) return "";
  if (typeof raw !== "string") {
    throw new AccountError(400, "logoBase64 must be a string");
  }
  const trimmed = raw.trim();
  if (!trimmed) return "";
  if (trimmed.length > MAX_LOGO_LENGTH) {
    throw new AccountError(400, "Business logo exceeds maximum allowed payload size (~95 KB)");
  }
  if (!LOGO_DATA_URI_REGEX.test(trimmed)) {
    throw new AccountError(
      400,
      "logoBase64 must be a valid data:image/(png|jpeg|webp);base64,... URI",
    );
  }
  return trimmed;
}

function generateWalletId(): string {
  return `wlt_${crypto.randomUUID().replace(/-/g, "")}`;
}

export function mapUserRow(row: DbUserRow): UserProfileDto {
  const role: AccountRole =
    row.account_role === "merchant" || row.account_role === "both" ? row.account_role : "personal";
  const provider: AuthProvider =
    row.auth_provider === "wallet" || row.auth_provider === "both" ? row.auth_provider : "email";
  return {
    id: row.id,
    email: row.email ?? null,
    walletAddress: row.wallet_address ?? null,
    authProvider: provider,
    hasPassword: Boolean(row.password_hash && row.password_salt),
    accountRole: role,
    fullName: row.full_name ?? "",
    displayHandle: row.display_handle ?? "",
    phone: row.phone ?? "",
    country: row.country ?? "Nigeria",
    preferredCurrency: row.preferred_currency ?? "ngn",
    onboardingCompleted: Boolean(row.onboarding_completed),
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}

export function mapMerchantRow(row: DbMerchantRow): MerchantProfileDto {
  const merchantTier: MerchantTier =
    row.merchant_tier === "personal" ? "personal" : "commercial";
  return {
    userId: row.user_id,
    merchantTier,
    businessName: row.business_name ?? "",
    businessCategory: row.business_category ?? "Retail",
    businessAddress: row.business_address ?? "",
    businessEmail: row.business_email ?? "",
    businessPhone: row.business_phone ?? "",
    taxId: row.tax_id ?? "",
    taxRateBps: Number(row.tax_rate_bps ?? 0),
    taxLabel: row.tax_label ?? "VAT",
    invoicePrefix: row.invoice_prefix ?? "SV",
    defaultCurrency: row.default_currency ?? "ngn",
    receivingWallet: row.receiving_wallet ?? "",
    receiptFooter: row.receipt_footer ?? "Thank you for your business!",
    logoBase64: row.logo_base64 ?? "",
    isRegistered: Boolean(row.is_registered),
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}

export function mapWalletRow(row: DbUserWalletRow): UserWalletDto {
  const cluster: WalletClusterWire = row.cluster === "devnet" ? "devnet" : "mainnet-beta";
  return {
    id: row.id,
    cluster,
    address: row.address,
    label: row.label ?? "",
    isActive: Boolean(row.is_active),
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}

export async function listUserWallets(db: D1Database, userId: string): Promise<UserWalletDto[]> {
  try {
    const res = await db
      .prepare(
        `SELECT id, user_id, cluster, address, label, is_active, created_at, updated_at
         FROM user_wallets
         WHERE user_id = ?
         ORDER BY cluster ASC, is_active DESC, updated_at DESC, created_at DESC`,
      )
      .bind(userId)
      .all<DbUserWalletRow>();
    return (res.results ?? []).map(mapWalletRow);
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    if (msg.includes("no such table") && msg.includes("user_wallets")) {
      return [];
    }
    throw err;
  }
}

export async function upsertUserWallet(
  db: D1Database,
  userId: string,
  input: {
    cluster: WalletClusterWire;
    address: string;
    label?: string;
    setActive?: boolean;
  },
): Promise<{ wallet: UserWalletDto; wallets: UserWalletDto[] }> {
  const cluster = validateWalletCluster(input.cluster);
  const address = typeof input.address === "string" ? input.address.trim() : "";
  if (!isValidBase58Address(address)) {
    throw new AccountError(400, "Enter a valid Solana wallet address");
  }
  const cleanLabel = input.label !== undefined ? sanitizeText(input.label, 48) : undefined;
  const now = new Date().toISOString();

  const existing = await db
    .prepare(
      `SELECT id, user_id, cluster, address, label, is_active, created_at, updated_at
       FROM user_wallets
       WHERE user_id = ? AND cluster = ? AND address = ?
       LIMIT 1`,
    )
    .bind(userId, cluster, address)
    .first<DbUserWalletRow>();

  const hasActiveOnCluster = await db
    .prepare(
      `SELECT id FROM user_wallets
       WHERE user_id = ? AND cluster = ? AND is_active = 1
       LIMIT 1`,
    )
    .bind(userId, cluster)
    .first<{ id: string }>();

  const shouldActivate =
    input.setActive === true ||
    !hasActiveOnCluster ||
    (input.setActive === undefined && !existing);

  if (shouldActivate) {
    await db
      .prepare("UPDATE user_wallets SET is_active = 0, updated_at = ? WHERE user_id = ? AND cluster = ?")
      .bind(now, userId, cluster)
      .run();
  }

  let walletId: string;
  if (existing) {
    walletId = existing.id;
    const nextLabel = cleanLabel !== undefined && cleanLabel.length > 0 ? cleanLabel : existing.label;
    const nextActive = shouldActivate ? 1 : existing.is_active;
    await db
      .prepare(
        `UPDATE user_wallets
         SET label = ?, is_active = ?, updated_at = ?
         WHERE id = ? AND user_id = ?`,
      )
      .bind(nextLabel, nextActive, now, walletId, userId)
      .run();
  } else {
    walletId = generateWalletId();
    const initialActive = shouldActivate ? 1 : 0;
    await db
      .prepare(
        `INSERT INTO user_wallets (
          id, user_id, cluster, address, label, is_active, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      )
      .bind(walletId, userId, cluster, address, cleanLabel ?? "", initialActive, now, now)
      .run();
  }

  // Backfill users.wallet_address when blank and unclaimed by another account.
  const existingOwner = await db
    .prepare("SELECT id FROM users WHERE wallet_address = ? AND id != ? LIMIT 1")
    .bind(address, userId)
    .first<{ id: string }>();
  if (!existingOwner) {
    await db
      .prepare(
        `UPDATE users
         SET wallet_address = ?, updated_at = ?
         WHERE id = ? AND (wallet_address IS NULL OR wallet_address = '')`,
      )
      .bind(address, now, userId)
      .run();
  }

  const wallets = await listUserWallets(db, userId);
  const wallet = wallets.find((w) => w.id === walletId);
  if (!wallet) {
    throw new AccountError(500, "Failed to load saved wallet");
  }
  return { wallet, wallets };
}

export async function setActiveUserWallet(
  db: D1Database,
  userId: string,
  walletId: string,
): Promise<{ wallet: UserWalletDto; wallets: UserWalletDto[] }> {
  const existing = await db
    .prepare(
      `SELECT id, user_id, cluster, address, label, is_active, created_at, updated_at
       FROM user_wallets
       WHERE id = ? AND user_id = ?
       LIMIT 1`,
    )
    .bind(walletId, userId)
    .first<DbUserWalletRow>();
  if (!existing) {
    throw new AccountError(404, "Wallet not found");
  }

  const now = new Date().toISOString();
  await db
    .prepare("UPDATE user_wallets SET is_active = 0, updated_at = ? WHERE user_id = ? AND cluster = ?")
    .bind(now, userId, existing.cluster)
    .run();
  await db
    .prepare("UPDATE user_wallets SET is_active = 1, updated_at = ? WHERE id = ? AND user_id = ?")
    .bind(now, walletId, userId)
    .run();

  const wallets = await listUserWallets(db, userId);
  const wallet = wallets.find((w) => w.id === walletId);
  if (!wallet) {
    throw new AccountError(500, "Failed to load activated wallet");
  }
  return { wallet, wallets };
}

export async function deleteUserWallet(
  db: D1Database,
  userId: string,
  walletId: string,
): Promise<UserWalletDto[]> {
  const existing = await db
    .prepare(
      `SELECT id, cluster, is_active
       FROM user_wallets
       WHERE id = ? AND user_id = ?
       LIMIT 1`,
    )
    .bind(walletId, userId)
    .first<{ id: string; cluster: string; is_active: number }>();
  if (!existing) {
    throw new AccountError(404, "Wallet not found");
  }

  await db
    .prepare("DELETE FROM user_wallets WHERE id = ? AND user_id = ?")
    .bind(walletId, userId)
    .run();

  if (Boolean(existing.is_active)) {
    const replacement = await db
      .prepare(
        `SELECT id FROM user_wallets
         WHERE user_id = ? AND cluster = ?
         ORDER BY updated_at DESC, created_at DESC
         LIMIT 1`,
      )
      .bind(userId, existing.cluster)
      .first<{ id: string }>();
    if (replacement) {
      const now = new Date().toISOString();
      await db
        .prepare("UPDATE user_wallets SET is_active = 1, updated_at = ? WHERE id = ? AND user_id = ?")
        .bind(now, replacement.id, userId)
        .run();
    }
  }

  return listUserWallets(db, userId);
}

export async function listUserSessions(
  db: D1Database,
  userId: string,
  currentTokenHash: string,
): Promise<AccountSessionInfoDto[]> {
  const res = await db
    .prepare(
      `SELECT token_hash, device_label, expires_at, created_at
       FROM sessions
       WHERE user_id = ?
       ORDER BY created_at DESC`,
    )
    .bind(userId)
    .all<{
      token_hash: string;
      device_label: string;
      expires_at: string;
      created_at: string;
    }>();

  const nowMs = Date.now();
  return (res.results ?? [])
    .filter((row) => Date.parse(row.expires_at) > nowMs)
    .map((row) => ({
      id: row.token_hash.slice(0, 16),
      deviceLabel: row.device_label ?? "",
      createdAt: row.created_at,
      expiresAt: row.expires_at,
      isCurrent: row.token_hash === currentTokenHash,
    }));
}

export async function revokeOtherSessions(
  db: D1Database,
  userId: string,
  currentTokenHash: string,
): Promise<number> {
  const res = await db
    .prepare("DELETE FROM sessions WHERE user_id = ? AND token_hash != ?")
    .bind(userId, currentTokenHash)
    .run();
  return Number(res.meta?.changes ?? 0);
}

export async function getUserBundleById(
  db: D1Database,
  userId: string,
): Promise<{
  userRow: DbUserRow;
  user: UserProfileDto;
  merchant: MerchantProfileDto;
  wallets: UserWalletDto[];
  preferences: AccountPreferencesDto;
} | null> {
  const userRow = await db
    .prepare("SELECT * FROM users WHERE id = ? LIMIT 1")
    .bind(userId)
    .first<DbUserRow>();
  if (!userRow) return null;

  let merchantRow = await db
    .prepare("SELECT * FROM merchant_profiles WHERE user_id = ? LIMIT 1")
    .bind(userId)
    .first<DbMerchantRow>();

  if (!merchantRow) {
    const now = new Date().toISOString();
    await db
      .prepare(
        `INSERT OR IGNORE INTO merchant_profiles (
          user_id, business_category, default_currency, receiving_wallet, created_at, updated_at
        ) VALUES (?, 'Retail', ?, ?, ?, ?)`,
      )
      .bind(userId, userRow.preferred_currency || "ngn", userRow.wallet_address ?? "", now, now)
      .run();
    merchantRow = await db
      .prepare("SELECT * FROM merchant_profiles WHERE user_id = ? LIMIT 1")
      .bind(userId)
      .first<DbMerchantRow>();
  }

  if (!merchantRow) {
    throw new AccountError(500, "Failed to load merchant profile");
  }

  const wallets = await listUserWallets(db, userId);
  const preferences = parsePreferencesJson(userRow.settings_json, userRow.preferred_currency);

  return {
    userRow,
    user: mapUserRow(userRow),
    merchant: mapMerchantRow(merchantRow),
    wallets,
    preferences,
  };
}

export async function createSession(
  db: D1Database,
  userId: string,
  deviceLabel = "",
): Promise<{ token: string; expiresAt: string }> {
  const { rawToken, tokenHash } = await generateSessionToken();
  const now = new Date();
  const expiresAt = new Date(now.getTime() + SESSION_TTL_MS).toISOString();
  await db
    .prepare(
      `INSERT INTO sessions (token_hash, user_id, device_label, expires_at, created_at)
       VALUES (?, ?, ?, ?, ?)`,
    )
    .bind(tokenHash, userId, deviceLabel.slice(0, 80), expiresAt, now.toISOString())
    .run();
  return { token: rawToken, expiresAt };
}

export interface SessionContext {
  rawToken: string;
  tokenHash: string;
  expiresAt: string;
  userRow: DbUserRow;
  user: UserProfileDto;
  merchant: MerchantProfileDto;
  wallets: UserWalletDto[];
  preferences: AccountPreferencesDto;
}

export async function resolveSessionFromHeader(
  db: D1Database,
  authHeader?: string | null,
): Promise<SessionContext | null> {
  const rawToken = extractBearerToken(authHeader);
  if (!rawToken) return null;

  const tokenHash = await sha256Hex(rawToken);
  const sessionRow = await db
    .prepare("SELECT token_hash, user_id, expires_at FROM sessions WHERE token_hash = ? LIMIT 1")
    .bind(tokenHash)
    .first<{ token_hash: string; user_id: string; expires_at: string }>();

  if (!sessionRow) return null;

  if (Date.parse(sessionRow.expires_at) <= Date.now()) {
    await db.prepare("DELETE FROM sessions WHERE token_hash = ?").bind(tokenHash).run();
    return null;
  }

  const bundle = await getUserBundleById(db, sessionRow.user_id);
  if (!bundle) return null;

  return {
    rawToken,
    tokenHash,
    expiresAt: sessionRow.expires_at,
    userRow: bundle.userRow,
    user: bundle.user,
    merchant: bundle.merchant,
    wallets: bundle.wallets,
    preferences: bundle.preferences,
  };
}

export async function requireSession(
  db: D1Database,
  authHeader?: string | null,
): Promise<SessionContext> {
  const session = await resolveSessionFromHeader(db, authHeader);
  if (!session) {
    throw new AccountError(401, "Authentication required. Sign in again.");
  }
  return session;
}
