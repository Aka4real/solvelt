package com.solvelt.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// ---- Brand palette -------------------------------------------------------------------------
// Violet (primary) + teal (tertiary) on a faintly violet neutral surface ladder.

internal val LightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF5B3FD9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6DEFF),
    onPrimaryContainer = Color(0xFF1B0064),
    inversePrimary = Color(0xFFCBBEFF),
    secondary = Color(0xFF5E5C71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4E0F9),
    onSecondaryContainer = Color(0xFF1A192B),
    tertiary = Color(0xFF006B5E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF9CF2E0),
    onTertiaryContainer = Color(0xFF00201B),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFCF8FF),
    onBackground = Color(0xFF1C1B20),
    surface = Color(0xFFFCF8FF),
    onSurface = Color(0xFF1C1B20),
    surfaceVariant = Color(0xFFE5E0EC),
    onSurfaceVariant = Color(0xFF48454E),
    surfaceTint = Color(0xFF5B3FD9),
    inverseSurface = Color(0xFF313036),
    inverseOnSurface = Color(0xFFF3EFF7),
    outline = Color(0xFF79757F),
    outlineVariant = Color(0xFFC9C4CF),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFCF8FF),
    surfaceDim = Color(0xFFDCD8E0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2FA),
    surfaceContainer = Color(0xFFF0ECF4),
    surfaceContainerHigh = Color(0xFFEAE6EF),
    surfaceContainerHighest = Color(0xFFE4E1E9),
)

internal val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFCBBEFF),
    onPrimary = Color(0xFF31149B),
    primaryContainer = Color(0xFF4A2BC4),
    onPrimaryContainer = Color(0xFFE6DEFF),
    inversePrimary = Color(0xFF5B3FD9),
    secondary = Color(0xFFC8C4DC),
    onSecondary = Color(0xFF302F42),
    secondaryContainer = Color(0xFF464559),
    onSecondaryContainer = Color(0xFFE4E0F9),
    tertiary = Color(0xFF80D5C4),
    onTertiary = Color(0xFF00382F),
    tertiaryContainer = Color(0xFF005046),
    onTertiaryContainer = Color(0xFF9CF2E0),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF141318),
    onBackground = Color(0xFFE5E1E9),
    surface = Color(0xFF141318),
    onSurface = Color(0xFFE5E1E9),
    surfaceVariant = Color(0xFF48454E),
    onSurfaceVariant = Color(0xFFC9C4CF),
    surfaceTint = Color(0xFFCBBEFF),
    inverseSurface = Color(0xFFE5E1E9),
    inverseOnSurface = Color(0xFF313036),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF48454E),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A383E),
    surfaceDim = Color(0xFF141318),
    surfaceContainerLowest = Color(0xFF0F0E13),
    surfaceContainerLow = Color(0xFF1C1B20),
    surfaceContainer = Color(0xFF201F25),
    surfaceContainerHigh = Color(0xFF2B292F),
    surfaceContainerHighest = Color(0xFF36343A),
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
    success = Color(0xFF1B6C3A),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFA6F4B8),
    onSuccessContainer = Color(0xFF00210D),
    warning = Color(0xFF7A5900),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFDEA3),
    onWarningContainer = Color(0xFF261900),
    sandbox = Color(0xFF9A4A00),
    onSandbox = Color(0xFFFFFFFF),
    sandboxContainer = Color(0xFFFFDCC3),
    onSandboxContainer = Color(0xFF311300),
)

internal val DarkSemanticColors = SolVeltSemanticColors(
    success = Color(0xFF8BD79E),
    onSuccess = Color(0xFF003919),
    successContainer = Color(0xFF00522A),
    onSuccessContainer = Color(0xFFA6F4B8),
    warning = Color(0xFFEFC048),
    onWarning = Color(0xFF402D00),
    warningContainer = Color(0xFF5C4300),
    onWarningContainer = Color(0xFFFFDEA3),
    sandbox = Color(0xFFFFB787),
    onSandbox = Color(0xFF512300),
    sandboxContainer = Color(0xFF743500),
    onSandboxContainer = Color(0xFFFFDCC3),
)
