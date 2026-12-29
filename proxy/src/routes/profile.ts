import { Hono } from "hono";
import {
  AccountError,
  deleteUserWallet,
  getUserBundleById,
  listUserSessions,
  normalizeOptionalEmail,
  requireDb,
  requireSession,
  sanitizePreferencesPatch,
  sanitizeText,
  setActiveUserWallet,
  upsertUserWallet,
  validateAccountRole,
  validateCurrency,
  validateInvoicePrefix,
  validateLogoBase64,
  validateMerchantTier,
  validateReceivingWallet,
  validateTaxRateBps,
  validateWalletCluster,
} from "../services/accountDb.js";
import type { Env } from "../types.js";

export const profileRoutes = new Hono<{ Bindings: Env }>();

function handleAccountError(err: unknown) {
  if (err instanceof AccountError) {
    return { status: err.status as 400 | 401 | 404 | 409 | 500 | 503, message: err.message };
  }
  return null;
}

profileRoutes.get("/v1/profile/me", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    return c.json({
      user: session.user,
      merchant: session.merchant,
      wallets: session.wallets,
      preferences: session.preferences,
    });
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.put("/v1/profile/user", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    let body: {
      fullName?: unknown;
      displayHandle?: unknown;
      email?: unknown;
      phone?: unknown;
      country?: unknown;
      preferredCurrency?: unknown;
      accountRole?: unknown;
      onboardingCompleted?: unknown;
    };
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const fullName =
      body.fullName !== undefined ? sanitizeText(body.fullName, 100) : session.user.fullName;
    const displayHandle =
      body.displayHandle !== undefined
        ? sanitizeText(body.displayHandle, 40)
        : session.user.displayHandle;
    const phone = body.phone !== undefined ? sanitizeText(body.phone, 32) : session.user.phone;
    const country =
      body.country !== undefined
        ? sanitizeText(body.country, 80, "Nigeria") || "Nigeria"
        : session.user.country;
    const preferredCurrency =
      body.preferredCurrency !== undefined
        ? validateCurrency(body.preferredCurrency, session.user.preferredCurrency)
        : session.user.preferredCurrency;
    const accountRole =
      body.accountRole !== undefined
        ? validateAccountRole(body.accountRole)
        : session.user.accountRole;
    const onboardingCompleted =
      typeof body.onboardingCompleted === "boolean"
        ? body.onboardingCompleted
          ? 1
          : 0
        : session.user.onboardingCompleted
          ? 1
          : 0;

    let nextEmail = session.user.email;
    if (body.email !== undefined) {
      const candidateEmail = normalizeOptionalEmail(body.email);
      if (!candidateEmail && session.userRow.password_hash) {
        return c.json({ error: "Cannot remove email on a password-protected account" }, 400);
      }
      if (candidateEmail && candidateEmail !== session.user.email) {
        const conflict = await db
          .prepare("SELECT id FROM users WHERE email = ? AND id != ? LIMIT 1")
          .bind(candidateEmail, session.user.id)
          .first<{ id: string }>();
        if (conflict) {
          return c.json({ error: "That email is already linked to another account" }, 409);
        }
      }
      nextEmail = candidateEmail;
    }

    const now = new Date().toISOString();
    await db
      .prepare(
        `UPDATE users
         SET full_name = ?, display_handle = ?, email = ?, phone = ?, country = ?,
             preferred_currency = ?, account_role = ?, onboarding_completed = ?, updated_at = ?
         WHERE id = ?`,
      )
      .bind(
        fullName,
        displayHandle,
        nextEmail,
        phone,
        country,
        preferredCurrency,
        accountRole,
        onboardingCompleted,
        now,
        session.user.id,
      )
      .run();

    const updated = await getUserBundleById(db, session.user.id);
    if (!updated) return c.json({ error: "User not found" }, 404);
    return c.json(
      {
        user: updated.user,
        merchant: updated.merchant,
        wallets: updated.wallets,
        preferences: updated.preferences,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.put("/v1/profile/merchant", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    let body: {
      merchantTier?: unknown;
      businessName?: unknown;
      businessCategory?: unknown;
      businessAddress?: unknown;
      businessEmail?: unknown;
      businessPhone?: unknown;
      taxId?: unknown;
      taxRateBps?: unknown;
      taxLabel?: unknown;
      invoicePrefix?: unknown;
      defaultCurrency?: unknown;
      receivingWallet?: unknown;
      receiptFooter?: unknown;
      logoBase64?: unknown;
      isRegistered?: unknown;
      completeOnboarding?: unknown;
    };
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const cur = session.merchant;
    const merchantTier =
      body.merchantTier !== undefined ? validateMerchantTier(body.merchantTier) : cur.merchantTier;
    const businessName =
      body.businessName !== undefined ? sanitizeText(body.businessName, 80) : cur.businessName;
    const businessCategory =
      body.businessCategory !== undefined
        ? sanitizeText(body.businessCategory, 48, "Retail") || "Retail"
        : cur.businessCategory;
    const businessAddress =
      body.businessAddress !== undefined
        ? sanitizeText(body.businessAddress, 160)
        : cur.businessAddress;
    const businessEmail =
      body.businessEmail !== undefined
        ? normalizeOptionalEmail(body.businessEmail) ?? ""
        : cur.businessEmail;
    const businessPhone =
      body.businessPhone !== undefined ? sanitizeText(body.businessPhone, 32) : cur.businessPhone;
    const taxId = body.taxId !== undefined ? sanitizeText(body.taxId, 48) : cur.taxId;
    const taxRateBps =
      body.taxRateBps !== undefined ? validateTaxRateBps(body.taxRateBps) : cur.taxRateBps;
    const taxLabel =
      body.taxLabel !== undefined
        ? sanitizeText(body.taxLabel, 16, "VAT") || "VAT"
        : cur.taxLabel;
    const invoicePrefix =
      body.invoicePrefix !== undefined
        ? validateInvoicePrefix(body.invoicePrefix)
        : cur.invoicePrefix;
    const defaultCurrency =
      body.defaultCurrency !== undefined
        ? validateCurrency(body.defaultCurrency, cur.defaultCurrency)
        : cur.defaultCurrency;
    const receivingWallet =
      body.receivingWallet !== undefined
        ? validateReceivingWallet(body.receivingWallet)
        : cur.receivingWallet;
    const receiptFooter =
      body.receiptFooter !== undefined
        ? sanitizeText(body.receiptFooter, 140)
        : cur.receiptFooter;
    const logoBase64 =
      body.logoBase64 !== undefined ? validateLogoBase64(body.logoBase64) : cur.logoBase64;
    const isRegistered =
      typeof body.isRegistered === "boolean"
        ? body.isRegistered
        : businessName.length > 0;

    if (isRegistered && businessName.length < 2) {
      return c.json(
        { error: "Business Name must be at least 2 characters to register a merchant profile" },
        400,
      );
    }

    const now = new Date().toISOString();
    await db
      .prepare(
        `UPDATE merchant_profiles
         SET merchant_tier = ?, business_name = ?, business_category = ?, business_address = ?,
             business_email = ?, business_phone = ?, tax_id = ?, tax_rate_bps = ?,
             tax_label = ?, invoice_prefix = ?, default_currency = ?,
             receiving_wallet = ?, receipt_footer = ?, logo_base64 = ?,
             is_registered = ?, updated_at = ?
         WHERE user_id = ?`,
      )
      .bind(
        merchantTier,
        businessName,
        businessCategory,
        businessAddress,
        businessEmail,
        businessPhone,
        taxId,
        taxRateBps,
        taxLabel,
        invoicePrefix,
        defaultCurrency,
        receivingWallet,
        receiptFooter,
        logoBase64,
        isRegistered ? 1 : 0,
        now,
        session.user.id,
      )
      .run();

    const shouldUpgradeRole = isRegistered && session.user.accountRole === "personal";
    const shouldCompleteOnboarding = body.completeOnboarding === true;
    if (shouldUpgradeRole || shouldCompleteOnboarding) {
      const nextRole = shouldUpgradeRole ? "both" : session.user.accountRole;
      const nextCompleted =
        shouldCompleteOnboarding || session.user.onboardingCompleted ? 1 : 0;
      await db
        .prepare(
          `UPDATE users
           SET account_role = ?, onboarding_completed = ?, updated_at = ?
           WHERE id = ?`,
        )
        .bind(nextRole, nextCompleted, now, session.user.id)
        .run();
    }

    const updated = await getUserBundleById(db, session.user.id);
    if (!updated) return c.json({ error: "User not found" }, 404);
    return c.json(
      {
        user: updated.user,
        merchant: updated.merchant,
        wallets: updated.wallets,
        preferences: updated.preferences,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.post("/v1/profile/onboarding/complete", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    const now = new Date().toISOString();
    await db
      .prepare("UPDATE users SET onboarding_completed = 1, updated_at = ? WHERE id = ?")
      .bind(now, session.user.id)
      .run();

    const updated = await getUserBundleById(db, session.user.id);
    if (!updated) return c.json({ error: "User not found" }, 404);
    return c.json(
      {
        user: updated.user,
        merchant: updated.merchant,
        wallets: updated.wallets,
        preferences: updated.preferences,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.get("/v1/profile/wallets", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    return c.json(
      {
        wallets: session.wallets,
        user: session.user,
        merchant: session.merchant,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.post("/v1/profile/wallets", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    let body: {
      cluster?: unknown;
      address?: unknown;
      label?: unknown;
      setActive?: unknown;
    };
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const cluster = validateWalletCluster(body.cluster);
    if (typeof body.address !== "string") {
      return c.json({ error: "address is required" }, 400);
    }
    if (body.setActive !== undefined && typeof body.setActive !== "boolean") {
      return c.json({ error: "setActive must be a boolean" }, 400);
    }

    const { wallet, wallets } = await upsertUserWallet(db, session.user.id, {
      cluster,
      address: body.address,
      label: body.label !== undefined ? sanitizeText(body.label, 48) : undefined,
      setActive: body.setActive === undefined ? true : body.setActive,
    });

    const updated = await getUserBundleById(db, session.user.id);
    return c.json(
      {
        wallet,
        wallets,
        user: updated?.user ?? session.user,
        merchant: updated?.merchant ?? session.merchant,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.put("/v1/profile/wallets/:id/active", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    const walletId = c.req.param("id")?.trim() ?? "";
    if (!walletId) {
      return c.json({ error: "Wallet id is required" }, 400);
    }
    const { wallet, wallets } = await setActiveUserWallet(db, session.user.id, walletId);
    return c.json(
      {
        wallet,
        wallets,
        user: session.user,
        merchant: session.merchant,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.delete("/v1/profile/wallets/:id", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    const walletId = c.req.param("id")?.trim() ?? "";
    if (!walletId) {
      return c.json({ error: "Wallet id is required" }, 400);
    }
    const wallets = await deleteUserWallet(db, session.user.id, walletId);
    return c.json(
      {
        wallets,
        user: session.user,
        merchant: session.merchant,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.put("/v1/profile/preferences", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    let body: unknown;
    try {
      body = await c.req.json();
    } catch {
      return c.json({ error: "Invalid JSON body" }, 400);
    }

    const nextPreferences = sanitizePreferencesPatch(body, session.preferences);
    const now = new Date().toISOString();
    await db
      .prepare("UPDATE users SET settings_json = ?, updated_at = ? WHERE id = ?")
      .bind(JSON.stringify(nextPreferences), now, session.user.id)
      .run();

    const updated = await getUserBundleById(db, session.user.id);
    if (!updated) return c.json({ error: "User not found" }, 404);
    return c.json(
      {
        preferences: updated.preferences,
        user: updated.user,
        merchant: updated.merchant,
        wallets: updated.wallets,
      },
      200,
    );
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});

profileRoutes.get("/v1/profile/sessions", async (c) => {
  try {
    const db = requireDb(c.env);
    const session = await requireSession(db, c.req.header("Authorization"));
    const sessions = await listUserSessions(db, session.user.id, session.tokenHash);
    return c.json({ sessions }, 200);
  } catch (err) {
    const mapped = handleAccountError(err);
    if (mapped) return c.json({ error: mapped.message }, mapped.status);
    throw err;
  }
});
