import { ATTRIBUTION, redactErrorMessage } from "../constants.js";
import type { Env, RwaWhitelistEntry, RwaWhitelistSnapshot } from "../types.js";

const PRO_BASE = "https://pro-api.coingecko.com/api/v3";
const DEMO_BASE = "https://api.coingecko.com/api/v3";
const GECKOTERMINAL_BASE = "https://api.geckoterminal.com/api/v2";

const KV_FIAT_KEY = "fiat:rates:v1";
const KV_RWA_KEY = "rwa:solana-whitelist:v1";
const FIAT_TTL_SECONDS = 60;
const RWA_TTL_SECONDS = 6 * 60 * 60;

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
  // Keyless fallback: onchain endpoints use GeckoTerminal directly without `/onchain`.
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
  baseCurrencies: ["usd-coin", "solana"];
  vsCurrencies: ["ngn", "usd", "eur", "gbp"];
  rates: {
    usdc: Record<string, number | undefined>;
    sol: Record<string, number | undefined>;
  };
  cached: boolean;
  fetchedAt: string;
  attribution: typeof ATTRIBUTION.coingecko;
}

export async function fetchFiatRates(env: Env): Promise<FiatRatesPayload> {
  try {
    const cached = await env.SOLVELT_KV?.get<FiatRatesPayload>(KV_FIAT_KEY, "json");
    if (cached) {
      return { ...cached, cached: true };
    }
  } catch {
    // Cache read error should never fail live rate fetching.
  }

  const raw = await fetchCgJson<Record<string, Record<string, number | undefined>>>(
    env,
    "/simple/price?ids=usd-coin,solana&vs_currencies=ngn,usd,eur,gbp&include_24hr_change=true&include_last_updated_at=true",
  );

  const payload: FiatRatesPayload = {
    baseCurrencies: ["usd-coin", "solana"],
    vsCurrencies: ["ngn", "usd", "eur", "gbp"],
    rates: {
      usdc: raw["usd-coin"] ?? {},
      sol: raw["solana"] ?? {},
    },
    cached: false,
    fetchedAt: new Date().toISOString(),
    attribution: ATTRIBUTION.coingecko,
  };

  try {
    await env.SOLVELT_KV?.put(KV_FIAT_KEY, JSON.stringify(payload), {
      expirationTtl: FIAT_TTL_SECONDS,
    });
  } catch {
    // Non-fatal if KV is unavailable.
  }

  return payload;
}

interface IssuerListItem {
  id: string;
  name: string;
}

interface IssuerDetailResponse {
  id: string;
  name: string;
  tokens?: Array<{
    id: string;
    symbol?: string;
    name?: string;
    platforms?: Record<string, string>;
  }>;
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
  const sym = entry.symbol.toLowerCase();
  if (!snapshot.bySymbol[sym]) {
    snapshot.bySymbol[sym] = [];
  }
  if (!snapshot.bySymbol[sym].some((e) => e.mint === entry.mint)) {
    snapshot.bySymbol[sym].push(entry);
  }
}

