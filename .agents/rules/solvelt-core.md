---
trigger: always_on
---

# SolVelt Core Rules (Solana Mobile Track 5)

These rules apply to every task in this repo.

## Secrets and architecture
- **Zero API keys in `android/` or Git.** All CoinGecko, Jupiter and paid-RPC calls go through `proxy/` (Cloudflare Worker). The app only knows the proxy URL.
- **100% native Kotlin, Jetpack Compose + Glance.** Zero WebViews, including for charts, docs or auth flows.

## Solana
- **Always switch the USDC mint by cluster:**
  - Mainnet: `EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v`
  - Devnet: `4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU`
  Never hardcode one mint where the cluster can vary.
- **Prefer `signTransactions` + proxy/RPC broadcast** over `signAndSendTransactions`.
- **Never mark a TapSettle invoice `PAID`** until the confirmed on-chain USDC balance delta is >= the invoice target.

## CoinGecko / GeckoTerminal
- Never pass `checks=no_honeypot` for Solana.
- Never mix EVM networks and `solana` in a single `networks=` parameter. Make separate calls.
- When `balance` is null, fall back to `balance_raw / 10^decimals`.
- Always check the RWA whitelist before penalizing a token for `mint_authority` or `freeze_authority`.
- Show a **visible, hyperlinked CoinGecko or GeckoTerminal attribution** on every data screen and widget. Never imply endorsement or partnership.
