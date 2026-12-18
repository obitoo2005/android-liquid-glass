package io.liquidglass.core

import androidx.annotation.ColorInt
import androidx.annotation.FloatRange

/**
 * Optical bevel curvature profile controlling how the glass surface bends light near its edge.
 */
enum class RimProfile(val shaderIndex: Float) {
    /**
     * Circular toric meniscus arc (`1 - sqrt(1 - u^2)`). Zero slope in the interior core with steep
     * magnification right at the perimeter. Matches Apple iOS 26 pills, sliders, and Control Center.
     */
    TORIC(0f),

    /**
     * Progressive quadratic fillet (`0.25*u + 0.75*u^2`). Smooth magnification build-up suited to
     * large dialogs, sheets, and floating panels.
     */
    SMOOTH(1f),

    /**
     * Bipolar droplet dome (`u^1.6`). Strong continuous curvature ideal for circular FABs,
     * slider thumbs, and toggle knobs.
     */
    DROPLET(2f),
}

/**
 * Runtime rendering fidelity tier automatically chosen from device API level and capabilities.
 */
enum class LiquidGlassTier {
    /** API 33+ (Android 13+): Full AGSL RuntimeShader refraction, dispersion, Fresnel lighting & vibrancy. */
    FULL_AGSL,

    /** API 31–32 (Android 12/12L): Hardware RenderEffect blur + Canvas specular rim & tinting. */
    HARDWARE_BLUR,

    /** API 24–30 (Android 7.0–11): Translucent frosted surface with procedural rim highlight & shadow. */
    LEGACY_FROST,
}

/**
 * Immutable optical configuration describing a Liquid Glass material instance.
 *
 * Defaults closely reproduce Apple's iOS 26 Regular Liquid Glass without requiring manual tuning.
 */
