package com.solvelt.app.feature.lensrug

import com.solvelt.app.core.network.QuickBuyQuoteResponseDto
import com.solvelt.app.core.network.SolanaRwaMarketItemDto
import com.solvelt.app.core.network.TokenSearchItemDto
import com.solvelt.app.core.network.TokenXrayResponseDto

data class LensRugUiState(
    val activeMint: String? = null,
    val sourceNotice: String? = null,
    val xrayLoading: Boolean = false,
    val xrayResult: TokenXrayResponseDto? = null,
    val xrayError: String? = null,
    val scannerExpanded: Boolean = true,
    val showPasteDialog: Boolean = false,
    val pasteInput: String = "",
    val quickBuyAmountUsdc: Long = 5L,
    val quickBuySlippageBps: Int = 100,
    val quickBuyBusy: Boolean = false,
    val quickBuyBusyLabel: String? = null,
    val quickBuyQuote: QuickBuyQuoteResponseDto? = null,
    val quickBuySignature: String? = null,
    val quickBuyExplorerUrl: String? = null,
    val quickBuyError: String? = null,
    val rwaMarkets: List<SolanaRwaMarketItemDto> = emptyList(),
    val rwaMarketsLoading: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<TokenSearchItemDto> = emptyList(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val recentScans: List<LensRugHistoryItem> = emptyList(),
    val watchlistMints: Set<String> = emptySet(),
) {
    companion object {
        val QUICK_BUY_USDC_AMOUNTS = listOf(5L, 10L, 25L)
    }
}
