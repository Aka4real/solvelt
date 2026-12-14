package com.solvelt.app.core.system

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.annotation.DrawableRes
import com.solvelt.app.MainActivity
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface SolVeltDeepLinkTarget {
    data object PosTerminal : SolVeltDeepLinkTarget
    data object ScanToPay : SolVeltDeepLinkTarget
    data object LensRugScanner : SolVeltDeepLinkTarget
    data object PulseHub : SolVeltDeepLinkTarget
    data class RebalanceMint(val mint: String) : SolVeltDeepLinkTarget
}

/**
 * Pure JVM-testable deep-link router for SolVelt OS Quick Settings Tiles,
 * App Shortcuts, and Pulse Glance home-screen widget taps.
 */
object SolVeltDeepLinkRouter {
    fun parse(rawUri: String?): SolVeltDeepLinkTarget? {
        val text = rawUri?.trim().orEmpty()
        if (text.isEmpty()) return null
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        if (!uri.scheme.equals("solvelt", ignoreCase = true)) return null
        return when (uri.host?.lowercase()) {
            "pos" -> SolVeltDeepLinkTarget.PosTerminal
            "scan-pay" -> SolVeltDeepLinkTarget.ScanToPay
            "xray" -> SolVeltDeepLinkTarget.LensRugScanner
            "pulse" -> SolVeltDeepLinkTarget.PulseHub
            "rebalance" -> {
                val mint = extractQueryParam(uri.rawQuery, "mint") ?: return null
                SolVeltDeepLinkTarget.RebalanceMint(mint)
            }
            else -> null
        }
    }

    private fun extractQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        for (pair in rawQuery.split('&')) {
            val eqIdx = pair.indexOf('=')
            val k = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            if (k.equals(key, ignoreCase = true)) {
                val v = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
                val decoded = URLDecoder.decode(v, StandardCharsets.UTF_8.name()).trim()
                if (decoded.length in 32..44) return decoded
            }
        }
        return null
    }
}

class TapSettlePosTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "SolVelt POS"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Charge USDC"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        launchSolVeltTarget(this, "solvelt://pos", requestCode = 101)
    }
}

class LensRugXrayTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "SolVelt X-Ray"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "RWA & Risk"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        launchSolVeltTarget(this, "solvelt://xray", requestCode = 102)
    }
}

private fun launchSolVeltTarget(service: TileService, deepLink: String, requestCode: Int) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
        setClass(service, MainActivity::class.java)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val pending = PendingIntent.getActivity(
            service,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        service.startActivityAndCollapse(pending)
    } else {
        @Suppress("DEPRECATION")
        service.startActivityAndCollapse(intent)
    }
}

object SolVeltQuickTileHelper {
    fun isPinSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun requestAddTile(
        context: Context,
        serviceClass: Class<out TileService>,
        label: String,
        @DrawableRes iconRes: Int,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(
                context,
                "Open Quick Settings edit mode to drag the SolVelt tile into your panel.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val statusBar = context.getSystemService(StatusBarManager::class.java)
        if (statusBar == null) {
            Toast.makeText(context, "Quick Settings manager unavailable on this device.", Toast.LENGTH_SHORT).show()
            return
        }
        statusBar.requestAddTileService(
            ComponentName(context, serviceClass),
            label,
            Icon.createWithResource(context, iconRes),
            context.mainExecutor,
        ) { result ->
            val msg = when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                    "$label added to Quick Settings!"
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                    "$label is already in your Quick Settings."
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                    "Tile request dismissed."
                else -> "Unable to pin $label automatically."
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
}
