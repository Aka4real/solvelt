package com.solvelt.app.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import android.os.Build
import androidx.compose.ui.platform.LocalContext

internal val LocalSolVeltSemanticColors = staticCompositionLocalOf { LightSemanticColors }

/** Semantic roles (success, warning, sandbox) alongside the standard M3 color scheme. */
val MaterialTheme.semantic: SolVeltSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalSolVeltSemanticColors.current

/**
 * Spring specs shared across the app so motion feels consistent.
 * `spatial` is a slightly bouncy spring for movement and size; `effects` is critically damped for
 * color and alpha, which should never overshoot.
 */
object SolVeltMotion {
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.78f, stiffness = 400f)
    fun <T> effects(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 1400f)
}

@Composable
fun SolVeltTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Off by default so the SolVelt brand palette shows. Enable to follow the wallpaper on Android 12+.
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSolVeltSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
