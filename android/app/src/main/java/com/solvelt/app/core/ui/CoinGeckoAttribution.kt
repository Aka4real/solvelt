package com.solvelt.app.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** Third-party data providers we must credit wherever their data is shown. */
enum class DataProvider(
    val label: String,
    val url: String,
    val hostForA11y: String,
) {
    CoinGecko(
        label = "Price data by CoinGecko",
        url = "https://www.coingecko.com/?utm_source=solvelt&utm_medium=referral",
        hostForA11y = "coingecko.com",
    ),
    GeckoTerminal(
        label = "On-chain data provided by GeckoTerminal",
        url = "https://www.geckoterminal.com/?utm_source=solvelt&utm_medium=referral",
        hostForA11y = "geckoterminal.com",
    ),
}

/**
 * Visible, hyperlinked attribution chip. Required on every screen and widget that shows
 * CoinGecko or GeckoTerminal data. Credits the source only: it must never read as an
 * endorsement or partnership, so keep the wording as-is.
 */
@Composable
fun DataAttributionChip(provider: DataProvider, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    Surface(
        onClick = { uriHandler.openUri(provider.url) },
        modifier = modifier
            .heightIn(min = 28.dp)
            .semantics { contentDescription = "${provider.label}. Opens ${provider.hostForA11y}" },
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = provider.label,
            style = MaterialTheme.typography.labelSmall,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/** "Price data by CoinGecko" */
@Composable
fun CoinGeckoAttribution(modifier: Modifier = Modifier) =
    DataAttributionChip(DataProvider.CoinGecko, modifier)

/** "On-chain data provided by GeckoTerminal" */
@Composable
fun GeckoTerminalAttribution(modifier: Modifier = Modifier) =
    DataAttributionChip(DataProvider.GeckoTerminal, modifier)

/** Attribution chip switching between CoinGecko spot FX and GeckoTerminal on-chain DEX data. */
@Composable
fun CoinGeckoAttributionChip(
    isOnchainDex: Boolean = false,
    modifier: Modifier = Modifier,
) = DataAttributionChip(
    provider = if (isOnchainDex) DataProvider.GeckoTerminal else DataProvider.CoinGecko,
    modifier = modifier,
)

/** One chip per provider that a screen uses. */
@Composable
fun DataAttribution(providers: Set<DataProvider>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DataProvider.entries.filter { it in providers }.forEach { DataAttributionChip(it) }
    }
}
