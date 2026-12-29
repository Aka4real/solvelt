import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";
import {
  MEMO_PROGRAM_ID,
  SOL_MINT,
  USDC_MINT_DEVNET,
  USDC_MINT_MAINNET,
  decodeBase58,
} from "../src/constants.js";
import { rawToDecimalString, resolveTokenBalance } from "../src/services/coingecko.js";
import { evaluateTransactionReceipt } from "../src/services/receiptVerifier.js";
import {
  buildSolDirectTxBase64,
  buildUsdcDirectTxBase64,
  deriveAssociatedTokenAddress,
} from "../src/services/txBuilder.js";
import type { Env } from "../src/types.js";

const mockResolveSkrDomain = vi.fn();
const mockGetPrimarySkrDomain = vi.fn();
const mockGetSkrDomains = vi.fn();
const mockGetSeekerGenesisTokens = vi.fn();

vi.mock("@solana-mobile/skr-domain", async () => {
  const actual = await vi.importActual<typeof import("@solana-mobile/skr-domain")>(
    "@solana-mobile/skr-domain",
  );
  return {
    ...actual,
    resolveSkrDomain: (...args: unknown[]) => mockResolveSkrDomain(...args),
    getPrimarySkrDomain: (...args: unknown[]) => mockGetPrimarySkrDomain(...args),
    getSkrDomains: (...args: unknown[]) => mockGetSkrDomains(...args),
  };
});

vi.mock("@solana-mobile/skr-genesis-token", async () => {
  const actual = await vi.importActual<typeof import("@solana-mobile/skr-genesis-token")>(
    "@solana-mobile/skr-genesis-token",
  );
  return {
    ...actual,
    getSeekerGenesisTokens: (...args: unknown[]) => mockGetSeekerGenesisTokens(...args),
  };
});

import app from "../src/index.js";

const MERCHANT_ADDR = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU";
const PAYER_ADDR = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
const NVDAX_MINT = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh";
const MEME_MINT = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
const VALID_SIG =
  "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";

