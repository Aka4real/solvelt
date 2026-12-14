# SolVelt

**100% native Solana Mobile Kotlin super-app delivering verified local-fiat-to-USDC merchant settlement, zero-false-positive RWA token forensics, and a Jetpack Glance portfolio widget backed by a zero-key Cloudflare Worker proxy.**

> **Release APK (v1.0.0):** [`solvelt-v1.0.0-release.apk`](https://github.com/Aka4real/solvelt/releases/download/v1.0.0/solvelt-v1.0.0-release.apk) *(Signed R8 release APK — certificate SHA-256 `5A:F3:F6:4D:...` verified against live `assetlinks.json`)*  
> **Live Proxy Endpoint:** `https://solvelt-proxy.oxakalabs.workers.dev` · [`/.well-known/assetlinks.json`](https://solvelt-proxy.oxakalabs.workers.dev/.well-known/assetlinks.json) · [`/healthz`](https://solvelt-proxy.oxakalabs.workers.dev/healthz)  
> **Judges Quick-Start:** See [`JUDGES.md`](JUDGES.md) for the 60-second Fake Wallet emulator walkthrough.

---

## Why SolVelt Wins Track 5 ("Verified Settlement + RWA Trust")

Most mobile crypto POS prototypes broadcast an **SPL Memo attestation** without verifying whether value actually reached the merchant, and standard token scanners blindly flag regulated tokenized equities (`NVDAx`, `AAPLx`, `TSLAx`) as rugs because issuers retain Mint and Freeze Authorities for compliance. SolVelt solves both end-to-end:

1. **Real On-Chain Settlement + `CONFIRMED → PAID` Verification (TapSettle):**
   - Instead of memo-only receipts, TapSettle settles actual SPL USDC (`USDC_DIRECT`), live-priced Devnet SOL (`SOL_DIRECT_DEVNET`), or any liquid Mainnet SPL token routed through **Jupiter Swap V2 (`GET /swap/v2/order` `ExactIn` + `receiver=<merchantPubkey>` + automatic one-shot `otherAmountThreshold` top-up re-quote)** and `/swap/v2/execute`.
   - Every checkout enforces a strict on-chain payment state machine (`CREATED → QUOTED → SIGNED → SUBMITTED → CONFIRMED → PAID`), verifying `meta.err === null` AND exact **post-minus-pre USDC token balance delta ≥ invoice target** for the merchant account via `/v1/pos/verify-receipt` before marking any bill `PAID`.
   - Cluster-aware USDC mint switching is strict: Mainnet (`EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v`) vs. Devnet (`4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU`).
2. **Zero-False-Positive RWA-Aware Token X-Ray (LensRug):**
   - Maintains a **6-hour KV-cached Solana RWA issuer whitelist** built from CoinGecko `/rwas/list` + `/rwas/{id}?tokens=true`.
   - Regulated RWAs receive a `VERIFIED_RWA` badge with the verified issuer name and a plain-English Mint/Freeze Authority explainer instead of being mislabeled `DANGER`, while speculative/illiquid tokens show evidence-backed pillars (`gt_score`, liquidity, authorities, 24h `unique_traders`, anomalous trade share, top-10 holder concentration) plus slippage-capped (100 bps) Quick Buy.
3. **Zero API Keys in Android + Zero WebViews:**
   - Every CoinGecko, GeckoTerminal, Jupiter V2, `.skr`, SGT, and paid Solana RPC call runs strictly behind [`proxy/`](proxy/). The APK only embeds `BuildConfig.SOLVELT_PROXY_URL` and renders UI 100% natively in Jetpack Compose (Material 3 Expressive) and Jetpack Glance `1.2.0`.

---

## Architecture Overview

| Module | Path | Responsibility |
| :--- | :--- | :--- |
| **Cloudflare Worker Proxy** | [`proxy/`](proxy/) | Hono + Workers KV (`SOLVELT_KV`) + `@solana/kit` + `@solana-mobile/skr-domain` + `@solana-mobile/skr-genesis-token`. Holds all upstream keys, builds unsigned Devnet/Mainnet direct transfers, wraps Jupiter V2 orders, verifies on-chain balance deltas, and serves Digital Asset Links (`/.well-known/assetlinks.json` + `/icon.png`). |
| **TapSettle** | [`android/app/src/main/java/com/solvelt/app/feature/tapsettle/`](android/app/src/main/java/com/solvelt/app/feature/tapsettle/) | Merchant local-fiat POS (`NGN`, `USD`, `EUR`, `GBP`, `PHP`, `MYR`) with **Number Keypad \| Quick-Tap Menu** persistent item catalog, Tip (`0/+5/+10/+15%`) & Split (`1×/÷2/÷3/÷4`) math, 48dp haptic keypad, offline **Counter Soundbox** (default ON, speaks fiat + USDC strictly after confirmed on-chain `PAID` delta), ZXing Solana Pay QR (`SOLVELT POS TERMINAL`), single-device **Simulate Tap Checkout**, conditional HCE NFC (`android:required="false"`), Buyer liquid-token picker, transparent quote review, Seeker Connect signing, on-chain receipt celebration, **Shift-Close Treasury Auto-Sweep** (`Sweep Shift` / `Sweep RWA` via Jupiter V2 + Devnet USDC Vault fallback), **Persistent Verified Receipts Ledger**, **Accountant CSV Shift Export**, and shareable **1080×1350 PNG Receipt Cards** (via `FileProvider`). |
| **LensRug** | [`android/app/src/main/java/com/solvelt/app/feature/lensrug/`](android/app/src/main/java/com/solvelt/app/feature/lensrug/) | Pure-Compose `CameraXViewfinder` + ML Kit Barcode & Text OCR scanner, Android Share Sheet (`ACTION_SEND` for text/URLs & images), **Live Verified Solana RWAs** discovery strip, shimmer skeletons, verdict-tinted `ConvictionCard` with **Animated 240° Risk Arc Gauge**, **Interactive Native Compose Forensic OHLCV Chart** (`24H`/`7D` + `Candles`/`Area` toggles, haptic touch-scrubbing OHLCV/Vol HUD, volume bars, and wash-trade anomaly diamond markers), **Top-10 Holder Concentration Bar**, RWA authority explainer, tactile haptics, and 100 bps-capped Jupiter V2 Quick Buy. |
| **Pulse & Glance Widget** | [`android/app/src/main/java/com/solvelt/app/feature/pulse/`](android/app/src/main/java/com/solvelt/app/feature/pulse/) | Portfolio USD balance, **Portfolio Allocation Bar**, clickable **Holdings Breakdown** launching LensRug, realized & unrealized PnL, `.skr` handle, read-only Seeker Genesis Token check, **Live Solana Tokenized Stocks & RWAs** table, Top Crypto & Top RWA movers, `/insights` catalyst, DataStore cache, WorkManager 15m sync, and enhanced 4×2 Jetpack Glance `1.2.0` widget (`▲`/`▼` deltas, `Updated HH:mm`, `solvelt://rebalance?mint=...`). |

---

## How CoinGecko API is Used

All CoinGecko and GeckoTerminal requests execute server-side in [`proxy/src/services/coingecko.ts`](proxy/src/services/coingecko.ts) with strict `networks=solana` separation (never mixing EVM networks), zero `checks=no_honeypot` flags on Solana, explicit `balance_raw / 10^decimals` fallback when `balance` is null, and visible hyperlinked UTM attribution (`?utm_source=solvelt&utm_medium=referral`) on every screen and widget:

| SolVelt Feature | Proxy Route | Upstream CoinGecko / GeckoTerminal Endpoint(s) | KV Cache TTL | Compliance & Safety Rules |
| :--- | :--- | :--- | :--- | :--- |
| **Merchant POS FX (`NGN`, `USD`, `EUR`, `GBP`, `PHP`, `MYR`)** | `GET /v1/fiat/rates` | `/simple/price?ids=usd-coin,solana&vs_currencies=...` | `60s` | Live spot rates only (zero hardcoded fallback prices); `Price data by CoinGecko` chip placed below FX readout. |
| **Buyer Liquid Tokens (Mainnet & Devnet Pricing)** | `GET /v1/pos/liquid-tokens` | `/onchain/wallets/{addr}/balances?networks=solana&reserve_in_usd_min=10000&sort=value_usd_desc` + `/onchain/simple/networks/solana/token_price/{mints}?include_total_reserve_in_usd=true` | `30s` | Strict `networks=solana` parameter; null `balance` falls back to `balance_raw / 10^decimals`; Devnet SOL & Devnet USDC priced from live `/simple/price` USD rates. |
| **RWA Whitelist, Markets & Treasury Sweep Assets** | `GET /v1/rwas/solana` + `/xray`, `/pulse`, `/healthz` | `/rwas/list` + `/rwas/{id}?tokens=true` + `/simple/price?ids=...&vs_currencies=usd&include_24hr_change=true` | `6h` whitelist / `300s` markets | Maps Solana tokenized stock/ETF/commodity mints (`NVDAx`, `AAPLx`, `TSLAx`, `SPYx`, `XAUT`, etc.) to `issuer_details.name` with live USD prices & 24h changes; feeds TapSettle **Shift-Close Treasury Auto-Sweep**. |
| **Token Forensic X-Ray + Interactive 24H/7D OHLCV** | `GET /v1/token/{mint}/xray` | Parallel: `/onchain/networks/solana/tokens/{mint}/info`, `/tokens/{mint}?include=top_pools`, `/tokens/{mint}/top_holders?holders=20`, `/tokens/{mint}/trades?include_anomalous=true&per_page=100`, + `/pools/{topPool}/ohlcv/hour?aggregate=1&limit=24` & `?aggregate=4&limit=42&currency=usd&token={mint}` | `60s` | Never passes `checks=no_honeypot`; passes `&token=<mint>` on OHLCV for accurate base orientation; overlays `anomalousTimestampsSec` markers on the native Compose candlestick/area chart; checks RWA whitelist before penalizing `mint_authority` / `freeze_authority`; displays `On-chain data provided by GeckoTerminal` chip and risk disclaimer. |
| **Pulse Portfolio, Movers & Catalyst** | `GET /v1/wallet/{addr}/pulse` | `/onchain/wallets/{addr}/balances?networks=solana`, `/onchain/wallets/{addr}/pnl?networks=solana`, `/rwas/markets?per_page=20`, `/insights?per_page=10` | `300s` | Surfaces Total USD, Portfolio Allocation Bar, interactive Holdings Breakdown, realized & unrealized PnL, Top Crypto Mover, Top RWA Mover resolved to Solana mint, 1-line catalyst, and `Data by CoinGecko` UTM link in app & Glance widget. |

---

## How Solana Mobile is Used

- **Seeker Connect (`com.solanamobile:seeker-connect:0.2.0` & `seeker-connect-compose:0.2.0`):** Pure-Kotlin MWA session management inside [`SolVeltWalletManager.kt`](android/app/src/main/java/com/solvelt/app/core/wallet/SolVeltWalletManager.kt) with isolated authorization caches per cluster (`DEVNET` vs `MAINNET`) so Devnet authorizations are never replayed on Mainnet.
- **Digital Asset Links, Custom Adaptive Icon & Verified Identity:** Proxy serves `GET /.well-known/assetlinks.json` (populated with both Debug and Release SHA-256 certificate fingerprints for `com.solvelt.app`) and `GET /icon.png`, paired with SolVelt's custom obsidian-to-indigo adaptive launcher icon + Android 13+ monochrome icon.
- **Seeker OS Quick-Launch Surfaces (`TileService` & Static Launcher Shortcuts):** Two Android Quick Settings tiles ([`TapSettlePosTileService`](android/app/src/main/java/com/solvelt/app/core/system/SolVeltQuickTiles.kt) → `solvelt://pos`, `LensRugXrayTileService` → `solvelt://xray` with 1-tap Settings pinning via `StatusBarManager.requestAddTileService`) plus four static launcher shortcuts (`Charge POS`, `Scan & Pay`, `Token X-Ray`, `Pulse Hub`).
- **`signTransactions` + App/Proxy Broadcast:** Never uses `signAndSendTransactions`. All SPL USDC direct transfers, Devnet SOL fallback transfers, Devnet Treasury Vault transfers, and Jupiter V2 swaps sign via `signTransactions` and submit through `/v1/pos/execute` so the app always retains the signature before submission and avoids duplicate-payment ambiguity.
- **`.skr` Domains (`@solana-mobile/skr-domain`):** Resolves `.skr` merchant handles cleanly on Solana Mainnet RPC in `POST /v1/pos/quote` (`10m` KV cache) and displays reverse-resolved primary `.skr` names in Pulse Hub & the Glance widget.
- **Read-Only Seeker Genesis Token (`@solana-mobile/skr-genesis-token`):** `GET /v1/identity/check-sgt?wallet={addr}` invokes `getSeekerGenesisTokens` read-only with zero KV claim locks and zero faked verification.
- **Native Android Mobile UX:**
  - `CameraX` (`androidx.camera:camera-compose:1.7.0`) + ML Kit (`barcode-scanning`, `text-recognition`) for live QR/OCR scanning, plus ZXing for Solana Pay QR generation & scanning.
  - Offline Android `TextToSpeech` + `ToneGenerator` **Counter Soundbox** speaking confirmed settlement amounts strictly post-verification, plus Android Share Sheet (`ACTION_SEND` text/image), `FileProvider`-backed **1080×1350 PNG Receipt Cards**, and **RFC-4180 CSV Shift Ledgers**.
  - Conditional HCE NFC (`SolVeltHceService` + `NdefInvoiceStore` with `android:required="false"`) guarded by `NfcAdapter.getDefaultAdapter(context) != null`.
  - **Jetpack Glance `1.2.0`** (`PulseGlanceWidget`, `PulseGlanceReceiver`, `PulseSyncWorker` with WorkManager 15m sync + DataStore state) launching `solvelt://rebalance?mint=<mint>` directly into LensRug Quick Buy.

---

## Clean Build Instructions (from `.env.example`)

### 1. Cloudflare Worker Proxy (`proxy/`)

```bash
cd proxy
npm install

# Copy the root template and populate local dev secrets in proxy/.dev.vars (git-ignored):
cp ../.env.example .dev.vars
# Required variables: COINGECKO_API_KEY, JUPITER_API_KEY, SOLANA_MAINNET_RPC_URL,
# SOLANA_DEVNET_RPC_URL, ANDROID_DEBUG_SHA256, ANDROID_RELEASE_SHA256

# Run unit tests (16 Vitest specs):
npm test

# Provision KV / secrets and deploy to Cloudflare Workers:
npx wrangler kv namespace create SOLVELT_KV   # ensure binding ID matches proxy/wrangler.jsonc
npx wrangler secret put COINGECKO_API_KEY
npx wrangler secret put JUPITER_API_KEY
npx wrangler secret put SOLANA_MAINNET_RPC_URL
npx wrangler secret put SOLANA_DEVNET_RPC_URL
npx wrangler secret put ANDROID_DEBUG_SHA256
npx wrangler secret put ANDROID_RELEASE_SHA256
npx wrangler deploy
```

### 2. Android App (`android/`)

```bash
cd android

# Run all JVM unit tests (no keystore required):
./gradlew :app:testDebugUnitTest

# Build debug APK (uses public BuildConfig.SOLVELT_PROXY_URL; optional override via -PSOLVELT_PROXY_URL=...):
./gradlew :app:assembleDebug
```

#### Signed Minified Release APK (`isMinifyEnabled = true`)

Release signing credentials (`SOLVELT_STORE_FILE`, `SOLVELT_STORE_PASSWORD`, `SOLVELT_KEY_ALIAS`, `SOLVELT_KEY_PASSWORD`) are read strictly from Gradle properties (`~/.gradle/gradle.properties`) or environment variables — never from `.env` or Git (see [`.env.example`](.env.example)):

```bash
export SOLVELT_STORE_FILE=/absolute/path/to/solvelt-release.jks
export SOLVELT_KEY_ALIAS=solvelt
export SOLVELT_STORE_PASSWORD="<keystore-password>"
export SOLVELT_KEY_PASSWORD="<key-password>"

cd android
./gradlew :app:assembleRelease
# Output: android/app/build/outputs/apk/release/app-release.apk
```
