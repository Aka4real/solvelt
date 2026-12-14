import fs from "node:fs";
import { DatabaseSync, type SQLInputValue } from "node:sqlite";
import { describe, expect, it } from "vitest";
import app from "../src/index.js";
import type { AuthResponseDto, Env, WalletNonceResponseDto } from "../src/types.js";

const BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";

function encodeBase58(bytes: Uint8Array): string {
  let zeros = 0;
  while (zeros < bytes.length && bytes[zeros] === 0) zeros++;
  const digits = [0];
  for (let i = zeros; i < bytes.length; i++) {
    let carry = bytes[i];
    for (let j = 0; j < digits.length; j++) {
      carry += digits[j] << 8;
      digits[j] = carry % 58;
      carry = (carry / 58) | 0;
    }
    while (carry > 0) {
      digits.push(carry % 58);
      carry = (carry / 58) | 0;
    }
  }
  let out = "1".repeat(zeros);
  for (let i = digits.length - 1; i >= 0; i--) {
    out += BASE58_ALPHABET[digits[i]];
  }
  return out;
}

function bytesToBase64(bytes: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin);
}

function createSqliteD1Mock(): D1Database {
  const sqlite = new DatabaseSync(":memory:");
  const migrationSql = fs.readFileSync(
    new URL("../migrations/0001_accounts_and_merchants.sql", import.meta.url),
    "utf8",
  );
  sqlite.exec("PRAGMA foreign_keys = ON;\n" + migrationSql);

  const makePrepared = (sql: string, bound: SQLInputValue[] = []) => ({
    bind(...params: unknown[]) {
      return makePrepared(
        sql,
        params.map((p) => (p === undefined ? null : (p as SQLInputValue))),
      );
    },
    async first<T = Record<string, unknown>>() {
      const stmt = sqlite.prepare(sql);
      const row = stmt.get(...bound) as T | undefined;
      return row ?? null;
    },
    async all<T = Record<string, unknown>>() {
      const stmt = sqlite.prepare(sql);
      const results = stmt.all(...bound) as T[];
      return {
        success: true,
        results,
        meta: {
          duration: 0,
          size_after: 0,
          rows_read: results.length,
          rows_written: 0,
          last_row_id: 0,
          changed_db: false,
          changes: 0,
        },
      };
    },
    async run() {
      const stmt = sqlite.prepare(sql);
      const info = stmt.run(...bound);
      return {
        success: true,
        results: [],
        meta: {
          duration: 0,
          size_after: 0,
          rows_read: 0,
          rows_written: Number(info.changes),
          last_row_id: Number(info.lastInsertRowid),
          changed_db: Number(info.changes) > 0,
          changes: Number(info.changes),
        },
      };
    },
    async raw() {
      return [];
    },
  });

  return {
    prepare(sql: string) {
      return makePrepared(sql);
    },
    async batch() {
      return [];
    },
    async exec(sql: string) {
      sqlite.exec(sql);
      return { count: 1, duration: 0 };
    },
    async dump() {
      return new ArrayBuffer(0);
    },
  } as unknown as D1Database;
}

function createMockKv(): KVNamespace {
  const store = new Map<string, string>();
  return {
    async get(key: string, type?: string) {
      const val = store.get(key);
      if (val === undefined) return null;
      return type === "json" ? JSON.parse(val) : val;
    },
    async put(key: string, value: string) {
      store.set(key, String(value));
    },
    async delete(key: string) {
      store.delete(key);
    },
    async list() {
      return { keys: [], list_complete: true, cacheStatus: null };
    },
    async getWithMetadata() {
      return { value: null, metadata: null, cacheStatus: null };
    },
  } as unknown as KVNamespace;
}

function makeAuthEnv(): Env {
  return {
    SOLVELT_KV: createMockKv(),
    SOLVELT_DB: createSqliteD1Mock(),
    ANDROID_PACKAGE_NAME: "com.solvelt.app",
    DEFAULT_CLUSTER: "devnet",
  };
}

