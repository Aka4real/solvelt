import {
  ATTRIBUTION,
  DEFAULT_FIAT_CURRENCIES,
  SOL_MINT,
  USDC_MINT_MAINNET,
  getRegulatedStablecoinIssuer,
  isValidBase58Address,
  redactErrorMessage,
} from "../constants.js";
import type { AttributionLink, Env, RwaWhitelistEntry, RwaWhitelistSnapshot } from "../types.js";

const PRO_BASE = "https://pro-api.coingecko.com/api/v3";
const DEMO_BASE = "https://api.coingecko.com/api/v3";
const GECKOTERMINAL_BASE = "https://api.geckoterminal.com/api/v2";

const FIAT_TTL_SECONDS = 60;
const LIQUID_TOKENS_TTL_SECONDS = 30;
export const RWA_KV_KEY = "rwa:solana-whitelist:v2";
const RWA_TTL_SECONDS = 6 * 60 * 60;

const PRIORITY_RWA_SYMBOLS = new Set([
  "nvda",
  "nvdax",
  "aapl",
  "aaplx",
  "tsla",
  "tslax",
  "spy",
  "spyx",
  "qqq",
  "qqqx",
  "msft",
  "msftx",
  "googl",
  "googlx",
  "amzn",
  "amzax",
  "meta",
  "metax",
  "coin",
  "coinx",
  "mstr",
  "mstrx",
  "xau",
  "gold",
  "xaut",
  "paxg",
  "xag",
  "silver",
  "tbill",
  "ousg",
  "usdy",
  "usyc",
  "buidl",
]);

export class CoinGeckoApiError extends Error {
  constructor(
    public readonly status: number,
    message: string,
  ) {
    super(message);
    this.name = "CoinGeckoApiError";
  }
}

/**
 * Exact BigInt conversion of raw token base units to a clean decimal string.
 * Never uses floating-point division, avoiding precision loss on 9/18-decimal tokens.
 */
export function rawToDecimalString(raw: string, decimals: number): string {
  const trimmed = raw.trim();
  if (!/^-?\d+$/.test(trimmed)) return "0";
  const negative = trimmed.startsWith("-");
  const digits = negative ? trimmed.slice(1) : trimmed;
  const normalized = BigInt(digits).toString();
  if (normalized === "0") return "0";
  if (!Number.isInteger(decimals) || decimals <= 0) {
    return (negative ? "-" : "") + normalized;
  }
  const padded = normalized.padStart(decimals + 1, "0");
  const intPart = padded.slice(0, padded.length - decimals);
  const fracPart = padded.slice(padded.length - decimals).replace(/0+$/, "");
  const sign = negative ? "-" : "";
  return fracPart.length > 0 ? `${sign}${intPart}.${fracPart}` : `${sign}${intPart}`;
}

/**
 * Resolves a wallet holding balance, strictly falling back to `balance_raw / 10^decimals`
 * whenever CoinGecko returns `balance: null` (or empty).
 */
export function resolveTokenBalance(
  balance: string | number | null | undefined,
  balanceRaw: string | null | undefined,
  decimals: number,
): string {
  if (balance !== null && balance !== undefined) {
    const str = String(balance).trim();
    if (str.length > 0) return str;
  }
  if (balanceRaw !== null && balanceRaw !== undefined && String(balanceRaw).trim().length > 0) {
    return rawToDecimalString(String(balanceRaw), decimals);
  }
  return "0";
}

function buildCoinGeckoRequest(
  env: Env,
  path: string,
): { url: string; headers: Record<string, string> } {
  const key = env.COINGECKO_API_KEY?.trim();
  const isDemo = env.COINGECKO_API_TIER?.trim().toLowerCase() === "demo";
  const headers: Record<string, string> = { Accept: "application/json" };

  if (key && !isDemo) {
    headers["x-cg-pro-api-key"] = key;
    return { url: `${PRO_BASE}${path}`, headers };
  }
  if (key && isDemo) {
    headers["x-cg-demo-api-key"] = key;
    return { url: `${DEMO_BASE}${path}`, headers };
  }
  if (path.startsWith("/onchain/")) {
    return { url: `${GECKOTERMINAL_BASE}${path.slice("/onchain".length)}`, headers };
  }
  return { url: `${DEMO_BASE}${path}`, headers };
}

async function fetchCgJson<T>(env: Env, path: string): Promise<T> {
  const { url, headers } = buildCoinGeckoRequest(env, path);
  let res: Response;
  try {
    res = await fetch(url, { headers });
  } catch (err) {
    throw new CoinGeckoApiError(
      502,
      redactErrorMessage(err, [env.COINGECKO_API_KEY]),
    );
  }
  if (!res.ok) {
    const bodyText = await res.text().catch(() => "");
    const safeBody = redactErrorMessage(bodyText.slice(0, 200), [env.COINGECKO_API_KEY]);
    throw new CoinGeckoApiError(res.status, `CoinGecko HTTP ${res.status}: ${safeBody}`);
  }
  return (await res.json()) as T;
}

export interface FiatRatesPayload {
  currencies: string[];
  usdcRates: Record<string, number | undefined>;
  solRates: Record<string, number | undefined>;
  rates: {
    usdc: Record<string, number | undefined>;
    sol: Record<string, number | undefined>;
  };
  cached: boolean;
  updatedAt: string;
  fetchedAt: string;
  attribution: typeof ATTRIBUTION.coingecko;
}

export async function fetchFiatRates(
  env: Env,
  currencies: readonly string[] = DEFAULT_FIAT_CURRENCIES,
): Promise<FiatRatesPayload> {
  const normalized = Array.from(
    new Set(currencies.map((c) => c.trim().toLowerCase()).filter(Boolean)),
  ).sort();
  const list = normalized.length > 0 ? normalized : [...DEFAULT_FIAT_CURRENCIES];
  const cacheKey = `fiat:rates:v2:${list.join(",")}`;

  try {
    const cached = await env.SOLVELT_KV?.get<FiatRatesPayload>(cacheKey, "json");
    if (cached && cached.usdcRates) {
      return { ...cached, cached: true };
    }
  } catch {
    // Cache read error should never fail live rate fetching.
  }

  const raw = await fetchCgJson<Record<string, Record<string, number | undefined>>>(
    env,
    `/simple/price?ids=usd-coin,solana&vs_currencies=${encodeURIComponent(list.join(","))}&include_24hr_change=true&include_last_updated_at=true`,
  );

  const usdc = raw["usd-coin"] ?? {};
  const sol = raw["solana"] ?? {};
  const nowIso = new Date().toISOString();

  const payload: FiatRatesPayload = {
    currencies: list,
    usdcRates: usdc,
    solRates: sol,
    rates: { usdc, sol },
    cached: false,
    updatedAt: nowIso,
    fetchedAt: nowIso,
    attribution: ATTRIBUTION.coingecko,
  };

  try {
    await env.SOLVELT_KV?.put(cacheKey, JSON.stringify(payload), {
      expirationTtl: FIAT_TTL_SECONDS,
    });
  } catch {
    // Non-fatal if KV is unavailable.
  }

  return payload;
}

