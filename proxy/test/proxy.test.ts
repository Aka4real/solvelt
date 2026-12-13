import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";
import app from "../src/index.js";
import {
  SOL_MINT,
  USDC_MINT_DEVNET,
  USDC_MINT_MAINNET,
} from "../src/constants.js";
import { rawToDecimalString, resolveTokenBalance } from "../src/services/coingecko.js";
import type { Env } from "../src/types.js";

const MERCHANT_ADDR = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU";
const PAYER_ADDR = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
const NVDAX_MINT = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh";
const MEME_MINT = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
const VALID_SIG =
  "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";

function createMockKv(): KVNamespace {
  const store = new Map<string, string>();
  return {
    async get(key: string, type?: string) {
      const val = store.get(key);
      if (val === undefined) return null;
      if (type === "json") return JSON.parse(val);
      return val;
    },
    async put(key: string, value: string) {
      store.set(key, typeof value === "string" ? value : String(value));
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

function makeEnv(overrides: Partial<Env> = {}): Env {
  return {
    SOLVELT_KV: createMockKv(),
    ANDROID_PACKAGE_NAME: "com.solvelt.app",
    DEFAULT_CLUSTER: "devnet",
    COINGECKO_API_KEY: "CG-TestSecretKey1234567890",
    JUPITER_API_KEY: "jup-secret-key-123456",
    SOLANA_MAINNET_RPC_URL: "https://mainnet.helius-rpc.com/?api-key=secret-mainnet-rpc",
    SOLANA_DEVNET_RPC_URL: "https://devnet.helius-rpc.com/?api-key=secret-devnet-rpc",
    ANDROID_DEBUG_SHA256: "aa:bb:cc:dd:ee:ff:00:11:22:33:44:55:66:77:88:99:aa:bb:cc:dd:ee:ff:00:11:22:33:44:55:66:77:88:99",
    ANDROID_RELEASE_SHA256: "",
    ...overrides,
  };
}

describe("SolVelt Phase 2 Proxy", () => {
  const originalFetch = globalThis.fetch;

  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    globalThis.fetch = originalFetch;
  });

  it("serves /health with Devnet default USDC mint", async () => {
    const res = await app.request("/health", {}, makeEnv());
    expect(res.status).toBe(200);
    const json = await res.json();
    expect(json).toEqual({
      ok: true,
      service: "solvelt-proxy",
      defaultCluster: "devnet",
      usdcMint: USDC_MINT_DEVNET,
    });
  });

  it("serves /.well-known/assetlinks.json and valid binary /icon.png", async () => {
    const env = makeEnv({
      ANDROID_DEBUG_SHA256: "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899",
      ANDROID_RELEASE_SHA256: "11:22:33:44:55:66:77:88:99:00:aa:bb:cc:dd:ee:ff:11:22:33:44:55:66:77:88:99:00:aa:bb:cc:dd:ee:ff",
    });
    const linksRes = await app.request("/.well-known/assetlinks.json", {}, env);
    expect(linksRes.status).toBe(200);
    const links = (await linksRes.json()) as Array<{
      relation: string[];
      target: { namespace: string; package_name: string; sha256_cert_fingerprints: string[] };
    }>;
    expect(links).toHaveLength(1);
    expect(links[0].target.package_name).toBe("com.solvelt.app");
    expect(links[0].target.sha256_cert_fingerprints).toEqual([
      "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99",
      "11:22:33:44:55:66:77:88:99:00:AA:BB:CC:DD:EE:FF:11:22:33:44:55:66:77:88:99:00:AA:BB:CC:DD:EE:FF",
    ]);

    const iconRes = await app.request("/icon.png", {}, env);
    expect(iconRes.status).toBe(200);
    expect(iconRes.headers.get("content-type")).toBe("image/png");
    const bytes = new Uint8Array(await iconRes.arrayBuffer());
    expect(Array.from(bytes.slice(0, 8))).toEqual([137, 80, 78, 71, 13, 10, 26, 10]);
    expect(new TextDecoder().decode(bytes.slice(12, 16))).toBe("IHDR");
    expect(new TextDecoder().decode(bytes.slice(bytes.length - 8, bytes.length - 4))).toBe("IEND");
  });

  it("enforces RPC method allowlist, routes by cluster, and redacts secrets on errors", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("mainnet.helius-rpc.com")) {
        return new Response(
          JSON.stringify({ jsonrpc: "2.0", id: 1, result: { value: { blockhash: "MainnetHash" } } }),
          { status: 200 },
        );
      }
      throw new Error("connect failed to https://devnet.helius-rpc.com/?api-key=secret-devnet-rpc");
    });
    globalThis.fetch = fetchMock as typeof fetch;

    const blocked = await app.request(
      "/rpc",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "requestAirdrop", params: [] }),
      },
      makeEnv(),
    );
    expect(blocked.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();

    const okMainnet = await app.request(
      "/rpc?cluster=mainnet",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "getLatestBlockhash", params: [] }),
      },
      makeEnv(),
    );
    expect(okMainnet.status).toBe(200);
    expect(await okMainnet.json()).toEqual({
      jsonrpc: "2.0",
      id: 1,
      result: { value: { blockhash: "MainnetHash" } },
    });

    const errDevnet = await app.request(
      "/rpc?cluster=devnet",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "getLatestBlockhash", params: [] }),
      },
      makeEnv(),
    );
    expect(errDevnet.status).toBe(502);
    const errBody = await errDevnet.text();
    expect(errBody).not.toContain("secret-devnet-rpc");
    expect(errBody).toContain("[REDACTED]");
  });

  it("caches GET /v1/fiat/rates in KV and includes CoinGecko attribution", async () => {
    const env = makeEnv();
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      expect(url).toContain("https://pro-api.coingecko.com/api/v3/simple/price");
      expect((init?.headers as Record<string, string>)["x-cg-pro-api-key"]).toBe(
        "CG-TestSecretKey1234567890",
      );
      return new Response(
        JSON.stringify({
          "usd-coin": { ngn: 1550, usd: 1, eur: 0.92, gbp: 0.79 },
          solana: { ngn: 279000, usd: 180, eur: 165.6, gbp: 142.2 },
        }),
        { status: 200 },
      );
    });
    globalThis.fetch = fetchMock as typeof fetch;

    const first = await app.request("/v1/fiat/rates", {}, env);
    expect(first.status).toBe(200);
    const firstJson = (await first.json()) as {
      cached: boolean;
      rates: { usdc: { ngn: number } };
      attribution: { url: string; text: string };
    };
    expect(firstJson.cached).toBe(false);
    expect(firstJson.rates.usdc.ngn).toBe(1550);
    expect(firstJson.attribution.text).toBe("Price data by CoinGecko");
    expect(fetchMock).toHaveBeenCalledTimes(1);

    const second = await app.request("/v1/fiat/rates", {}, env);
    expect(second.status).toBe(200);
    const secondJson = (await second.json()) as { cached: boolean };
    expect(secondJson.cached).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("quotes direct NGN->USDC on Devnet and rejects non-USDC Jupiter swaps on Devnet", async () => {
    const env = makeEnv();
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/simple/price")) {
        return new Response(
          JSON.stringify({
            "usd-coin": { ngn: 1500, usd: 1, eur: 0.92, gbp: 0.79 },
            solana: { ngn: 270000, usd: 180, eur: 165, gbp: 142 },
          }),
          { status: 200 },
        );
      }
      // RPC getTokenAccountsByOwner
      return new Response(
        JSON.stringify({
          jsonrpc: "2.0",
          id: 1,
          result: {
            value: [
              { account: { data: { parsed: { info: { tokenAmount: { amount: "5000000" } } } } } },
            ],
          },
        }),
        { status: 200 },
      );
    }) as typeof fetch;

    const quoteRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "devnet",
          merchantAddress: MERCHANT_ADDR,
          fiatCurrency: "ngn",
          fiatAmount: 25000,
        }),
      },
      env,
    );
    expect(quoteRes.status).toBe(200);
    const quote = (await quoteRes.json()) as Record<string, unknown>;
    expect(quote.mode).toBe("direct_usdc");
    expect(quote.usdcMint).toBe(USDC_MINT_DEVNET);
    expect(quote.merchantPreBalanceRaw).toBe("5000000");
    // 25000 / 1500 = 16.666667 USDC -> 16666667 raw
    expect(quote.guaranteedMinUsdcOut).toBe("16666667");

    const badSwap = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "devnet",
          merchantAddress: MERCHANT_ADDR,
          inputMint: SOL_MINT,
          expectedUsdcRaw: "1000000",
        }),
      },
      env,
    );
    expect(badSwap.status).toBe(400);
  });

  it("quotes Mainnet Jupiter Swap V2 (ExactIn + receiver) and handles empty-transaction errorCode", async () => {
    const env = makeEnv();
    let emptyTx = false;
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.startsWith("https://api.jup.ag/swap/v2/order")) {
        const u = new URL(url);
        expect(u.searchParams.get("swapMode")).toBe("ExactIn");
        expect(u.searchParams.get("receiver")).toBe(MERCHANT_ADDR);
        expect(u.searchParams.get("outputMint")).toBe(USDC_MINT_MAINNET);
        expect((init?.headers as Record<string, string>)["x-api-key"]).toBe("jup-secret-key-123456");

        if (emptyTx) {
          return new Response(
            JSON.stringify({
              router: "jupiterz",
              transaction: "",
              errorCode: 1,
              errorMessage: "Insufficient balance to fund the swap",
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            inputMint: SOL_MINT,
            outputMint: USDC_MINT_MAINNET,
            inAmount: "100000000",
            outAmount: "18000000",
            otherAmountThreshold: "17910000",
            slippageBps: 50,
            router: "jupiterz",
            transactionVersion: 0,
            transaction: "AQABBase64UnsignedTx==",
            lastValidBlockHeight: "320000000",
            requestId: "req-123",
            gasless: false,
          }),
          { status: 200 },
        );
      }
      return new Response(
        JSON.stringify({ jsonrpc: "2.0", id: 1, result: { value: [] } }),
        { status: 200 },
      );
    }) as typeof fetch;

    const okRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "mainnet",
          merchantAddress: MERCHANT_ADDR,
          payerAddress: PAYER_ADDR,
          inputMint: SOL_MINT,
          inputAmountRaw: "100000000",
          expectedUsdcRaw: "17900000",
        }),
      },
      env,
    );
    expect(okRes.status).toBe(200);
    const okJson = (await okRes.json()) as Record<string, unknown>;
    expect(okJson.mode).toBe("jupiter_v2");
    expect(okJson.usdcMint).toBe(USDC_MINT_MAINNET);
    expect(okJson.guaranteedMinUsdcOut).toBe("17910000");
    expect(okJson.requestId).toBe("req-123");

    emptyTx = true;
    const emptyRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "mainnet",
          merchantAddress: MERCHANT_ADDR,
          payerAddress: PAYER_ADDR,
          inputMint: SOL_MINT,
          inputAmountRaw: "100000000",
          expectedUsdcRaw: "17900000",
        }),
      },
      env,
    );
    expect(emptyRes.status).toBe(422);
    const emptyJson = (await emptyRes.json()) as Record<string, unknown>;
    expect(emptyJson.errorCode).toBe(1);
    expect(emptyJson.router).toBe("jupiterz");
  });

  it("never marks PAID on /v1/pos/execute and verifies on-chain USDC balance delta on /v1/pos/verify", async () => {
    const env = makeEnv();
    let balanceRaw = "10000000";
    let confirmed = true;

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url === "https://api.jup.ag/swap/v2/execute") {
        return new Response(
          JSON.stringify({ status: "Success", signature: VALID_SIG, slot: "12345" }),
          { status: 200 },
        );
      }
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string; params: unknown[] };
      if (rpc.method === "sendTransaction") {
        return new Response(JSON.stringify({ jsonrpc: "2.0", id: 1, result: VALID_SIG }), { status: 200 });
      }
      if (rpc.method === "getSignatureStatuses") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: { value: [confirmed ? { err: null, confirmationStatus: "confirmed" } : null] },
          }),
          { status: 200 },
        );
      }
      if (rpc.method === "getTokenAccountsByOwner") {
        expect((rpc.params[1] as { mint: string }).mint).toBe(USDC_MINT_DEVNET);
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: {
              value: [{ account: { data: { parsed: { info: { tokenAmount: { amount: balanceRaw } } } } } }],
            },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected call: ${url}`);
    }) as typeof fetch;

    const execDirect = await app.request(
      "/v1/pos/execute",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "devnet",
          mode: "direct_usdc",
          signedTransaction: "AQABSignedTx==",
        }),
      },
      env,
    );
    expect(execDirect.status).toBe(200);
    const execDirectJson = (await execDirect.json()) as Record<string, unknown>;
    expect(execDirectJson.status).toBe("SUBMITTED");
    expect(execDirectJson.verifiedPaid).toBe(false);

    // Case 1: Confirmed memo tx with 0 USDC balance delta -> NEVER PAID!
    const zeroDelta = await app.request(
      "/v1/pos/verify",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "devnet",
          signature: VALID_SIG,
          merchantAddress: MERCHANT_ADDR,
          merchantPreBalanceRaw: "10000000",
          expectedMinUsdcRaw: "5000000",
        }),
      },
      env,
    );
    expect(zeroDelta.status).toBe(200);
    const zeroJson = (await zeroDelta.json()) as Record<string, unknown>;
    expect(zeroJson.status).toBe("CONFIRMED");
    expect(zeroJson.verifiedPaid).toBe(false);
    expect(zeroJson.observedDeltaRaw).toBe("0");

    // Case 2: Unconfirmed tx even if balance changed -> SUBMITTED, not PAID
    confirmed = false;
    balanceRaw = "15000000";
    const unconfirmedRes = await app.request(
      "/v1/pos/verify",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "devnet",
          signature: VALID_SIG,
          merchantAddress: MERCHANT_ADDR,
          merchantPreBalanceRaw: "10000000",
          expectedMinUsdcRaw: "5000000",
        }),
      },
      env,
    );
    expect(((await unconfirmedRes.json()) as Record<string, unknown>).verifiedPaid).toBe(false);

    // Case 3: Confirmed AND delta >= target -> PAID
    confirmed = true;
    const paidRes = await app.request(
      "/v1/pos/verify",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          cluster: "devnet",
          signature: VALID_SIG,
          merchantAddress: MERCHANT_ADDR,
          merchantPreBalanceRaw: "10000000",
          expectedMinUsdcRaw: "5000000",
        }),
      },
      env,
    );
    const paidJson = (await paidRes.json()) as Record<string, unknown>;
    expect(paidJson.status).toBe("PAID");
    expect(paidJson.verifiedPaid).toBe(true);
    expect(paidJson.observedDeltaRaw).toBe("5000000");
    expect(paidJson.observedDeltaUsdc).toBe("5");
  });

  it("checks RWA whitelist before penalizing mint/freeze authority and never sends checks=no_honeypot", async () => {
    const env = makeEnv();
    const seenUrls: string[] = [];

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      seenUrls.push(url);
      expect(url).not.toContain("checks=no_honeypot");

      if (url.endsWith("/rwas/issuers/list")) {
        return new Response(
          JSON.stringify([{ id: "xstocks-ecosystem", name: "xStocks" }]),
          { status: 200 },
        );
      }
      if (url.endsWith("/rwas/issuers/xstocks-ecosystem")) {
        return new Response(
          JSON.stringify({
            id: "xstocks-ecosystem",
            name: "xStocks",
            tokens: [
              {
                id: "nvidia-xstock",
                symbol: "nvdax",
                name: "NVIDIA xStock",
                platforms: { solana: NVDAX_MINT },
              },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${NVDAX_MINT}/info`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "NVIDIA xStock",
                symbol: "NVDAx",
                coingecko_coin_id: "nvidia-xstock",
                gt_score: 88,
                gt_verified: true,
                mint_authority: "yes",
                freeze_authority: "yes",
                holders: { count: 12000, distribution_percentage: { top_10: 25 } },
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${NVDAX_MINT}?include=top_pools`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                symbol: "NVDAx",
                decimals: 8,
                price_usd: "135.40",
                total_reserve_in_usd: "4500000",
                volume_usd: { h24: "1200000" },
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${MEME_MINT}/info`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "RiskyToken",
                symbol: "RSK",
                gt_score: 25,
                mint_authority: "yes",
                freeze_authority: "yes",
                holders: { count: 40, distribution_percentage: { top_10: 75 } },
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${MEME_MINT}?include=top_pools`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                symbol: "RSK",
                decimals: 6,
                price_usd: "0.0001",
                total_reserve_in_usd: "2500",
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes("/top_holders")) {
        return new Response(JSON.stringify({ data: { attributes: { holders: [] } } }), { status: 200 });
      }
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const rwaRes = await app.request(`/v1/token/${NVDAX_MINT}/xray`, {}, env);
    expect(rwaRes.status).toBe(200);
    const rwaJson = (await rwaRes.json()) as {
      riskLevel: string;
      riskScore: number;
      rwaVerification: { verified: boolean; issuerName: string };
      flags: Array<{ code: string }>;
      attribution: Array<{ provider: string }>;
    };
    expect(rwaJson.rwaVerification.verified).toBe(true);
    expect(rwaJson.rwaVerification.issuerName).toBe("xStocks");
    expect(rwaJson.riskLevel).toBe("VERIFIED_RWA");
    expect(rwaJson.riskScore).toBe(0);
    expect(rwaJson.flags.map((f) => f.code)).toContain("VERIFIED_RWA_ISSUER");
    expect(rwaJson.flags.map((f) => f.code)).not.toContain("MINT_AUTHORITY_ENABLED");
    expect(rwaJson.flags.map((f) => f.code)).not.toContain("FREEZE_AUTHORITY_ENABLED");
    expect(rwaJson.attribution.map((a) => a.provider)).toEqual(["geckoterminal", "coingecko"]);

    const memeRes = await app.request(`/v1/token/${MEME_MINT}/xray`, {}, env);
    expect(memeRes.status).toBe(200);
    const memeJson = (await memeRes.json()) as {
      riskLevel: string;
      riskScore: number;
      rwaVerification: { verified: boolean };
      flags: Array<{ code: string }>;
    };
    expect(memeJson.rwaVerification.verified).toBe(false);
    expect(memeJson.riskLevel).toBe("HIGH");
    expect(memeJson.flags.map((f) => f.code)).toContain("MINT_AUTHORITY_ENABLED");
    expect(memeJson.flags.map((f) => f.code)).toContain("FREEZE_AUTHORITY_ENABLED");
    expect(seenUrls.every((u) => !u.includes("no_honeypot"))).toBe(true);
  });

  it("queries networks=solana only on /v1/wallet/:addr/pulse and falls back to balance_raw / 10^decimals", async () => {
    const env = makeEnv();
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      const parsed = new URL(url);
      expect(parsed.searchParams.get("networks")).toBe("solana");

      if (url.includes("/balances")) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                wallet_address: MERCHANT_ADDR,
                total_value_usd: "420.50",
                total_holdings: 2,
                balances: [
                  {
                    network: "solana",
                    address: USDC_MINT_MAINNET,
                    token_type: "spl",
                    name: "USD Coin",
                    symbol: "USDC",
                    decimals: 6,
                    balance: null,
                    balance_raw: "15250000",
                    price_usd: "1.0",
                    value_usd: "15.25",
                  },
                  {
                    network: "solana",
                    address: SOL_MINT,
                    token_type: "native",
                    name: "Solana",
                    symbol: "SOL",
                    decimals: 9,
                    balance: "2.25",
                    balance_raw: "2250000000",
                    price_usd: "180.0",
                    value_usd: "405.00",
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes("/pnl")) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                total_realized_pnl_usd: "45.10",
                total_unrealized_pnl_usd: "12.30",
              },
            },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const res = await app.request(`/v1/wallet/${MERCHANT_ADDR}/pulse`, {}, env);
    expect(res.status).toBe(200);
    const json = (await res.json()) as {
      network: string;
      holdings: Array<{ symbol: string; balance: string }>;
      pnl: { available: boolean; totalRealizedPnlUsd: string };
    };
    expect(json.network).toBe("solana");
    expect(json.holdings[0]).toMatchObject({ symbol: "USDC", balance: "15.25" });
    expect(json.holdings[1]).toMatchObject({ symbol: "SOL", balance: "2.25" });
    expect(json.pnl.available).toBe(true);
    expect(json.pnl.totalRealizedPnlUsd).toBe("45.10");
  });

  it("formats rawToDecimalString and resolveTokenBalance with BigInt precision", () => {
    expect(rawToDecimalString("0", 6)).toBe("0");
    expect(rawToDecimalString("5", 6)).toBe("0.000005");
    expect(rawToDecimalString("1000000", 6)).toBe("1");
    expect(rawToDecimalString("1285426654835126578249", 18)).toBe("1285.426654835126578249");
    expect(resolveTokenBalance(null, "1250000", 6)).toBe("1.25");
    expect(resolveTokenBalance("3.5", "9999999", 6)).toBe("3.5");
  });

  it("fails over Devnet RPC from api.devnet.solana.com 403 block to devnet.rpcpool.com", async () => {
    const env = makeEnv({ SOLANA_DEVNET_RPC_URL: undefined });
    const calledUrls: string[] = [];

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      calledUrls.push(url);
      if (url === "https://api.devnet.solana.com") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            error: { code: 403, message: "Your IP or provider is blocked from this endpoint" },
            id: 1,
          }),
          { status: 200 },
        );
      }
      if (url === "https://devnet.rpcpool.com") {
        return new Response(JSON.stringify({ jsonrpc: "2.0", id: 1, result: 532591200 }), {
          status: 200,
        });
      }
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const res = await app.request(
      "/rpc?cluster=devnet",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "getSlot", params: [] }),
      },
      env,
    );

    expect(res.status).toBe(200);
    const json = (await res.json()) as { result: number };
    expect(json.result).toBe(532591200);
    expect(calledUrls).toEqual(["https://api.devnet.solana.com", "https://devnet.rpcpool.com"]);
  });
});