data class LiquidGlassStyle(
    /** Optical thickness multiplier scaling refraction displacement [0.2 .. 2.5]. */
    @FloatRange(from = 0.2, to = 2.5)
    val glassThickness: Float = 1.0f,

    /** Edge refraction band thickness in density-independent pixels (dp). */
    val bevelWidthDp: Float = 14f,

    /** Maximum backdrop displacement magnitude along the boundary normal in dp. */
    val refractionAmountDp: Float = 20f,

    /** Gaussian backdrop blur radius in dp (0 = crystal clear optical lens). */
    val blurRadiusDp: Float = 10f,

    /** Final surface opacity [0.0 .. 1.0]. */
    @FloatRange(from = 0.0, to = 1.0)
    val opacity: Float = 1.0f,

    /** ARGB tint color blended softly across the glass body (alpha controls tint strength). */
    @ColorInt
    val tintColor: Int = packArgb(46, 255, 255, 255),

    /** Saturation boost applied to the refracted backdrop (1.0 = neutral, 1.45 = Apple vibrancy). */
    val vibrancy: Float = 1.42f,

    /** Brightness offset [-0.5 .. 0.5] applied inside the optical material pass. */
    val brightness: Float = 0.02f,

    /** Contrast multiplier [0.5 .. 1.5]. */
    val contrast: Float = 1.04f,

    /** Corner bevel geometry curve. */
    val rimProfile: RimProfile = RimProfile.TORIC,

    /** Specular rim & Fresnel lobe brightness multiplier [0.0 .. 2.0]. */
    val specularIntensity: Float = 1.0f,

    /** Wavelength-dependent RGB chromatic dispersion at the curved edge [0.0 .. 1.0]. */
    @FloatRange(from = 0.0, to = 1.0)
    val chromaticAberration: Float = 0.22f,

    /** Key light direction angle in degrees (default -135° = top-left key light, bottom-right rebound). */
    val lightAngleDegrees: Float = -135f,

    /** Ambient drop shadow elevation in dp (0 disables shadow). */
    val shadowElevationDp: Float = 14f,

    /** Ambient drop shadow opacity [0.0 .. 1.0]. */
    val shadowAlpha: Float = 0.16f,

    /** Optional caustic halo glow beneath Clear glass surfaces (e.g. `+` FAB and green toggle thumb). */
    val causticGlowAlpha: Float = 0.0f,

    /** Optional explicit dark/light mode override; null = follow system/theme. */
    val isDark: Boolean? = null,
) {
    companion object {
        /**
         * Matches Apple iOS 26 **Regular** Liquid Glass:
         * Balanced frosted legibility, rich vibrancy, crisp dual-lobe rim speculars, and subtle edge refraction.
         * Reference: Alert dialog, Photos bottom tab bar, light navigation controls.
         */
        val Regular = LiquidGlassStyle(
            glassThickness = 1.0f,
            bevelWidthDp = 16f,
            refractionAmountDp = 18f,
            blurRadiusDp = 14f,
            tintColor = packArgb(115, 248, 249, 252),
            vibrancy = 1.38f,
            brightness = 0.04f,
            contrast = 1.03f,
            rimProfile = RimProfile.SMOOTH,
            specularIntensity = 1.05f,
            chromaticAberration = 0.12f,
            shadowElevationDp = 16f,
            shadowAlpha = 0.12f,
        )

        /**
         * Matches Apple iOS 26 **Regular (Dark)** Liquid Glass.
         */
        val RegularDark = LiquidGlassStyle(
            glassThickness = 1.0f,
            bevelWidthDp = 15f,
            refractionAmountDp = 22f,
            blurRadiusDp = 14f,
            tintColor = packArgb(72, 28, 30, 36),
            vibrancy = 1.48f,
            brightness = 0.02f,
            contrast = 1.08f,
            rimProfile = RimProfile.TORIC,
            specularIntensity = 1.15f,
            chromaticAberration = 0.22f,
            shadowElevationDp = 18f,
            shadowAlpha = 0.28f,
            isDark = true,
        )

        /**
         * Matches Apple iOS 26 **Clear** Liquid Glass:
         * Minimal blur, crystal-clear interior, pronounced toric meniscus refraction, RGB dispersion,
         * and luminous specular rim + subtle caustic glow.
         * Reference: Optical grid study (sliders, menu, toggle thumb, merged capsules).
         */
        val Clear = LiquidGlassStyle(
            glassThickness = 1.25f,
            bevelWidthDp = 14f,
            refractionAmountDp = 28f,
            blurRadiusDp = 1.5f,
            tintColor = packArgb(24, 255, 255, 255),
            vibrancy = 1.18f,
            brightness = 0.03f,
            contrast = 1.05f,
            rimProfile = RimProfile.TORIC,
            specularIntensity = 1.25f,
            chromaticAberration = 0.34f,
            shadowElevationDp = 12f,
            shadowAlpha = 0.10f,
            causticGlowAlpha = 0.08f,
        )

        /**
         * Droplet lens preset tuned for small circular FABs, slider thumbs, and toggle knobs.
         */
        val Droplet = Clear.copy(
            glassThickness = 1.35f,
            bevelWidthDp = 16f,
            refractionAmountDp = 32f,
            blurRadiusDp = 0.8f,
            rimProfile = RimProfile.DROPLET,
            specularIntensity = 1.35f,
            chromaticAberration = 0.40f,
            causticGlowAlpha = 0.12f,
        )

        /**
         * Vibrant tinted glass preset (e.g. primary action pills like "Accept" / "Plant Seed").
         */
        fun tinted(
            @ColorInt color: Int,
            tintStrength: Float = 0.78f,
            isDark: Boolean = false,
        ): LiquidGlassStyle = (if (isDark) RegularDark else Regular).copy(
            blurRadiusDp = 10f,
            tintColor = packArgb(
                (tintStrength.coerceIn(0f, 1f) * 255f).toInt(),
                (color shr 16) and 0xFF,
                (color shr 8) and 0xFF,
                color and 0xFF,
            ),
            specularIntensity = 1.15f,
            chromaticAberration = 0.14f,
        )
    }

    /**
     * Returns an accessibility-safe copy honoring reduced transparency and/or dark theme overrides.
     */
    fun adaptForAccessibility(
        reduceTransparency: Boolean,
        isDarkTheme: Boolean,
    ): LiquidGlassStyle {
        val effectiveDark = isDark ?: isDarkTheme
        if (!reduceTransparency) {
            return if (effectiveDark && tintColor == Regular.tintColor) {
                copy(tintColor = RegularDark.tintColor, isDark = true)
            } else {
                copy(isDark = effectiveDark)
            }
        }
        // High-opacity accessible backing preserving rim geometry and contrast
        val solidColor = if (effectiveDark) {
            packArgb(232, 30, 32, 38)
        } else {
            packArgb(236, 245, 246, 250)
        }
        return copy(
            blurRadiusDp = 0f,
            refractionAmountDp = 0f,
            chromaticAberration = 0f,
            tintColor = solidColor,
            specularIntensity = 0.45f,
            isDark = effectiveDark,
        )
    }
}

private fun packArgb(alpha: Int, red: Int, green: Int, blue: Int): Int =
    (alpha shl 24) or (red shl 16) or (green shl 8) or blue