interface RawWalletBalanceEntry {
  network?: string;
  address?: string;
  token_type?: string;
  name?: string;
  symbol?: string;
  decimals?: number;
  coingecko_coin_id?: string | null;
  balance_raw?: string | null;
  balance?: string | number | null;
  price_usd?: string | null;
  value_usd?: string | null;
  h24_price_change_percentage?: string | null;
  total_reserve_in_usd?: string | null;
}

interface RawWalletBalancesResponse {
  data?: {
    attributes?: {
      wallet_address?: string;
      total_value_usd?: string | null;
      total_holdings?: number;
      balances?: RawWalletBalanceEntry[];
    };
  };
}

interface OnchainSimplePriceResponse {
  data?: {
    attributes?: {
      token_prices?: Record<string, string | null>;
      total_reserve_in_usd?: Record<string, string | null>;
      h24_price_change_percentage?: Record<string, string | null>;
    };
  };
}

export interface LiquidTokenItem {
  mint: string;
  tokenType: string;
  name: string;
  symbol: string;
  decimals: number;
  balance: string;
  balanceRaw: string | null;
  priceUsd: string | null;
  valueUsd: string | null;
  h24PriceChangePercentage: string | null;
  totalReserveInUsd: string | null;
  coingeckoCoinId: string | null;
}

export interface LiquidTokensResult {
  wallet: string;
  cluster: "mainnet-beta" | "devnet";
  tokens: LiquidTokenItem[];
  cached: boolean;
  updatedAt: string;
  attribution: AttributionLink[];
}

export async function fetchMainnetLiquidTokens(
  env: Env,
  walletAddr: string,
): Promise<LiquidTokensResult> {
  const cacheKey = `liquid-tokens:mainnet-beta:${walletAddr}`;
  try {
    const cached = await env.SOLVELT_KV?.get<LiquidTokensResult>(cacheKey, "json");
    if (cached && Array.isArray(cached.tokens)) {
      return { ...cached, cached: true };
    }
  } catch {
    // Fall through to live lookup.
  }

  const encodedAddr = encodeURIComponent(walletAddr);
  // IMPORTANT: Never mix EVM networks with `solana` in `networks=`.
  const balancesRes = await fetchCgJson<RawWalletBalancesResponse>(
    env,
    `/onchain/wallets/${encodedAddr}/balances?networks=solana&reserve_in_usd_min=10000&sort=value_usd_desc`,
  );

  const rawList = balancesRes.data?.attributes?.balances ?? [];
  const mintsToPrice = Array.from(
    new Set(
      rawList
        .map((item) => {
          const isNative = item.token_type === "native" || !item.address;
          return isNative ? SOL_MINT : item.address!.trim();
        })
        .filter(Boolean),
    ),
  ).slice(0, 30);

  let priceAttrs: NonNullable<NonNullable<OnchainSimplePriceResponse["data"]>["attributes"]> = {};
  if (mintsToPrice.length > 0) {
    try {
      const priceRes = await fetchCgJson<OnchainSimplePriceResponse>(
        env,
        `/onchain/simple/networks/solana/token_price/${encodeURIComponent(mintsToPrice.join(","))}?include_total_reserve_in_usd=true&include_24hr_price_change=true`,
      );
      priceAttrs = priceRes.data?.attributes ?? {};
    } catch {
      // Non-fatal: balances response already carries fallback price_usd/value_usd.
    }
  }

  const tokenPrices = priceAttrs.token_prices ?? {};
  const reservesByMint = priceAttrs.total_reserve_in_usd ?? {};
  const changesByMint = priceAttrs.h24_price_change_percentage ?? {};

  const tokens: LiquidTokenItem[] = rawList.map((item) => {
    const isNative = item.token_type === "native" || !item.address;
    const mint = isNative ? SOL_MINT : item.address!.trim();
    const decimals = typeof item.decimals === "number" ? item.decimals : isNative ? 9 : 0;
    const resolvedBalance = resolveTokenBalance(item.balance, item.balance_raw, decimals);
    const priceUsd = tokenPrices[mint] ?? item.price_usd ?? null;
    const totalReserveInUsd = reservesByMint[mint] ?? item.total_reserve_in_usd ?? null;
    const h24PriceChangePercentage =
      item.h24_price_change_percentage ?? changesByMint[mint] ?? null;

    let valueUsd = item.value_usd ?? null;
    if (!valueUsd && priceUsd) {
      const balNum = Number(resolvedBalance);
      const pxNum = Number(priceUsd);
      if (Number.isFinite(balNum) && Number.isFinite(pxNum)) {
        valueUsd = (balNum * pxNum).toFixed(4);
      }
    }

    return {
      mint,
      tokenType: item.token_type ?? (isNative ? "native" : "spl"),
      name: item.name ?? (isNative ? "Solana" : ""),
      symbol: item.symbol ?? (isNative ? "SOL" : ""),
      decimals,
      balance: resolvedBalance,
      balanceRaw: item.balance_raw ?? null,
      priceUsd,
      valueUsd,
      h24PriceChangePercentage,
      totalReserveInUsd,
      coingeckoCoinId: item.coingecko_coin_id ?? null,
    };
  });

  const payload: LiquidTokensResult = {
    wallet: walletAddr,
    cluster: "mainnet-beta",
    tokens,
    cached: false,
    updatedAt: new Date().toISOString(),
    attribution: [ATTRIBUTION.coingecko, ATTRIBUTION.geckoterminal],
  };

  try {
    await env.SOLVELT_KV?.put(cacheKey, JSON.stringify(payload), {
      expirationTtl: LIQUID_TOKENS_TTL_SECONDS,
    });
  } catch {
    // Non-fatal.
  }

  return payload;
}

export interface SolanaTokenMarketInfo {
  mint: string;
  decimals: number;
  priceUsd: number;
  symbol: string | null;
  name: string | null;
}

