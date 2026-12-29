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
  const migration0001 = fs.readFileSync(
    new URL("../migrations/0001_accounts_and_merchants.sql", import.meta.url),
    "utf8",
  );
  const migration0002 = fs.readFileSync(
    new URL("../migrations/0002_receipts_and_replay_guard.sql", import.meta.url),
    "utf8",
  );
  const migration0003 = fs.readFileSync(
    new URL("../migrations/0003_multi_wallets_and_settings.sql", import.meta.url),
    "utf8",
  );
  sqlite.exec(
    "PRAGMA foreign_keys = ON;\n" + migration0001 + "\n" + migration0002 + "\n" + migration0003,
  );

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

  it("supports authenticated cloud receipt sync CRUD scoped strictly per user", async () => {
    const env = makeAuthEnv();
    const SIG_1 =
      "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const SIG_2 =
      "4verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const MERCHANT = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU";

    // Unauthenticated rejected
    expect((await app.request("/v1/receipts", {}, env)).status).toBe(401);

    const signupA = (await (
      await app.request(
        "/v1/auth/signup",
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email: "a@shop.ng", password: "StrongPassword123" }),
        },
        env,
      )
    ).json()) as AuthResponseDto;

    const signupB = (await (
      await app.request(
        "/v1/auth/signup",
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email: "b@shop.ng", password: "StrongPassword123" }),
        },
        env,
      )
    ).json()) as AuthResponseDto;

    const receipt1 = {
      invoiceId: "SV-001",
      cluster: "devnet",
      fiatDisplay: "₦5,000",
      subtotalFiatDisplay: "₦4,651",
      taxLabel: "VAT",
      taxRateBps: 750,
      taxFiatDisplay: "₦349",
      receivedDisplay: "3.50 USDC",
      receivedUsdcEquivalent: 3.5,
      settlementSymbol: "USDC",
      receivedAtomic: "3500000",
      merchantLabel: "Shop A",
      merchantPubkey: MERCHANT,
      signature: SIG_1,
      explorerUrl: `https://explorer.solana.com/tx/${SIG_1}?cluster=devnet`,
      slot: 101,
      tipPercent: 10,
      splitCount: 2,
      itemNote: "2x Latte",
      verifiedAtEpochMs: 1797157000000,
    };

    const post1 = await app.request(
      "/v1/receipts",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${signupA.token}`,
        },
        body: JSON.stringify(receipt1),
      },
      env,
    );
    expect(post1.status).toBe(200);
    expect(((await post1.json()) as { ok: boolean }).ok).toBe(true);

    // Upsert same signature with updated note & newer timestamp + add second receipt
    const post1Updated = await app.request(
      "/v1/receipts",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${signupA.token}`,
        },
        body: JSON.stringify({ ...receipt1, itemNote: "3x Latte" }),
      },
      env,
    );
    expect(post1Updated.status).toBe(200);

    await app.request(
      "/v1/receipts",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${signupA.token}`,
        },
        body: JSON.stringify({
          ...receipt1,
          invoiceId: "SV-002",
          signature: SIG_2,
          verifiedAtEpochMs: 1797158000000,
        }),
      },
      env,
    );

    // List for User A returns newest first with upserted note
    const listA = (await (
      await app.request(
        "/v1/receipts",
        { headers: { Authorization: `Bearer ${signupA.token}` } },
        env,
      )
    ).json()) as { receipts: Array<{ signature: string; itemNote: string; invoiceId: string }> };
    expect(listA.receipts).toHaveLength(2);
    expect(listA.receipts[0].invoiceId).toBe("SV-002");
    expect(listA.receipts[1].signature).toBe(SIG_1);
    expect(listA.receipts[1].itemNote).toBe("3x Latte");

    // User B sees none and cannot delete User A's receipt
    const listB = (await (
      await app.request(
        "/v1/receipts",
        { headers: { Authorization: `Bearer ${signupB.token}` } },
        env,
      )
    ).json()) as { receipts: unknown[] };
    expect(listB.receipts).toHaveLength(0);

    await app.request(
      `/v1/receipts/${SIG_1}`,
      { method: "DELETE", headers: { Authorization: `Bearer ${signupB.token}` } },
      env,
    );

    const stillThere = (await (
      await app.request(
        "/v1/receipts",
        { headers: { Authorization: `Bearer ${signupA.token}` } },
        env,
      )
    ).json()) as { receipts: unknown[] };
    expect(stillThere.receipts).toHaveLength(2);

    // Invalid signature rejected
    const badDel = await app.request(
      "/v1/receipts/not-a-signature",
      { method: "DELETE", headers: { Authorization: `Bearer ${signupA.token}` } },
      env,
    );
    expect(badDel.status).toBe(400);

    // User A deletes SIG_1 cleanly
    const delA = await app.request(
      `/v1/receipts/${SIG_1}`,
      { method: "DELETE", headers: { Authorization: `Bearer ${signupA.token}` } },
      env,
    );
    expect(delA.status).toBe(200);
    expect(await delA.json()).toEqual({ ok: true });

    const afterDel = (await (
      await app.request(
        "/v1/receipts",
        { headers: { Authorization: `Bearer ${signupA.token}` } },
        env,
      )
    ).json()) as { receipts: Array<{ signature: string }> };
    expect(afterDel.receipts).toHaveLength(1);
    expect(afterDel.receipts[0].signature).toBe(SIG_2);
  });

  it("enforces D1 atomic replay protection across /v1/pos/verify-receipt and /v1/pos/find-payment", async () => {
    const env = makeAuthEnv();
    const originalFetch = globalThis.fetch;
    const SIG =
      "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const MERCHANT = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU";
    const DEVNET_USDC = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU";

    try {
      globalThis.fetch = async (_input: RequestInfo | URL, init?: RequestInit) => {
        const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string };
        if (rpc.method === "getSignaturesForAddress") {
          return new Response(
            JSON.stringify({
              jsonrpc: "2.0",
              id: 1,
              result: [{ signature: SIG, err: null, blockTime: 1797157500 }],
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: {
              slot: 888,
              blockTime: 1797157500,
              meta: {
                err: null,
                preTokenBalances: [],
                postTokenBalances: [
                  {
                    mint: DEVNET_USDC,
                    owner: MERCHANT,
                    uiTokenAmount: { amount: "2000000", decimals: 6 },
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      };

      const r1 = (await (
        await app.request(
          "/v1/pos/verify-receipt",
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              signature: SIG,
              merchantPubkey: MERCHANT,
              expectedMint: DEVNET_USDC,
              minExpectedAtomic: "2000000",
              cluster: "devnet",
              invoiceId: "inv-d1-1",
            }),
          },
          env,
        )
      ).json()) as { status: string };
      expect(r1.status).toBe("PAID");

      const r1Retry = (await (
        await app.request(
          "/v1/pos/verify-receipt",
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              signature: SIG,
              merchantPubkey: MERCHANT,
              expectedMint: DEVNET_USDC,
              minExpectedAtomic: "2000000",
              cluster: "devnet",
              invoiceId: "inv-d1-1",
            }),
          },
          env,
        )
      ).json()) as { status: string };
      expect(r1Retry.status).toBe("PAID");

      const r2 = (await (
        await app.request(
          "/v1/pos/verify-receipt",
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              signature: SIG,
              merchantPubkey: MERCHANT,
              expectedMint: DEVNET_USDC,
              minExpectedAtomic: "2000000",
              cluster: "devnet",
              invoiceId: "inv-d1-2",
            }),
          },
          env,
        )
      ).json()) as { status: string; claimedInvoiceId: string };
      expect(r2.status).toBe("REPLAYED");
      expect(r2.claimedInvoiceId).toBe("inv-d1-1");

      const findOther = await (
        await app.request(
          "/v1/pos/find-payment",
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              merchantPubkey: MERCHANT,
              expectedMint: DEVNET_USDC,
              minExpectedAtomic: "2000000",
              cluster: "devnet",
              invoiceId: "inv-d1-2",
            }),
          },
          env,
        )
      ).json();
      expect(findOther).toEqual({ found: false, signature: null, receipt: null });
    } finally {
      globalThis.fetch = originalFetch;
    }
  });

  it("revokes other active sessions on change-password and rate limits auth endpoints", async () => {
    const env = makeAuthEnv();

    const s1 = (await (
      await app.request(
        "/v1/auth/signup",
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            email: "sec@solvelt.app",
            password: "OldPassword123",
            deviceLabel: "Phone 1",
          }),
        },
        env,
      )
    ).json()) as AuthResponseDto;

    const s2 = (await (
      await app.request(
        "/v1/auth/signin",
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            email: "sec@solvelt.app",
            password: "OldPassword123",
            deviceLabel: "Phone 2",
          }),
        },
        env,
      )
    ).json()) as AuthResponseDto;

    // Change password from session 1
    const changeRes = await app.request(
      "/v1/auth/change-password",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${s1.token}`,
        },
        body: JSON.stringify({
          currentPassword: "OldPassword123",
          newPassword: "NewPassword456",
        }),
      },
      env,
    );
    expect(changeRes.status).toBe(200);

    // Session 1 stays valid; Session 2 is revoked
    const me1 = await app.request(
      "/v1/profile/me",
      { headers: { Authorization: `Bearer ${s1.token}` } },
      env,
    );
    expect(me1.status).toBe(200);

    const me2 = await app.request(
      "/v1/profile/me",
      { headers: { Authorization: `Bearer ${s2.token}` } },
      env,
    );
    expect(me2.status).toBe(401);

    // Rate limit /v1/auth/wallet/nonce (20 req / 60s per IP)
    for (let i = 0; i < 20; i++) {
      const ok = await app.request(
        "/v1/auth/wallet/nonce",
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "cf-connecting-ip": "203.0.113.10",
          },
          body: "{}",
        },
        env,
      );
      expect(ok.status).toBe(200);
    }
    const blocked = await app.request(
      "/v1/auth/wallet/nonce",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "cf-connecting-ip": "203.0.113.10",
        },
        body: "{}",
      },
      env,
    );
    expect(blocked.status).toBe(429);
    expect(Number(blocked.headers.get("retry-after"))).toBeGreaterThanOrEqual(1);
  });

  it("supports multi-wallets CRUD, cluster separation, SIWS seeding, merchantTier, preferences, and session revocation", async () => {
    const env = makeAuthEnv();
    const WALLET_A = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU";
    const WALLET_B = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
    const WALLET_C = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY";

    // 1. Signup returns default wallets=[] and default preferences
    const signupRes = await app.request(
      "/v1/auth/signup",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          email: "multi@solvelt.app",
          password: "StrongPassword123",
          preferredCurrency: "usd",
          deviceLabel: "Seeker Primary",
        }),
      },
      env,
    );
    expect(signupRes.status).toBe(201);
    const s1 = (await signupRes.json()) as AuthResponseDto;
    expect(s1.wallets).toEqual([]);
    expect(s1.merchant.merchantTier).toBe("commercial");
    expect(s1.preferences).toEqual({
      defaultCurrency: "usd",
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
    });

    // 2. Merchant tier validation + auto-upgrade personal -> both
    const badTier = await app.request(
      "/v1/profile/merchant",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${s1.token}`,
        },
        body: JSON.stringify({
          businessName: "Solo Freelancer",
          merchantTier: "enterprise",
          isRegistered: true,
        }),
      },
      env,
    );
    expect(badTier.status).toBe(400);

    const personalMerchantRes = await app.request(
      "/v1/profile/merchant",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${s1.token}`,
        },
        body: JSON.stringify({
          businessName: "Solo Studio",
          merchantTier: "personal",
          isRegistered: true,
        }),
      },
      env,
    );
    expect(personalMerchantRes.status).toBe(200);
    const pmBody = (await personalMerchantRes.json()) as {
      user: AuthResponseDto["user"];
      merchant: AuthResponseDto["merchant"];
      wallets: AuthResponseDto["wallets"];
      preferences: AuthResponseDto["preferences"];
    };
    expect(pmBody.merchant.merchantTier).toBe("personal");
    expect(pmBody.user.accountRole).toBe("both");
    expect(pmBody.preferences.defaultCurrency).toBe("usd");

    // 3. Multi-wallet add on mainnet-beta and devnet, plus active backfill on users.wallet_address
    const addMainA = (await (
      await app.request(
        "/v1/profile/wallets",
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Authorization: `Bearer ${s1.token}`,
          },
          body: JSON.stringify({
            cluster: "mainnet-beta",
            address: WALLET_A,
            label: "Main Vault",
          }),
        },
        env,
      )
    ).json()) as { wallet: { id: string; isActive: boolean }; wallets: AuthResponseDto["wallets"]; user: AuthResponseDto["user"] };
    expect(addMainA.wallet.isActive).toBe(true);
    expect(addMainA.user.walletAddress).toBe(WALLET_A);

    const addMainB = (await (
      await app.request(
        "/v1/profile/wallets",
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Authorization: `Bearer ${s1.token}`,
          },
          body: JSON.stringify({
            cluster: "mainnet-beta",
            address: WALLET_B,
            label: "Spending Hot",
            setActive: true,
          }),
        },
        env,
      )
    ).json()) as { wallet: { id: string; isActive: boolean }; wallets: AuthResponseDto["wallets"] };
    expect(addMainB.wallet.isActive).toBe(true);
    expect(addMainB.wallets.filter((w) => w.cluster === "mainnet-beta" && w.isActive)).toHaveLength(1);
    expect(addMainB.wallets.find((w) => w.id === addMainA.wallet.id)?.isActive).toBe(false);

    // Add devnet wallet without disturbing mainnet-beta active wallet
    const addDevC = (await (
      await app.request(
        "/v1/profile/wallets",
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Authorization: `Bearer ${s1.token}`,
          },
          body: JSON.stringify({
            cluster: "devnet",
            address: WALLET_C,
            label: "Test Rig",
            setActive: false,
          }),
        },
        env,
      )
    ).json()) as { wallet: { id: string; isActive: boolean }; wallets: AuthResponseDto["wallets"] };
    // First wallet on devnet becomes active automatically
    expect(addDevC.wallet.isActive).toBe(true);
    expect(addDevC.wallets.filter((w) => w.isActive)).toHaveLength(2);

    // Switch active mainnet wallet back to A
    const switchRes = await app.request(
      `/v1/profile/wallets/${addMainA.wallet.id}/active`,
      {
        method: "PUT",
        headers: { Authorization: `Bearer ${s1.token}` },
      },
      env,
    );
    expect(switchRes.status).toBe(200);
    const switched = (await switchRes.json()) as { wallets: AuthResponseDto["wallets"] };
    expect(switched.wallets.find((w) => w.id === addMainA.wallet.id)?.isActive).toBe(true);
    expect(switched.wallets.find((w) => w.id === addMainB.wallet.id)?.isActive).toBe(false);

    // Delete active mainnet wallet A -> promotes B automatically
    const delRes = await app.request(
      `/v1/profile/wallets/${addMainA.wallet.id}`,
      {
        method: "DELETE",
        headers: { Authorization: `Bearer ${s1.token}` },
      },
      env,
    );
    expect(delRes.status).toBe(200);
    const afterDel = (await delRes.json()) as { wallets: AuthResponseDto["wallets"] };
    expect(afterDel.wallets.find((w) => w.id === addMainA.wallet.id)).toBeUndefined();
    expect(afterDel.wallets.find((w) => w.id === addMainB.wallet.id)?.isActive).toBe(true);
    expect(afterDel.wallets.find((w) => w.id === addDevC.wallet.id)?.isActive).toBe(true);

    // 4. Preferences merge & validation
    const badPrefs = await app.request(
      "/v1/profile/preferences",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${s1.token}`,
        },
        body: JSON.stringify({ defaultSlippageBps: 900 }),
      },
      env,
    );
    expect(badPrefs.status).toBe(400);

    const prefsRes = await app.request(
      "/v1/profile/preferences",
      {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${s1.token}`,
        },
        body: JSON.stringify({
          defaultSlippageBps: 75,
          hideBalancesByDefault: true,
          notifyWatchlistMovers: false,
        }),
      },
      env,
    );
    expect(prefsRes.status).toBe(200);
    const prefsBody = (await prefsRes.json()) as {
      preferences: AuthResponseDto["preferences"];
      user: AuthResponseDto["user"];
      merchant: AuthResponseDto["merchant"];
      wallets: AuthResponseDto["wallets"];
    };
    expect(prefsBody.preferences.defaultSlippageBps).toBe(75);
    expect(prefsBody.preferences.hideBalancesByDefault).toBe(true);
    expect(prefsBody.preferences.notifyWatchlistMovers).toBe(false);
    expect(prefsBody.preferences.soundboxEnabled).toBe(true);
    expect(prefsBody.wallets).toHaveLength(2);

    // 5. GET /v1/profile/sessions & POST /v1/auth/logout-others
    const s2 = (await (
      await app.request(
        "/v1/auth/signin",
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            email: "multi@solvelt.app",
            password: "StrongPassword123",
            deviceLabel: "Tablet Counter",
          }),
        },
        env,
      )
    ).json()) as AuthResponseDto;

    const sessionsRes = await app.request(
      "/v1/profile/sessions",
      { headers: { Authorization: `Bearer ${s1.token}` } },
      env,
    );
    expect(sessionsRes.status).toBe(200);
    const sessionsBody = (await sessionsRes.json()) as {
      sessions: Array<{ id: string; deviceLabel: string; isCurrent: boolean }>;
    };
    expect(sessionsBody.sessions).toHaveLength(2);
    expect(sessionsBody.sessions.filter((s) => s.isCurrent)).toHaveLength(1);
    expect(sessionsBody.sessions.find((s) => s.isCurrent)?.deviceLabel).toBe("Seeker Primary");

    const logoutOthersRes = await app.request(
      "/v1/auth/logout-others",
      {
        method: "POST",
        headers: { Authorization: `Bearer ${s1.token}` },
      },
      env,
    );
    expect(logoutOthersRes.status).toBe(200);
    const logoutOthersBody = (await logoutOthersRes.json()) as {
      ok: boolean;
      revokedCount: number;
      sessions: Array<{ isCurrent: boolean }>;
    };
    expect(logoutOthersBody.ok).toBe(true);
    expect(logoutOthersBody.revokedCount).toBe(1);
    expect(logoutOthersBody.sessions).toHaveLength(1);
    expect(logoutOthersBody.sessions[0].isCurrent).toBe(true);

    // Old session s2 is now rejected; s1 remains valid
    expect(
      (await app.request("/v1/profile/me", { headers: { Authorization: `Bearer ${s2.token}` } }, env))
        .status,
    ).toBe(401);
    expect(
      (await app.request("/v1/profile/me", { headers: { Authorization: `Bearer ${s1.token}` } }, env))
        .status,
    ).toBe(200);

    // 6. SIWS sign-in auto-upserts mainnet-beta AND seeds devnet wallet
    const keyPair = (await crypto.subtle.generateKey(
      { name: "Ed25519" },
      true,
      ["sign", "verify"],
    )) as CryptoKeyPair;
    const pub = new Uint8Array(await crypto.subtle.exportKey("raw", keyPair.publicKey));
    const siwsWallet = encodeBase58(pub);
    const nonceRes = await app.request(
      "https://solvelt-proxy.oxakalabs.workers.dev/v1/auth/wallet/nonce",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ walletAddress: siwsWallet }),
      },
      env,
    );
    const nonce = (await nonceRes.json()) as WalletNonceResponseDto;
    const msgBytes = new TextEncoder().encode(nonce.message);
    const sigBytes = new Uint8Array(
      await crypto.subtle.sign("Ed25519", keyPair.privateKey, msgBytes),
    );
    const verifyRes = await app.request(
      "/v1/auth/wallet/verify",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          walletAddress: siwsWallet,
          nonce: nonce.nonce,
          signedMessageBase64: bytesToBase64(msgBytes),
          signatureBase64: bytesToBase64(sigBytes),
          deviceLabel: "Seed Vault",
        }),
      },
      env,
    );
    expect(verifyRes.status).toBe(200);
    const siwsAuth = (await verifyRes.json()) as AuthResponseDto;
    expect(siwsAuth.wallets).toHaveLength(2);
    expect(siwsAuth.wallets.map((w) => w.cluster).sort()).toEqual(["devnet", "mainnet-beta"]);
    expect(siwsAuth.wallets.every((w) => w.address === siwsWallet && w.isActive)).toBe(true);
  });
});
