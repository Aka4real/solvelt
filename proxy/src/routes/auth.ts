import { Hono } from "hono";
import { isValidBase58Address } from "../constants.js";
import {
  AccountError,
  type DbUserRow,
  type DbWalletNonceRow,
  createSession,
  extractBearerToken,
  getUserBundleById,
  listUserSessions,
  listUserWallets,
  normalizeEmail,
  requireDb,
  requireSession,
  revokeOtherSessions,
  sanitizeText,
  upsertUserWallet,
  validateCurrency,
  validatePassword,
  validateWalletCluster,
} from "../services/accountDb.js";
import {
  generateNonceHex,
  generateUserId,
  hashPassword,
  sha256Hex,
  verifyPassword,
  verifySolanaEd25519Signature,
} from "../services/authCrypto.js";
import { checkRateLimit, extractClientIp } from "../services/rateLimit.js";
import type { AuthResponseDto, Env, WalletNonceResponseDto } from "../types.js";

const WALLET_NONCE_TTL_MS = 5 * 60 * 1000;
const AUTH_RATE_LIMIT = 20;
const AUTH_RATE_WINDOW_SEC = 60;

export const authRoutes = new Hono<{ Bindings: Env }>();

function handleAccountError(err: unknown) {
  if (err instanceof AccountError) {
    return { status: err.status as 400 | 401 | 404 | 409 | 500 | 503, message: err.message };
  }
  return null;
}