export async function fetchSolanaTokenMarketInfo(
  env: Env,
  mint: string,
): Promise<SolanaTokenMarketInfo> {
  const res = await fetchCgJson<OnchainTokenResponse>(
    env,
    `/onchain/networks/solana/tokens/${encodeURIComponent(mint)}`,
  );
  const attrs = res.data?.attributes;
  const priceUsd = attrs?.price_usd ? Number(attrs.price_usd) : NaN;
  const decimals = typeof attrs?.decimals === "number" ? attrs.decimals : NaN;
  if (!Number.isFinite(priceUsd) || priceUsd <= 0 || !Number.isInteger(decimals) || decimals < 0) {
    throw new CoinGeckoApiError(422, `Missing live price or decimals for token ${mint}`);
  }
  return {
    mint,
    decimals,
    priceUsd,
    symbol: attrs?.symbol ?? null,
    name: attrs?.name ?? null,
  };
}

interface RwaListItem {
  id: string;
  symbol: string;
  name: string;
  asset_type?: string;
}

interface RwaDetailResponse {
  id: string;
  symbol?: string;
  name?: string;
  asset_type?: string;
  tokens?: Array<{
    id: string;
    symbol?: string;
    name?: string;
    platforms?: Record<string, string>;
    issuer_details?: {
      id?: string;
      name?: string;
    };
  }>;
}

function addEntryToSnapshot(snapshot: RwaWhitelistSnapshot, entry: RwaWhitelistEntry) {
  snapshot.byMint[entry.mint] = entry;
  for (const rawSym of [entry.symbol, entry.rwaSymbol]) {
    const sym = rawSym.trim().toLowerCase();
    if (!sym) continue;
    if (!snapshot.bySymbol[sym]) {
      snapshot.bySymbol[sym] = [];
    }
    if (!snapshot.bySymbol[sym].some((e) => e.mint === entry.mint)) {
      snapshot.bySymbol[sym].push(entry);
    }
  }
}

function normalizeRwaSymbolCandidates(symbol: string): string[] {
  const lower = symbol.trim().toLowerCase();
  if (!lower) return [];
  const candidates = new Set<string>([lower]);
  if (lower.endsWith("x") && lower.length > 2) {
    candidates.add(lower.slice(0, -1));
  }
  if (lower.endsWith("on") && lower.length > 3) {
    candidates.add(lower.slice(0, -2));
  }
  if (lower === "xaut") {
    candidates.add("xau");
    candidates.add("gold");
  }
  return Array.from(candidates);
}

/**
 * Maintains the 6h KV-cached Solana RWA whitelist built from `/rwas/list` + `/rwas/{id}?tokens=true`.
 * Prioritizes major tokenized stocks/ETFs/commodities while staying safely within Worker subrequest budgets.
 */
export async function getRwaWhitelist(env: Env): Promise<RwaWhitelistSnapshot> {
  try {
    const cached = await env.SOLVELT_KV?.get<RwaWhitelistSnapshot>(RWA_KV_KEY, "json");
    if (cached && cached.byMint) {
      return cached;
    }
  } catch {
    // Fall through to live refresh.
  }

  const snapshot: RwaWhitelistSnapshot = {
    updatedAt: new Date().toISOString(),
    byMint: {},
    bySymbol: {},
  };

  const rwaList = await fetchCgJson<RwaListItem[]>(env, "/rwas/list");
  const allItems = Array.isArray(rwaList) ? rwaList : [];

  const prioritized: RwaListItem[] = [];
  const rest: RwaListItem[] = [];
  for (const item of allItems) {
    const sym = (item.symbol ?? "").toLowerCase();
    const id = (item.id ?? "").toLowerCase();
    if (PRIORITY_RWA_SYMBOLS.has(sym) || PRIORITY_RWA_SYMBOLS.has(id)) {
      prioritized.push(item);
    } else {
      rest.push(item);
    }
  }

  const ordered = [...prioritized, ...rest].slice(0, 25);
  const BATCH_SIZE = 5;

  for (let i = 0; i < ordered.length; i += BATCH_SIZE) {
    const batch = ordered.slice(i, i + BATCH_SIZE);
    const details = await Promise.allSettled(
      batch.map((rwa) =>
        fetchCgJson<RwaDetailResponse>(
          env,
          `/rwas/${encodeURIComponent(rwa.id)}?tokens=true`,
        ),
      ),
    );
    for (let j = 0; j < details.length; j++) {
      const result = details[j];
      if (result.status !== "fulfilled" || !result.value) continue;
      const meta = batch[j];
      const detail = result.value;
      for (const tok of detail.tokens ?? []) {
        const solanaMint = tok.platforms?.solana?.trim();
        if (!solanaMint) continue;
        addEntryToSnapshot(snapshot, {
          mint: solanaMint,
          coinId: tok.id,
          symbol: tok.symbol ?? detail.symbol ?? meta.symbol,
          name: tok.name ?? detail.name ?? meta.name,
          rwaId: detail.id || meta.id,
          rwaSymbol: detail.symbol ?? meta.symbol,
          rwaName: detail.name ?? meta.name,
          assetType: detail.asset_type ?? meta.asset_type,
          issuerId: tok.issuer_details?.id ?? "verified-rwa",
          issuerName: tok.issuer_details?.name ?? "Verified RWA Issuer",
        });
      }
    }
  }

  try {
    await env.SOLVELT_KV?.put(RWA_KV_KEY, JSON.stringify(snapshot), {
      expirationTtl: RWA_TTL_SECONDS,
    });
  } catch {
    // Non-fatal if KV write fails.
  }

  return snapshot;
}

export async function getCachedRwaWhitelistCount(env: Env): Promise<number> {
  try {
    const cached = await env.SOLVELT_KV?.get<RwaWhitelistSnapshot>(RWA_KV_KEY, "json");
    if (cached && cached.byMint) {
      return Object.keys(cached.byMint).length;
    }
  } catch {
    // Ignore KV errors and attempt warm load below.
  }
  try {
    const fresh = await getRwaWhitelist(env);
    return Object.keys(fresh.byMint).length;
  } catch {
    return 0;
  }
}

