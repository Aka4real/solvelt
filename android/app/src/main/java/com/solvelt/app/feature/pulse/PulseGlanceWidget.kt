package com.solvelt.app.feature.pulse

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import com.solvelt.app.R
import com.solvelt.app.core.ui.DataProvider
import com.solvelt.app.ui.theme.DarkColorScheme
import com.solvelt.app.ui.theme.DarkSemanticColors
import com.solvelt.app.ui.theme.LightColorScheme
import com.solvelt.app.ui.theme.LightSemanticColors

private val SolVeltGlanceColors = ColorProviders(
    light = LightColorScheme,
    dark = DarkColorScheme,
)

private val GlanceSuccessContainer = ColorProvider(
    day = LightSemanticColors.successContainer,
    night = DarkSemanticColors.successContainer,
)

private val GlanceOnSuccessContainer = ColorProvider(
    day = LightSemanticColors.onSuccessContainer,
    night = DarkSemanticColors.onSuccessContainer,
)

private val GlanceSuccessText = ColorProvider(
    day = LightSemanticColors.success,
    night = DarkSemanticColors.success,
)

private val GlanceErrorContainer = ColorProvider(
    day = LightColorScheme.errorContainer,
    night = DarkColorScheme.errorContainer,
)

private val GlanceOnErrorContainer = ColorProvider(
    day = LightColorScheme.onErrorContainer,
    night = DarkColorScheme.onErrorContainer,
)

private val GlanceTonalTile = ColorProvider(
    day = LightColorScheme.surfaceContainerHigh,
    night = DarkColorScheme.surfaceContainerHigh,
)

/**
 * Compact 4x2 SolVelt Pulse Home-Screen Widget built 100% with Jetpack Glance 1.2.0.
 * Displays layered atmospheric soundwave curves behind active handle/SGT badge,
 * hero USD balance with PnL & asset pills, clickable Top Crypto & RWA movers
 * deep-linking to `solvelt://rebalance?mint=<mint>`, manual Refresh, and "Data by CoinGecko".
 */
class PulseGlanceWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = PulseWidgetStore.readSnapshot(context)
        provideContent {
            val snapshot by PulseWidgetStore.snapshotFlow(context).collectAsState(initial = initial)
            GlanceTheme(colors = SolVeltGlanceColors) {
                PulseWidgetRoot(context = context, snapshot = snapshot)
            }
        }
    }
}

