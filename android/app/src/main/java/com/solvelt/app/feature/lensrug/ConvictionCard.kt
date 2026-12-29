package com.solvelt.app.feature.lensrug

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.solvelt.app.core.cluster.ClusterConfig
import com.solvelt.app.core.network.QuickBuyQuoteResponseDto
import com.solvelt.app.core.network.TokenXrayResponseDto
import com.solvelt.app.core.network.XrayHoldersDto
import com.solvelt.app.core.network.XrayIndicatorDto
import com.solvelt.app.core.network.XrayMarketDto
import com.solvelt.app.core.network.XrayRwaVerificationDto
import com.solvelt.app.core.network.XraySecurityDto
import com.solvelt.app.core.network.XrayTokenDto
import com.solvelt.app.core.network.XrayTopHolderDto
import com.solvelt.app.core.network.XrayTradesDto
import com.solvelt.app.core.network.XrayVerdict
import com.solvelt.app.core.ui.CoinGeckoAttributionChip
import com.solvelt.app.core.wallet.WalletUiState
import com.solvelt.app.feature.tapsettle.TapSettleStateMachine
import com.solvelt.app.ui.theme.SolVeltTextStyles
import com.solvelt.app.ui.theme.SolVeltTheme
import com.solvelt.app.ui.theme.semantic
import java.util.Locale
import kotlin.math.round
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

internal data class ConvictionGaugeDisplay(
    val score: Int,
    val label: String,
    val subtitle: String,
)