export async function lookupRwaBySymbolOrMint(
  env: Env,
  mint: string,
  symbol?: string | null,
  coinId?: string | null,
): Promise<RwaWhitelistEntry | null> {
  let snapshot: RwaWhitelistSnapshot;
  try {
    snapshot = await getRwaWhitelist(env);
  } catch {
    snapshot = { updatedAt: new Date().toISOString(), byMint: {}, bySymbol: {} };
  }

  if (snapshot.byMint[mint]) {
    return snapshot.byMint[mint];
  }

  if (coinId) {
    const byCoinId = Object.values(snapshot.byMint).find((e) => e.coinId === coinId);
    if (byCoinId) return byCoinId;
  }

  const candidates = symbol ? normalizeRwaSymbolCandidates(symbol) : [];
  if (candidates.length === 0) return null;

  try {
    const rwaList = await fetchCgJson<RwaListItem[]>(env, "/rwas/list");
    const matchedRwas = (Array.isArray(rwaList) ? rwaList : [])
      .filter((item) => {
        const itemSym = item.symbol?.toLowerCase();
        const itemId = item.id?.toLowerCase();
        return candidates.some((c) => itemSym === c || itemId === c);
      })
      .slice(0, 3);

    for (const candidate of matchedRwas) {
      const detail = await fetchCgJson<RwaDetailResponse>(
        env,
        `/rwas/${encodeURIComponent(candidate.id)}?tokens=true`,
      );
      const matched = detail.tokens?.find(
        (t) =>
          t.platforms?.solana?.trim() === mint ||
          (coinId && t.id === coinId),
      );
      if (!matched) continue;

      const entry: RwaWhitelistEntry = {
        mint,
        coinId: matched.id,
        symbol: matched.symbol ?? detail.symbol ?? symbol ?? "",
        name: matched.name ?? detail.name ?? candidate.name,
        rwaId: detail.id,
        rwaSymbol: detail.symbol ?? candidate.symbol,
        rwaName: detail.name ?? candidate.name,
        assetType: detail.asset_type ?? candidate.asset_type,
        issuerId: matched.issuer_details?.id ?? "verified-rwa",
        issuerName: matched.issuer_details?.name ?? "Verified RWA Issuer",
      };

      addEntryToSnapshot(snapshot, entry);
      try {
        await env.SOLVELT_KV?.put(RWA_KV_KEY, JSON.stringify(snapshot), {
          expirationTtl: RWA_TTL_SECONDS,
        });
      } catch {
        // Non-fatal.
      }

      return entry;
    }
    return null;
  } catch {
    return null;
  }
}

export interface OnchainTokenResponse {
  data?: {
    id?: string;
    attributes?: {
      address?: string;
      name?: string;
      symbol?: string;
      decimals?: number;
      image_url?: string | null;
      coingecko_coin_id?: string | null;
      price_usd?: string | null;
      fdv_usd?: string | null;
      market_cap_usd?: string | null;
      total_reserve_in_usd?: string | null;
      volume_usd?: { h24?: string | null };
      last_trade_timestamp?: string | null;
    };
  };
  included?: Array<{
    id?: string;
    type?: string;
    attributes?: {
      name?: string;
      address?: string;
      reserve_in_usd?: string | null;
      transactions?: {
        h24?: {
          buys?: number;
          sells?: number;
          buyers?: number;
          sellers?: number;
          unique_traders?: number;
        };
      };
    };
  }>;
}

export interface OnchainTokenInfoResponse {
  data?: {
    attributes?: {
      name?: string;
      symbol?: string;
      image_url?: string | null;
      coingecko_coin_id?: string | null;
      gt_score?: number | null;
      gt_score_details?: Record<string, number> | null;
      gt_verified?: boolean | null;
      mint_authority?: string | null;
      freeze_authority?: string | null;
      is_honeypot?: string | boolean | null;
      is_nsfw?: boolean | null;
      holders?: {
        count?: number | null;
        distribution_percentage?: Record<string, number | string> | null;
      } | null;
      launchpad_details?: Record<string, unknown> | null;
    };
  };
}

export interface OnchainTopHoldersResponse {
  data?: {
    attributes?: {
      last_updated_at?: string | null;
      holders?: Array<{
        rank?: number;
        address?: string;
        label?: string | null;
        amount?: string;
        percentage?: string;
        value?: string;
        explorer_url?: string;
      }>;
    };
  };
}

export interface OnchainTokenTradesResponse {
  data?: Array<{
    id?: string;
    type?: string;
    attributes?: {
      kind?: string;
      volume_in_usd?: string | null;
      block_timestamp?: string;
      tx_hash?: string;
      tx_from_address?: string;
      is_anomalous?: boolean;
    };
  }>;
}

export interface TokenXrayRawInputs {
  tokenData: OnchainTokenResponse | null;
  tokenInfo: OnchainTokenInfoResponse | null;
  topHolders: OnchainTopHoldersResponse | null;
  trades: OnchainTokenTradesResponse | null;
  tokenDataError?: { status: number; message: string };
}

export async function fetchTokenXrayInputs(env: Env, mint: string): Promise<TokenXrayRawInputs> {
  const encodedMint = encodeURIComponent(mint);
  // IMPORTANT: Never pass `checks=no_honeypot` for Solana!
  const [tokenInfoRes, tokenDataRes, topHoldersRes, tradesRes] = await Promise.allSettled([
    fetchCgJson<OnchainTokenInfoResponse>(
      env,
      `/onchain/networks/solana/tokens/${encodedMint}/info`,
    ),
    fetchCgJson<OnchainTokenResponse>(
      env,
      `/onchain/networks/solana/tokens/${encodedMint}?include=top_pools`,
    ),
    fetchCgJson<OnchainTopHoldersResponse>(
      env,
      `/onchain/networks/solana/tokens/${encodedMint}/top_holders?holders=20`,
    ),
    fetchCgJson<OnchainTokenTradesResponse>(
      env,
      `/onchain/networks/solana/tokens/${encodedMint}/trades?include_anomalous=true&per_page=100`,
    ),
  ]);

  const tokenData = tokenDataRes.status === "fulfilled" ? tokenDataRes.value : null;
  const tokenDataError =
    tokenDataRes.status === "rejected"
      ? {
          status:
            tokenDataRes.reason instanceof CoinGeckoApiError ? tokenDataRes.reason.status : 502,
          message: redactErrorMessage(tokenDataRes.reason, [env.COINGECKO_API_KEY]),
        }
      : undefined;

  return {
    tokenInfo: tokenInfoRes.status === "fulfilled" ? tokenInfoRes.value : null,
    tokenData,
    topHolders: topHoldersRes.status === "fulfilled" ? topHoldersRes.value : null,
    trades: tradesRes.status === "fulfilled" ? tradesRes.value : null,
    tokenDataError,
  };
}

interface RawWalletPnlResponse {
  data?: {
    attributes?: {
      total_realized_pnl_usd?: string | null;
      total_unrealized_pnl_usd?: string | null;
      total_tokens?: number;
      token_stats?: Array<{
        network?: string;
        address?: string;
        symbol?: string;
        realized_pnl_usd?: string | null;
        unrealized_pnl_usd?: string | null;
      }>;
    };
  };
}