function createMockKv(): KVNamespace & { store: Map<string, string> } {
  const store = new Map<string, string>();
  return {
    store,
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
  } as unknown as KVNamespace & { store: Map<string, string> };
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

describe("SolVelt Cloudflare Worker Proxy", () => {
  const originalFetch = globalThis.fetch;

  beforeEach(() => {
    vi.restoreAllMocks();
    mockResolveSkrDomain.mockReset();
    mockGetPrimarySkrDomain.mockReset();
    mockGetSkrDomains.mockReset();
    mockGetSeekerGenesisTokens.mockReset();
    mockGetPrimarySkrDomain.mockResolvedValue(null);
    mockGetSkrDomains.mockResolvedValue([]);
    mockGetSeekerGenesisTokens.mockResolvedValue([]);
  });

  afterEach(() => {
    globalThis.fetch = originalFetch;
  });

  it("serves /healthz with clusters, rwaWhitelistCount, and timestamp", async () => {
    const env = makeEnv();
    await env.SOLVELT_KV.put(
      "rwa:solana-whitelist:v2",
      JSON.stringify({
        updatedAt: "2026-12-13T00:00:00Z",
        byMint: {
          [NVDAX_MINT]: {
            mint: NVDAX_MINT,
            coinId: "nvidia-xstock",
            symbol: "NVDAx",
            name: "NVIDIA xStock",
            rwaId: "nvidia",
            rwaSymbol: "NVDA",
            rwaName: "NVIDIA",
            issuerId: "backed",
            issuerName: "Backed Finance",
          },
        },
        bySymbol: {},
      }),
    );

    const res = await app.request("/healthz", {}, env);
    expect(res.status).toBe(200);
    const json = (await res.json()) as {
      ok: boolean;
      clusters: string[];
      rwaWhitelistCount: number;
      timestamp: string;
    };
    expect(json.ok).toBe(true);
    expect(json.clusters).toEqual(["devnet", "mainnet-beta"]);
    expect(json.rwaWhitelistCount).toBe(1);
    expect(typeof json.timestamp).toBe("string");
  });

  it("serves /.well-known/assetlinks.json and valid binary /icon.png", async () => {
    const env = makeEnv({
      ANDROID_DEBUG_SHA256: "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899",
      ANDROID_RELEASE_SHA256: "11:22:33:44:55:66:77:88:99:00:aa:bb:cc:dd:ee:ff:11:22:33:44:55:66:77:88:99:00:aa:bb:cc:dd:ee:ff",
    });
    const linksRes = await app.request("/.well-known/assetlinks.json", {}, env);
    expect(linksRes.status).toBe(200);
    const links = (await linksRes.json()) as Array<{
      target: { package_name: string; sha256_cert_fingerprints: string[] };
    }>;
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
  });

  it("caches /v1/fiat/rates for 60s across ngn,usd,eur,gbp,php,myr", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      expect(url).toContain("vs_currencies=eur%2Cgbp%2Cmyr%2Cngn%2Cphp%2Cusd");
      expect((init?.headers as Record<string, string>)["x-cg-pro-api-key"]).toBe(
        "CG-TestSecretKey1234567890",
      );
      return new Response(
        JSON.stringify({
          "usd-coin": { ngn: 1376.2, usd: 1.0, eur: 0.92, gbp: 0.77, php: 58.1, myr: 4.45 },
          solana: { ngn: 79688, usd: 57.89, eur: 53.69, gbp: 44.74, php: 3360, myr: 257.5 },
        }),
        { status: 200 },
      );
    });
    globalThis.fetch = fetchMock as typeof fetch;

    const env = makeEnv();
    const res1 = await app.request(
      "/v1/fiat/rates?currencies=ngn,usd,eur,gbp,php,myr",
      {},
      env,
    );
    expect(res1.status).toBe(200);
    const json1 = (await res1.json()) as {
      usdcRates: Record<string, number>;
      solRates: Record<string, number>;
      updatedAt: string;
      cached: boolean;
      attribution: { provider: string; url: string };
    };
    expect(json1.usdcRates.php).toBe(58.1);
    expect(json1.solRates.myr).toBe(257.5);
    expect(json1.cached).toBe(false);
    expect(json1.attribution.provider).toBe("coingecko");

    const res2 = await app.request(
      "/v1/fiat/rates?currencies=ngn,usd,eur,gbp,php,myr",
      {},
      env,
    );
    const json2 = (await res2.json()) as { cached: boolean };
    expect(json2.cached).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("serves /v1/pos/liquid-tokens on Mainnet (null balance fallback) and Devnet (4zMMC9s USDC)", async () => {
    const env = makeEnv();
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("/onchain/wallets/")) {
        const parsed = new URL(url);
        expect(parsed.searchParams.get("networks")).toBe("solana");
        expect(parsed.searchParams.get("reserve_in_usd_min")).toBe("10000");
        expect(parsed.searchParams.get("sort")).toBe("value_usd_desc");
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                balances: [
                  {
                    network: "solana",
                    address: USDC_MINT_MAINNET,
                    token_type: "spl",
                    name: "USD Coin",
                    symbol: "USDC",
                    decimals: 6,
                    balance: null,
                    balance_raw: "25500000",
                    price_usd: null,
                    value_usd: null,
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes("/onchain/simple/networks/solana/token_price/")) {
        expect(url).toContain("include_total_reserve_in_usd=true");
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                token_prices: { [USDC_MINT_MAINNET]: "1.0001" },
                total_reserve_in_usd: { [USDC_MINT_MAINNET]: "45000000" },
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes("devnet.helius-rpc.com")) {
        const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string; params: unknown[] };
        if (rpc.method === "getBalance") {
          return new Response(
            JSON.stringify({ jsonrpc: "2.0", id: 1, result: { value: 2_000_000_000 } }),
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
                value: [
                  { account: { data: { parsed: { info: { tokenAmount: { amount: "15000000" } } } } } },
                ],
              },
            }),
            { status: 200 },
          );
        }
      }
      if (url.includes("/simple/price")) {
        return new Response(
          JSON.stringify({
            "usd-coin": { usd: 1.0, usd_24h_change: -0.0123 },
            solana: { usd: 120.0, usd_24h_change: 4.56789 },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const mainnetRes = await app.request(
      `/v1/pos/liquid-tokens?wallet=${PAYER_ADDR}&cluster=mainnet-beta`,
      {},
      env,
    );
    expect(mainnetRes.status).toBe(200);
    const mainnetJson = (await mainnetRes.json()) as {
      cluster: string;
      tokens: Array<{ mint: string; balance: string; priceUsd: string; totalReserveInUsd: string }>;
    };
    expect(mainnetJson.cluster).toBe("mainnet-beta");
    expect(mainnetJson.tokens[0]).toMatchObject({
      mint: USDC_MINT_MAINNET,
      balance: "25.5",
      priceUsd: "1.0001",
      totalReserveInUsd: "45000000",
    });

    const devnetRes = await app.request(
      `/v1/pos/liquid-tokens?wallet=${PAYER_ADDR}&cluster=devnet`,
      {},
      env,
    );
    expect(devnetRes.status).toBe(200);
    const devnetJson = (await devnetRes.json()) as {
      cluster: string;
      tokens: Array<{
        mint: string;
        symbol: string;
        balance: string;
        valueUsd: string;
        h24PriceChangePercentage: string | null;
      }>;
    };
    expect(devnetJson.cluster).toBe("devnet");
    expect(devnetJson.tokens[0]).toMatchObject({
      mint: SOL_MINT,
      symbol: "SOL",
      balance: "2",
      valueUsd: "240.0000",
      h24PriceChangePercentage: "4.5679",
    });
    expect(devnetJson.tokens[1]).toMatchObject({
      mint: USDC_MINT_DEVNET,
      symbol: "USDC",
      balance: "15",
      valueUsd: "15.0000",
      h24PriceChangePercentage: "-0.0123",
    });
  });

  it("quotes USDC_DIRECT on Devnet/Mainnet, resolves .skr (10m KV cache), and SOL_DIRECT_DEVNET", async () => {
    const env = makeEnv();
    mockResolveSkrDomain.mockResolvedValue({
      owner: MERCHANT_ADDR,
      nameAccount: PAYER_ADDR,
      expiresAt: null,
    });

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("helius-rpc.com")) {
        const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string };
        if (rpc.method === "getLatestBlockhash") {
          return new Response(
            JSON.stringify({
              jsonrpc: "2.0",
              id: 1,
              result: {
                value: {
                  blockhash: "11111111111111111111111111111111",
                  lastValidBlockHeight: 123456,
                },
              },
            }),
            { status: 200 },
          );
        }
      }
      if (url.includes("/simple/price")) {
        return new Response(
          JSON.stringify({
            "usd-coin": { usd: 1.0 },
            solana: { usd: 100.0 },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    }) as typeof fetch;

    // 1. USDC_DIRECT on Devnet with .skr resolution
    const devnetQuoteRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          invoiceId: "inv-001",
          taker: PAYER_ADDR,
          merchantInput: "merchant.skr",
          targetUsdcAtomic: "18165000",
          inputMint: USDC_MINT_DEVNET,
          slippageBps: 50,
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(devnetQuoteRes.status).toBe(200);
    const devnetQuote = (await devnetQuoteRes.json()) as Record<string, unknown>;
    expect(devnetQuote.routeMode).toBe("USDC_DIRECT");
    expect(devnetQuote.outputMint).toBe(USDC_MINT_DEVNET);
    expect(devnetQuote.merchantPubkey).toBe(MERCHANT_ADDR);
    expect(devnetQuote.skrDomain).toBe("merchant.skr");
    expect(devnetQuote.minGuaranteedUsdcAtomic).toBe("18165000");
    expect(typeof devnetQuote.unsignedTxBase64).toBe("string");
    expect((devnetQuote.unsignedTxBase64 as string).length).toBeGreaterThan(100);
    expect(mockResolveSkrDomain).toHaveBeenCalledTimes(1);

    // 2. USDC_DIRECT on Mainnet hits 10m .skr KV cache (no second RPC call)
    const mainnetQuoteRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          invoiceId: "inv-002",
          taker: PAYER_ADDR,
          merchantInput: "merchant.skr",
          targetUsdcAtomic: "5000000",
          inputMint: USDC_MINT_MAINNET,
          cluster: "mainnet-beta",
        }),
      },
      env,
    );
    expect(mainnetQuoteRes.status).toBe(200);
    const mainnetQuote = (await mainnetQuoteRes.json()) as Record<string, unknown>;
    expect(mainnetQuote.routeMode).toBe("USDC_DIRECT");
    expect(mainnetQuote.outputMint).toBe(USDC_MINT_MAINNET);
    expect(mockResolveSkrDomain).toHaveBeenCalledTimes(1);

    // 3. SOL_DIRECT_DEVNET fallback
    const solDevnetRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          invoiceId: "inv-003",
          taker: PAYER_ADDR,
          merchantInput: MERCHANT_ADDR,
          targetUsdcAtomic: "10000000", // $10 -> 0.1 SOL at $100/SOL = 100_000_000 lamports
          inputMint: SOL_MINT,
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(solDevnetRes.status).toBe(200);
    const solDevnet = (await solDevnetRes.json()) as Record<string, unknown>;
    expect(solDevnet.routeMode).toBe("SOL_DIRECT_DEVNET");
    expect(solDevnet.inAmountAtomic).toBe("100000000");
    expect(typeof solDevnet.unsignedTxBase64).toBe("string");
  });

  it("performs ONE automatic top-up re-quote for JUP_V2_EXACT_IN and handles empty transaction gracefully", async () => {
    const env = makeEnv();
    let jupOrderCalls = 0;

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("/simple/price")) {
        return new Response(
          JSON.stringify({ "usd-coin": { usd: 1.0 }, solana: { usd: 100.0 } }),
          { status: 200 },
        );
      }
      if (url.startsWith("https://api.jup.ag/swap/v2/order")) {
        jupOrderCalls++;
        expect((init?.headers as Record<string, string>)["x-api-key"]).toBe("jup-secret-key-123456");
        const parsed = new URL(url);
        expect(parsed.searchParams.get("outputMint")).toBe(USDC_MINT_MAINNET);
        expect(parsed.searchParams.get("receiver")).toBe(MERCHANT_ADDR);
        expect(parsed.searchParams.get("maxSupportedTransactionVersion")).toBe("0");

        if (jupOrderCalls === 1) {
          return new Response(
            JSON.stringify({
              inAmount: "102000000",
              outAmount: "9950000",
              otherAmountThreshold: "9800000", // below 10_000_000 target!
              router: "metis",
              priceImpact: -0.02,
              transaction: "AQABFirstTx==",
              requestId: "req-1",
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            inAmount: "105130000",
            outAmount: "10250000",
            otherAmountThreshold: "10100000", // >= 10_000_000 target!
            router: "metis",
            priceImpact: -0.03,
            transaction: "AQABTopUpTx==",
            requestId: "req-2",
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    }) as typeof fetch;

    const quoteRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          invoiceId: "inv-jup",
          taker: PAYER_ADDR,
          merchantInput: MERCHANT_ADDR,
          targetUsdcAtomic: "10000000",
          inputMint: SOL_MINT,
          slippageBps: 50,
          cluster: "mainnet-beta",
        }),
      },
      env,
    );
    expect(quoteRes.status).toBe(200);
    const quoteJson = (await quoteRes.json()) as Record<string, unknown>;
    expect(jupOrderCalls).toBe(2);
    expect(quoteJson.routeMode).toBe("JUP_V2_EXACT_IN");
    expect(quoteJson.topUpRequoted).toBe(true);
    expect(quoteJson.unsignedTxBase64).toBe("AQABTopUpTx==");
    expect(quoteJson.requestId).toBe("req-2");
    expect(quoteJson.minGuaranteedUsdcAtomic).toBe("10100000");

    // Empty order.transaction returns router + errorCode gracefully
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/simple/price")) {
        return new Response(
          JSON.stringify({ "usd-coin": { usd: 1.0 }, solana: { usd: 100.0 } }),
          { status: 200 },
        );
      }
      return new Response(
        JSON.stringify({ router: "jupiterz", errorCode: 1, transaction: "" }),
        { status: 200 },
      );
    }) as typeof fetch;

    const emptyRes = await app.request(
      "/v1/pos/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          taker: PAYER_ADDR,
          merchantInput: MERCHANT_ADDR,
          targetUsdcAtomic: "10000000",
          inputMint: SOL_MINT,
          cluster: "mainnet-beta",
        }),
      },
      env,
    );
    expect(emptyRes.status).toBe(422);
    const emptyJson = (await emptyRes.json()) as Record<string, unknown>;
    expect(emptyJson.router).toBe("jupiterz");
    expect(emptyJson.errorCode).toBe(1);
  });

  it("verifies /v1/pos/execute and /v1/pos/verify-receipt balance-delta math (PAID, UNDERPAID, PENDING, FAILED)", async () => {
    const env = makeEnv();

    // Unit test evaluateTransactionReceipt directly across SPL + SOL + error + pending cases
    const paidSpl = evaluateTransactionReceipt(
      {
        slot: 310000,
        blockTime: 1797156800,
        meta: {
          err: null,
          // Newly created ATA -> absent from preTokenBalances (pre = 0), present in postTokenBalances
          preTokenBalances: [],
          postTokenBalances: [
            {
              accountIndex: 2,
              mint: USDC_MINT_DEVNET,
              owner: MERCHANT_ADDR,
              uiTokenAmount: { amount: "18165000", decimals: 6 },
            },
          ],
        },
      },
      {
        signature: VALID_SIG,
        merchantPubkey: MERCHANT_ADDR,
        expectedMint: USDC_MINT_DEVNET,
        minExpectedAtomic: "18165000",
        cluster: "devnet",
      },
    );
    expect(paidSpl).toEqual({
      status: "PAID",
      receivedAtomic: "18165000",
      shortfallAtomic: "0",
      slot: 310000,
      confirmedAt: "2026-12-13T10:13:20.000Z",
      explorerUrl: `https://explorer.solana.com/tx/${VALID_SIG}?cluster=devnet`,
    });

    // Memo-only spoof (0 USDC received) -> UNDERPAID with exact shortfall!
    const memoSpoof = evaluateTransactionReceipt(
      {
        slot: 310001,
        blockTime: 1797156805,
        meta: {
          err: null,
          preTokenBalances: [
            {
              accountIndex: 2,
              mint: USDC_MINT_DEVNET,
              owner: MERCHANT_ADDR,
              uiTokenAmount: { amount: "5000000", decimals: 6 },
            },
          ],
          postTokenBalances: [
            {
              accountIndex: 2,
              mint: USDC_MINT_DEVNET,
              owner: MERCHANT_ADDR,
              uiTokenAmount: { amount: "5000000", decimals: 6 },
            },
          ],
        },
      },
      {
        signature: VALID_SIG,
        merchantPubkey: MERCHANT_ADDR,
        expectedMint: USDC_MINT_DEVNET,
        minExpectedAtomic: "18165000",
        cluster: "devnet",
      },
    );
    expect(memoSpoof.status).toBe("UNDERPAID");
    expect(memoSpoof.receivedAtomic).toBe("0");
    expect(memoSpoof.shortfallAtomic).toBe("18165000");

    // Partial payment -> UNDERPAID with remaining shortfall
    const partialSol = evaluateTransactionReceipt(
      {
        slot: 310002,
        blockTime: 1797156810,
        meta: {
          err: null,
          preBalances: [500_000_000, 10_000_000],
          postBalances: [429_995_000, 80_000_000],
        },
        transaction: {
          message: {
            accountKeys: [{ pubkey: PAYER_ADDR }, { pubkey: MERCHANT_ADDR }],
          },
        },
      },
      {
        signature: VALID_SIG,
        merchantPubkey: MERCHANT_ADDR,
        expectedMint: SOL_MINT,
        minExpectedAtomic: "100000000",
        cluster: "devnet",
      },
    );
    expect(partialSol.status).toBe("UNDERPAID");
    expect(partialSol.receivedAtomic).toBe("70000000");
    expect(partialSol.shortfallAtomic).toBe("30000000");

    // Pending (null tx) and Failed (meta.err != null)
    expect(
      evaluateTransactionReceipt(null, {
        signature: VALID_SIG,
        merchantPubkey: MERCHANT_ADDR,
        expectedMint: USDC_MINT_MAINNET,
        minExpectedAtomic: "1000000",
        cluster: "mainnet-beta",
      }).status,
    ).toBe("PENDING");

    expect(
      evaluateTransactionReceipt(
        { slot: 100, meta: { err: { InstructionError: [0, "Custom"] } } },
        {
          signature: VALID_SIG,
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_MAINNET,
          minExpectedAtomic: "1000000",
          cluster: "mainnet-beta",
        },
      ).status,
    ).toBe("FAILED");

    // HTTP integration test for /v1/pos/execute and /v1/pos/verify-receipt
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url === "https://api.jup.ag/swap/v2/execute") {
        return new Response(
          JSON.stringify({ status: "Success", signature: VALID_SIG, slot: "999" }),
          { status: 200 },
        );
      }
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string };
      if (rpc.method === "getTransaction") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: {
              slot: 999,
              blockTime: 1797156900,
              meta: {
                err: null,
                preTokenBalances: [
                  {
                    mint: USDC_MINT_MAINNET,
                    owner: MERCHANT_ADDR,
                    uiTokenAmount: { amount: "10000000", decimals: 6 },
                  },
                ],
                postTokenBalances: [
                  {
                    mint: USDC_MINT_MAINNET,
                    owner: MERCHANT_ADDR,
                    uiTokenAmount: { amount: "20000000", decimals: 6 },
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected call: ${url}`);
    }) as typeof fetch;

    const execRes = await app.request(
      "/v1/pos/execute",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          signedTxBase64: "AQABSigned==",
          requestId: "req-2",
          routeMode: "JUP_V2_EXACT_IN",
          cluster: "mainnet-beta",
        }),
      },
      env,
    );
    expect(execRes.status).toBe(200);
    const execJson = (await execRes.json()) as { signature: string; explorerUrl: string };
    expect(execJson.signature).toBe(VALID_SIG);
    expect(execJson.explorerUrl).toBe(`https://explorer.solana.com/tx/${VALID_SIG}`);

    const verifyRes = await app.request(
      "/v1/pos/verify-receipt",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          signature: VALID_SIG,
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_MAINNET,
          minExpectedAtomic: "10000000",
          cluster: "mainnet-beta",
        }),
      },
      env,
    );
    expect(verifyRes.status).toBe(200);
    const verifyJson = (await verifyRes.json()) as { status: string; receivedAtomic: string; shortfallAtomic: string };
    expect(verifyJson.status).toBe("PAID");
    expect(verifyJson.receivedAtomic).toBe("10000000");
    expect(verifyJson.shortfallAtomic).toBe("0");
  });

  it("exempts RWA whitelist tokens in /v1/token/:mint/xray without checks=no_honeypot and flags non-RWA risks", async () => {
    const env = makeEnv();

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      expect(url).not.toContain("no_honeypot");

      if (url.endsWith("/rwas/list")) {
        return new Response(
          JSON.stringify([{ id: "nvidia", symbol: "NVDA", name: "NVIDIA", asset_type: "stock" }]),
          { status: 200 },
        );
      }
      if (url.includes("/rwas/nvidia?tokens=true")) {
        return new Response(
          JSON.stringify({
            id: "nvidia",
            symbol: "NVDA",
            name: "NVIDIA",
            asset_type: "stock",
            tokens: [
              {
                id: "nvidia-xstock",
                symbol: "NVDAx",
                name: "NVIDIA xStock",
                platforms: { solana: NVDAX_MINT },
                issuer_details: { id: "backed", name: "Backed Finance" },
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
                mint_authority: "yes",
                freeze_authority: "yes",
                gt_score: 75,
                gt_verified: true,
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
                name: "NVIDIA xStock",
                symbol: "NVDAx",
                decimals: 8,
                price_usd: "145.50",
                total_reserve_in_usd: "2500000",
              },
            },
            included: [
              {
                id: "pool1",
                attributes: { transactions: { h24: { unique_traders: 410 } } },
              },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${NVDAX_MINT}/top_holders`)) {
        return new Response(JSON.stringify({ data: { attributes: { holders: [] } } }), { status: 200 });
      }
      if (url.includes(`/tokens/${NVDAX_MINT}/trades`)) {
        return new Response(
          JSON.stringify({
            data: [{ attributes: { is_anomalous: false } }],
          }),
          { status: 200 },
        );
      }

      if (url.includes(`/tokens/${MEME_MINT}/info`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "SketchyRug",
                symbol: "SRUG",
                mint_authority: "yes",
                freeze_authority: "yes",
                gt_score: 22,
                holders: { distribution_percentage: { top_10: 78.4 } },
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
                name: "SketchyRug",
                symbol: "SRUG",
                decimals: 6,
                price_usd: "0.0001",
                total_reserve_in_usd: "3500",
              },
            },
            included: [
              {
                id: "pool2",
                attributes: { transactions: { h24: { unique_traders: 4 } } },
              },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${MEME_MINT}/top_holders`)) {
        return new Response(JSON.stringify({ data: { attributes: { holders: [] } } }), { status: 200 });
      }
      if (url.includes(`/tokens/${MEME_MINT}/trades`)) {
        return new Response(
          JSON.stringify({
            data: [
              { attributes: { is_anomalous: true } },
              { attributes: { is_anomalous: true } },
              { attributes: { is_anomalous: false } },
            ],
          }),
          { status: 200 },
        );
      }

      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const rwaRes = await app.request(`/v1/token/${NVDAX_MINT}/xray`, {}, env);
    expect(rwaRes.status).toBe(200);
    const rwaJson = (await rwaRes.json()) as {
      verdict: string;
      riskScore: number;
      rwaAuthorityExplainer: string;
      disclaimer: string;
      market: { uniqueTraders24hTopPool: number };
      security: { mintAuthorityEnabled: boolean; freezeAuthorityEnabled: boolean; authoritiesExempted: boolean };
      rwaVerification: { verified: boolean; issuerName: string };
    };
    expect(rwaJson.verdict).toBe("VERIFIED_RWA");
    expect(rwaJson.riskScore).toBe(0);
    expect(rwaJson.rwaVerification.verified).toBe(true);
    expect(rwaJson.rwaVerification.issuerName).toBe("Backed Finance");
    expect(rwaJson.security.mintAuthorityEnabled).toBe(true);
    expect(rwaJson.security.freezeAuthorityEnabled).toBe(true);
    expect(rwaJson.security.authoritiesExempted).toBe(true);
    expect(rwaJson.rwaAuthorityExplainer).toContain("Backed Finance");
    expect(rwaJson.market.uniqueTraders24hTopPool).toBe(410);
    expect(rwaJson.disclaimer).toBe("Risk Indicators (Not Financial Advice)");

    const memeRes = await app.request(`/v1/token/${MEME_MINT}/xray`, {}, env);
    expect(memeRes.status).toBe(200);
    const memeJson = (await memeRes.json()) as {
      verdict: string;
      riskScore: number;
      disclaimer: string;
      trades: { anomalousCount: number; anomalousPct: number };
      indicators: Array<{ code: string }>;
    };
    expect(memeJson.verdict).toBe("DANGER");
    expect(memeJson.riskScore).toBe(100);
    expect(memeJson.disclaimer).toBe("Risk Indicators (Not Financial Advice)");
    expect(memeJson.trades.anomalousCount).toBe(2);
    expect(memeJson.indicators.map((i) => i.code)).toContain("HIGH_ANOMALOUS_TRADES");
    expect(memeJson.indicators.map((i) => i.code)).toContain("LOW_UNIQUE_TRADERS_24H");
  });

  it("aggregates /v1/wallet/:addr/pulse (300s KV cache) and read-only /v1/identity/check-sgt", async () => {
    const mockKv = createMockKv();
    const env = makeEnv({ SOLVELT_KV: mockKv });
    mockGetPrimarySkrDomain.mockResolvedValue("builder.skr");
    mockGetSeekerGenesisTokens.mockResolvedValue([
      { memberNumber: 42n, mint: NVDAX_MINT, tokenAccount: PAYER_ADDR },
    ]);

    let pulseFetchCount = 0;
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      pulseFetchCount++;
      const url = String(input);
      if (url.includes("/balances")) {
        expect(new URL(url).searchParams.get("networks")).toBe("solana");
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                wallet_address: MERCHANT_ADDR,
                total_value_usd: "420.50",
                total_holdings: 1,
                balances: [
                  {
                    network: "solana",
                    address: USDC_MINT_MAINNET,
                    token_type: "spl",
                    name: "USD Coin",
                    symbol: "USDC",
                    decimals: 6,
                    coingecko_coin_id: "usd-coin",
                    balance: null,
                    balance_raw: "15250000",
                    price_usd: "1.0",
                    value_usd: "15.25",
                    h24_price_change_percentage: "0.02",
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
            data: { attributes: { total_realized_pnl_usd: "45.10", total_unrealized_pnl_usd: "12.30" } },
          }),
          { status: 200 },
        );
      }
      if (url.endsWith("/rwas/list")) {
        return new Response(
          JSON.stringify([{ id: "nvidia", symbol: "NVDA", name: "NVIDIA", asset_type: "stock" }]),
          { status: 200 },
        );
      }
      if (url.includes("/rwas/nvidia?tokens=true")) {
        return new Response(
          JSON.stringify({
            id: "nvidia",
            symbol: "NVDA",
            name: "NVIDIA",
            asset_type: "stock",
            tokens: [
              {
                id: "nvidia-xstock",
                symbol: "NVDAx",
                name: "NVIDIA xStock",
                platforms: { solana: NVDAX_MINT },
                issuer_details: { id: "xstocks", name: "xStocks" },
              },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes("/rwas/markets")) {
        return new Response(
          JSON.stringify([
            {
              id: "nvidia",
              symbol: "NVDA",
              name: "NVIDIA",
              asset_type: "stock",
              tokenized_market_data: { current_price: 145.5, price_change_percentage_24h: 4.82 },
            },
          ]),
          { status: 200 },
        );
      }
      if (url.includes("/insights")) {
        return new Response(
          JSON.stringify([
            {
              title: "Solana RWA Volume Hits New High",
              description: "Tokenized equities on Solana led daily settlement volume. Analysts note growing demand.",
              related_coin_ids: ["solana"],
              posted_at: "2026-12-13T09:00:00Z",
            },
          ]),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const pulseRes = await app.request(`/v1/wallet/${MERCHANT_ADDR}/pulse`, {}, env);
    expect(pulseRes.status).toBe(200);
    const pulseJson = (await pulseRes.json()) as {
      skrHandle: string;
      holdings: Array<{ balance: string }>;
      topCryptoMover: { symbol: string };
      topRwaMover: { symbol: string; change24hPct: number; mint: string | null };
      catalyst: { oneLiner: string };
      cached: boolean;
    };
    expect(pulseJson.skrHandle).toBe("builder.skr");
    expect(pulseJson.holdings[0].balance).toBe("15.25");
    expect(pulseJson.topCryptoMover.symbol).toBe("USDC");
    expect(pulseJson.topRwaMover.symbol).toBe("NVDA");
    expect(pulseJson.topRwaMover.mint).toBe(NVDAX_MINT);
    expect(pulseJson.catalyst.oneLiner).toContain("Tokenized equities on Solana");
    expect(pulseJson.cached).toBe(false);

    const callsAfterFirst = pulseFetchCount;
    const pulseCachedRes = await app.request(`/v1/wallet/${MERCHANT_ADDR}/pulse`, {}, env);
    expect(((await pulseCachedRes.json()) as { cached: boolean }).cached).toBe(true);
    expect(pulseFetchCount).toBe(callsAfterFirst);

    // SGT read-only check with ZERO KV write lock
    const kvKeysBefore = mockKv.store.size;
    const sgtRes = await app.request(`/v1/identity/check-sgt?wallet=${MERCHANT_ADDR}`, {}, env);
    expect(sgtRes.status).toBe(200);
    expect(await sgtRes.json()).toEqual({
      wallet: MERCHANT_ADDR,
      hasSgt: true,
      mintCount: 1,
    });
    expect(mockKv.store.size).toBe(kvKeysBefore);

    // SGT RPC failure maps to HTTP 503
    mockGetSeekerGenesisTokens.mockRejectedValueOnce(new Error("RPC unavailable"));
    const sgtErrRes = await app.request(`/v1/identity/check-sgt?wallet=${MERCHANT_ADDR}`, {}, env);
    expect(sgtErrRes.status).toBe(503);
  });

  it("fails over Devnet RPC from 403-blocked endpoints to devnet.rpcpool.com and onfinality", async () => {
    const env = makeEnv({ SOLANA_DEVNET_RPC_URL: undefined });
    const calledUrls: string[] = [];

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      calledUrls.push(url);
      if (url === "https://api.devnet.solana.com" || url === "https://devnet.rpcpool.com") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            error: { code: 403, message: "Your IP or provider is blocked from this endpoint" },
            id: 1,
          }),
          { status: 200 },
        );
      }
      if (url === "https://solana-devnet.api.onfinality.io/public") {
        return new Response(JSON.stringify({ jsonrpc: "2.0", id: 1, result: 532728860 }), {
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
    expect(json.result).toBe(532728860);
    expect(calledUrls).toEqual([
      "https://api.devnet.solana.com",
      "https://devnet.rpcpool.com",
      "https://solana-devnet.api.onfinality.io/public",
    ]);
  });

  it("formats rawToDecimalString and resolveTokenBalance with BigInt precision", () => {
    expect(rawToDecimalString("0", 6)).toBe("0");
    expect(rawToDecimalString("5", 6)).toBe("0.000005");
    expect(rawToDecimalString("1000000", 6)).toBe("1");
    expect(rawToDecimalString("1285426654835126578249", 18)).toBe("1285.426654835126578249");
    expect(resolveTokenBalance(null, "1250000", 6)).toBe("1.25");
    expect(resolveTokenBalance("3.5", "9999999", 6)).toBe("3.5");
  });

  it("quotes /v1/swap/quote with 100 bps default cap in both preview and Mainnet executable modes", async () => {
    const env = makeEnv();
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const parsed = new URL(String(input));
      expect(parsed.origin + parsed.pathname).toBe("https://api.jup.ag/swap/v2/order");
      expect(parsed.searchParams.get("slippageBps")).toBe("100");
      const hasTaker = parsed.searchParams.has("taker");
      if (!hasTaker) {
        expect(parsed.searchParams.has("receiver")).toBe(false);
        return new Response(
          JSON.stringify({
            inAmount: "5000000",
            outAmount: "265000000000",
            otherAmountThreshold: "262350000000",
            slippageBps: 100,
            priceImpact: -0.01,
            router: "metis",
            transaction: null,
          }),
          { status: 200 },
        );
      }
      expect(parsed.searchParams.get("receiver")).toBe(PAYER_ADDR);
      return new Response(
        JSON.stringify({
          inAmount: "5000000",
          outAmount: "265000000000",
          otherAmountThreshold: "262350000000",
          slippageBps: 100,
          priceImpact: -0.01,
          router: "metis",
          transaction: "AQABQuickBuyTx==",
          lastValidBlockHeight: "320000000",
          requestId: "req-swap-1",
        }),
        { status: 200 },
      );
    }) as typeof fetch;

    const previewRes = await app.request(
      "/v1/swap/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          inputMint: USDC_MINT_MAINNET,
          outputMint: MEME_MINT,
          inAmountAtomic: "5000000",
        }),
      },
      env,
    );
    expect(previewRes.status).toBe(200);
    const previewJson = (await previewRes.json()) as Record<string, unknown>;
    expect(previewJson.previewOnly).toBe(true);
    expect(previewJson.slippageBps).toBe(100);
    expect(previewJson.minOutAtomic).toBe("262350000000");
    expect(previewJson.unsignedTxBase64).toBeNull();

    const execRes = await app.request(
      "/v1/swap/quote",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          inputMint: USDC_MINT_MAINNET,
          outputMint: MEME_MINT,
          inAmountAtomic: "5000000",
          taker: PAYER_ADDR,
          slippageBps: 100,
        }),
      },
      env,
    );
    expect(execRes.status).toBe(200);
    const execJson = (await execRes.json()) as Record<string, unknown>;
    expect(execJson.previewOnly).toBe(false);
    expect(execJson.unsignedTxBase64).toBe("AQABQuickBuyTx==");
    expect(execJson.requestId).toBe("req-swap-1");
  });

  it("includes top-liquidity 24h OHLCV sparkline in /v1/token/:mint/xray with token orientation", async () => {
    const env = makeEnv();
    const LOW_LIQ_POOL = "7LowLiquidityPool111111111111111111111111111111";
    const TOP_LIQ_POOL = "9TopLiquidityPool111111111111111111111111111111";

    await env.SOLVELT_KV.put(
      "rwa:solana-whitelist:v2",
      JSON.stringify({
        updatedAt: "2026-12-14T00:00:00.000Z",
        byMint: {
          [NVDAX_MINT]: {
            mint: NVDAX_MINT,
            coinId: "nvidia-xstock",
            symbol: "NVDAx",
            name: "NVIDIA xStock",
            rwaId: "nvidia",
            rwaSymbol: "NVDA",
            rwaName: "NVIDIA",
            assetType: "stock",
            issuerId: "backed",
            issuerName: "Backed Finance",
          },
        },
        bySymbol: {},
      }),
    );

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      expect(url).not.toContain("no_honeypot");

      if (url.includes(`/tokens/${NVDAX_MINT}/info`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "NVIDIA xStock",
                symbol: "NVDAx",
                mint_authority: "yes",
                freeze_authority: "yes",
                gt_score: 82,
                gt_verified: true,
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
                name: "NVIDIA xStock",
                symbol: "NVDAx",
                price_usd: "150.00",
                total_reserve_in_usd: "4200000",
              },
            },
            included: [
              {
                id: `solana_${LOW_LIQ_POOL}`,
                attributes: {
                  address: LOW_LIQ_POOL,
                  reserve_in_usd: "50000",
                  transactions: { h24: { unique_traders: 45 } },
                },
              },
              {
                id: `solana_${TOP_LIQ_POOL}`,
                attributes: {
                  address: TOP_LIQ_POOL,
                  reserve_in_usd: "4150000",
                  transactions: { h24: { unique_traders: 520 } },
                },
              },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${NVDAX_MINT}/top_holders`)) {
        return new Response(JSON.stringify({ data: { attributes: { holders: [] } } }), { status: 200 });
      }
      if (url.includes(`/tokens/${NVDAX_MINT}/trades`)) {
        return new Response(
          JSON.stringify({
            data: [
              { attributes: { is_anomalous: true, block_timestamp: "2026-12-13T10:15:00Z" } },
              { attributes: { is_anomalous: false, block_timestamp: "2026-12-13T10:30:00Z" } },
              { attributes: { is_anomalous: true, block_timestamp: "1797157500" } },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/pools/${TOP_LIQ_POOL}/ohlcv/hour`)) {
        const parsed = new URL(url);
        const aggregate = parsed.searchParams.get("aggregate");
        const limit = parsed.searchParams.get("limit");
        expect(parsed.searchParams.get("currency")).toBe("usd");
        expect(parsed.searchParams.get("token")).toBe(NVDAX_MINT);
        expect(parsed.searchParams.get("include_empty_intervals")).toBe("true");
        if (aggregate === "4") {
          expect(limit).toBe("42");
          return new Response(
            JSON.stringify({
              data: {
                attributes: {
                  ohlcv_list: [
                    [1797148800, 115, 160, 110, 150.0, 22000],
                    [1797134400, 100, 120, 99, 115.0, 18000],
                  ],
                },
              },
            }),
            { status: 200 },
          );
        }
        expect(aggregate).toBe("1");
        expect(limit).toBe("24");
        // Deliberately unsorted timestamps + one invalid zero row to verify sorting/filtering.
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                ohlcv_list: [
                  [1797157200, 145, 152, 144, 150.0, 9000],
                  [1797150000, 120, 125, 119, 120.0, 4000],
                  [1797153600, 120, 136, 120, 135.0, 7000],
                  [1797146400, 0, 0, 0, 0, 0],
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected call: ${url}`);
    }) as typeof fetch;

    const res = await app.request(`/v1/token/${NVDAX_MINT}/xray`, {}, env);
    expect(res.status).toBe(200);
    const json = (await res.json()) as {
      verdict: string;
      market: {
        topPoolAddress: string | null;
        priceChange24hPct: number | null;
        priceChange7dPct: number | null;
        sparkline24h: number[];
        ohlcv24h: Array<{ t: number; o: number; h: number; l: number; c: number; v: number }>;
        ohlcv7d: Array<{ t: number; o: number; h: number; l: number; c: number; v: number }>;
      };
      trades: {
        totalChecked: number;
        anomalousCount: number;
        anomalousTimestampsSec: number[];
      };
    };
    expect(json.verdict).toBe("VERIFIED_RWA");
    expect(json.market.topPoolAddress).toBe(TOP_LIQ_POOL);
    expect(json.market.sparkline24h).toEqual([120, 135, 150]);
    expect(json.market.priceChange24hPct).toBe(25);
    expect(json.market.ohlcv24h).toHaveLength(3);
    expect(json.market.ohlcv24h[0]).toEqual({ t: 1797150000, o: 120, h: 125, l: 119, c: 120, v: 4000 });
    expect(json.market.ohlcv7d).toHaveLength(2);
    expect(json.market.priceChange7dPct).toBe(30.43);
    expect(json.trades.anomalousCount).toBe(2);
    expect(json.trades.anomalousTimestampsSec).toEqual([
      Math.floor(Date.parse("2026-12-13T10:15:00Z") / 1000),
      1797157500,
    ]);
  });

  it("serves priority-sorted Solana RWA markets via GET /v1/rwas/solana with 300s KV cache", async () => {
    const env = makeEnv();
    await env.SOLVELT_KV.put(
      "rwa:solana-whitelist:v2",
      JSON.stringify({
        updatedAt: "2026-12-14T00:00:00.000Z",
        byMint: {
          [MEME_MINT]: {
            mint: MEME_MINT,
            coinId: "other-rwa",
            symbol: "ZZZ",
            name: "Other Asset",
            rwaId: "zzz",
            rwaSymbol: "ZZZ",
            rwaName: "Other Asset",
            assetType: "treasury",
            issuerId: "ondo",
            issuerName: "Ondo",
          },
          [NVDAX_MINT]: {
            mint: NVDAX_MINT,
            coinId: "nvidia-xstock",
            symbol: "NVDAx",
            name: "NVIDIA xStock",
            rwaId: "nvidia",
            rwaSymbol: "NVDA",
            rwaName: "NVIDIA",
            assetType: "stock",
            issuerId: "backed",
            issuerName: "Backed Finance",
          },
        },
        bySymbol: {},
      }),
    );

    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      expect(url).toContain("/simple/price?");
      return new Response(
        JSON.stringify({
          "nvidia-xstock": { usd: 148.4, usd_24h_change: 3.456 },
          "other-rwa": { usd: 101.2, usd_24h_change: -0.25 },
        }),
        { status: 200 },
      );
    });
    globalThis.fetch = fetchMock as typeof fetch;

    const res1 = await app.request("/v1/rwas/solana", {}, env);
    expect(res1.status).toBe(200);
    const json1 = (await res1.json()) as {
      cached: boolean;
      count: number;
      attribution: { provider: string };
      items: Array<{ symbol: string; priceUsd: number | null; priceChange24hPct: number | null }>;
    };
    expect(json1.cached).toBe(false);
    expect(json1.count).toBe(2);
    expect(json1.attribution.provider).toBe("coingecko");
    expect(json1.items[0].symbol).toBe("NVDAx");
    expect(json1.items[0].priceUsd).toBe(148.4);
    expect(json1.items[0].priceChange24hPct).toBe(3.46);
    expect(json1.items[1].symbol).toBe("ZZZ");

    const res2 = await app.request("/v1/rwas/solana", {}, env);
    expect(res2.status).toBe(200);
    const json2 = (await res2.json()) as { cached: boolean; count: number };
    expect(json2.cached).toBe(true);
    expect(json2.count).toBe(2);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("embeds SPL Memo instructions for direct USDC/SOL quotes when memo is non-empty and <= 64 UTF-8 bytes", async () => {
    const memoBytes = new TextEncoder().encode("inv-memo-123");
    const memoProgramBytes = decodeBase58(MEMO_PROGRAM_ID)!;

    const containsBytes = (haystack: Uint8Array, needle: Uint8Array) => {
      for (let i = 0; i <= haystack.length - needle.length; i++) {
        let match = true;
        for (let j = 0; j < needle.length; j++) {
          if (haystack[i + j] !== needle[j]) {
            match = false;
            break;
          }
        }
        if (match) return true;
      }
      return false;
    };

    const decodeB64 = (b64: string) => Uint8Array.from(atob(b64), (ch) => ch.charCodeAt(0));

    const usdcWithMemo = decodeB64(
      await buildUsdcDirectTxBase64({
        payer: PAYER_ADDR,
        merchant: MERCHANT_ADDR,
        usdcMint: USDC_MINT_DEVNET,
        amountAtomic: 1_000_000n,
        blockhash: "11111111111111111111111111111111",
        lastValidBlockHeight: 100n,
        memo: "  inv-memo-123  ",
      }),
    );
    expect(containsBytes(usdcWithMemo, memoProgramBytes)).toBe(true);
    expect(containsBytes(usdcWithMemo, memoBytes)).toBe(true);

    const usdcOversizeMemo = decodeB64(
      await buildUsdcDirectTxBase64({
        payer: PAYER_ADDR,
        merchant: MERCHANT_ADDR,
        usdcMint: USDC_MINT_DEVNET,
        amountAtomic: 1_000_000n,
        blockhash: "11111111111111111111111111111111",
        lastValidBlockHeight: 100n,
        memo: "x".repeat(65),
      }),
    );
    expect(containsBytes(usdcOversizeMemo, memoProgramBytes)).toBe(false);

    const solWithMemo = decodeB64(
      buildSolDirectTxBase64({
        payer: PAYER_ADDR,
        merchant: MERCHANT_ADDR,
        lamports: 1_000_000n,
        blockhash: "11111111111111111111111111111111",
        lastValidBlockHeight: 100n,
        memo: "inv-memo-123",
      }),
    );
    expect(containsBytes(solWithMemo, memoProgramBytes)).toBe(true);
    expect(containsBytes(solWithMemo, memoBytes)).toBe(true);

    const solEmptyMemo = decodeB64(
      buildSolDirectTxBase64({
        payer: PAYER_ADDR,
        merchant: MERCHANT_ADDR,
        lamports: 1_000_000n,
        blockhash: "11111111111111111111111111111111",
        lastValidBlockHeight: 100n,
        memo: "   ",
      }),
    );
    expect(containsBytes(solEmptyMemo, memoProgramBytes)).toBe(false);
  });

  it("handles v0 loadedAddresses, predated invoice check, Jupiter lastValidBlockHeight, and KV replay guard", async () => {
    const loadedWritable = evaluateTransactionReceipt(
      {
        slot: 400001,
        blockTime: 1797157000,
        meta: {
          err: null,
          preBalances: [500_000_000, 1_000_000, 5_000_000],
          postBalances: [399_995_000, 1_000_000, 105_000_000],
          loadedAddresses: {
            writable: [MERCHANT_ADDR],
            readonly: [],
          },
        },
        transaction: {
          message: {
            accountKeys: [{ pubkey: PAYER_ADDR }, "11111111111111111111111111111111"],
          },
        },
      },
      {
        signature: VALID_SIG,
        merchantPubkey: MERCHANT_ADDR,
        expectedMint: SOL_MINT,
        minExpectedAtomic: "100000000",
        cluster: "mainnet-beta",
        createdAfterEpochSec: 1797157200, // 200s skew allowed (within 300s)
      },
    );
    expect(loadedWritable.status).toBe("PAID");
    expect(loadedWritable.receivedAtomic).toBe("100000000");

    const predated = evaluateTransactionReceipt(
      {
        slot: 400002,
        blockTime: 1797156000,
        meta: {
          err: null,
          preBalances: [500_000_000, 0],
          postBalances: [400_000_000, 100_000_000],
        },
        transaction: {
          message: {
            accountKeys: [{ pubkey: PAYER_ADDR }, { pubkey: MERCHANT_ADDR }],
          },
        },
      },
      {
        signature: VALID_SIG,
        merchantPubkey: MERCHANT_ADDR,
        expectedMint: SOL_MINT,
        minExpectedAtomic: "100000000",
        cluster: "devnet",
        createdAfterEpochSec: 1797157000,
      },
    );
    expect(predated.status).toBe("FAILED");
    expect(predated.reason).toBe("Transaction predates invoice creation");

    const env = makeEnv();
    let jupExecBody: Record<string, unknown> | null = null;
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url === "https://api.jup.ag/swap/v2/execute") {
        jupExecBody = JSON.parse(String(init?.body ?? "{}")) as Record<string, unknown>;
        return new Response(
          JSON.stringify({ status: "Success", signature: VALID_SIG, slot: "999" }),
          { status: 200 },
        );
      }
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string };
      if (rpc.method === "getTransaction") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: {
              slot: 999,
              blockTime: 1797157500,
              meta: {
                err: null,
                preTokenBalances: [],
                postTokenBalances: [
                  {
                    mint: USDC_MINT_MAINNET,
                    owner: MERCHANT_ADDR,
                    uiTokenAmount: { amount: "10000000", decimals: 6 },
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected call: ${url}`);
    }) as typeof fetch;

    const execRes = await app.request(
      "/v1/pos/execute",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          signedTxBase64: "AQABSigned==",
          requestId: "req-lvbh",
          routeMode: "JUP_V2_EXACT_IN",
          cluster: "mainnet-beta",
          lastValidBlockHeight: "320123456",
        }),
      },
      env,
    );
    expect(execRes.status).toBe(200);
    expect(jupExecBody?.["lastValidBlockHeight"]).toBe("320123456");

    // Claim for inv-A -> PAID
    const claimA = await app.request(
      "/v1/pos/verify-receipt",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          signature: VALID_SIG,
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_MAINNET,
          minExpectedAtomic: "10000000",
          cluster: "mainnet-beta",
          invoiceId: "inv-A",
          createdAfterEpochSec: 1797157400,
        }),
      },
      env,
    );
    expect(claimA.status).toBe(200);
    expect(((await claimA.json()) as { status: string }).status).toBe("PAID");

    // Same invoiceId -> PAID idempotently
    const retryA = await app.request(
      "/v1/pos/verify-receipt",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          signature: VALID_SIG,
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_MAINNET,
          minExpectedAtomic: "10000000",
          cluster: "mainnet-beta",
          invoiceId: "inv-A",
        }),
      },
      env,
    );
    expect(retryA.status).toBe(200);
    expect(((await retryA.json()) as { status: string }).status).toBe("PAID");

    // Different invoiceId -> REPLAYED
    const replayB = await app.request(
      "/v1/pos/verify-receipt",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          signature: VALID_SIG,
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_MAINNET,
          minExpectedAtomic: "10000000",
          cluster: "mainnet-beta",
          invoiceId: "inv-B",
        }),
      },
      env,
    );
    expect(replayB.status).toBe(200);
    const replayJson = (await replayB.json()) as {
      status: string;
      claimedInvoiceId: string;
      reason: string;
    };
    expect(replayJson.status).toBe("REPLAYED");
    expect(replayJson.claimedInvoiceId).toBe("inv-A");
    expect(replayJson.reason).toContain("inv-A");
  });

  it("finds incoming payments via /v1/pos/find-payment while keeping getSignaturesForAddress off public /rpc", async () => {
    const env = makeEnv();
    const publicBlocked = await app.request(
      "/rpc?cluster=devnet",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          jsonrpc: "2.0",
          id: 1,
          method: "getSignaturesForAddress",
          params: [MERCHANT_ADDR, { limit: 1000 }],
        }),
      },
      env,
    );
    expect(publicBlocked.status).toBe(403);

    const SIG_FAILED =
      "4verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const SIG_CLAIMED =
      "3verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const SIG_STALE =
      "2verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const SIG_GOOD =
      "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";

    await env.SOLVELT_KV.put(
      `claimed-receipt:devnet:${SIG_CLAIMED}`,
      JSON.stringify({
        invoiceId: "inv-older",
        cluster: "devnet",
        merchantPubkey: MERCHANT_ADDR,
        expectedMint: USDC_MINT_DEVNET,
        receivedAtomic: "5000000",
        claimedAt: "2026-12-27T00:00:00Z",
      }),
    );

    const merchantUsdcAta = await deriveAssociatedTokenAddress(MERCHANT_ADDR, USDC_MINT_DEVNET);
    const inspectedTxs: string[] = [];

    globalThis.fetch = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string; params: unknown[] };
      if (rpc.method === "getSignaturesForAddress") {
        expect(rpc.params[0]).toBe(merchantUsdcAta);
        expect((rpc.params[1] as { limit: number }).limit).toBe(8);
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: [
              { signature: SIG_FAILED, err: { InstructionError: [0, "Custom"] }, blockTime: 1797157500 },
              { signature: SIG_CLAIMED, err: null, blockTime: 1797157490 },
              { signature: SIG_STALE, err: null, blockTime: 1797156000 },
              { signature: SIG_GOOD, err: null, blockTime: 1797157480 },
            ],
          }),
          { status: 200 },
        );
      }
      if (rpc.method === "getTransaction") {
        const sig = String(rpc.params[0]);
        inspectedTxs.push(sig);
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: {
              slot: 555,
              blockTime: 1797157480,
              meta: {
                err: null,
                preTokenBalances: [],
                postTokenBalances: [
                  {
                    mint: USDC_MINT_DEVNET,
                    owner: MERCHANT_ADDR,
                    uiTokenAmount: { amount: "5000000", decimals: 6 },
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected RPC method: ${rpc.method}`);
    }) as typeof fetch;

    const foundRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "5000000",
          invoiceId: "inv-new",
          createdAfterEpochSec: 1797157400,
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(foundRes.status).toBe(200);
    const foundJson = (await foundRes.json()) as {
      found: boolean;
      signature: string;
      receipt: { status: string; receivedAtomic: string };
    };
    expect(foundJson.found).toBe(true);
    expect(foundJson.signature).toBe(SIG_GOOD);
    expect(foundJson.receipt.status).toBe("PAID");
    expect(inspectedTxs).toEqual([SIG_GOOD]);

    // Subsequent search for a DIFFERENT invoice must skip SIG_GOOD because inv-new claimed it
    const notFoundRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "5000000",
          invoiceId: "inv-other",
          createdAfterEpochSec: 1797157400,
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(notFoundRes.status).toBe(200);
    expect(await notFoundRes.json()).toEqual({ found: false, signature: null, receipt: null });
  });

  it("ignores unlabeled partial txs in /v1/pos/find-payment while surfacing memo-matched UNDERPAID and FAILED txs", async () => {
    const env = makeEnv();
    const SIG_UNLABELED_DUST =
      "4Berv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const SIG_MEMO_UNDERPAID =
      "4Cerv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const SIG_MEMO_FAILED =
      "4Derv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";

    // Case 1: Only unlabeled dust tx -> must NOT hijack invoice
    globalThis.fetch = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string; params: unknown[] };
      if (rpc.method === "getSignaturesForAddress") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: [{ signature: SIG_UNLABELED_DUST, err: null, memo: null, blockTime: 1797157500 }],
          }),
          { status: 200 },
        );
      }
      return new Response(
        JSON.stringify({
          jsonrpc: "2.0",
          id: 1,
          result: {
            slot: 600,
            blockTime: 1797157500,
            meta: {
              err: null,
              preTokenBalances: [],
              postTokenBalances: [
                { mint: USDC_MINT_DEVNET, owner: MERCHANT_ADDR, uiTokenAmount: { amount: "100", decimals: 6 } },
              ],
            },
          },
        }),
        { status: 200 },
      );
    }) as typeof fetch;

    const dustRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "5000000",
          invoiceId: "SV-DUST1",
          createdAfterEpochSec: 1797157400,
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(dustRes.status).toBe(200);
    expect(await dustRes.json()).toEqual({ found: false, signature: null, receipt: null });

    // Case 2: Memo-matched UNDERPAID tx surfaces immediately
    globalThis.fetch = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string; params: unknown[] };
      if (rpc.method === "getSignaturesForAddress") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: [
              { signature: SIG_MEMO_UNDERPAID, err: null, memo: "[8] SV-PART1", blockTime: 1797157505 },
            ],
          }),
          { status: 200 },
        );
      }
      return new Response(
        JSON.stringify({
          jsonrpc: "2.0",
          id: 1,
          result: {
            slot: 601,
            blockTime: 1797157505,
            meta: {
              err: null,
              preTokenBalances: [],
              postTokenBalances: [
                { mint: USDC_MINT_DEVNET, owner: MERCHANT_ADDR, uiTokenAmount: { amount: "2000000", decimals: 6 } },
              ],
            },
          },
        }),
        { status: 200 },
      );
    }) as typeof fetch;

    const underpaidRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "5000000",
          invoiceId: "SV-PART1",
          createdAfterEpochSec: 1797157400,
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(underpaidRes.status).toBe(200);
    const underpaidJson = (await underpaidRes.json()) as {
      found: boolean;
      signature: string;
      settledMint: string;
      receipt: { status: string; receivedAtomic: string; shortfallAtomic: string };
    };
    expect(underpaidJson.found).toBe(true);
    expect(underpaidJson.signature).toBe(SIG_MEMO_UNDERPAID);
    expect(underpaidJson.settledMint).toBe(USDC_MINT_DEVNET);
    expect(underpaidJson.receipt.status).toBe("UNDERPAID");
    expect(underpaidJson.receipt.receivedAtomic).toBe("2000000");
    expect(underpaidJson.receipt.shortfallAtomic).toBe("3000000");

    // Case 3: Memo-matched FAILED tx (err != null) surfaces immediately
    globalThis.fetch = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string; params: unknown[] };
      if (rpc.method === "getSignaturesForAddress") {
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: [
              {
                signature: SIG_MEMO_FAILED,
                err: { InstructionError: [0, "InsufficientFunds"] },
                memo: "[8] SV-FAIL1",
                blockTime: 1797157510,
              },
            ],
          }),
          { status: 200 },
        );
      }
      return new Response(
        JSON.stringify({
          jsonrpc: "2.0",
          id: 1,
          result: {
            slot: 602,
            blockTime: 1797157510,
            meta: { err: { InstructionError: [0, "InsufficientFunds"] } },
          },
        }),
        { status: 200 },
      );
    }) as typeof fetch;

    const failedRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "5000000",
          invoiceId: "SV-FAIL1",
          createdAfterEpochSec: 1797157400,
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(failedRes.status).toBe(200);
    const failedJson = (await failedRes.json()) as {
      found: boolean;
      signature: string;
      receipt: { status: string };
    };
    expect(failedJson.found).toBe(true);
    expect(failedJson.signature).toBe(SIG_MEMO_FAILED);
    expect(failedJson.receipt.status).toBe("FAILED");
  });

  it("uses zero-trust invoice hints from /v1/pos/verify-receipt without allowing low-amount spoofing", async () => {
    const env = makeEnv();
    const SIG_HINT =
      "4Eerv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";

    globalThis.fetch = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string };
      if (rpc.method === "getSignaturesForAddress") {
        return new Response(JSON.stringify({ jsonrpc: "2.0", id: 1, result: [] }), { status: 200 });
      }
      return new Response(
        JSON.stringify({
          jsonrpc: "2.0",
          id: 1,
          result: {
            slot: 700,
            blockTime: 1797157600,
            meta: {
              err: null,
              preTokenBalances: [],
              postTokenBalances: [
                { mint: USDC_MINT_DEVNET, owner: MERCHANT_ADDR, uiTokenAmount: { amount: "1000000", decimals: 6 } },
              ],
            },
            transaction: {
              message: {
                accountKeys: [{ pubkey: PAYER_ADDR }, { pubkey: MERCHANT_ADDR }],
              },
            },
          },
        }),
        { status: 200 },
      );
    }) as typeof fetch;

    // Buyer submits verify-receipt with a spoofed low target (1 USDC) -> writes hint
    const buyerVerify = await app.request(
      "/v1/pos/verify-receipt",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          signature: SIG_HINT,
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "1000000",
          invoiceId: "SV-HINT1",
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(buyerVerify.status).toBe(200);

    // Merchant polls with authoritative target (5 USDC) for a DIFFERENT invoice -> hint must NOT trust buyer's 1 USDC
    // First remove claimed receipt so we test hint re-evaluation specifically under SV-HINT2
    await env.SOLVELT_KV.put(
      `invoice-hint:devnet:${MERCHANT_ADDR}:SV-HINT2`,
      JSON.stringify({
        signature: SIG_HINT,
        settledMint: USDC_MINT_DEVNET,
        status: "PAID",
        updatedAt: new Date().toISOString(),
      }),
    );
    const merchantFind = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "5000000",
          invoiceId: "SV-HINT2",
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(merchantFind.status).toBe(200);
    // Already claimed by SV-HINT1 so SV-HINT2 ignores it cleanly
    expect(await merchantFind.json()).toEqual({ found: false, signature: null, receipt: null });

    // Unclaimed hint with spoofed PAID status -> re-evaluated against merchant's 5 USDC -> returns UNDERPAID!
    const SIG_HINT_SPOOF =
      "4Aerv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    await env.SOLVELT_KV.put(
      `invoice-hint:devnet:${MERCHANT_ADDR}:SV-SPOOF`,
      JSON.stringify({
        signature: SIG_HINT_SPOOF,
        settledMint: USDC_MINT_DEVNET,
        status: "PAID",
        updatedAt: new Date().toISOString(),
      }),
    );
    const spoofRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "5000000",
          invoiceId: "SV-SPOOF",
          cluster: "devnet",
        }),
      },
      env,
    );
    expect(spoofRes.status).toBe(200);
    const spoofJson = (await spoofRes.json()) as {
      found: boolean;
      signature: string;
      receipt: { status: string; receivedAtomic: string; shortfallAtomic: string };
    };
    expect(spoofJson.found).toBe(true);
    expect(spoofJson.signature).toBe(SIG_HINT_SPOOF);
    expect(spoofJson.receipt.status).toBe("UNDERPAID");
    expect(spoofJson.receipt.receivedAtomic).toBe("1000000");
    expect(spoofJson.receipt.shortfallAtomic).toBe("4000000");
  });

  it("supports opt-in Devnet SOL fallback and ignoredSignatures on /v1/pos/find-payment while ignoring it on Mainnet", async () => {
    const env = makeEnv();
    const SIG_OLD_FAIL =
      "3Aerv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const SIG_SOL_PAID =
      "2Aerv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW";
    const merchantUsdcAta = await deriveAssociatedTokenAddress(MERCHANT_ADDR, USDC_MINT_DEVNET);
    const queriedAddresses: string[] = [];

    globalThis.fetch = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const rpc = JSON.parse(String(init?.body ?? "{}")) as { method: string; params: unknown[] };
      if (rpc.method === "getSignaturesForAddress") {
        const addr = String(rpc.params[0]);
        queriedAddresses.push(addr);
        if (addr === merchantUsdcAta) {
          return new Response(JSON.stringify({ jsonrpc: "2.0", id: 1, result: [] }), { status: 200 });
        }
        return new Response(
          JSON.stringify({
            jsonrpc: "2.0",
            id: 1,
            result: [
              { signature: SIG_OLD_FAIL, err: { InstructionError: [0, "Custom"] }, memo: "[7] SV-SOL1", blockTime: 1797157500 },
              { signature: SIG_SOL_PAID, err: null, memo: "[7] SV-SOL1", blockTime: 1797157520 },
            ],
          }),
          { status: 200 },
        );
      }
      return new Response(
        JSON.stringify({
          jsonrpc: "2.0",
          id: 1,
          result: {
            slot: 800,
            blockTime: 1797157520,
            meta: {
              err: null,
              preBalances: [500000000, 10000000],
              postBalances: [399995000, 110000000],
            },
            transaction: {
              message: {
                accountKeys: [{ pubkey: PAYER_ADDR }, { pubkey: MERCHANT_ADDR }],
              },
            },
          },
        }),
        { status: 200 },
      );
    }) as typeof fetch;

    const solRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_DEVNET,
          minExpectedAtomic: "10000000",
          invoiceId: "SV-SOL1",
          createdAfterEpochSec: 1797157400,
          cluster: "devnet",
          allowDevnetSolFallback: true,
          minExpectedSolLamports: "100000000",
          ignoredSignatures: [SIG_OLD_FAIL],
        }),
      },
      env,
    );
    expect(solRes.status).toBe(200);
    const solJson = (await solRes.json()) as {
      found: boolean;
      signature: string;
      settledMint: string;
      minExpectedAtomic: string;
      receipt: { status: string; receivedAtomic: string };
    };
    expect(solJson.found).toBe(true);
    expect(solJson.signature).toBe(SIG_SOL_PAID);
    expect(solJson.settledMint).toBe(SOL_MINT);
    expect(solJson.minExpectedAtomic).toBe("100000000");
    expect(solJson.receipt.status).toBe("PAID");
    expect(solJson.receipt.receivedAtomic).toBe("100000000");
    expect(queriedAddresses).toEqual([merchantUsdcAta, MERCHANT_ADDR]);

    // Mainnet MUST ignore allowDevnetSolFallback: true and only query the USDC ATA
    queriedAddresses.length = 0;
    const mainnetUsdcAta = await deriveAssociatedTokenAddress(MERCHANT_ADDR, USDC_MINT_MAINNET);
    const mainnetRes = await app.request(
      "/v1/pos/find-payment",
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          merchantPubkey: MERCHANT_ADDR,
          expectedMint: USDC_MINT_MAINNET,
          minExpectedAtomic: "10000000",
          invoiceId: "SV-MAIN1",
          cluster: "mainnet-beta",
          allowDevnetSolFallback: true,
          minExpectedSolLamports: "100000000",
        }),
      },
      env,
    );
    expect(mainnetRes.status).toBe(200);
    expect(await mainnetRes.json()).toEqual({ found: false, signature: null, receipt: null });
    expect(queriedAddresses).toEqual([mainnetUsdcAta]);
  });

  it("exempts canonical Mainnet stablecoins in X-Ray, catches Base58 authorities and spoofs, and serves /v1/token/search", async () => {
    const mockKv = createMockKv();
    const env = makeEnv({ SOLVELT_KV: mockKv });
    const FAKE_USDC_MINT = "FakeUsdc11111111111111111111111111111111111";

    await mockKv.put(
      "rwa:solana-whitelist:v2",
      JSON.stringify({
        updatedAt: "2026-12-27T00:00:00Z",
        byMint: {
          [NVDAX_MINT]: {
            mint: NVDAX_MINT,
            coinId: "nvidia-xstock",
            symbol: "NVDAx",
            name: "NVIDIA xStock",
            rwaId: "nvidia",
            rwaSymbol: "NVDA",
            rwaName: "NVIDIA",
            issuerId: "backed",
            issuerName: "Backed Finance",
          },
        },
        bySymbol: {},
      }),
    );

    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      expect(url).not.toContain("no_honeypot");
      if (url.endsWith("/rwas/list")) {
        return new Response(JSON.stringify([]), { status: 200 });
      }
      if (url.includes(`/tokens/${USDC_MINT_MAINNET}/info`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "USD Coin",
                symbol: "USDC",
                coingecko_coin_id: "usd-coin",
                mint_authority: PAYER_ADDR,
                freeze_authority: MERCHANT_ADDR,
                gt_score: 99,
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${USDC_MINT_MAINNET}?include=top_pools`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "USD Coin",
                symbol: "USDC",
                decimals: 6,
                price_usd: "1.00",
                total_reserve_in_usd: "100000000",
              },
            },
            included: [],
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${FAKE_USDC_MINT}/info`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "USD Coin",
                symbol: "USDC",
                coingecko_coin_id: "usd-coin",
                mint_authority: PAYER_ADDR,
                freeze_authority: MERCHANT_ADDR,
                gt_score: 50,
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${FAKE_USDC_MINT}?include=top_pools`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "USD Coin",
                symbol: "USDC",
                decimals: 6,
                price_usd: "1.00",
                total_reserve_in_usd: "200000",
              },
            },
            included: [],
          }),
          { status: 200 },
        );
      }
      if (url.includes(`/tokens/${MEME_MINT}/info`)) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                name: "SafeMeme",
                symbol: "SAFE",
                mint_authority: "revoked",
                freeze_authority: "none",
                gt_score: 80,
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
                name: "SafeMeme",
                symbol: "SAFE",
                decimals: 6,
                price_usd: "0.01",
                total_reserve_in_usd: "500000",
              },
            },
            included: [],
          }),
          { status: 200 },
        );
      }
      if (url.includes("/top_holders")) {
        return new Response(JSON.stringify({ data: { attributes: { holders: [] } } }), { status: 200 });
      }
      if (url.includes("/trades")) {
        return new Response(JSON.stringify({ data: [] }), { status: 200 });
      }
      if (url.includes("/onchain/search/pools")) {
        const parsed = new URL(url);
        expect(parsed.searchParams.get("network")).toBe("solana");
        expect(parsed.searchParams.get("query")).toBe("usd");
        return new Response(
          JSON.stringify({
            data: [
              {
                id: "solana_poolLow",
                attributes: {
                  name: "USDC / SOL",
                  base_token_price_usd: "0.99",
                  reserve_in_usd: "100000",
                },
                relationships: {
                  base_token: { data: { id: `solana_${USDC_MINT_MAINNET}`, type: "token" } },
                },
              },
              {
                id: "solana_poolHigh",
                attributes: {
                  name: "USDC / USDT",
                  base_token_price_usd: "1.00",
                  reserve_in_usd: "9000000",
                },
                relationships: {
                  base_token: { data: { id: `solana_${USDC_MINT_MAINNET}`, type: "token" } },
                },
              },
              {
                id: "solana_poolRwa",
                attributes: {
                  name: "NVDAx / USDC",
                  base_token_price_usd: "145.50",
                  reserve_in_usd: "2000000",
                },
                relationships: {
                  base_token: { data: { id: `solana_${NVDAX_MINT}`, type: "token" } },
                },
              },
              {
                id: "solana_poolFake",
                attributes: {
                  name: "USDC / SOL",
                  base_token_price_usd: "1.00",
                  reserve_in_usd: "50000",
                },
                relationships: {
                  base_token: { data: { id: `solana_${FAKE_USDC_MINT}`, type: "token" } },
                },
              },
            ],
            included: [
              {
                id: `solana_${USDC_MINT_MAINNET}`,
                type: "token",
                attributes: {
                  address: USDC_MINT_MAINNET,
                  symbol: "USDC",
                  name: "USD Coin",
                  image_url: "https://example.com/usdc.png",
                },
              },
              {
                id: `solana_${NVDAX_MINT}`,
                type: "token",
                attributes: {
                  address: NVDAX_MINT,
                  symbol: "NVDAx",
                  name: "NVIDIA xStock",
                  image_url: "https://example.com/nvdax.png",
                },
              },
            ],
          }),
          { status: 200 },
        );
      }
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    // 1. Canonical USDC is VERIFIED_RWA with VERIFIED REGULATED ISSUER and cached under v5
    const usdcRes = await app.request(`/v1/token/${USDC_MINT_MAINNET}/xray`, {}, env);
    expect(usdcRes.status).toBe(200);
    const usdcJson = (await usdcRes.json()) as {
      verdict: string;
      riskScore: number;
      rwaAuthorityExplainer: string;
      security: { mintAuthorityEnabled: boolean; freezeAuthorityEnabled: boolean; authoritiesExempted: boolean };
      rwaVerification: { verified: boolean; badge: string; issuerName: string; assetType: string };
    };
    expect(usdcJson.verdict).toBe("VERIFIED_RWA");
    expect(usdcJson.riskScore).toBe(0);
    expect(usdcJson.security.mintAuthorityEnabled).toBe(true);
    expect(usdcJson.security.freezeAuthorityEnabled).toBe(true);
    expect(usdcJson.security.authoritiesExempted).toBe(true);
    expect(usdcJson.rwaVerification).toMatchObject({
      verified: true,
      badge: "VERIFIED REGULATED ISSUER",
      issuerName: "Circle Internet Financial",
      assetType: "stablecoin",
    });
    expect(usdcJson.rwaAuthorityExplainer).toContain("Circle Internet Financial");
    expect(mockKv.store.has(`xray:solana:v5:${USDC_MINT_MAINNET}`)).toBe(true);

    // 2. Spoofed USDC mint is flagged DANGER due to Base58 mint/freeze authorities
    const fakeRes = await app.request(`/v1/token/${FAKE_USDC_MINT}/xray`, {}, env);
    expect(fakeRes.status).toBe(200);
    const fakeJson = (await fakeRes.json()) as {
      verdict: string;
      riskScore: number;
      security: { mintAuthorityEnabled: boolean; freezeAuthorityEnabled: boolean; authoritiesExempted: boolean };
      rwaVerification: { verified: boolean };
    };
    expect(fakeJson.verdict).toBe("DANGER");
    expect(fakeJson.riskScore).toBeGreaterThanOrEqual(65);
    expect(fakeJson.security.mintAuthorityEnabled).toBe(true);
    expect(fakeJson.security.freezeAuthorityEnabled).toBe(true);
    expect(fakeJson.security.authoritiesExempted).toBe(false);
    expect(fakeJson.rwaVerification.verified).toBe(false);

    // 3. Revoked/none authorities are NOT flagged
    const revokedRes = await app.request(`/v1/token/${MEME_MINT}/xray`, {}, env);
    expect(revokedRes.status).toBe(200);
    const revokedJson = (await revokedRes.json()) as {
      verdict: string;
      security: { mintAuthorityEnabled: boolean; freezeAuthorityEnabled: boolean };
    };
    expect(revokedJson.verdict).toBe("SAFE");
    expect(revokedJson.security.mintAuthorityEnabled).toBe(false);
    expect(revokedJson.security.freezeAuthorityEnabled).toBe(false);

    // 4. Token search validation & deduplication
    const badSearch = await app.request("/v1/token/search?q=a", {}, env);
    expect(badSearch.status).toBe(400);

    const searchRes = await app.request("/v1/token/search?q=usd", {}, env);
    expect(searchRes.status).toBe(200);
    const searchJson = (await searchRes.json()) as {
      query: string;
      results: Array<{
        mint: string;
        symbol: string;
        priceUsd: string | null;
        reserveUsd: string | null;
        isVerifiedRwa: boolean;
        issuerName: string | null;
      }>;
      attribution: Array<{ provider: string }>;
    };
    expect(searchJson.query).toBe("usd");
    expect(searchJson.attribution.map((a) => a.provider)).toEqual(["geckoterminal", "coingecko"]);
    expect(searchJson.results).toHaveLength(3);
    expect(searchJson.results[0]).toMatchObject({
      mint: USDC_MINT_MAINNET,
      symbol: "USDC",
      priceUsd: "1.00",
      reserveUsd: "9000000",
      isVerifiedRwa: true,
      issuerName: "Circle Internet Financial",
    });
    expect(searchJson.results[1]).toMatchObject({
      mint: NVDAX_MINT,
      isVerifiedRwa: true,
      issuerName: "Backed Finance",
    });
    expect(searchJson.results[2]).toMatchObject({
      mint: FAKE_USDC_MINT,
      isVerifiedRwa: false,
      issuerName: null,
    });
  });

  it("rate limits /rpc at 120 req/60s when client IP header is supplied", async () => {
    const env = makeEnv();
    globalThis.fetch = vi.fn(async () =>
      new Response(JSON.stringify({ jsonrpc: "2.0", id: 1, result: 1 }), { status: 200 }),
    ) as typeof fetch;

    const ipHeaders = {
      "content-type": "application/json",
      "cf-connecting-ip": "198.51.100.42",
    };
    for (let i = 0; i < 120; i++) {
      const res = await app.request(
        "/rpc?cluster=devnet",
        {
          method: "POST",
          headers: ipHeaders,
          body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "getSlot", params: [] }),
        },
        env,
      );
      expect(res.status).toBe(200);
    }

    const limited = await app.request(
      "/rpc?cluster=devnet",
      {
        method: "POST",
        headers: ipHeaders,
        body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "getSlot", params: [] }),
      },
      env,
    );
    expect(limited.status).toBe(429);
    expect(Number(limited.headers.get("retry-after"))).toBeGreaterThanOrEqual(1);
  });

  it("backfills missing 24h changes, keeps RWA tokens out of topCryptoMover when crypto exists, and ignores dust spam", async () => {
    const mockKv = createMockKv();
    const env = makeEnv({ SOLVELT_KV: mockKv });
    const DUST_MINT = "DustSpam11111111111111111111111111111111111";

    await mockKv.put(
      "rwa:solana-whitelist:v2",
      JSON.stringify({
        updatedAt: "2026-12-28T00:00:00Z",
        byMint: {
          [NVDAX_MINT]: {
            mint: NVDAX_MINT,
            coinId: "nvidia-xstock",
            symbol: "NVDAx",
            name: "NVIDIA xStock",
            rwaId: "nvidia",
            rwaSymbol: "NVDA",
            rwaName: "NVIDIA",
            issuerId: "backed",
            issuerName: "Backed Finance",
          },
        },
        bySymbol: {},
      }),
    );

    const calledUrls: string[] = [];
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      calledUrls.push(url);
      if (url.includes("/balances")) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                wallet_address: PAYER_ADDR,
                total_value_usd: "1000.00",
                total_holdings: 4,
                balances: [
                  {
                    network: "solana",
                    address: null,
                    token_type: "native",
                    name: "Solana",
                    symbol: "SOL",
                    decimals: 9,
                    coingecko_coin_id: "solana",
                    balance: "2.0",
                    price_usd: "120.0",
                    value_usd: "240.0",
                    h24_price_change_percentage: null,
                  },
                  {
                    network: "solana",
                    address: NVDAX_MINT,
                    token_type: "spl",
                    name: "NVIDIA xStock",
                    symbol: "NVDAx",
                    decimals: 8,
                    coingecko_coin_id: "nvidia-xstock",
                    balance: "4.0",
                    price_usd: "150.0",
                    value_usd: "600.0",
                    h24_price_change_percentage: "18.5",
                  },
                  {
                    network: "solana",
                    address: MEME_MINT,
                    token_type: "spl",
                    name: "Bonk",
                    symbol: "BONK",
                    decimals: 5,
                    balance: "1000000",
                    price_usd: "0.00016",
                    value_usd: "160.0",
                    h24_price_change_percentage: null,
                  },
                  {
                    network: "solana",
                    address: DUST_MINT,
                    token_type: "spl",
                    name: "Airdrop Spam",
                    symbol: "SPAM",
                    decimals: 6,
                    balance: "1",
                    price_usd: "0.0005",
                    value_usd: "0.0005",
                    h24_price_change_percentage: "950.0",
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes("/pnl")) {
        return new Response(JSON.stringify({ data: { attributes: {} } }), { status: 200 });
      }
      if (url.includes("/simple/price")) {
        expect(url).toContain("ids=solana");
        expect(url).toContain("include_24hr_change=true");
        return new Response(
          JSON.stringify({
            solana: { usd: 120.0, usd_24h_change: -3.25 },
          }),
          { status: 200 },
        );
      }
      if (url.includes("/onchain/simple/networks/solana/token_price/")) {
        expect(url).toContain("include_24hr_price_change=true");
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                h24_price_change_percentage: {
                  [MEME_MINT]: "9.75",
                },
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes("/rwas/markets")) {
        return new Response(JSON.stringify([]), { status: 200 });
      }
      if (url.includes("/insights")) {
        return new Response(JSON.stringify([]), { status: 200 });
      }
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const res = await app.request(`/v1/wallet/${PAYER_ADDR}/pulse`, {}, env);
    expect(res.status).toBe(200);
    const json = (await res.json()) as {
      topCryptoMover: { mint: string; symbol: string; change24hPct: number } | null;
      holdings: Array<{ mint: string; h24PriceChangePercentage: string | null }>;
    };
    expect(mockKv.store.has(`pulse:solana:v3:${PAYER_ADDR}`)).toBe(true);
    expect(json.holdings.find((h) => h.mint === SOL_MINT)?.h24PriceChangePercentage).toBe("-3.25");
    expect(json.holdings.find((h) => h.mint === MEME_MINT)?.h24PriceChangePercentage).toBe("9.75");
    // BONK (+9.75%) beats SOL (-3.25%) while NVDAx (+18.5%, RWA) and SPAM (+950%, dust < $0.01) are excluded
    expect(json.topCryptoMover).toMatchObject({
      mint: MEME_MINT,
      symbol: "BONK",
      change24hPct: 9.75,
    });
    expect(calledUrls.some((u) => u.includes("/onchain/simple/networks/solana/token_price/"))).toBe(
      true,
    );

    // Fallback when ALL holdings are dust (< $0.01)
    const dustOnlyAddr = MERCHANT_ADDR;
    globalThis.fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/balances")) {
        return new Response(
          JSON.stringify({
            data: {
              attributes: {
                wallet_address: dustOnlyAddr,
                total_value_usd: "0.002",
                total_holdings: 1,
                balances: [
                  {
                    network: "solana",
                    address: DUST_MINT,
                    token_type: "spl",
                    name: "Micro Token",
                    symbol: "MICRO",
                    decimals: 6,
                    balance: "1",
                    price_usd: "0.002",
                    value_usd: "0.002",
                    h24_price_change_percentage: "12.5",
                  },
                ],
              },
            },
          }),
          { status: 200 },
        );
      }
      if (url.includes("/pnl")) return new Response(JSON.stringify({ data: { attributes: {} } }), { status: 200 });
      if (url.includes("/rwas/markets")) return new Response(JSON.stringify([]), { status: 200 });
      if (url.includes("/insights")) return new Response(JSON.stringify([]), { status: 200 });
      throw new Error(`Unexpected URL: ${url}`);
    }) as typeof fetch;

    const dustRes = await app.request(`/v1/wallet/${dustOnlyAddr}/pulse`, {}, env);
    expect(dustRes.status).toBe(200);
    const dustJson = (await dustRes.json()) as {
      topCryptoMover: { symbol: string; change24hPct: number } | null;
    };
    expect(dustJson.topCryptoMover).toMatchObject({ symbol: "MICRO", change24hPct: 12.5 });
  });
});