internal fun resolveGaugeDisplay(xray: TokenXrayResponseDto): ConvictionGaugeDisplay {
    val gtScore = xray.token.gtScore
    return if (gtScore != null) {
        ConvictionGaugeDisplay(
            score = round(gtScore).toInt().coerceIn(0, 100),
            label = if (xray.verdict == XrayVerdict.VERIFIED_RWA) "Verified RWA" else "Trust Score",
            subtitle = "GT Score",
        )
    } else {
        ConvictionGaugeDisplay(
            score = xray.riskScore.coerceIn(0, 100),
            label = "Risk Score",
            subtitle = "Risk Index",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConvictionCard(
    xray: TokenXrayResponseDto,
    cluster: ClusterConfig,
    wallet: WalletUiState,
    quickBuyAmountUsdc: Long,
    quickBuySlippageBps: Int,
    quickBuyBusy: Boolean,
    quickBuyBusyLabel: String?,
    quickBuyQuote: QuickBuyQuoteResponseDto?,
    quickBuySignature: String?,
    quickBuyExplorerUrl: String?,
    quickBuyError: String?,
    onSelectQuickBuyAmount: (Long) -> Unit,
    onQuickBuyClick: () -> Unit,
    isWatchlisted: Boolean = false,
    onToggleWatchlist: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboard.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var copiedMint by remember { mutableStateOf(false) }
    var topHoldersExpanded by remember(xray.mint) { mutableStateOf(false) }

    LaunchedEffect(copiedMint) {
        if (copiedMint) {
            delay(1_500)
            copiedMint = false
        }
    }

    // Fire tactile Android haptic feedback matching forensic verdict severity.
    LaunchedEffect(xray.mint, xray.verdict) {
        val type = when (xray.verdict) {
            XrayVerdict.VERIFIED_RWA, XrayVerdict.SAFE -> HapticFeedbackType.Confirm
            XrayVerdict.CAUTION -> HapticFeedbackType.LongPress
            XrayVerdict.DANGER -> HapticFeedbackType.Reject
        }
        haptic.performHapticFeedback(type)
    }

    val connectedPubkey = when (wallet) {
        is WalletUiState.Connected -> wallet.pubkey
        is WalletUiState.Signing -> wallet.pubkey
        is WalletUiState.Error -> wallet.pubkey
        else -> null
    }

    val verdictAccent = verdictAccentColor(xray.verdict)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(
                width = 1.5.dp,
                color = verdictAccent,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                verdictAccent.copy(alpha = 0.14f),
                                androidx.compose.ui.graphics.Color.Transparent,
                            ),
                            endY = 260f,
                        ),
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header: Token Identity + Non-Color Verdict Pill + Animated Score Arc Gauge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val symbol = xray.token.symbol?.takeIf { it.isNotBlank() } ?: "TOKEN"
                        val name = xray.token.name?.takeIf { it.isNotBlank() } ?: xray.mint.take(6)
                        Text(
                            text = "$symbol · $name",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        val priceFormatted = formatUsdPrice(xray.market.priceUsd)
                        Text(
                            text = if (priceFormatted != null) "Price: $priceFormatted" else "Solana SPL Token",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        VerdictPill(verdict = xray.verdict, riskScore = xray.riskScore)
                    }

                    Spacer(Modifier.width(10.dp))

                    val gauge = resolveGaugeDisplay(xray)
                    com.solvelt.app.core.ui.AnimatedRiskArcGauge(
                        score = gauge.score,
                        label = gauge.label,
                        accentColor = verdictAccent,
                        subtitle = gauge.subtitle,
                        modifier = Modifier.size(104.dp),
                    )
                }

                // Mint Copy Chip
                Surface(
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Solana Mint", xray.mint)))
                        }
                        copiedMint = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = if (copiedMint) {
                            "Copied: ${xray.mint}"
                        } else {
                            "Mint: ${xray.mint.take(8)}…${xray.mint.takeLast(8)} (tap to copy)"
                        },
                        style = SolVeltTextStyles.Address,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }

                // Compact action row: Watchlist Star toggle + Share Safety Brief
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = isWatchlisted,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleWatchlist()
                        },
                        shape = RoundedCornerShape(16.dp),
                        label = {
                            Text(
                                text = if (isWatchlisted) "★ Watchlisted" else "☆ Watchlist",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        },
                    )
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val symbol = xray.token.symbol?.takeIf { it.isNotBlank() } ?: "Solana Token"
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "$symbol Safety Brief — SolVelt LensRug")
                                putExtra(Intent.EXTRA_TEXT, buildSafetyBriefText(xray))
                            }
                            val chooser = Intent.createChooser(shareIntent, "Share Safety Brief").apply {
                                if (context !is Activity) {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            }
                            runCatching { context.startActivity(chooser) }
                        },
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) {
                        Text(
                            text = "↗ Share Safety Brief",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }

                // RWA Issuer Exemption Hero Callout
                if (xray.verdict == XrayVerdict.VERIFIED_RWA && xray.rwaVerification.verified) {
                    val issuerName = xray.rwaVerification.issuerName ?: "Verified RWA Issuer"
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.semantic.successContainer,
                        contentColor = MaterialTheme.semantic.onSuccessContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.semantic.success,
                                contentColor = MaterialTheme.semantic.onSuccess,
                            ) {
                                Text(
                                    text = "✓ Verified RWA Issuer: $issuerName",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = xray.rwaAuthorityExplainer
                                    ?: "$issuerName legally retains Mint & Freeze Authority to back shares 1:1 with custody reserves and enforce compliance controls.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                // Interactive 24H / 7D Native Compose OHLCV Forensic Chart (zero WebViews)
                if (xray.market.ohlcv24h.size >= 2 || xray.market.ohlcv7d.size >= 2) {
                    ForensicOhlcvChart(
                        candles24h = xray.market.ohlcv24h,
                        candles7d = xray.market.ohlcv7d,
                        priceChange24hPct = xray.market.priceChange24hPct,
                        priceChange7dPct = xray.market.priceChange7dPct,
                        anomalousTimestampsSec = xray.trades.anomalousTimestampsSec,
                        totalAnomalousCount = xray.trades.anomalousCount,
                        isVerifiedRwa = xray.verdict == XrayVerdict.VERIFIED_RWA && xray.rwaVerification.verified,
                        rwaIssuerName = xray.rwaVerification.issuerName,
                        reserveUsdFormatted = formatUsdCompact(xray.market.totalReserveInUsd),
                    )
                } else if (xray.market.sparkline24h.size >= 2) {
                    val changePct = xray.market.priceChange24hPct
                    val isUp = (changePct ?: (xray.market.sparkline24h.last() - xray.market.sparkline24h.first())) >= 0.0
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "24h Top Pool Trend",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (changePct != null) {
                                    val arrow = if (isUp) "▲" else "▼"
                                    Text(
                                        text = "$arrow ${String.format(Locale.US, "%+.2f%%", changePct)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isUp) MaterialTheme.semantic.success else MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            com.solvelt.app.core.ui.SolVeltSparklineChart(
                                prices = xray.market.sparkline24h,
                                positiveColor = MaterialTheme.semantic.success,
                                negativeColor = MaterialTheme.colorScheme.error,
                                priceChangePct = changePct,
                            )
                        }
                    }
                }

                // Segmented Holder Concentration Bar
                com.solvelt.app.core.ui.HolderConcentrationBar(
                    top10Pct = xray.holders.top10HolderPct(),
                    accentColor = verdictAccent,
                )

                val topHolders = xray.holders.topHolders.orEmpty().take(5)
                if (topHolders.isNotEmpty()) {
                    TopHoldersBreakdownSection(
                        holders = topHolders,
                        expanded = topHoldersExpanded,
                        onToggleExpanded = { topHoldersExpanded = !topHoldersExpanded },
                    )
                }

                // Consolidated 4-check horizontal pill bar + compact 2x2 tonal metrics strip
                ForensicChecksAndMetrics(xray = xray)

                // Risk / Trust Indicators
                if (xray.indicators.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "On-Chain Forensic Signals",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        xray.indicators.forEach { indicator ->
                            IndicatorRow(indicator = indicator)
                        }
                    }
                }

                // Mandatory Non-Advice Disclaimer
                Text(
                    text = "⚠ Live on-chain risk indicators — verify before trading",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                // Quick Buy via Jupiter V2 (100 bps capped)
                QuickBuySection(
                    xray = xray,
                    cluster = cluster,
                    connectedPubkey = connectedPubkey,
                    amountUsdc = quickBuyAmountUsdc,
                    slippageBps = quickBuySlippageBps,
                    busy = quickBuyBusy,
                    busyLabel = quickBuyBusyLabel,
                    quote = quickBuyQuote,
                    signature = quickBuySignature,
                    explorerUrl = quickBuyExplorerUrl,
                    error = quickBuyError,
                    onSelectAmount = onSelectQuickBuyAmount,
                    onQuickBuyClick = onQuickBuyClick,
                    onOpenExplorer = { url -> uriHandler.openUri(url) },
                )
            }
        }

        // Visible, hyperlinked GeckoTerminal attribution directly below the Conviction Card
        CoinGeckoAttributionChip(isOnchainDex = true)
    }
}