export interface NormalizedWalletHolding {
  network: "solana";
  mint: string;
  tokenType: string;
  name: string;
  symbol: string;
  decimals: number;
  coingeckoCoinId: string | null;
  balance: string;
  balanceRaw: string | null;
  priceUsd: string | null;
  valueUsd: string | null;
  h24PriceChangePercentage: string | null;
}

export interface WalletPulseData {
  walletAddress: string;
  network: "solana";
  totalValueUsd: string | null;
  totalHoldings: number;
  pnl: {
    available: boolean;
    totalRealizedPnlUsd: string | null;
    totalUnrealizedPnlUsd: string | null;
  };
  holdings: NormalizedWalletHolding[];
}

export async function fetchWalletPulse(env: Env, addr: string): Promise<WalletPulseData> {
  const encodedAddr = encodeURIComponent(addr);
  // IMPORTANT: Never mix EVM networks with `solana` in `networks=`.
  const [balancesRes, pnlRes] = await Promise.allSettled([
    fetchCgJson<RawWalletBalancesResponse>(
      env,
      `/onchain/wallets/${encodedAddr}/balances?networks=solana`,
    ),
    fetchCgJson<RawWalletPnlResponse>(
      env,
      `/onchain/wallets/${encodedAddr}/pnl?networks=solana`,
    ),
  ]);

  if (balancesRes.status === "rejected") {
    throw balancesRes.reason;
  }

  const attrs = balancesRes.value.data?.attributes;
  const holdings: NormalizedWalletHolding[] = (attrs?.balances ?? []).map((item) => {
    const isNative = item.token_type === "native" || !item.address;
    const decimals = typeof item.decimals === "number" ? item.decimals : isNative ? 9 : 0;
    return {
      network: "solana",
      mint: isNative ? SOL_MINT : item.address!.trim(),
      tokenType: item.token_type ?? (isNative ? "native" : "spl"),
      name: item.name ?? (isNative ? "Solana" : ""),
      symbol: item.symbol ?? (isNative ? "SOL" : ""),
      decimals,
      coingeckoCoinId: item.coingecko_coin_id ?? null,
      balance: resolveTokenBalance(item.balance, item.balance_raw, decimals),
      balanceRaw: item.balance_raw ?? null,
      priceUsd: item.price_usd ?? null,
      valueUsd: item.value_usd ?? null,
      h24PriceChangePercentage: item.h24_price_change_percentage ?? null,
    };
  });

  const pnlAttrs = pnlRes.status === "fulfilled" ? pnlRes.value.data?.attributes : undefined;

  return {
    walletAddress: attrs?.wallet_address ?? addr,
    network: "solana",
    totalValueUsd: attrs?.total_value_usd ?? null,
    totalHoldings: attrs?.total_holdings ?? holdings.length,
    pnl: {
      available: pnlRes.status === "fulfilled",
      totalRealizedPnlUsd: pnlAttrs?.total_realized_pnl_usd ?? null,
      totalUnrealizedPnlUsd: pnlAttrs?.total_unrealized_pnl_usd ?? null,
    },
    holdings,
  };
}

function isFiniteChangeString(raw: string | number | null | undefined): boolean {
  if (raw === null || raw === undefined) return false;
  if (typeof raw === "number") return Number.isFinite(raw);
  const trimmed = raw.trim();
  return trimmed.length > 0 && Number.isFinite(Number(trimmed));
}

function formatChangeString(raw: string | number): string {
  const num = typeof raw === "number" ? raw : Number(raw.trim());
  if (!Number.isFinite(num)) return "";
  return String(Number(num.toFixed(4)));
}

/**
 * Backfills missing or non-finite `h24PriceChangePercentage` on Solana wallet holdings via
 * `/simple/price` (for native SOL / USDC) and batched `/onchain/simple/networks/solana/token_price`
 * calls (<= 20 mints per batch, strictly `solana`). Non-fatal on partial upstream errors.
 */
export async function enrichHoldings24hChanges(
  env: Env,
  holdings: NormalizedWalletHolding[],
): Promise<NormalizedWalletHolding[]> {
  if (holdings.length === 0) return holdings;

  const missing = holdings.filter((h) => !isFiniteChangeString(h.h24PriceChangePercentage));
  if (missing.length === 0) return holdings;

  const needsSimpleIds = new Set<string>();
  const splMintsSet = new Set<string>();

  for (const h of missing) {
    const isNativeSol =
      h.tokenType === "native" || h.mint === SOL_MINT || h.coingeckoCoinId === "solana";
    const isUsdc = h.mint === USDC_MINT_MAINNET || h.coingeckoCoinId === "usd-coin";
    if (isNativeSol) {
      needsSimpleIds.add("solana");
    } else if (isUsdc) {
      needsSimpleIds.add("usd-coin");
    } else if (h.mint) {
      splMintsSet.add(h.mint);
    }
  }

  const simpleChanges = new Map<string, string>();
  const onchainChanges = new Map<string, string>();

  const tasks: Promise<void>[] = [];

  if (needsSimpleIds.size > 0) {
    const ids = Array.from(needsSimpleIds).sort();
    tasks.push(
      fetchCgJson<Record<string, { usd_24h_change?: number } | undefined>>(
        env,
        `/simple/price?ids=${encodeURIComponent(ids.join(","))}&vs_currencies=usd&include_24hr_change=true`,
      )
        .then((res) => {
          for (const id of ids) {
            const val = res?.[id]?.usd_24h_change;
            if (isFiniteChangeString(val)) {
              simpleChanges.set(id, formatChangeString(val as number));
            }
          }
        })
        .catch(() => {
          // Non-fatal fallback; keep null if CoinGecko simple price is unavailable.
        }),
    );
  }

  const splMints = Array.from(splMintsSet);
  const BATCH_SIZE = 20;
  for (let i = 0; i < splMints.length; i += BATCH_SIZE) {
    const batch = splMints.slice(i, i + BATCH_SIZE);
    tasks.push(
      fetchCgJson<OnchainSimplePriceResponse>(
        env,
        `/onchain/simple/networks/solana/token_price/${encodeURIComponent(batch.join(","))}?include_24hr_price_change=true`,
      )
        .then((res) => {
          const map = res.data?.attributes?.h24_price_change_percentage ?? {};
          for (const mint of batch) {
            const rawVal = map[mint] as string | number | null | undefined;
            if (isFiniteChangeString(rawVal)) {
              onchainChanges.set(mint, formatChangeString(rawVal as string | number));
            }
          }
        })
        .catch(() => {
          // Non-fatal fallback; continue with other batches.
        }),
    );
  }

  await Promise.allSettled(tasks);

  return holdings.map((h) => {
    if (isFiniteChangeString(h.h24PriceChangePercentage)) {
      return h;
    }
    const isNativeSol =
      h.tokenType === "native" || h.mint === SOL_MINT || h.coingeckoCoinId === "solana";
    const isUsdc = h.mint === USDC_MINT_MAINNET || h.coingeckoCoinId === "usd-coin";

    let backfilled: string | null = null;
    if (isNativeSol) {
      backfilled = simpleChanges.get("solana") ?? onchainChanges.get(h.mint) ?? null;
    } else if (isUsdc) {
      backfilled = simpleChanges.get("usd-coin") ?? onchainChanges.get(h.mint) ?? null;
    } else {
      backfilled = onchainChanges.get(h.mint) ?? null;
    }

    return backfilled !== null ? { ...h, h24PriceChangePercentage: backfilled } : h;
  });
}

