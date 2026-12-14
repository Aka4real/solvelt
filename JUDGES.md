# Judges 60-Second Test Script (Solana Mobile Fake Wallet)

Test the complete SolVelt loop on an Android emulator in **60 seconds** using Solana Mobile's Fake Wallet on **Devnet Sandbox** — zero Mainnet funds or physical NFC hardware required.

---

## 0:00 – 0:10 · Boot Emulator, Install Fake Wallet & SolVelt Release APK

```bash
# 1. Verify Android SDK + emulator health
npx solana-mobile@latest doctor

# 2. Create & boot a tuned Pixel 9 emulator (skip if already running)
npx solana-mobile@latest emu create solvelt_emu --device pixel_9 --start --tune

# 3. Install Solana Mobile Fake Wallet & SolVelt Release APK
npx solana-mobile@latest device install fakewallet
adb install -r solvelt-v1.0.0-release.apk
# Or from a local source build:
# adb install -r android/app/build/outputs/apk/release/app-release.apk
```

> **Quick Devnet Funding Tip:** Open **Fake Wallet** once on the emulator to confirm its Devnet address and trigger its built-in **Airdrop 1 SOL** button (or run `solana airdrop 1 <FAKE_WALLET_PUBKEY> --url devnet`). SolVelt's Devnet Sandbox automatically prices **Devnet SOL** via live CoinGecko SOL/USD rates if your wallet has no Devnet USDC yet.

---

## 0:10 – 0:20 · Connect with Seeker (MWA Chooser)

1. Open **SolVelt** — confirm the top cluster pill defaults to **Devnet Sandbox**.
2. Tap **Connect with Seeker** inside the top wallet card.
3. Choose **Fake Wallet** in the Mobile Wallet Adapter (MWA) chooser and tap **Authorize**.
4. Verify the top button switches to **`Connected · <addr>`**.

---

## 0:20 – 0:40 · TapSettle: `₦25,000` Devnet Checkout → Simulate Tap → On-Chain `PAID` Receipt

1. Stay on the **TapSettle** tab (**Merchant** mode selected by default).
2. Confirm **`NGN`** is selected, tap **`₦25,000`** (optionally test **Tip `+10%`** / **Split `÷2`** chips and the 44dp haptic numeric keypad).
   - Verify the live CoinGecko conversion readout (`≈ $18.xx USDC`) updates immediately and shows the clickable **`Price data by CoinGecko`** chip below it.
3. Under **Receive USDC at**, expand `Change ▾` and select **`Test Merchant`** (uses a distinct Devnet receiving address so post-minus-pre balance delta increases cleanly on a single-device emulator demo).
4. Tap **Charge ₦25,000** (`Create Invoice`).
   - Verify invoice status **`CREATED`**, the **`SOLVELT POS TERMINAL`** header, and ZXing **Solana Pay QR code** encoding `spl-token=4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU` (Devnet USDC mint) and `memo=<invoiceId>`.
5. Tap **`Simulate Tap Checkout`**.
   - SolVelt hands the exact invoice payload directly into **Buyer** mode.
6. Under Buyer payment tokens, pick **`SOL (Devnet)`** (or **`USDC (Devnet)`** if funded) and review the transparent quote card:
   - Status **`QUOTED`**, fiat bill + target USDC, exact buyer pay amount, **Guaranteed Minimum Merchant Receipt**, and router badge (`SOL_DIRECT_DEVNET` / `USDC_DIRECT`).
7. Tap **`Sign & Pay`** and approve the transaction inside **Fake Wallet**.
8. Watch the payment state machine advance **`SIGNED → SUBMITTED → CONFIRMED → PAID`** cleanly via `/v1/pos/verify-receipt`:
   - Confirm the **`VerifiedPaidCelebration`** particle animation, exact confirmed balance delta received by the merchant, **`Share Verified Receipt PNG`** (1080×1350 card with Explorer QR), clickable **Solana Explorer (Devnet)** link, and persistent entry inside the **Verified Receipts Ledger** with today's sales summary.