@Composable
private fun PulseWidgetRoot(
    context: Context,
    snapshot: PulseWidgetSnapshot,
) {
    val openPulseIntent = deepLinkIntent(context, "solvelt://pulse")

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(24.dp),
    ) {
        Image(
            provider = ImageProvider(R.drawable.bg_pulse_soundwave),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize(),
        )

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Top bar: .skr handle + streamlined SGT ✓ pill + compact Refresh pill
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(actionStartActivity(openPulseIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = PulseFormatter.displayHandle(snapshot.skrHandle, snapshot.walletAddress),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    if (snapshot.sgtChecked && snapshot.hasSgt) {
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = "SGT ✓",
                            style = TextStyle(
                                color = GlanceOnSuccessContainer,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            modifier = GlanceModifier
                                .background(GlanceSuccessContainer)
                                .cornerRadius(999.dp)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            maxLines = 1,
                        )
                    }
                }

                Spacer(GlanceModifier.width(6.dp))

                Text(
                    text = if (snapshot.isRefreshing) "Sync…" else "Refresh",
                    style = TextStyle(
                        color = GlanceTheme.colors.onPrimaryContainer,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = GlanceModifier
                        .background(GlanceTheme.colors.primaryContainer)
                        .cornerRadius(999.dp)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                        .clickable(actionRunCallback<RefreshPulseAction>()),
                    maxLines = 1,
                )
            }

            Spacer(GlanceModifier.height(6.dp))

            if (snapshot.walletAddress.isNullOrBlank()) {
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxWidth()
                        .clickable(actionStartActivity(openPulseIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "SolVelt Pulse",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = "Tap to connect your Solana wallet for live portfolio, RWA movers & .skr pulse.",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp,
                        ),
                        maxLines = 2,
                    )
                }
            } else {
                // Hero balance row: Primary USD Balance (24.sp bold) + PnL pill & Assets pill
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity(openPulseIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = PulseFormatter.formatUsd(snapshot.totalValueUsd),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1,
                    )

                    Spacer(GlanceModifier.width(6.dp))

                    val totalPnl = if (snapshot.pnlAvailable) {
                        PulseFormatter.combinedPnlUsd(snapshot.realizedPnlUsd, snapshot.unrealizedPnlUsd)
                    } else {
                        null
                    }
                    val pnlBg = when {
                        totalPnl == null -> GlanceTonalTile
                        totalPnl >= 0.0 -> GlanceSuccessContainer
                        else -> GlanceErrorContainer
                    }
                    val pnlFg = when {
                        totalPnl == null -> GlanceTheme.colors.onSurfaceVariant
                        totalPnl >= 0.0 -> GlanceOnSuccessContainer
                        else -> GlanceOnErrorContainer
                    }
                    val pnlArrow = when {
                        totalPnl == null -> ""
                        totalPnl >= 0.0 -> "▲ "
                        else -> "▼ "
                    }
                    Text(
                        text = if (totalPnl != null) {
                            "$pnlArrow${PulseFormatter.formatSignedUsd(totalPnl)}"
                        } else {
                            "PnL —"
                        },
                        style = TextStyle(
                            color = pnlFg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        modifier = GlanceModifier
                            .background(pnlBg)
                            .cornerRadius(999.dp)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        maxLines = 1,
                    )

                    Spacer(GlanceModifier.width(4.dp))

                    val assetWord = if (snapshot.totalHoldings == 1) "asset" else "assets"
                    Text(
                        text = "${snapshot.totalHoldings} $assetWord",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = GlanceModifier
                            .background(GlanceTonalTile)
                            .cornerRadius(999.dp)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        maxLines = 1,
                    )
                }

                Spacer(GlanceModifier.height(8.dp))

                // Balanced 2-column bottom Top Crypto & Top RWA streamlined pills
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MoverChip(
                        title = "CRYPTO",
                        symbol = snapshot.topCryptoSymbol,
                        changePct = snapshot.topCryptoChangePct,
                        mint = snapshot.topCryptoMint,
                        context = context,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    MoverChip(
                        title = "RWA",
                        symbol = snapshot.topRwaSymbol,
                        changePct = snapshot.topRwaChangePct,
                        mint = snapshot.topRwaMint,
                        context = context,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
            }

            Spacer(GlanceModifier.height(6.dp))

            // Bottom status footer: Updated HH:mm + visible hyperlinked "Data by CoinGecko"
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val updatedTag = formatWidgetUpdatedTime(snapshot.updatedAtIso)
                val statusText = snapshot.lastError?.takeIf { it.isNotBlank() } ?: updatedTag
                Text(
                    text = statusText,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                    ),
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(actionStartActivity(openPulseIntent)),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = "Data by CoinGecko",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                    ),
                    modifier = GlanceModifier.clickable(actionStartActivity(coinGeckoIntent())),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun formatWidgetUpdatedTime(iso: String?): String {
    if (iso.isNullOrBlank()) return "Ready"
    return runCatching {
        val instant = java.time.Instant.parse(iso.trim())
        val formatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
        "Updated ${formatter.format(java.util.Date.from(instant))}"
    }.getOrElse { "Synced" }
}

@Composable
private fun MoverChip(
    title: String,
    symbol: String?,
    changePct: Double?,
    mint: String?,
    context: Context,
    modifier: GlanceModifier = GlanceModifier,
) {
    val clickAction = if (mint != null) {
        actionStartActivity(deepLinkIntent(context, PulseFormatter.buildRebalanceUri(mint)))
    } else {
        actionStartActivity(deepLinkIntent(context, "solvelt://pulse"))
    }
    val pctColor = when {
        changePct == null -> GlanceTheme.colors.onSurfaceVariant
        changePct >= 0.0 -> GlanceSuccessText
        else -> GlanceTheme.colors.error
    }
    val pctArrow = when {
        changePct == null -> ""
        changePct >= 0.0 -> "▲ "
        else -> "▼ "
    }

    Column(
        modifier = modifier
            .background(GlanceTonalTile)
            .cornerRadius(12.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clickable(clickAction),
    ) {
        Text(
            text = title,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        Spacer(GlanceModifier.height(1.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = symbol ?: "—",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1,
            )
            Text(
                text = "$pctArrow${PulseFormatter.formatSignedPct(changePct)}",
                style = TextStyle(
                    color = pctColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}

private fun deepLinkIntent(context: Context, rawUri: String): Intent =
    Intent(Intent.ACTION_VIEW, rawUri.toUri()).apply {
        setPackage(context.packageName)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

private fun coinGeckoIntent(): Intent =
    Intent(Intent.ACTION_VIEW, DataProvider.CoinGecko.url.toUri()).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }

class RefreshPulseAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val wallet = PulseWidgetStore.readActiveWallet(context)
        if (wallet == null) {
            PulseWidgetStore.clearWalletData(context)
            runCatching { PulseGlanceWidget().updateAll(context) }
            return
        }
        PulseWidgetStore.setRefreshing(context, true)
        runCatching { PulseGlanceWidget().updateAll(context) }
        PulseSyncWorker.syncWalletSnapshot(context, wallet)
    }
}