interface RawRwaMarketItem {
  id: string;
  symbol?: string;
  name?: string;
  asset_type?: string;
  tokenized_market_data?: {
    current_price?: number;
    price_change_percentage_24h?: number;
  };
}

export interface TopRwaMover {
  id: string;
  symbol: string;
  name: string;
  assetType: string | null;
  currentPriceUsd: number | null;
  change24hPct: number;
  mint: string | null;
}

export async function fetchTopRwaMover(env: Env): Promise<TopRwaMover | null> {
  try {
    const [markets, whitelist] = await Promise.all([
      fetchCgJson<RawRwaMarketItem[]>(env, "/rwas/markets?per_page=20"),
      getRwaWhitelist(env).catch(() => null),
    ]);
    if (!Array.isArray(markets) || markets.length === 0) return null;

    const whitelistEntries = whitelist ? Object.values(whitelist.byMint) : [];
    const resolveMintForMarket = (item: RawRwaMarketItem): string | null => {
      const idLower = (item.id ?? "").trim().toLowerCase();
      if (idLower) {
        const byRwaId = whitelistEntries.find((e) => e.rwaId.toLowerCase() === idLower);
        if (byRwaId) return byRwaId.mint;
      }
      const symLower = (item.symbol ?? "").trim().toLowerCase();
      if (symLower && whitelist?.bySymbol[symLower]?.[0]) {
        return whitelist.bySymbol[symLower][0].mint;
      }
      return null;
    };

    let bestWithMint: TopRwaMover | null = null;
    let bestOverall: TopRwaMover | null = null;
    for (const item of markets) {
      const pct = item.tokenized_market_data?.price_change_percentage_24h;
      if (typeof pct !== "number" || !Number.isFinite(pct)) continue;
      const mint = resolveMintForMarket(item);
      const mover: TopRwaMover = {
        id: item.id,
        symbol: (item.symbol ?? "").toUpperCase(),
        name: item.name ?? item.id,
        assetType: item.asset_type ?? null,
        currentPriceUsd: item.tokenized_market_data?.current_price ?? null,
        change24hPct: pct,
        mint,
      };
      if (mint && (!bestWithMint || Math.abs(pct) > Math.abs(bestWithMint.change24hPct))) {
        bestWithMint = mover;
      }
      if (!bestOverall || Math.abs(pct) > Math.abs(bestOverall.change24hPct)) {
        bestOverall = mover;
      }
    }
    return bestWithMint ?? bestOverall;
  } catch {
    return null;
  }
}

interface RawInsightItem {
  title?: string;
  description?: string;
  related_coin_ids?: string[];
  posted_at?: string;
}

export interface CatalystInsight {
  title: string;
  oneLiner: string;
  relatedCoinIds: string[];
  postedAt: string | null;
}

export async function fetchCatalystInsight(
  env: Env,
  coinIds: string[],
): Promise<CatalystInsight | null> {
  try {
    const list = await fetchCgJson<RawInsightItem[]>(env, "/insights?per_page=10");
    if (!Array.isArray(list) || list.length === 0) return null;

    const preferredIds = new Set([...coinIds.filter(Boolean), "solana", "wrapped-solana"]);
    const matched =
      list.find((item) => (item.related_coin_ids ?? []).some((id) => preferredIds.has(id))) ??
      list[0];

    const title = matched.title?.trim() ?? "";
    const desc = matched.description?.trim() ?? "";
    const oneLiner = desc
      ? desc.split(/(?<=[.!?])\s+/)[0]?.slice(0, 180) || title
      : title;
    if (!title && !oneLiner) return null;

    return {
      title,
      oneLiner,
      relatedCoinIds: matched.related_coin_ids ?? [],
      postedAt: matched.posted_at ?? null,
    };
  } catch {
    return null;
  }
}


export interface OhlcvCandle {
  t: number;
  o: number;
  h: number;
  l: number;
  c: number;
  v: number;
}

export interface PoolSparklinePoint {
  timestampSec: number;
  priceUsd: number;
}

export interface PoolOhlcvSeries {
  poolAddress: string;
  priceChangePct: number | null;
  candles: OhlcvCandle[];
  prices: number[];
}

export interface PoolSparkline24h {
  poolAddress: string;
  priceChange24hPct: number | null;
  points: PoolSparklinePoint[];
  prices: number[];
}

interface RawOhlcvResponse {
  data?: {
    attributes?: {
      ohlcv_list?: Array<Array<number | string | null>>;
    };
  };
}

