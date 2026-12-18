package io.liquidglass.compose

import androidx.compose.runtime.compositionLocalOf

/**
 * Accessibility overrides controlling Liquid Glass transparency and motion across a Compose subtree.
 */
data class LiquidGlassAccessibilityState(
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false,
    val highContrast: Boolean = false,
)

/**
 * CompositionLocal providing app-wide or subtree-scoped Liquid Glass accessibility settings.
 */
val LocalLiquidGlassAccessibility = compositionLocalOf {
    LiquidGlassAccessibilityState()
}
