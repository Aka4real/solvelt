package com.solvelt.app.feature.lensrug

import com.solvelt.app.core.network.QuickBuyQuoteResponseDto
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
    val rwaMarkets: List<com.solvelt.app.core.network.SolanaRwaMarketItemDto> = emptyList(),
    val rwaMarketsLoading: Boolean = false,
) {
    companion object {
        val QUICK_BUY_USDC_AMOUNTS = listOf(5L, 10L, 25L)
    }
}