export async function getRwaWhitelist(env: Env): Promise<RwaWhitelistSnapshot> {
  try {
    const cached = await env.SOLVELT_KV?.get<RwaWhitelistSnapshot>(KV_RWA_KEY, "json");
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

  const issuers = await fetchCgJson<IssuerListItem[]>(env, "/rwas/issuers/list");
  const list = Array.isArray(issuers) ? issuers.slice(0, 50) : [];

  // Bounded concurrency (5) across issuer lookups so we don't burst upstream rate limits.
  const BATCH_SIZE = 5;
  for (let i = 0; i < list.length; i += BATCH_SIZE) {
    const batch = list.slice(i, i + BATCH_SIZE);
    const details = await Promise.allSettled(
      batch.map((issuer) =>
        fetchCgJson<IssuerDetailResponse>(env, `/rwas/issuers/${encodeURIComponent(issuer.id)}`),
      ),
    );
    for (let j = 0; j < details.length; j++) {
      const result = details[j];
      if (result.status !== "fulfilled" || !result.value) continue;
      const issuerMeta = batch[j];
      const issuerDetail = result.value;
      for (const tok of issuerDetail.tokens ?? []) {
        const solanaMint = tok.platforms?.solana?.trim();
        if (!solanaMint) continue;
        addEntryToSnapshot(snapshot, {
          mint: solanaMint,
          coinId: tok.id,
          symbol: tok.symbol ?? "",
          name: tok.name ?? tok.id,
          issuerId: issuerDetail.id || issuerMeta.id,
          issuerName: issuerDetail.name || issuerMeta.name,
        });
      }
    }
  }

  try {
    await env.SOLVELT_KV?.put(KV_RWA_KEY, JSON.stringify(snapshot), {
      expirationTtl: RWA_TTL_SECONDS,
    });
  } catch {
    // Non-fatal if KV write fails.
  }

  return snapshot;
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
    return null;
  }

  if (snapshot.byMint[mint]) {
    return snapshot.byMint[mint];
  }

  if (coinId) {
    const byCoinId = Object.values(snapshot.byMint).find((e) => e.coinId === coinId);
    if (byCoinId) return byCoinId;
  }

  // Fallback: verify directly via `/rwas/list` + `/rwas/{id}` if symbol matches an RWA asset.
  const sym = symbol?.trim().toLowerCase();
  if (!sym) return null;

  try {
    const rwaList = await fetchCgJson<RwaListItem[]>(env, "/rwas/list");
    const candidate = Array.isArray(rwaList)
      ? rwaList.find((item) => item.symbol?.toLowerCase() === sym)
      : undefined;
    if (!candidate) return null;

    const detail = await fetchCgJson<RwaDetailResponse>(
      env,
      `/rwas/${encodeURIComponent(candidate.id)}`,
    );
    const matched = detail.tokens?.find(
      (t) =>
        t.platforms?.solana?.trim() === mint ||
        (coinId && t.id === coinId),
    );
    if (!matched) return null;

    return {
      mint,
      coinId: matched.id,
      symbol: matched.symbol ?? detail.symbol ?? symbol ?? "",
      name: matched.name ?? detail.name ?? candidate.name,
      issuerId: matched.issuer_details?.id ?? "verified-rwa",
      issuerName: matched.issuer_details?.name ?? "Verified RWA Issuer",
      assetType: detail.asset_type ?? candidate.asset_type,
      rwaId: detail.id,
    };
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
    attributes?: Record<string, unknown>;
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

export interface TokenXrayRawInputs {
  tokenData: OnchainTokenResponse | null;
  tokenInfo: OnchainTokenInfoResponse | null;
  topHolders: OnchainTopHoldersResponse | null;
  tokenDataError?: { status: number; message: string };
}

export async function fetchTokenXrayInputs(env: Env, mint: string): Promise<TokenXrayRawInputs> {
  const encodedMint = encodeURIComponent(mint);
  // IMPORTANT: Never pass `checks=no_honeypot` for Solana!
  const [tokenDataRes, tokenInfoRes, topHoldersRes] = await Promise.allSettled([
    fetchCgJson<OnchainTokenResponse>(
      env,
      `/onchain/networks/solana/tokens/${encodedMint}?include=top_pools`,
    ),
    fetchCgJson<OnchainTokenInfoResponse>(
      env,
      `/onchain/networks/solana/tokens/${encodedMint}/info`,
    ),
    fetchCgJson<OnchainTopHoldersResponse>(
      env,
      `/onchain/networks/solana/tokens/${encodedMint}/top_holders`,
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
    tokenData,
    tokenInfo: tokenInfoRes.status === "fulfilled" ? tokenInfoRes.value : null,
    topHolders: topHoldersRes.status === "fulfilled" ? topHoldersRes.value : null,
    tokenDataError,
  };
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
  balance?: string | null;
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
    const decimals = typeof item.decimals === "number" ? item.decimals : 0;
    return {
      network: "solana",
      mint: item.address ?? "",
      tokenType: item.token_type ?? "spl",
      name: item.name ?? "",
      symbol: item.symbol ?? "",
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