export async function fetchPoolOhlcvSeries(
  env: Env,
  poolAddress: string,
  tokenMint: string,
  aggregateHours: number,
  limit: number,
): Promise<PoolOhlcvSeries | null> {
  const trimmedPool = poolAddress.trim();
  const trimmedMint = tokenMint.trim();
  if (!trimmedPool || !trimmedMint) {
    return null;
  }

  const safeAggregate = Math.max(1, Math.min(24, Math.floor(aggregateHours)));
  const safeLimit = Math.max(2, Math.min(100, Math.floor(limit)));
  const path =
    `/onchain/networks/solana/pools/${encodeURIComponent(trimmedPool)}/ohlcv/hour` +
    `?aggregate=${safeAggregate}&limit=${safeLimit}&currency=usd&token=${encodeURIComponent(trimmedMint)}&include_empty_intervals=true`;

  try {
    const raw = await fetchCgJson<RawOhlcvResponse>(env, path);
    const rows = raw.data?.attributes?.ohlcv_list;
    if (!Array.isArray(rows) || rows.length === 0) {
      return null;
    }

    const byTimestamp = new Map<number, OhlcvCandle>();
    for (const row of rows) {
      if (!Array.isArray(row) || row.length < 5) continue;
      const timestampSec = Number(row[0]);
      const closePrice = Number(row[4]);
      if (
        !Number.isFinite(timestampSec) ||
        timestampSec <= 0 ||
        !Number.isFinite(closePrice) ||
        closePrice <= 0
      ) {
        continue;
      }
      const rawOpen = Number(row[1]);
      const rawHigh = Number(row[2]);
      const rawLow = Number(row[3]);
      const rawVol = row.length > 5 ? Number(row[5]) : 0;

      const o = Number.isFinite(rawOpen) && rawOpen > 0 ? rawOpen : closePrice;
      const h = Math.max(o, closePrice, Number.isFinite(rawHigh) && rawHigh > 0 ? rawHigh : closePrice);
      const l = Math.min(o, closePrice, Number.isFinite(rawLow) && rawLow > 0 ? rawLow : closePrice);
      const v = Number.isFinite(rawVol) && rawVol >= 0 ? rawVol : 0;

      byTimestamp.set(Math.floor(timestampSec), {
        t: Math.floor(timestampSec),
        o,
        h,
        l,
        c: closePrice,
        v,
      });
    }

    const candles = Array.from(byTimestamp.values()).sort((a, b) => a.t - b.t);
    if (candles.length === 0) {
      return null;
    }

    const first = candles[0].c;
    const last = candles[candles.length - 1].c;
    const pct = candles.length >= 2 && first > 0 ? ((last - first) / first) * 100 : null;

    return {
      poolAddress: trimmedPool,
      priceChangePct: pct !== null && Number.isFinite(pct) ? Number(pct.toFixed(2)) : null,
      candles,
      prices: candles.map((candle) => candle.c),
    };
  } catch {
    return null;
  }
}

export async function fetchPoolOhlcvSparkline24h(
  env: Env,
  poolAddress: string,
  tokenMint: string,
): Promise<PoolSparkline24h | null> {
  const series = await fetchPoolOhlcvSeries(env, poolAddress, tokenMint, 1, 24);
  if (!series) return null;
  return {
    poolAddress: series.poolAddress,
    priceChange24hPct: series.priceChangePct,
    points: series.candles.map((c) => ({ timestampSec: c.t, priceUsd: c.c })),
    prices: series.prices,
  };
}

export function extractAnomalousTradeTimestamps(
  trades: OnchainTokenTradesResponse | null,
): number[] {
  const rows = trades?.data ?? [];
  const timestamps = new Set<number>();
  for (const row of rows) {
    if (row.attributes?.is_anomalous !== true) continue;
    const rawTs = row.attributes?.block_timestamp;
    if (!rawTs) continue;
    let sec: number | null = null;
    if (typeof rawTs === "number" && Number.isFinite(rawTs) && rawTs > 0) {
      sec = rawTs > 1_000_000_000_000 ? Math.floor(rawTs / 1000) : Math.floor(rawTs);
    } else if (typeof rawTs === "string") {
      const trimmed = rawTs.trim();
      if (/^\d+$/.test(trimmed)) {
        const parsed = Number(trimmed);
        if (Number.isFinite(parsed) && parsed > 0) {
          sec = parsed > 1_000_000_000_000 ? Math.floor(parsed / 1000) : Math.floor(parsed);
        }
      } else {
        const ms = Date.parse(trimmed);
        if (Number.isFinite(ms) && ms > 0) {
          sec = Math.floor(ms / 1000);
        }
      }
    }
    if (sec !== null && sec > 0) {
      timestamps.add(sec);
    }
  }
  return Array.from(timestamps).sort((a, b) => a - b);
}

export interface SolanaRwaMarketItem {
  mint: string;
  coinId: string;
  symbol: string;
  name: string;
  rwaId: string;
  rwaSymbol: string;
  rwaName: string;
  assetType: string | null;
  issuerName: string;
  priceUsd: number | null;
  priceChange24hPct: number | null;
}

export interface SolanaRwaMarketsPayload {
  updatedAt: string;
  cached: boolean;
  count: number;
  items: SolanaRwaMarketItem[];
  attribution: AttributionLink;
}

const SOLANA_RWA_MARKETS_KV_KEY = "rwa:solana:markets:v1";
const SOLANA_RWA_MARKETS_TTL_SECONDS = 300;
const PRIORITY_RWA_ORDER = Array.from(PRIORITY_RWA_SYMBOLS);

function rwaPriorityRank(entry: RwaWhitelistEntry): number {
  const sym = entry.symbol.trim().toLowerCase();
  const rwaSym = entry.rwaSymbol.trim().toLowerCase();
  const symIdx = PRIORITY_RWA_ORDER.indexOf(sym);
  if (symIdx >= 0) return symIdx;
  const rwaIdx = PRIORITY_RWA_ORDER.indexOf(rwaSym);
  if (rwaIdx >= 0) return rwaIdx;
  return PRIORITY_RWA_ORDER.length + 1000;
}