@Composable
private fun VerdictPill(
    verdict: XrayVerdict,
    riskScore: Int,
) {
    val iconAndLabel = when (verdict) {
        XrayVerdict.VERIFIED_RWA -> "✓ VERIFIED RWA"
        XrayVerdict.SAFE -> "✓ SAFE ($riskScore/100)"
        XrayVerdict.CAUTION -> "▲ CAUTION ($riskScore/100)"
        XrayVerdict.DANGER -> "✕ DANGER ($riskScore/100)"
    }
    val container = when (verdict) {
        XrayVerdict.VERIFIED_RWA, XrayVerdict.SAFE -> MaterialTheme.semantic.successContainer
        XrayVerdict.CAUTION -> MaterialTheme.semantic.warningContainer
        XrayVerdict.DANGER -> MaterialTheme.colorScheme.errorContainer
    }
    val content = when (verdict) {
        XrayVerdict.VERIFIED_RWA, XrayVerdict.SAFE -> MaterialTheme.semantic.onSuccessContainer
        XrayVerdict.CAUTION -> MaterialTheme.semantic.onWarningContainer
        XrayVerdict.DANGER -> MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        Text(
            text = iconAndLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

private enum class CheckTone { PASS, WARN, DANGER }

private data class ForensicCheckItem(
    val label: String,
    val glyph: String,
    val tone: CheckTone,
    val contentDesc: String,
)

@Composable
private fun ForensicChecksAndMetrics(xray: TokenXrayResponseDto) {
    val sec = xray.security
    val exempt = sec.authoritiesExempted
    val top10Pct = xray.holders.top10HolderPct()
    val anomPct = xray.trades.anomalousPct

    val mintStatusShort = when {
        exempt && sec.mintAuthorityEnabled -> "Exempt (RWA)"
        sec.mintAuthorityEnabled -> "Active"
        else -> "Revoked"
    }
    val freezeStatusShort = when {
        exempt && sec.freezeAuthorityEnabled -> "Exempt (RWA)"
        sec.freezeAuthorityEnabled -> "Active"
        else -> "Revoked"
    }
    val anomSummary = String.format(
        Locale.US,
        "%.1f%% (%d/%d)",
        anomPct,
        xray.trades.anomalousCount,
        xray.trades.totalChecked,
    )

    val checks = listOf(
        when {
            exempt && sec.mintAuthorityEnabled -> ForensicCheckItem(
                label = "RWA/Mint",
                glyph = "✓",
                tone = CheckTone.PASS,
                contentDesc = "RWA Mint authority exempted",
            )
            sec.mintAuthorityEnabled -> ForensicCheckItem(
                label = "RWA/Mint",
                glyph = "✕",
                tone = CheckTone.DANGER,
                contentDesc = "Mint authority active risk",
            )
            else -> ForensicCheckItem(
                label = "RWA/Mint",
                glyph = "✓",
                tone = CheckTone.PASS,
                contentDesc = "Mint authority revoked",
            )
        },
        when {
            exempt && sec.freezeAuthorityEnabled -> ForensicCheckItem(
                label = "Freeze",
                glyph = "✓",
                tone = CheckTone.PASS,
                contentDesc = "Freeze authority exempted for verified RWA",
            )
            sec.freezeAuthorityEnabled -> ForensicCheckItem(
                label = "Freeze",
                glyph = "✕",
                tone = CheckTone.DANGER,
                contentDesc = "Freeze authority active risk",
            )
            else -> ForensicCheckItem(
                label = "Freeze",
                glyph = "✓",
                tone = CheckTone.PASS,
                contentDesc = "Freeze authority revoked",
            )
        },
        when {
            top10Pct != null && top10Pct > 60.0 && !exempt -> ForensicCheckItem(
                label = "Top-10",
                glyph = "✕",
                tone = CheckTone.DANGER,
                contentDesc = String.format(Locale.US, "Top-10 holders high concentration %.1f%%", top10Pct),
            )
            top10Pct != null && top10Pct > 40.0 && !exempt -> ForensicCheckItem(
                label = "Top-10",
                glyph = "▲",
                tone = CheckTone.WARN,
                contentDesc = String.format(Locale.US, "Top-10 holders moderate concentration %.1f%%", top10Pct),
            )
            top10Pct == null -> ForensicCheckItem(
                label = "Top-10",
                glyph = "▲",
                tone = CheckTone.WARN,
                contentDesc = "Top-10 holder concentration unavailable",
            )
            else -> ForensicCheckItem(
                label = "Top-10",
                glyph = "✓",
                tone = CheckTone.PASS,
                contentDesc = if (exempt) {
                    String.format(Locale.US, "Top-10 holders %.1f%% (RWA exempt)", top10Pct)
                } else {
                    String.format(Locale.US, "Top-10 holders %.1f%%", top10Pct)
                },
            )
        },
        when {
            anomPct >= 15.0 -> ForensicCheckItem(
                label = "Wash-Trade",
                glyph = "✕",
                tone = CheckTone.DANGER,
                contentDesc = "High anomalous wash-trade ratio $anomSummary",
            )
            anomPct >= 5.0 -> ForensicCheckItem(
                label = "Wash-Trade",
                glyph = "▲",
                tone = CheckTone.WARN,
                contentDesc = "Moderate anomalous wash-trade ratio $anomSummary",
            )
            else -> ForensicCheckItem(
                label = "Wash-Trade",
                glyph = "✓",
                tone = CheckTone.PASS,
                contentDesc = "Low anomalous wash-trade ratio $anomSummary",
            )
        },
    )

    val liquidityText = formatUsdCompact(xray.market.totalReserveInUsd)
    val tradersText = xray.market.uniqueTraders24hTopPool?.let { "%,d".format(Locale.US, it) } ?: "N/A"
    val gtScoreText = xray.token.gtScore?.let { String.format(Locale.US, "%.1f / 100", it) } ?: "N/A"
    val holdersText = xray.holders.count?.let { "%,d".format(Locale.US, it) } ?: "N/A"

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ForensicChecksPillBar(checks = checks)

        Text(
            text = "Mint: $mintStatusShort · Freeze: $freezeStatusShort · Anomalies: $anomSummary",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        // Compact 2×2 tonal metrics strip
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = "Liquidity",
                    value = liquidityText,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "24h Traders",
                    value = tradersText,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = "GT Score",
                    value = gtScoreText,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "Holders",
                    value = holdersText,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ForensicChecksPillBar(
    checks: List<ForensicCheckItem>,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .widthIn(min = maxWidth)
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                checks.forEachIndexed { index, item ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(14.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                        )
                    }
                    val glyphColor = when (item.tone) {
                        CheckTone.PASS -> MaterialTheme.semantic.success
                        CheckTone.WARN -> MaterialTheme.semantic.warning
                        CheckTone.DANGER -> MaterialTheme.colorScheme.error
                    }
                    val labelColor = if (item.tone == CheckTone.DANGER) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Row(
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            contentDescription = item.contentDesc
                        },
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.glyph,
                            style = MaterialTheme.typography.labelSmall,
                            color = glyphColor,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = labelColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun IndicatorRow(indicator: XrayIndicatorDto) {
    val icon = when (indicator.severity.lowercase()) {
        "high" -> "✕"
        "warning" -> "▲"
        else -> "ℹ"
    }
    val bg = when (indicator.severity.lowercase()) {
        "high" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        "warning" -> MaterialTheme.semantic.warningContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when (indicator.severity.lowercase()) {
        "high" -> MaterialTheme.colorScheme.onErrorContainer
        "warning" -> MaterialTheme.semantic.onWarningContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        contentColor = fg,
    ) {
        Text(
            text = "$icon ${indicator.message}",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickBuySection(
    xray: TokenXrayResponseDto,
    cluster: ClusterConfig,
    connectedPubkey: String?,
    amountUsdc: Long,
    slippageBps: Int,
    busy: Boolean,
    busyLabel: String?,
    quote: QuickBuyQuoteResponseDto?,
    signature: String?,
    explorerUrl: String?,
    error: String?,
    onSelectAmount: (Long) -> Unit,
    onQuickBuyClick: () -> Unit,
    onOpenExplorer: (String) -> Unit,
) {
    val symbol = xray.token.symbol?.takeIf { it.isNotBlank() } ?: "Token"
    val tokenDecimals = xray.token.decimals ?: 6
    val isExecutableMainnet = cluster == ClusterConfig.MAINNET && connectedPubkey != null

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Quick Buy via Jupiter V2", style = MaterialTheme.typography.titleSmall)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    text = "Cap: $slippageBps bps",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LensRugUiState.QUICK_BUY_USDC_AMOUNTS.forEach { amt ->
                FilterChip(
                    selected = amountUsdc == amt,
                    onClick = { onSelectAmount(amt) },
                    enabled = !busy,
                    shape = RoundedCornerShape(16.dp),
                    label = { Text("$$amt USDC") },
                )
            }
        }

        if (quote != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val expectedFmt = TapSettleStateMachine.formatRawTokenAmount(quote.expectedOutAtomic, tokenDecimals)
                    val minFmt = TapSettleStateMachine.formatRawTokenAmount(quote.minOutAtomic, tokenDecimals)
                    Text(
                        text = if (quote.previewOnly) {
                            "Jupiter V2 Quote Preview (${quote.router ?: "metis"}):"
                        } else {
                            "Jupiter V2 Swap Quote (${quote.router ?: "metis"}):"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Est. receive: $expectedFmt $symbol (min: $minFmt $symbol)",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    quote.priceImpactPct?.let {
                        Text(
                            text = String.format(Locale.US, "Price impact: %.3f%% · Slippage cap: %d bps", it, quote.slippageBps),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (signature != null && explorerUrl != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenExplorer(explorerUrl) },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.semantic.successContainer,
                contentColor = MaterialTheme.semantic.onSuccessContainer,
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "✓ Swap Submitted — Open on Solana Explorer",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline,
                    )
                    Text(
                        text = signature,
                        style = SolVeltTextStyles.Address,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (busy && busyLabel != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LoadingIndicator(modifier = Modifier.size(20.dp))
                Text(busyLabel, style = MaterialTheme.typography.bodySmall)
            }
        }

        val quickBuyHaptic = LocalHapticFeedback.current
        Button(
            onClick = {
                quickBuyHaptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onQuickBuyClick()
            },
            enabled = !busy,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(
                text = if (isExecutableMainnet) {
                    "Quick Buy $$amountUsdc via Jupiter V2"
                } else {
                    "Preview $$amountUsdc Quote via Jupiter V2"
                },
            )
        }

        if (!isExecutableMainnet) {
            Text(
                text = "Devnet Sandbox / Disconnected mode shows live Mainnet Jupiter V2 quote previews. Switch to Mainnet with a connected wallet to sign.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TopHoldersBreakdownSection(
    holders: List<XrayTopHolderDto>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Top Holders Breakdown (${holders.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (expanded) "Hide ▴" else "Show ▾",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    holders.forEachIndexed { index, holder ->
                        val rank = holder.rank ?: (index + 1)
                        val displayOwner = holder.label?.takeIf { it.isNotBlank() }
                            ?: shortenSolanaAddress(holder.address)
                        val pctText = formatHolderPercentage(holder.percentage)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "#$rank",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = displayOwner,
                                    style = if (holder.label.isNullOrBlank()) {
                                        SolVeltTextStyles.Address
                                    } else {
                                        MaterialTheme.typography.bodySmall
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = pctText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun verdictAccentColor(verdict: XrayVerdict) = when (verdict) {
    XrayVerdict.VERIFIED_RWA, XrayVerdict.SAFE -> MaterialTheme.semantic.success
    XrayVerdict.CAUTION -> MaterialTheme.semantic.warning
    XrayVerdict.DANGER -> MaterialTheme.colorScheme.error
}

internal fun shortenSolanaAddress(address: String?): String {
    val clean = address?.trim().orEmpty()
    if (clean.isEmpty()) return "Unknown"
    if (clean.length <= 12) return clean
    return "${clean.take(4)}…${clean.takeLast(4)}"
}

internal fun formatHolderPercentage(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return "—"
    val stripped = clean.removeSuffix("%").trim()
    val numeric = stripped.toDoubleOrNull()
    return if (numeric != null && numeric.isFinite()) {
        String.format(Locale.US, "%.2f%%", numeric)
    } else if (clean.endsWith("%")) {
        clean
    } else {
        "$clean%"
    }
}

internal fun buildSafetyBriefText(xray: TokenXrayResponseDto): String {
    val symbol = xray.token.symbol?.takeIf { it.isNotBlank() } ?: "TOKEN"
    val name = xray.token.name?.takeIf { it.isNotBlank() } ?: xray.mint.take(6)
    val verdictText = when (xray.verdict) {
        XrayVerdict.VERIFIED_RWA -> "VERIFIED RWA"
        XrayVerdict.SAFE -> "SAFE"
        XrayVerdict.CAUTION -> "CAUTION"
        XrayVerdict.DANGER -> "DANGER"
    }
    val gauge = resolveGaugeDisplay(xray)
    val priceText = formatUsdPrice(xray.market.priceUsd) ?: "N/A"
    val liquidityText = formatUsdCompact(xray.market.totalReserveInUsd)
    val sec = xray.security
    val exempt = sec.authoritiesExempted
    val mintStatus = when {
        exempt && sec.mintAuthorityEnabled -> "Exempt (RWA)"
        sec.mintAuthorityEnabled -> "Active (Risk)"
        else -> "Revoked"
    }
    val freezeStatus = when {
        exempt && sec.freezeAuthorityEnabled -> "Exempt (RWA)"
        sec.freezeAuthorityEnabled -> "Active (Risk)"
        else -> "Revoked"
    }
    return buildString {
        appendLine("SolVelt LensRug Safety Brief")
        appendLine("Token: $symbol ($name)")
        appendLine("Verdict: $verdictText · ${gauge.label}: ${gauge.score}/100 (${gauge.subtitle})")
        if (xray.rwaVerification.verified && !xray.rwaVerification.issuerName.isNullOrBlank()) {
            appendLine("Issuer: ${xray.rwaVerification.issuerName}")
        }
        appendLine("Price: $priceText | Liquidity: $liquidityText")
        appendLine("Mint Authority: $mintStatus | Freeze Authority: $freezeStatus")
        appendLine("Mint: ${xray.mint}")
        appendLine("Solscan: https://solscan.io/token/${xray.mint}")
        append("Live on-chain risk indicators — verify before trading. Data: GeckoTerminal / CoinGecko.")
    }
}

internal fun formatUsdPrice(raw: String?): String? {
    val num = raw?.toDoubleOrNull() ?: return null
    if (!num.isFinite() || num <= 0.0) return null
    return when {
        num >= 1.0 -> String.format(Locale.US, "$%,.2f", num)
        num >= 0.01 -> String.format(Locale.US, "$%.4f", num)
        else -> String.format(Locale.US, "$%.8f", num)
    }
}

internal fun formatUsdCompact(raw: String?): String {
    val num = raw?.toDoubleOrNull() ?: return "N/A"
    if (!num.isFinite() || num < 0.0) return "N/A"
    return when {
        num >= 1_000_000_000.0 -> String.format(Locale.US, "$%.2fB", num / 1_000_000_000.0)
        num >= 1_000_000.0 -> String.format(Locale.US, "$%.2fM", num / 1_000_000.0)
        num >= 1_000.0 -> String.format(Locale.US, "$%.1fK", num / 1_000.0)
        else -> String.format(Locale.US, "$%.2f", num)
    }
}

@Preview(name = "Verified RWA Light", showBackground = true)
@Preview(name = "Verified RWA Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ConvictionCardRwaPreview() {
    SolVeltTheme {
        Surface {
            ConvictionCard(
                xray = TokenXrayResponseDto(
                    mint = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh",
                    verdict = XrayVerdict.VERIFIED_RWA,
                    riskScore = 0,
                    disclaimer = "Risk Indicators (Not Financial Advice)",
                    rwaAuthorityExplainer = "NVDAx is a CoinGecko-verified Real-World Asset issued by xStocks. Regulated issuers retain mint and freeze authorities to back shares 1:1 with custody reserves.",
                    token = XrayTokenDto(name = "NVIDIA xStock", symbol = "NVDAx", decimals = 8, gtScore = 79.2),
                    market = XrayMarketDto(priceUsd = "127.99", totalReserveInUsd = "4037011.6", uniqueTraders24hTopPool = 1881),
                    security = XraySecurityDto(mintAuthority = "yes", freezeAuthority = "yes", mintAuthorityEnabled = true, freezeAuthorityEnabled = true, authoritiesExempted = true),
                    rwaVerification = XrayRwaVerificationDto(verified = true, issuerName = "xStocks"),
                    holders = XrayHoldersDto(count = 238740, distributionPercentage = mapOf("top_10" to JsonPrimitive("66.7"))),
                    trades = XrayTradesDto(totalChecked = 100, anomalousCount = 0, anomalousPct = 0.0),
                    indicators = listOf(
                        XrayIndicatorDto("VERIFIED_RWA_ISSUER", "info", "Verified RWA asset (xStocks) — regulated authorities exempt."),
                    ),
                ),
                cluster = ClusterConfig.DEVNET,
                wallet = WalletUiState.Disconnected,
                quickBuyAmountUsdc = 5L,
                quickBuySlippageBps = 100,
                quickBuyBusy = false,
                quickBuyBusyLabel = null,
                quickBuyQuote = null,
                quickBuySignature = null,
                quickBuyExplorerUrl = null,
                quickBuyError = null,
                onSelectQuickBuyAmount = {},
                onQuickBuyClick = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