---

## 0:40 – 0:50 · LensRug: Live Solana RWAs, `NVDAx` Sparkline & High-Risk Token (`GTAVI`)

1. Switch to the **LensRug** bottom navigation tab.
2. Browse the **Live Verified Solana RWAs** horizontal discovery strip (powered by `GET /v1/rwas/solana`), or tap **`NVDAx · Verified RWA`** (`Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh`).
   - Confirm **`VERIFIED RWA`** verdict pill + **Animated 240° Risk Arc Gauge** + tactile haptic pulse.
   - Confirm **`Verified RWA Issuer: xStocks`** badge, plain-English **Authority Explainer**, live **24h Top Pool OHLCV Sparkline** (`▲`/`▼` % change), and segmented **Top-10 Holder Concentration Bar**.
   - Scroll inside the card to inspect the 100 bps slippage-capped **Quick Buy via Jupiter V2** preview (`GET /v1/token/{mint}/xray` + `POST /v1/swap/quote`) and the **`On-chain data provided by GeckoTerminal`** chip underneath.
3. Next, tap **`GTAVI · High Risk`** (`5qPbSaTb4FQCT7dMyRUW2K3PRsN1XRxoRGz2sRCHGvq9`).
   - Confirm **`DANGER`** verdict, high-risk indicators (low pool liquidity, holder concentration bar, low GT score), and explicit disclaimer (*"Live on-chain risk indicators — verify before trading"*).
4. *(Optional)* Share any Pump.fun / DexScreener / GeckoTerminal URL or token screenshot via Android **Share Sheet → SolVelt** to verify `ACTION_SEND` OCR/URL extraction opens LensRug directly.

---

## 0:50 – 1:00 · Pulse Hub & Pin `SolVelt Pulse` Glance Widget

1. Switch to the **Pulse** bottom navigation tab.
   - Confirm primary `.skr` handle (or shortened pubkey), honest **read-only Seeker Genesis Token (`SGT`)** check status, Mainnet portfolio USD balance, **Portfolio Allocation Bar**, clickable **Holdings Breakdown**, Realized & Unrealized PnL cards (or crisp empty-wallet notice if fresh Devnet key), **Live Solana Tokenized Stocks & RWAs** table, **Top Crypto Mover**, **Top RWA / Stock Mover**, 1-line CoinGecko **`/insights`** catalyst, and **`Price data by CoinGecko`** chip below portfolio metrics.
2. Tap **`Sync Widget`** once, then navigate to the Android Home Screen.
3. Long-press wallpaper → **Widgets** → **SolVelt** → drag **`SolVelt Pulse`** (`4×2` Glance 1.2.0 widget) onto the home screen.
4. On the widget, verify:
   - Custom adaptive **SolVelt** launcher icon, live balance / PnL row with **`▲`/`▼`** directional arrows, **`Refresh`** button (`RefreshPulseAction`), clickable mover chips launching `solvelt://rebalance?mint=<mint>` into LensRug, **`Updated HH:mm`** status, and clickable **`Data by CoinGecko`** footer link.

---

## Fast Command-Line Verification Checks

```bash
# Verify Digital Asset Links & live proxy health:
curl -fsS https://solvelt-proxy.oxakalabs.workers.dev/.well-known/assetlinks.json
curl -fsS https://solvelt-proxy.oxakalabs.workers.dev/healthz

# Confirm zero upstream API keys or WebViews in the release APK:
strings solvelt-v1.0.0-release.apk | grep -E "CG-[A-Za-z0-9_-]{12,}|JUPITER_API_KEY|COINGECKO_API_KEY|helius" || echo "CLEAN_APK"

# Verify release signature matches assetlinks.json SHA-256 (5A:F3:F6:4D:...):
apksigner verify --verbose --print-certs solvelt-v1.0.0-release.apk
```