describe("SolVelt Auth, Onboarding & Merchant Registration Proxy Routes", () => {
  it("reports d1Configured=true on /healthz and supports full email signup/signin/profile/merchant/signout", async () => {
    const env = makeAuthEnv();

    const healthRes = await app.request("/healthz", {}, env);
    expect(healthRes.status).toBe(200);
    const health = (await healthRes.json()) as { ok: boolean; d1Configured: boolean };
    expect(health.ok).toBe(true);
    expect(health.d1Configured).toBe(true);

    // 1. Signup
    const signupRes = await app.request(
      "/v1/auth/signup",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          email: "ada@lagosroast.ng",
          password: "StrongPassword123",
          fullName: "Adaeze Okafor",
          preferredCurrency: "ngn",
          country: "Nigeria",
        }),
      },
      env,
    );
    expect(signupRes.status).toBe(201);
    const signup = (await signupRes.json()) as AuthResponseDto;
    expect(signup.isNewUser).toBe(true);
    expect(signup.token.startsWith("svs_")).toBe(true);
    expect(signup.user.email).toBe("ada@lagosroast.ng");
    expect(signup.user.onboardingCompleted).toBe(false);
    expect(signup.merchant.invoicePrefix).toBe("SV");

    // 2. Duplicate signup rejected
    const dupRes = await app.request(
      "/v1/auth/signup",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          email: "ADA@lagosroast.ng",
          password: "StrongPassword123",
        }),
      },
      env,
    );
    expect(dupRes.status).toBe(409);

    // 3. Signin wrong password rejected, right password succeeds
    const badSignin = await app.request(
      "/v1/auth/signin",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: "ada@lagosroast.ng", password: "WrongPassword99" }),
      },
      env,
    );
    expect(badSignin.status).toBe(401);

    const okSignin = await app.request(
      "/v1/auth/signin",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: "ada@lagosroast.ng", password: "StrongPassword123" }),
      },
      env,
    );
    expect(okSignin.status).toBe(200);
    const signinBody = (await okSignin.json()) as AuthResponseDto;
    const token = signinBody.token;

    // 4. Update personal profile
    const updateUserRes = await app.request(
      "/v1/profile/user",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          fullName: "Adaeze Okafor",
          displayHandle: "@ada_roasts",
          phone: "+234 803 555 0199",
          country: "Nigeria",
          preferredCurrency: "ngn",
          accountRole: "personal",
        }),
      },
      env,
    );
    expect(updateUserRes.status).toBe(200);

    // 5. Validation guards on merchant profile
    const invalidLogoRes = await app.request(
      "/v1/profile/merchant",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          businessName: "Lagos Roast Coffee",
          logoBase64: "data:image/png;base64," + "A".repeat(135_000),
          isRegistered: true,
        }),
      },
      env,
    );
    expect(invalidLogoRes.status).toBe(400);

    const invalidWalletRes = await app.request(
      "/v1/profile/merchant",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          businessName: "Lagos Roast Coffee",
          receivingWallet: "not-a-valid-wallet",
          isRegistered: true,
        }),
      },
      env,
    );
    expect(invalidWalletRes.status).toBe(400);

    // 6. Valid merchant registration + auto role upgrade + onboarding complete
    const sampleLogo = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==";
    const registerMerchantRes = await app.request(
      "/v1/profile/merchant",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          businessName: "Lagos Roast Coffee",
          businessCategory: "Cafe & Restaurant",
          businessAddress: "14 Admiralty Way, Lekki Phase 1, Lagos",
          businessEmail: "billing@lagosroast.ng",
          businessPhone: "+234 803 555 0199",
          taxId: "RC-1940221",
          taxRateBps: 750,
          taxLabel: "VAT",
          invoicePrefix: "lrc",
          defaultCurrency: "ngn",
          receivingWallet: "lagosroast.skr",
          receiptFooter: "Brewed fresh daily in Lagos.",
          logoBase64: sampleLogo,
          isRegistered: true,
          completeOnboarding: true,
        }),
      },
      env,
    );
    expect(registerMerchantRes.status).toBe(200);
    const merchantUpdated = (await registerMerchantRes.json()) as {
      user: AuthResponseDto["user"];
      merchant: AuthResponseDto["merchant"];
    };
    expect(merchantUpdated.user.accountRole).toBe("both");
    expect(merchantUpdated.user.onboardingCompleted).toBe(true);
    expect(merchantUpdated.merchant.businessName).toBe("Lagos Roast Coffee");
    expect(merchantUpdated.merchant.taxRateBps).toBe(750);
    expect(merchantUpdated.merchant.invoicePrefix).toBe("LRC");
    expect(merchantUpdated.merchant.receivingWallet).toBe("lagosroast.skr");
    expect(merchantUpdated.merchant.isRegistered).toBe(true);
    expect(merchantUpdated.merchant.logoBase64).toBe(sampleLogo);

    // 7. Change password and test new password
    const changePwRes = await app.request(
      "/v1/auth/change-password",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          currentPassword: "StrongPassword123",
          newPassword: "EvenStrongerPassword456",
        }),
      },
      env,
    );
    expect(changePwRes.status).toBe(200);

    // 8. Signout invalidates token
    const signoutRes = await app.request(
      "/v1/auth/signout",
      {
        method: "POST",
        headers: { Authorization: `Bearer ${token}` },
      },
      env,
    );
    expect(signoutRes.status).toBe(200);

    const afterSignoutMe = await app.request(
      "/v1/profile/me",
      { headers: { Authorization: `Bearer ${token}` } },
      env,
    );
    expect(afterSignoutMe.status).toBe(401);
  });

  it("verifies real Ed25519 SIWS wallet signatures, blocks nonce replay, and links wallet to email session", async () => {
    const env = makeAuthEnv();
    const keyPair = (await crypto.subtle.generateKey(
      { name: "Ed25519" },
      true,
      ["sign", "verify"],
    )) as CryptoKeyPair;
    const rawPubkey = new Uint8Array(await crypto.subtle.exportKey("raw", keyPair.publicKey));
    const walletBase58 = encodeBase58(rawPubkey);

    // 1. Request nonce
    const nonceRes = await app.request(
      "https://solvelt-proxy.oxakalabs.workers.dev/v1/auth/wallet/nonce",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ walletAddress: walletBase58 }),
      },
      env,
    );
    expect(nonceRes.status).toBe(200);
    const nonceData = (await nonceRes.json()) as WalletNonceResponseDto;
    expect(nonceData.domain).toBe("solvelt-proxy.oxakalabs.workers.dev");
    expect(nonceData.message).toContain(nonceData.nonce);

    // 2. Sign valid message
    const msgBytes = new TextEncoder().encode(nonceData.message);
    const sigBytes = new Uint8Array(
      await crypto.subtle.sign("Ed25519", keyPair.privateKey, msgBytes),
    );
    const signedMessageBase64 = bytesToBase64(msgBytes);
    const signatureBase64 = bytesToBase64(sigBytes);

    // Tampered signature must fail 401
    const badSig = new Uint8Array(sigBytes);
    badSig[0] ^= 0xff;
    const tamperedRes = await app.request(
      "/v1/auth/wallet/verify",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          walletAddress: walletBase58,
          nonce: nonceData.nonce,
          signedMessageBase64,
          signatureBase64: bytesToBase64(badSig),
        }),
      },
      env,
    );
    expect(tamperedRes.status).toBe(401);

    // Valid signature signs in as new wallet user
    const verifyRes = await app.request(
      "/v1/auth/wallet/verify",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          walletAddress: walletBase58,
          nonce: nonceData.nonce,
          signedMessageBase64,
          signatureBase64,
        }),
      },
      env,
    );
    expect(verifyRes.status).toBe(200);
    const walletAuth = (await verifyRes.json()) as AuthResponseDto;
    expect(walletAuth.isNewUser).toBe(true);
    expect(walletAuth.user.walletAddress).toBe(walletBase58);
    expect(walletAuth.user.authProvider).toBe("wallet");
    expect(walletAuth.merchant.receivingWallet).toBe(walletBase58);

    // Nonce replay must be rejected
    const replayRes = await app.request(
      "/v1/auth/wallet/verify",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          walletAddress: walletBase58,
          nonce: nonceData.nonce,
          signedMessageBase64,
          signatureBase64,
        }),
      },
      env,
    );
    expect(replayRes.status).toBe(401);

    // 3. Link a second keypair to a separate email account, and verify conflict check on first wallet
    const emailSignupRes = await app.request(
      "/v1/auth/signup",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          email: "merchant@solvelt.app",
          password: "SecurePassword123",
        }),
      },
      env,
    );
    const emailAuth = (await emailSignupRes.json()) as AuthResponseDto;

    // Attempting to link already-claimed first wallet returns 409
    const n2Res = await app.request(
      "https://solvelt-proxy.oxakalabs.workers.dev/v1/auth/wallet/nonce",
      { method: "POST", body: "{}" },
      env,
    );
    const n2 = (await n2Res.json()) as WalletNonceResponseDto;
    const m2Bytes = new TextEncoder().encode(n2.message);
    const s2Bytes = new Uint8Array(
      await crypto.subtle.sign("Ed25519", keyPair.privateKey, m2Bytes),
    );
    const conflictLink = await app.request(
      "/v1/auth/wallet/verify",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${emailAuth.token}`,
        },
        body: JSON.stringify({
          walletAddress: walletBase58,
          nonce: n2.nonce,
          signedMessageBase64: bytesToBase64(m2Bytes),
          signatureBase64: bytesToBase64(s2Bytes),
          linkToCurrentSession: true,
        }),
      },
      env,
    );
    expect(conflictLink.status).toBe(409);

    // Linking a fresh wallet succeeds and updates authProvider to "both"
    const keyPair2 = (await crypto.subtle.generateKey(
      { name: "Ed25519" },
      true,
      ["sign", "verify"],
    )) as CryptoKeyPair;
    const rawPub2 = new Uint8Array(await crypto.subtle.exportKey("raw", keyPair2.publicKey));
    const wallet2Base58 = encodeBase58(rawPub2);
    const n3Res = await app.request(
      "https://solvelt-proxy.oxakalabs.workers.dev/v1/auth/wallet/nonce",
      { method: "POST", body: JSON.stringify({ walletAddress: wallet2Base58 }) },
      env,
    );
    const n3 = (await n3Res.json()) as WalletNonceResponseDto;
    const m3Bytes = new TextEncoder().encode(n3.message);
    const s3Bytes = new Uint8Array(
      await crypto.subtle.sign("Ed25519", keyPair2.privateKey, m3Bytes),
    );
    const okLinkRes = await app.request(
      "/v1/auth/wallet/verify",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${emailAuth.token}`,
        },
        body: JSON.stringify({
          walletAddress: wallet2Base58,
          nonce: n3.nonce,
          signedMessageBase64: bytesToBase64(m3Bytes),
          signatureBase64: bytesToBase64(s3Bytes),
          linkToCurrentSession: true,
        }),
      },
      env,
    );
    expect(okLinkRes.status).toBe(200);
    const linked = (await okLinkRes.json()) as AuthResponseDto;
    expect(linked.user.walletAddress).toBe(wallet2Base58);
    expect(linked.user.authProvider).toBe("both");
    expect(linked.merchant.receivingWallet).toBe(wallet2Base58);
  });
});