authRoutes.post("/v1/auth/signup", async (c) => {
  const clientIp = extractClientIp(c.req.raw);
  if (clientIp) {
    const rl = await checkRateLimit(c.env, "auth-signup", clientIp, AUTH_RATE_LIMIT, AUTH_RATE_WINDOW_SEC);
    if (!rl.allowed) {
      return c.json(
        { error: "Too many sign-up requests. Please try again shortly." },
        429,
        { "Retry-After": String(rl.retryAfterSec) },
      );
    }
  }
  try {
    const db = requireDb(c.env);
    let body: {
      email?: unknown;
      password?: unknown;
      fullName?: unknown;
      preferredCurrency?: unknown;
      country?: unknown;
      deviceLabel?: unknown;
    };
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const email = normalizeEmail(body.email);
    const password = validatePassword(body.password);
    const fullName = sanitizeText(body.fullName, 100);
    const preferredCurrency = validateCurrency(body.preferredCurrency, "ngn");
    const country = sanitizeText(body.country, 80, "Nigeria") || "Nigeria";
    const deviceLabel = sanitizeText(body.deviceLabel, 80);

    const existing = await db
      .prepare("SELECT id FROM users WHERE email = ? LIMIT 1")
      .bind(email)
      .first<{ id: string }>();
    if (existing) {
      return c.json({ error: "An account with this email already exists" }, 409);
    }

    const { hashHex, saltHex } = await hashPassword(password);
    const userId = generateUserId();
    const now = new Date().toISOString();

    await db
      .prepare(
        `INSERT INTO users (
          id, email, password_hash, password_salt, auth_provider, account_role,
          full_name, display_handle, phone, country, preferred_currency, onboarding_completed,
          created_at, updated_at
        ) VALUES (?, ?, ?, ?, 'email', 'personal', ?, '', '', ?, ?, 0, ?, ?)`,
      )
      .bind(userId, email, hashHex, saltHex, fullName, country, preferredCurrency, now, now)
      .run();

    await db
      .prepare(
        `INSERT INTO merchant_profiles (
          user_id, business_category, default_currency, business_email, created_at, updated_at
        ) VALUES (?, 'Retail', ?, ?, ?, ?)`,
      )
      .bind(userId, preferredCurrency, email, now, now)
      .run();

    const bundle = await getUserBundleById(db, userId);
    if (!bundle) {
      return c.json({ error: "Failed to load newly created user" }, 500);
    }
    const session = await createSession(db, userId, deviceLabel);

    const payload: AuthResponseDto = {
      token: session.token,
      expiresAt: session.expiresAt,
      isNewUser: true,
      user: bundle.user,
      merchant: bundle.merchant,
      wallets: bundle.wallets,
      preferences: bundle.preferences,
    };
    return c.json(payload, 201);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

authRoutes.post("/v1/auth/signin", async (c) => {
  const clientIp = extractClientIp(c.req.raw);
  if (clientIp) {
    const rl = await checkRateLimit(c.env, "auth-signin", clientIp, AUTH_RATE_LIMIT, AUTH_RATE_WINDOW_SEC);
    if (!rl.allowed) {
      return c.json(
        { error: "Too many sign-in attempts. Please try again shortly." },
        429,
        { "Retry-After": String(rl.retryAfterSec) },
      );
    }
  }
  try {
    const db = requireDb(c.env);
    let body: { email?: unknown; password?: unknown; deviceLabel?: unknown };
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const email = normalizeEmail(body.email);
    const password = typeof body.password === "string" ? body.password : "";
    const deviceLabel = sanitizeText(body.deviceLabel, 80);

    if (!password) {
      return c.json({ error: "Password is required" }, 400);
    }

    const userRow = await db
      .prepare("SELECT * FROM users WHERE email = ? LIMIT 1")
      .bind(email)
      .first<DbUserRow>();

    if (!userRow || !userRow.password_hash || !userRow.password_salt) {
      return c.json({ error: "Invalid email or password" }, 401);
    }

    const valid = await verifyPassword(password, userRow.password_salt, userRow.password_hash);
    if (!valid) {
      return c.json({ error: "Invalid email or password" }, 401);
    }

    const bundle = await getUserBundleById(db, userRow.id);
    if (!bundle) {
      return c.json({ error: "User profile missing" }, 500);
    }
    const session = await createSession(db, userRow.id, deviceLabel);

    const payload: AuthResponseDto = {
      token: session.token,
      expiresAt: session.expiresAt,
      isNewUser: false,
      user: bundle.user,
      merchant: bundle.merchant,
      wallets: bundle.wallets,
      preferences: bundle.preferences,
    };
    return c.json(payload, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

authRoutes.post("/v1/auth/wallet/nonce", async (c) => {
  const clientIp = extractClientIp(c.req.raw);
  if (clientIp) {
    const rl = await checkRateLimit(c.env, "auth-nonce", clientIp, AUTH_RATE_LIMIT, AUTH_RATE_WINDOW_SEC);
    if (!rl.allowed) {
      return c.json(
        { error: "Too many nonce requests. Please try again shortly." },
        429,
        { "Retry-After": String(rl.retryAfterSec) },
      );
    }
  }
  try {
    const db = requireDb(c.env);
    let body: { walletAddress?: unknown } = {};
    try {
      const raw = await c.req.text();
      if (raw.trim()) {
        body = JSON.parse(raw);
      }
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    let walletAddress: string | null = null;
    if (typeof body.walletAddress === "string" && body.walletAddress.trim()) {
      const candidate = body.walletAddress.trim();
      if (!isValidBase58Address(candidate)) {
        return c.json({ error: "Invalid Solana wallet address" }, 400);
      }
      walletAddress = candidate;
    }

    const reqUrl = new URL(c.req.url);
    const domain = reqUrl.host || "solvelt-proxy.oxakalabs.workers.dev";
    const uri = `${reqUrl.protocol}//${domain}`;
    const statement = "Sign in to SolVelt to sync your account and merchant profile.";
    const nonce = generateNonceHex(16);
    const now = new Date();
    const issuedAt = now.toISOString();
    const expirationTime = new Date(now.getTime() + WALLET_NONCE_TTL_MS).toISOString();

    const message = [
      `${domain} wants you to sign in with your Solana account:`,
      walletAddress ?? "<wallet>",
      "",
      statement,
      "",
      `URI: ${uri}`,
      "Version: 1",
      `Nonce: ${nonce}`,
      `Issued At: ${issuedAt}`,
      `Expiration Time: ${expirationTime}`,
    ].join("\n");

    await db
      .prepare(
        `INSERT INTO wallet_nonces (nonce, wallet_address, domain, message, expires_at, created_at)
         VALUES (?, ?, ?, ?, ?, ?)`,
      )
      .bind(nonce, walletAddress, domain, message, expirationTime, issuedAt)
      .run();

    const response: WalletNonceResponseDto = {
      nonce,
      domain,
      uri,
      statement,
      issuedAt,
      expirationTime,
      message,
    };
    return c.json(response, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

authRoutes.post("/v1/auth/wallet/verify", async (c) => {
  try {
    const db = requireDb(c.env);
    let body: {
      walletAddress?: unknown;
      nonce?: unknown;
      signedMessageBase64?: unknown;
      signatureBase64?: unknown;
      linkToCurrentSession?: unknown;
      deviceLabel?: unknown;
      cluster?: unknown;
    };
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const walletAddress = typeof body.walletAddress === "string" ? body.walletAddress.trim() : "";
    const nonce = typeof body.nonce === "string" ? body.nonce.trim() : "";
    const signedMessageBase64 =
      typeof body.signedMessageBase64 === "string" ? body.signedMessageBase64.trim() : "";
    const signatureBase64 =
      typeof body.signatureBase64 === "string" ? body.signatureBase64.trim() : "";
    const linkToCurrentSession = body.linkToCurrentSession === true;
    const deviceLabel = sanitizeText(body.deviceLabel, 80);
    const walletCluster =
      body.cluster !== undefined && body.cluster !== null
        ? validateWalletCluster(body.cluster, "mainnet-beta")
        : "mainnet-beta";

    if (!isValidBase58Address(walletAddress)) {
      return c.json({ error: "Invalid walletAddress" }, 400);
    }
    if (!nonce || nonce.length < 8) {
      return c.json({ error: "Invalid nonce" }, 400);
    }
    if (!signedMessageBase64 || !signatureBase64) {
      return c.json({ error: "signedMessageBase64 and signatureBase64 are required" }, 400);
    }

    const nonceRow = await db
      .prepare("SELECT * FROM wallet_nonces WHERE nonce = ? LIMIT 1")
      .bind(nonce)
      .first<DbWalletNonceRow>();
    if (!nonceRow) {
      return c.json({ error: "Unknown wallet sign-in nonce" }, 401);
    }
    if (nonceRow.used_at) {
      return c.json({ error: "Wallet sign-in nonce has already been used" }, 401);
    }
    if (Date.parse(nonceRow.expires_at) <= Date.now()) {
      return c.json({ error: "Wallet sign-in nonce expired. Please retry." }, 401);
    }
    if (nonceRow.wallet_address && nonceRow.wallet_address !== walletAddress) {
      return c.json({ error: "Signed wallet does not match the requested nonce wallet" }, 401);
    }

    const sigCheck = await verifySolanaEd25519Signature(
      walletAddress,
      signedMessageBase64,
      signatureBase64,
    );
    if (!sigCheck.ok || !sigCheck.decodedText) {
      return c.json({ error: sigCheck.reason ?? "Invalid wallet signature" }, 401);
    }

    if (
      !sigCheck.decodedText.includes(nonceRow.nonce) ||
      !sigCheck.decodedText.includes(nonceRow.domain)
    ) {
      return c.json({ error: "Signed SIWS message does not match issued domain or nonce" }, 401);
    }

    const now = new Date().toISOString();
    const consumeRes = await db
      .prepare("UPDATE wallet_nonces SET used_at = ? WHERE nonce = ? AND used_at IS NULL")
      .bind(now, nonce)
      .run();
    if ((consumeRes.meta?.changes ?? 0) !== 1) {
      return c.json({ error: "Wallet sign-in nonce has already been used" }, 401);
    }

    const syncWalletEntries = async (targetUserId: string) => {
      const label = sanitizeText(deviceLabel || "Primary Wallet", 48);
      await upsertUserWallet(db, targetUserId, {
        cluster: walletCluster,
        address: walletAddress,
        label,
        setActive: true,
      });
      const existingWallets = await listUserWallets(db, targetUserId);
      if (!existingWallets.some((w) => w.cluster === "devnet")) {
        await upsertUserWallet(db, targetUserId, {
          cluster: "devnet",
          address: walletAddress,
          label,
          setActive: true,
        });
      }
    };

    if (linkToCurrentSession) {
      const session = await requireSession(db, c.req.header("Authorization"));
      const conflict = await db
        .prepare("SELECT id FROM users WHERE wallet_address = ? AND id != ? LIMIT 1")
        .bind(walletAddress, session.user.id)
        .first<{ id: string }>();
      if (conflict) {
        return c.json(
          { error: "This Solana wallet is already linked to another SolVelt account" },
          409,
        );
      }

      const nextProvider = session.userRow.password_hash ? "both" : "wallet";
      await db
        .prepare(
          `UPDATE users
           SET wallet_address = ?, auth_provider = ?, updated_at = ?
           WHERE id = ?`,
        )
        .bind(walletAddress, nextProvider, now, session.user.id)
        .run();

      await db
        .prepare(
          `UPDATE merchant_profiles
           SET receiving_wallet = CASE WHEN receiving_wallet = '' THEN ? ELSE receiving_wallet END,
               updated_at = ?
           WHERE user_id = ?`,
        )
        .bind(walletAddress, now, session.user.id)
        .run();

      await syncWalletEntries(session.user.id);

      const updated = await getUserBundleById(db, session.user.id);
      if (!updated) {
        return c.json({ error: "Failed to reload linked account" }, 500);
      }

      const payload: AuthResponseDto = {
        token: session.rawToken,
        expiresAt: session.expiresAt,
        isNewUser: false,
        user: updated.user,
        merchant: updated.merchant,
        wallets: updated.wallets,
        preferences: updated.preferences,
      };
      return c.json(payload, 200);
    }

    const existingUser = await db
      .prepare("SELECT * FROM users WHERE wallet_address = ? LIMIT 1")
      .bind(walletAddress)
      .first<DbUserRow>();

    let userId: string;
    let isNewUser = false;

    if (existingUser) {
      userId = existingUser.id;
    } else {
      isNewUser = true;
      userId = generateUserId();
      await db
        .prepare(
          `INSERT INTO users (
            id, wallet_address, auth_provider, account_role,
            full_name, display_handle, phone, country, preferred_currency, onboarding_completed,
            created_at, updated_at
          ) VALUES (?, ?, 'wallet', 'personal', '', '', '', 'Nigeria', 'ngn', 0, ?, ?)`,
        )
        .bind(userId, walletAddress, now, now)
        .run();

      await db
        .prepare(
          `INSERT INTO merchant_profiles (
            user_id, business_category, default_currency, receiving_wallet, created_at, updated_at
          ) VALUES (?, 'Retail', 'ngn', ?, ?, ?)`,
        )
        .bind(userId, walletAddress, now, now)
        .run();
    }

    await syncWalletEntries(userId);

    const bundle = await getUserBundleById(db, userId);
    if (!bundle) {
      return c.json({ error: "Failed to load user profile" }, 500);
    }
    const session = await createSession(db, userId, deviceLabel);

    const payload: AuthResponseDto = {
      token: session.token,
      expiresAt: session.expiresAt,
      isNewUser,
      user: bundle.user,
      merchant: bundle.merchant,
      wallets: bundle.wallets,
      preferences: bundle.preferences,
    };
    return c.json(payload, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

authRoutes.post("/v1/auth/signout", async (c) => {
  try {
    const db = requireDb(c.env);
    const rawToken = extractBearerToken(c.req.header("Authorization"));
    if (rawToken) {
      const tokenHash = await sha256Hex(rawToken);
      await db.prepare("DELETE FROM sessions WHERE token_hash = ?").bind(tokenHash).run();
    }
    return c.json({ ok: true }, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

authRoutes.post("/v1/auth/logout-others", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    const revokedCount = await revokeOtherSessions(db, session.user.id, session.tokenHash);
    const sessions = await listUserSessions(db, session.user.id, session.tokenHash);
    return c.json({ ok: true, revokedCount, sessions }, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

authRoutes.post("/v1/auth/change-password", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    let body: {
      currentPassword?: unknown;
      newPassword?: unknown;
      email?: unknown;
    };
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const newPassword = validatePassword(body.newPassword, "New password");
    let targetEmail = session.userRow.email;

    if (session.userRow.password_hash && session.userRow.password_salt) {
      const currentPassword = typeof body.currentPassword === "string" ? body.currentPassword : "";
      if (!currentPassword) {
        return c.json({ error: "Current password is required" }, 400);
      }
      const valid = await verifyPassword(
        currentPassword,
        session.userRow.password_salt,
        session.userRow.password_hash,
      );
      if (!valid) {
        return c.json({ error: "Current password is incorrect" }, 401);
      }
    } else if (!targetEmail) {
      targetEmail = normalizeEmail(body.email);
      const conflict = await db
        .prepare("SELECT id FROM users WHERE email = ? AND id != ? LIMIT 1")
        .bind(targetEmail, session.user.id)
        .first<{ id: string }>();
      if (conflict) {
        return c.json({ error: "Email is already registered to another account" }, 409);
      }
    }

    const { hashHex, saltHex } = await hashPassword(newPassword);
    const now = new Date().toISOString();
    const nextProvider = session.userRow.wallet_address ? "both" : "email";

    await db
      .prepare(
        `UPDATE users
         SET email = ?, password_hash = ?, password_salt = ?, auth_provider = ?, updated_at = ?
         WHERE id = ?`,
      )
      .bind(targetEmail, hashHex, saltHex, nextProvider, now, session.user.id)
      .run();

    await db
      .prepare("DELETE FROM sessions WHERE user_id = ? AND token_hash != ?")
      .bind(session.user.id, session.tokenHash)
      .run();

    const updated = await getUserBundleById(db, session.user.id);
    if (!updated) {
      return c.json({ error: "User not found" }, 404);
    }

    return c.json({ ok: true, user: updated.user }, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});
