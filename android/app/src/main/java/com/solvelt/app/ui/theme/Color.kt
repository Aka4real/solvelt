package com.solvelt.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// ---- Brand palette -------------------------------------------------------------------------
// Obsidian-slate dark surfaces and porcelain light surfaces anchored by SolVelt electric
// violet (primary) and Solana mint (tertiary).

internal val LightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF5236E8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEBE6FF),
    onPrimaryContainer = Color(0xFF1A0764),
    inversePrimary = Color(0xFF8B7BFF),
    secondary = Color(0xFF505568),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8ECF5),
    onSecondaryContainer = Color(0xFF1A1E2B),
    tertiary = Color(0xFF007A62),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCFFAEA),
    onTertiaryContainer = Color(0xFF00211A),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF450A0A),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF11131A),
    surface = Color(0xFFF7F8FC),
    onSurface = Color(0xFF11131A),
    surfaceVariant = Color(0xFFE5E8F2),
    onSurfaceVariant = Color(0xFF555B70),
    surfaceTint = Color(0xFF5236E8),
    inverseSurface = Color(0xFF1C202B),
    inverseOnSurface = Color(0xFFF3F4F8),
    outline = Color(0xFF9AA1B6),
    outlineVariant = Color(0xFFDFE3EE),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFECEFF6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF1F3F9),
    surfaceContainerHigh = Color(0xFFE8ECF4),
    surfaceContainerHighest = Color(0xFFE0E4EE),
)

internal val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF8B7BFF),
    onPrimary = Color(0xFF0E0929),
    primaryContainer = Color(0xFF251E4D),
    onPrimaryContainer = Color(0xFFE0DAFF),
    inversePrimary = Color(0xFF5236E8),
    secondary = Color(0xFFB4B9CE),
    onSecondary = Color(0xFF1E2230),
    secondaryContainer = Color(0xFF232736),
    onSecondaryContainer = Color(0xFFE3E6F2),
    tertiary = Color(0xFF2CE5B5),
    onTertiary = Color(0xFF00382B),
    tertiaryContainer = Color(0xFF0D352B),
    onTertiaryContainer = Color(0xFFA7FDE4),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF3B1218),
    onErrorContainer = Color(0xFFFECACA),
    background = Color(0xFF0B0C10),
    onBackground = Color(0xFFF3F4F8),
    surface = Color(0xFF0B0C10),
    onSurface = Color(0xFFF3F4F8),
    surfaceVariant = Color(0xFF1F2330),
    onSurfaceVariant = Color(0xFF9EA4B8),
    surfaceTint = Color(0xFF8B7BFF),
    inverseSurface = Color(0xFFF3F4F8),
    inverseOnSurface = Color(0xFF13151C),
    outline = Color(0xFF4B5166),
    outlineVariant = Color(0xFF262A38),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF282C3A),
    surfaceDim = Color(0xFF090A0E),
    surfaceContainerLowest = Color(0xFF07080B),
    surfaceContainerLow = Color(0xFF13151C),
    surfaceContainer = Color(0xFF191C26),
    surfaceContainerHigh = Color(0xFF212533),
    surfaceContainerHighest = Color(0xFF2B3042),
)

// ---- Semantic roles beyond the M3 scheme ---------------------------------------------------

/**
 * Roles Material 3 does not define: transaction/settlement outcomes and the Devnet "sandbox"
 * accent (so Devnet is always visually distinct from Mainnet). Read via `MaterialTheme.semantic`.
 */
@Immutable
data class SolVeltSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val sandbox: Color,
    val onSandbox: Color,
    val sandboxContainer: Color,
    val onSandboxContainer: Color,
)

internal val LightSemanticColors = SolVeltSemanticColors(
    success = Color(0xFF15803D),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF052E16),
    warning = Color(0xFFB45309),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF451A03),
    sandbox = Color(0xFFB45309),
    onSandbox = Color(0xFFFFFFFF),
    sandboxContainer = Color(0xFFFEF3C7),
    onSandboxContainer = Color(0xFF78350F),
)

internal val DarkSemanticColors = SolVeltSemanticColors(
    success = Color(0xFF34D399),
    onSuccess = Color(0xFF022C22),
    successContainer = Color(0xFF0C3125),
    onSuccessContainer = Color(0xFFA7F3D0),
    warning = Color(0xFFFBBF24),
    onWarning = Color(0xFF3B2600),
    warningContainer = Color(0xFF362709),
    onWarningContainer = Color(0xFFFDE68A),
    sandbox = Color(0xFFF59E0B),
    onSandbox = Color(0xFF2E1900),
    sandboxContainer = Color(0xFF2D1F08),
    onSandboxContainer = Color(0xFFFCD34D),
)
