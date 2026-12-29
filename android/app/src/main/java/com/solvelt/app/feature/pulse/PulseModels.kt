package com.solvelt.app.feature.pulse

import com.solvelt.app.core.network.CatalystInsightDto
import com.solvelt.app.core.network.LiquidTokenDto
import com.solvelt.app.core.network.SolanaRwaMarketItemDto
import com.solvelt.app.core.network.TopCryptoMoverDto
import com.solvelt.app.core.network.TopRwaMoverDto
import com.solvelt.app.core.network.WalletPulseResponseDto

enum class PulseErrorKind {
    NONE,
    OFFLINE,
    RATE_LIMITED,
    GENERIC,
}

data class PulseUiState(
    val walletAddress: String? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val pulse: WalletPulseResponseDto? = null,
    val cachedSnapshot: PulseWidgetSnapshot? = null,
    val sgtChecked: Boolean = false,
    val hasSgt: Boolean = false,
    val sgtMintCount: Int = 0,
    val sgtUnavailableNote: String? = null,
    val errorKind: PulseErrorKind = PulseErrorKind.NONE,
    val errorMessage: String? = null,
    val lastSyncedAt: String? = null,
    val rwaMarkets: List<SolanaRwaMarketItemDto> = emptyList(),
    val rwaMarketsLoading: Boolean = false,
    val devnetTokens: List<LiquidTokenDto> = emptyList(),
    val devnetTokensLoading: Boolean = false,
    val hideBalances: Boolean = false,
) {
    val effectiveHandle: String
        get() = PulseFormatter.displayHandle(
            skrHandle = pulse?.skrHandle ?: cachedSnapshot?.skrHandle,
            walletAddress = walletAddress,
        )

    val totalValueUsd: Double?
        get() = pulse?.totalUsd() ?: cachedSnapshot?.totalValueUsd

    val totalHoldings: Int
        get() = pulse?.totalHoldings ?: cachedSnapshot?.totalHoldings ?: 0

    val pnlAvailable: Boolean
        get() = pulse?.pnl?.available ?: cachedSnapshot?.pnlAvailable ?: false

    val realizedPnlUsd: Double?
        get() = pulse?.pnl?.realizedUsd() ?: cachedSnapshot?.realizedPnlUsd

    val unrealizedPnlUsd: Double?
        get() = pulse?.pnl?.unrealizedUsd() ?: cachedSnapshot?.unrealizedPnlUsd

    val topCryptoMover: TopCryptoMoverDto?
        get() {
            val baseMover = if (pulse != null) {
                pulse.topCryptoMover
            } else {
                cachedSnapshot?.let { snap ->
                    val sym = snap.topCryptoSymbol
                    val mint = snap.topCryptoMint
                    val pct = snap.topCryptoChangePct
                    if (sym != null && mint != null && pct != null && pct.isFinite()) {
                        TopCryptoMoverDto(
                            mint = mint,
                            symbol = sym,
                            name = snap.topCryptoName ?: sym,
                            change24hPct = pct,
                            priceUsd = snap.topCryptoPriceUsd?.toString(),
                            valueUsd = null,
                        )
                    } else {
                        null
                    }
                }
            }
            return PulseFormatter.resolveTopCryptoMover(
                existingMover = baseMover,
                holdings = pulse?.holdings.orEmpty(),
                devnetTokens = devnetTokens,
            )
        }

    val topRwaMover: TopRwaMoverDto?
        get() = pulse?.topRwaMover ?: cachedSnapshot?.let { snap ->
            val sym = snap.topRwaSymbol
            val pct = snap.topRwaChangePct
            if (sym != null && pct != null) {
                TopRwaMoverDto(
                    id = sym.lowercase(),
                    symbol = sym,
                    name = snap.topRwaName ?: sym,
                    assetType = snap.topRwaAssetType,
                    currentPriceUsd = snap.topRwaPriceUsd,
                    change24hPct = pct,
                    mint = snap.topRwaMint,
                )
            } else {
                null
            }
        }

    val catalyst: CatalystInsightDto?
        get() = pulse?.catalyst ?: cachedSnapshot?.catalystOneLiner?.let { line ->
            CatalystInsightDto(title = "Market Catalyst", oneLiner = line)
        }

    val hasAnyMetrics: Boolean
        get() = pulse != null || cachedSnapshot?.updatedAtIso != null

    val isEmptyWallet: Boolean
        get() = hasAnyMetrics && totalHoldings == 0 && (totalValueUsd == null || totalValueUsd == 0.0)
}
