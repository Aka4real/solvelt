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

## 0:20 – 0:40 · TapSettle: `₦25,000` Devnet Checkout, Soundbox, Catalog/CSV & Treasury Auto-Sweep

1. Stay on the **TapSettle** tab (**Merchant** mode selected by default).
   - Confirm **`Soundbox ON`** in the terminal header (long-press the pill to test the offline voice chime, or leave enabled for automatic post-verification speech).
   - Toggle **`Number Keypad | Quick-Tap Menu`** to tap pre-seeded menu items (or `+ New` / tap item subtitle to edit), or tap **`₦25,000`** + **Tip `+10%`** / **Split `÷2`** chips on the keypad.
   - Verify the live CoinGecko conversion readout (`≈ $18.xx USDC`) updates immediately and shows the clickable **`Price data by CoinGecko`** chip below it.
2. Under **Receive USDC at**, expand `Change ▾` and select **`Test Merchant`** (uses a distinct Devnet receiving address so post-minus-pre balance delta increases cleanly on a single-device emulator demo).
3. Tap **Charge ₦25,000** (`Create Invoice`).
   - Verify invoice status **`CREATED`**, the **`SOLVELT POS TERMINAL`** header, and ZXing **Solana Pay QR code** encoding `spl-token=4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU` (Devnet USDC mint) and `memo=<invoiceId>`.
4. Tap **`Simulate Tap Checkout`**.
   - SolVelt hands the exact invoice payload directly into **Buyer** mode.
5. Under Buyer payment tokens, pick **`SOL (Devnet)`** (or **`USDC (Devnet)`** if funded) and review the transparent quote card:
   - Status **`QUOTED`**, fiat bill + target USDC, exact buyer pay amount, **Guaranteed Minimum Merchant Receipt**, and router badge (`SOL_DIRECT_DEVNET` / `USDC_DIRECT`).
6. Tap **`Sign & Pay`** and approve the transaction inside **Fake Wallet**.
7. Watch the payment state machine advance **`SIGNED → SUBMITTED → CONFIRMED → PAID`** cleanly via `/v1/pos/verify-receipt`:
   - Hearing confirmation: Android **`TapSettleSoundbox`** plays the chime and announces verified fiat + USDC strictly after on-chain confirmation.
   - Confirm **`VerifiedPaidCelebration`**, exact confirmed balance delta, **`Share Verified Receipt PNG`** (1080×1350 card with Explorer QR), and open the **Verified Receipts Ledger** (`Ledger`) to test **`Export CSV`** (accountant RFC-4180 ledger share).
8. Tap **`Sweep Shift`** (in the daily register strip) or **`Sweep RWA`** (inside the ledger) to inspect **Shift-Close Treasury Auto-Sweep**:
   - Pick `XAUT`, `NVDAx`, `SPYx`, or `SOL` → inspect the live Mainnet Jupiter V2 quote (`min out` + CoinGecko attribution), tap **`Switch to Mainnet`** if needed, or execute a real signed **Devnet SPL USDC Vault** sweep on Sandbox.

---

## 0:40 – 0:50 · LensRug: Live Solana RWAs, Interactive Forensic OHLCV & `GTAVI`/`BONK` Anomalies

1. Switch to the **LensRug** bottom navigation tab.
2. Browse the **Live Verified Solana RWAs** horizontal discovery strip (powered by `GET /v1/rwas/solana`), or tap **`NVDAx · Verified RWA`** (`Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh`).
   - Confirm **`VERIFIED RWA`** verdict pill + **Animated 240° Risk Arc Gauge** + tactile haptic pulse.
   - Confirm **`Verified RWA Issuer: xStocks`** badge, plain-English **Authority Explainer**, and the **Interactive Native Compose Forensic OHLCV Chart** (`24H` / `7D` + `Candles` / `Area` toggles; drag horizontally across candles for haptic crosshair + live OHLCV/Volume HUD).
   - Scroll inside the card to inspect the segmented **Top-10 Holder Concentration Bar**, 100 bps slippage-capped **Quick Buy via Jupiter V2** preview (`GET /v1/token/{mint}/xray` + `POST /v1/swap/quote`), and **`On-chain data provided by GeckoTerminal`** chip underneath.
3. Next, tap **`GTAVI · High Risk`** (`5qPbSaTb4FQCT7dMyRUW2K3PRsN1XRxoRGz2sRCHGvq9`) or **`BONK`** (`DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263`).
   - Confirm **`DANGER`** / risk pillars, anomalous wash-trade diamond markers directly on the OHLCV candles, and explicit disclaimer (*"Live on-chain risk indicators — verify before trading"*).
4. *(Optional)* Share any Pump.fun / DexScreener / GeckoTerminal URL or token screenshot via Android **Share Sheet → SolVelt** to verify `ACTION_SEND` OCR/URL extraction opens LensRug directly.

---

## 0:50 – 1:00 · Pulse Hub, Glance Widget & Seeker OS Quick-Launch

1. Switch to the **Pulse** bottom navigation tab.
   - Confirm primary `.skr` handle (or shortened pubkey), honest **read-only Seeker Genesis Token (`SGT`)** check status, Mainnet portfolio USD balance, **Portfolio Allocation Bar**, clickable **Holdings Breakdown**, Realized & Unrealized PnL cards (or crisp empty-wallet notice if fresh Devnet key), **Live Solana Tokenized Stocks & RWAs** table, **Top Crypto Mover**, **Top RWA / Stock Mover**, 1-line CoinGecko **`/insights`** catalyst, and **`Price data by CoinGecko`** chip below portfolio metrics.
2. Open the **Settings** tab → scroll to **Seeker OS Quick-Launch** → tap **`Add POS Tile`** and **`Add X-Ray Tile`** to pin Android Quick Settings tiles (`solvelt://pos`, `solvelt://xray`), and long-press the SolVelt app icon on the launcher to test all 4 static shortcuts (`Charge POS`, `Scan & Pay`, `Token X-Ray`, `Pulse Hub`).
3. Tap **`Sync Widget`** in Pulse, then navigate to the Android Home Screen → **Widgets** → **SolVelt** → drag **`SolVelt Pulse`** (`4×2` Glance 1.2.0 widget) onto the home screen and confirm live deltas + **`Data by CoinGecko`** footer link.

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
