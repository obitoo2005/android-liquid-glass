package io.liquidglass.core

import android.graphics.RenderEffect
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * API-safe, stateful GPU effect controller managing [RenderEffect] pipelines without
 * leaking `android.graphics.RuntimeShader` references onto API < 33 class verification.
 *
 * All API 33+ calls live strictly inside [LiquidGlassAgslBackend] (`@RequiresApi(33)`),
 * and all API 31+ blur calls live strictly inside [LiquidGlassHardwareBlurBackend] (`@RequiresApi(31)`).
 */
class LiquidGlassEffectController {

    private var agslBackend: Any? = null
    private var cachedSingleEffect: RenderEffect? = null
    private var lastSingleKey: Long = 0L

    private var cachedGroupEffect: RenderEffect? = null
    private var lastGroupKey: Long = 0L

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requireAgslBackend(): LiquidGlassAgslBackend {
        val existing = agslBackend
        if (existing is LiquidGlassAgslBackend) return existing
        return LiquidGlassAgslBackend().also { agslBackend = it }
    }

    /**
     * Computes the required backdrop recording padding (px) so edge refraction and blur
     * never clamp to black or transparent pixels outside the glass boundary.
     */
    fun computePaddingPx(style: LiquidGlassStyle, density: Float): Float {
        val refractPx = style.refractionAmountDp * density * style.glassThickness
        val blurPx = style.blurRadiusDp * density * 2.5f
        return maxOf(refractPx, blurPx, 4f * density).coerceAtMost(128f * density)
    }

    /**
     * True when the AGSL RuntimeShader backend is available and has not failed on this device.
     */
    fun isAgslAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (LiquidGlassDiagnostics.forceGlesBackend) return false
        return try {
            requireAgslBackend().isAvailable()
        } catch (t: Throwable) {
            LiquidGlassDiagnostics.updateAgslStatus(ShaderCompileStatus.FAILED)
            LiquidGlassDiagnostics.recordError("AGSL", "AGSL backend probe failed", t)
            false
        }
    }

    /**
     * Builds or reuses the hardware [RenderEffect] chain for a single Liquid Glass surface.
     * On API 33+ uses [LiquidGlassAgslBackend]; on API 31–32 (or if AGSL fails) returns
     * a safe hardware blur fallback via [LiquidGlassHardwareBlurBackend].
     */
    @RequiresApi(Build.VERSION_CODES.S)
    fun buildSingleSurfaceEffect(
        style: LiquidGlassStyle,
        widthPx: Float,
        heightPx: Float,
        paddingPx: Float,
        density: Float,
        cornerRadiiPx: FloatArray,
        sdfTexture: LiquidGlassShapeSdf.SdfTexture? = null,
        touchX: Float = -1000f,
        touchY: Float = -1000f,
        touchIntensity: Float = 0f,
        isDarkTheme: Boolean = false,
    ): RenderEffect? {
        val blurPx = (style.blurRadiusDp * density).coerceAtLeast(0f)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || LiquidGlassDiagnostics.forceGlesBackend) {
            return LiquidGlassHardwareBlurBackend.createBlurEffect(blurPx)
        }

        // Fast dirty-check cache key so static frames avoid rebuilding RenderEffect chains
        var key = 17L
        key = 31L * key + widthPx.toBits()
        key = 31L * key + heightPx.toBits()
        key = 31L * key + paddingPx.toBits()
        key = 31L * key + style.hashCode()
        key = 31L * key + (cornerRadiiPx.getOrElse(0) { 0f }).toBits()
        key = 31L * key + (cornerRadiiPx.getOrElse(1) { 0f }).toBits()
        key = 31L * key + (sdfTexture?.hashCode() ?: 0)
        key = 31L * key + (touchIntensity * 255f).toInt()
        if (touchIntensity > 0.001f) {
            key = 31L * key + touchX.toInt()
            key = 31L * key + touchY.toInt()
        }
        key = 31L * key + if (isDarkTheme) 1 else 0

        if (key == lastSingleKey && cachedSingleEffect != null) {
            return cachedSingleEffect
        }

        val effect = requireAgslBackend().buildSingleSurfaceEffect(
            style = style,
            widthPx = widthPx,
            heightPx = heightPx,
            paddingPx = paddingPx,
            density = density,
            cornerRadiiPx = cornerRadiiPx,
            sdfTexture = sdfTexture,
            touchX = touchX,
            touchY = touchY,
            touchIntensity = touchIntensity,
            isDarkTheme = isDarkTheme,
        ) ?: return LiquidGlassHardwareBlurBackend.createBlurEffect(blurPx)

        lastSingleKey = key
        cachedSingleEffect = effect
        return effect
    }

    /**
     * Builds or reuses the hardware [RenderEffect] for an organic merged [LiquidGlassGroup].
     * Strictly isolated to API 33+ via [LiquidGlassAgslBackend]. Returns `null` if unavailable.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun buildGroupMergeEffect(
        style: LiquidGlassStyle,
        groupWidthPx: Float,
        groupHeightPx: Float,
        paddingPx: Float,
        shapes: List<GlassGroupShape>,
        mergeRadiusPx: Float,
        density: Float,
        sdfTexture: LiquidGlassShapeSdf.SdfTexture? = null,
        isDarkTheme: Boolean = false,
    ): RenderEffect? {
        if (LiquidGlassDiagnostics.forceGlesBackend) return null
        val effect = requireAgslBackend().buildGroupMergeEffect(
            style = style,
            groupWidthPx = groupWidthPx,
            groupHeightPx = groupHeightPx,
            paddingPx = paddingPx,
            shapes = shapes,
            mergeRadiusPx = mergeRadiusPx,
            density = density,
            sdfTexture = sdfTexture,
            isDarkTheme = isDarkTheme,
        )
        cachedGroupEffect = effect
        return effect
    }

    /** Invalidates cached RenderEffects (e.g. when configuration/density changes). */
    fun invalidate() {
        lastSingleKey = 0L
        lastGroupKey = 0L
        cachedSingleEffect = null
        cachedGroupEffect = null
    }
}