export async function fetchSolanaRwaMarkets(
  env: Env,
): Promise<SolanaRwaMarketsPayload> {
  try {
    const cached = await env.SOLVELT_KV?.get<SolanaRwaMarketsPayload>(
      SOLANA_RWA_MARKETS_KV_KEY,
      "json",
    );
    if (cached && Array.isArray(cached.items)) {
      return { ...cached, cached: true };
    }
  } catch {
    // Cache read error should never fail live RWA markets loading.
  }

  const snapshot = await getRwaWhitelist(env);
  const candidates = Object.values(snapshot.byMint).sort((a, b) => {
    const rankDiff = rwaPriorityRank(a) - rwaPriorityRank(b);
    if (rankDiff !== 0) return rankDiff;
    return a.symbol.localeCompare(b.symbol);
  });

  const selected = candidates.slice(0, 24);
  const coinIds = Array.from(
    new Set(selected.map((item) => item.coinId.trim()).filter(Boolean)),
  );

  let priceMap: Record<
    string,
    { usd?: number; usd_24h_change?: number } | undefined
  > = {};
  let pricesLoaded = coinIds.length === 0;

  if (coinIds.length > 0) {
    try {
      priceMap = await fetchCgJson<
        Record<string, { usd?: number; usd_24h_change?: number } | undefined>
      >(
        env,
        `/simple/price?ids=${encodeURIComponent(coinIds.join(","))}&vs_currencies=usd&include_24hr_change=true`,
      );
      pricesLoaded = true;
    } catch {
      priceMap = {};
      pricesLoaded = false;
    }
  }

  const items: SolanaRwaMarketItem[] = selected.map((entry) => {
    const quote = entry.coinId ? priceMap[entry.coinId] : undefined;
    const rawPrice = quote?.usd;
    const rawChange = quote?.usd_24h_change;
    return {
      mint: entry.mint,
      coinId: entry.coinId,
      symbol: entry.symbol,
      name: entry.name,
      rwaId: entry.rwaId,
      rwaSymbol: entry.rwaSymbol,
      rwaName: entry.rwaName,
      assetType: entry.assetType ?? null,
      issuerName: entry.issuerName,
      priceUsd:
        typeof rawPrice === "number" && Number.isFinite(rawPrice) && rawPrice > 0
          ? rawPrice
          : null,
      priceChange24hPct:
        typeof rawChange === "number" && Number.isFinite(rawChange)
          ? Number(rawChange.toFixed(2))
          : null,
    };
  });

  const payload: SolanaRwaMarketsPayload = {
    updatedAt: new Date().toISOString(),
    cached: false,
    count: items.length,
    items,
    attribution: ATTRIBUTION.coingecko,
  };

  if (pricesLoaded && items.length > 0) {
    try {
      await env.SOLVELT_KV?.put(
        SOLANA_RWA_MARKETS_KV_KEY,
        JSON.stringify(payload),
        { expirationTtl: SOLANA_RWA_MARKETS_TTL_SECONDS },
      );
    } catch {
      // Non-fatal if KV write fails.
    }
  }

  return payload;
}

export interface TokenSearchResultItem {
  mint: string;
  symbol: string;
  name: string;
  priceUsd: string | null;
  reserveUsd: string | null;
  imageUrl: string | null;
  isVerifiedRwa: boolean;
  issuerName: string | null;
}

interface RawSearchPoolsResponse {
  data?: Array<{
    id?: string;
    type?: string;
    attributes?: {
      name?: string;
      address?: string;
      base_token_price_usd?: string | null;
      reserve_in_usd?: string | null;
    };
    relationships?: {
      base_token?: {
        data?: {
          id?: string;
          type?: string;
        };
      };
    };
  }>;
  included?: Array<{
    id?: string;
    type?: string;
    attributes?: {
      address?: string;
      name?: string;
      symbol?: string;
      image_url?: string | null;
    };
  }>;
}

const TOKEN_SEARCH_TTL_SECONDS = 60;

/**
 * Searches Solana pools on CoinGecko/GeckoTerminal (strict `network=solana`, never `checks=no_honeypot`)
 * and deduplicates base tokens by Solana mint, keeping the highest-liquidity pool price/reserve.
 */
export async function searchSolanaTokens(
  env: Env,
  query: string,
): Promise<TokenSearchResultItem[]> {
  const trimmed = query.trim();
  const cacheKey = `token-search:solana:v1:${trimmed.toLowerCase()}`;

  try {
    const cached = await env.SOLVELT_KV?.get<TokenSearchResultItem[]>(cacheKey, "json");
    if (Array.isArray(cached)) {
      return cached;
    }
  } catch {
    // Fall through to live search.
  }

  // IMPORTANT: Strictly `network=solana` — never mix EVM networks and never pass `checks=no_honeypot`.
  const res = await fetchCgJson<RawSearchPoolsResponse>(
    env,
    `/onchain/search/pools?query=${encodeURIComponent(trimmed)}&network=solana`,
  );

  let rwaSnapshot: RwaWhitelistSnapshot | null = null;
  try {
    rwaSnapshot = await env.SOLVELT_KV?.get<RwaWhitelistSnapshot>(RWA_KV_KEY, "json");
  } catch {
    rwaSnapshot = null;
  }

  const includedTokens = new Map<
    string,
    { address?: string; name?: string; symbol?: string; image_url?: string | null }
  >();
  for (const item of res.included ?? []) {
    if (item.type !== "token" && !item.attributes?.address) continue;
    if (item.id) {
      includedTokens.set(item.id, item.attributes ?? {});
    }
    if (item.attributes?.address) {
      includedTokens.set(`solana_${item.attributes.address}`, item.attributes);
    }
  }

  const byMint = new Map<string, { item: TokenSearchResultItem; reserveNum: number }>();

  for (const pool of res.data ?? []) {
    const baseId = pool.relationships?.base_token?.data?.id?.trim() ?? "";
    const inc = baseId ? includedTokens.get(baseId) : undefined;
    const rawMint =
      inc?.address?.trim() || (baseId.startsWith("solana_") ? baseId.slice("solana_".length) : "");
    if (!rawMint || !isValidBase58Address(rawMint)) continue;

    const reserveUsd = pool.attributes?.reserve_in_usd ?? null;
    const reserveNum =
      reserveUsd !== null && Number.isFinite(Number(reserveUsd)) ? Number(reserveUsd) : 0;

    const existing = byMint.get(rawMint);
    if (existing && existing.reserveNum >= reserveNum) {
      continue;
    }

    const poolBaseName = pool.attributes?.name?.split("/")[0]?.trim() ?? "";
    const symbol = inc?.symbol?.trim() || poolBaseName || rawMint.slice(0, 6);
    const name = inc?.name?.trim() || symbol;
    const priceUsd = pool.attributes?.base_token_price_usd ?? null;
    const imageUrl = inc?.image_url ?? null;

    const regulated = getRegulatedStablecoinIssuer(rawMint);
    const rwaEntry =
      rwaSnapshot?.byMint && Object.prototype.hasOwnProperty.call(rwaSnapshot.byMint, rawMint)
        ? rwaSnapshot.byMint[rawMint]
        : null;

    const isVerifiedRwa = regulated !== null || rwaEntry !== null;
    const issuerName = regulated?.issuerName ?? rwaEntry?.issuerName ?? null;

    byMint.set(rawMint, {
      reserveNum,
      item: {
        mint: rawMint,
        symbol,
        name,
        priceUsd,
        reserveUsd,
        imageUrl,
        isVerifiedRwa,
        issuerName,
      },
    });
  }

  const results = Array.from(byMint.values())
    .sort((a, b) => b.reserveNum - a.reserveNum)
    .slice(0, 20)
    .map((entry) => entry.item);

  try {
    await env.SOLVELT_KV?.put(cacheKey, JSON.stringify(results), {
      expirationTtl: TOKEN_SEARCH_TTL_SECONDS,
    });
  } catch {
    // Non-fatal.
  }

  return results;
}

