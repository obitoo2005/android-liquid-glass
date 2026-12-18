package io.liquidglass.core

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Strictly isolated API 33+ (Android 13+) AGSL `RuntimeShader` backend.
 *
 * Keeping all [RuntimeShader] field types and method calls inside this `@RequiresApi(33)`
 * class prevents ART class verification / `NoClassDefFoundError` on Android 12 (API 31/32)
 * and earlier devices.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LiquidGlassAgslBackend {

    private var singleShader: RuntimeShader? = null
    private var groupShader: RuntimeShader? = null
    private var dummySdfShader: BitmapShader? = null
    private var failed: Boolean = false

    private fun getDummySdfShader(): BitmapShader {
        return dummySdfShader ?: run {
            val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
                setPixel(0, 0, Color.argb(255, 128, 128, 0))
            }
            BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                dummySdfShader = it
            }
        }
    }

    fun isAvailable(): Boolean = !failed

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
        if (failed) return null
        return try {
            val shader = singleShader ?: run {
                LiquidGlassDiagnostics.updateAgslStatus(ShaderCompileStatus.COMPILING)
                RuntimeShader(LiquidGlassShaders.SINGLE_SURFACE_AGSL).also {
                    singleShader = it
                    LiquidGlassDiagnostics.updateAgslStatus(ShaderCompileStatus.COMPILED)
                }
            }

            val (lx, ly) = LiquidGlassMath.lightDirectionVector(style.lightAngleDegrees)
            val tint = style.tintColor
            val darkFlag = if (style.isDark ?: isDarkTheme) 1.0f else 0.0f
            val blurPx = (style.blurRadiusDp * density).coerceAtLeast(0f)

            shader.setFloatUniform("uSize", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
            shader.setFloatUniform("uPadding", paddingPx.coerceAtLeast(0f))
            shader.setFloatUniform(
                "uCornerRadii",
                cornerRadiiPx.getOrElse(0) { 0f },
                cornerRadiiPx.getOrElse(1) { 0f },
                cornerRadiiPx.getOrElse(2) { 0f },
                cornerRadiiPx.getOrElse(3) { 0f },
            )
            if (sdfTexture != null) {
                shader.setInputShader("sdfTexture", sdfTexture.shader)
                shader.setFloatUniform("uUseSdfTexture", 1.0f)
                shader.setFloatUniform("uSdfRange", sdfTexture.sdfRangePx)
            } else {
                shader.setInputShader("sdfTexture", getDummySdfShader())
                shader.setFloatUniform("uUseSdfTexture", 0.0f)
                shader.setFloatUniform("uSdfRange", 32.0f)
            }
            shader.setFloatUniform("uBevelWidth", (style.bevelWidthDp * density).coerceAtLeast(1f))
            shader.setFloatUniform("uRefractionAmount", style.refractionAmountDp * density)
            shader.setFloatUniform("uChromaticAberration", style.chromaticAberration.coerceIn(0f, 1f))
            shader.setFloatUniform("uRimProfile", style.rimProfile.shaderIndex)
            shader.setFloatUniform("uSpecularIntensity", style.specularIntensity.coerceAtLeast(0f))
            shader.setFloatUniform("uGlassThickness", style.glassThickness.coerceIn(0.2f, 2.5f))
            shader.setFloatUniform("uLightDir", lx, ly)
            shader.setFloatUniform(
                "uTintColor",
                Color.red(tint) / 255f,
                Color.green(tint) / 255f,
                Color.blue(tint) / 255f,
                Color.alpha(tint) / 255f,
            )
            shader.setFloatUniform("uVibrancy", style.vibrancy)
            shader.setFloatUniform("uBrightness", style.brightness)
            shader.setFloatUniform("uContrast", style.contrast)
            shader.setFloatUniform("uDarkMode", darkFlag)
            shader.setFloatUniform("uTouchPos", touchX, touchY)
            shader.setFloatUniform("uTouchIntensity", touchIntensity.coerceIn(0f, 1f))
            shader.setFloatUniform("uOpacity", style.opacity.coerceIn(0f, 1f))

            val opticalEffect = RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
            if (blurPx > 0.5f) {
                val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                RenderEffect.createChainEffect(opticalEffect, blurEffect)
            } else {
                opticalEffect
            }
        } catch (t: Throwable) {
            failed = true
            LiquidGlassDiagnostics.updateAgslStatus(ShaderCompileStatus.FAILED)
            LiquidGlassDiagnostics.recordError("AGSL", "Single-surface shader failed; falling back", t)
            null
        }
    }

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
        if (failed) return null
        return try {
            val shader = groupShader ?: run {
                RuntimeShader(LiquidGlassShaders.GROUP_MERGE_AGSL).also {
                    groupShader = it
                }
            }

            val count = shapes.size.coerceAtMost(8)
            val (lx, ly) = LiquidGlassMath.lightDirectionVector(style.lightAngleDegrees)
            val tint = style.tintColor
            val darkFlag = if (style.isDark ?: isDarkTheme) 1.0f else 0.0f

            shader.setFloatUniform("uGroupSize", groupWidthPx.coerceAtLeast(1f), groupHeightPx.coerceAtLeast(1f))
            shader.setFloatUniform("uPadding", paddingPx.coerceAtLeast(0f))
            if (sdfTexture != null) {
                shader.setInputShader("sdfTexture", sdfTexture.shader)
                shader.setFloatUniform("uUseSdfTexture", 1.0f)
                shader.setFloatUniform("uSdfRange", sdfTexture.sdfRangePx)
            } else {
                shader.setInputShader("sdfTexture", getDummySdfShader())
                shader.setFloatUniform("uUseSdfTexture", 0.0f)
                shader.setFloatUniform("uSdfRange", 32.0f)
            }
            shader.setIntUniform("uShapeCount", count)
            shader.setFloatUniform("uMergeRadius", mergeRadiusPx.coerceAtLeast(0f))
            shader.setFloatUniform("uBevelWidth", (style.bevelWidthDp * density).coerceAtLeast(1f))
            shader.setFloatUniform("uRefractionAmount", style.refractionAmountDp * density)
            shader.setFloatUniform("uChromaticAberration", style.chromaticAberration.coerceIn(0f, 1f))
            shader.setFloatUniform("uSpecularIntensity", style.specularIntensity.coerceAtLeast(0f))
            shader.setFloatUniform("uLightDir", lx, ly)
            shader.setFloatUniform(
                "uTintColor",
                Color.red(tint) / 255f,
                Color.green(tint) / 255f,
                Color.blue(tint) / 255f,
                Color.alpha(tint) / 255f,
            )
            shader.setFloatUniform("uVibrancy", style.vibrancy)
            shader.setFloatUniform("uDarkMode", darkFlag)

            var r0 = 0f; var r1 = 0f; var r2 = 0f; var r3 = 0f
            var r4 = 0f; var r5 = 0f; var r6 = 0f; var r7 = 0f
            for (i in 0 until 8) {
                val s = shapes.getOrNull(i)
                shader.setFloatUniform(
                    "uShapes$i",
                    s?.centerX ?: -10000f,
                    s?.centerY ?: -10000f,
                    s?.halfWidth ?: 0f,
                    s?.halfHeight ?: 0f,
                )
                val rad = s?.cornerRadius ?: 0f
                when (i) {
                    0 -> r0 = rad; 1 -> r1 = rad; 2 -> r2 = rad; 3 -> r3 = rad
                    4 -> r4 = rad; 5 -> r5 = rad; 6 -> r6 = rad; 7 -> r7 = rad
                }
            }
            shader.setFloatUniform("uRadiiA", r0, r1, r2, r3)
            shader.setFloatUniform("uRadiiB", r4, r5, r6, r7)

            val mergeEffect = RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
            val blurPx = (style.blurRadiusDp * density).coerceAtLeast(0f)

            if (blurPx > 0.5f) {
                val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                RenderEffect.createChainEffect(mergeEffect, blurEffect)
            } else {
                mergeEffect
            }
        } catch (t: Throwable) {
            failed = true
            LiquidGlassDiagnostics.updateAgslStatus(ShaderCompileStatus.FAILED)
            LiquidGlassDiagnostics.recordError("AGSL", "Group merge shader failed; falling back", t)
            null
        }
    }

    companion object {
        fun enableLinearFilter(shader: BitmapShader) {
            try {
                shader.filterMode = BitmapShader.FILTER_MODE_LINEAR
            } catch (t: Throwable) {
                LiquidGlassDiagnostics.recordError("AGSL", "Failed to set linear filter mode", t)
            }
        }
    }
}
