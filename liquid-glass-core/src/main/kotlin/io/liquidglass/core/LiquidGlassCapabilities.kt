package io.liquidglass.core

import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * Detects device rendering tier, optical backend selection, and accessibility preferences.
 */
object LiquidGlassCapabilities {

    /**
     * Returns the legacy API-based rendering tier for the current Android API level.
     * Note: On API 31–32 (and 24–30), [selectBackend] promotes devices with working OpenGL ES
     * to full optical refraction (`OPEN_GL_ES_3` / `OPEN_GL_ES_2`).
     */
    fun detectTier(sdkInt: Int = Build.VERSION.SDK_INT): LiquidGlassTier = when {
        sdkInt >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassTier.FULL_AGSL
        sdkInt >= Build.VERSION_CODES.S -> LiquidGlassTier.HARDWARE_BLUR
        else -> LiquidGlassTier.LEGACY_FROST
    }

    /**
     * Selects the best functional optical backend taking runtime availability and user overrides into account.
     */
    fun selectBackend(
        sdkInt: Int = Build.VERSION.SDK_INT,
        agslAvailable: Boolean = sdkInt >= Build.VERSION_CODES.TIRAMISU,
        glesAvailable: Boolean = true,
        glesIsEs30: Boolean = true,
        forceGles: Boolean = LiquidGlassDiagnostics.forceGlesBackend,
    ): LiquidGlassBackend = when {
        !forceGles && sdkInt >= Build.VERSION_CODES.TIRAMISU && agslAvailable -> LiquidGlassBackend.AGSL
        glesAvailable && glesIsEs30 -> LiquidGlassBackend.OPEN_GL_ES_3
        glesAvailable -> LiquidGlassBackend.OPEN_GL_ES_2
        sdkInt >= Build.VERSION_CODES.S -> LiquidGlassBackend.HARDWARE_BLUR
        else -> LiquidGlassBackend.LEGACY_FROST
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
