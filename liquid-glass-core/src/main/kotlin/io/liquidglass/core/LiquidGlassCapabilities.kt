package io.liquidglass.core

import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * Detects device rendering tier and accessibility preferences for Liquid Glass.
 */
object LiquidGlassCapabilities {

    /**
     * Returns the highest supported native rendering tier for the current Android API level.
     */
    fun detectTier(sdkInt: Int = Build.VERSION.SDK_INT): LiquidGlassTier = when {
        sdkInt >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassTier.FULL_AGSL
        sdkInt >= Build.VERSION_CODES.S -> LiquidGlassTier.HARDWARE_BLUR
        else -> LiquidGlassTier.LEGACY_FROST
    }

    /**
     * True when the device supports full GPU-accelerated AGSL RuntimeShader refraction.
     */
    fun supportsFullAgsl(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.TIRAMISU

    /**
     * True when the user has enabled system-wide animation reduction in Developer Options / Accessibility.
     */
    fun isReduceMotionEnabled(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scale == 0f
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Heuristic accessibility check for high-contrast text preferences.
     */
    fun isHighContrastPreferred(context: Context): Boolean {
        return try {
            Settings.Secure.getInt(
                context.contentResolver,
                "high_text_contrast_enabled",
                0
            ) == 1
        } catch (_: Throwable) {
            false
        }
    }
}
