package io.liquidglass.core

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Isolated API 31+ (Android 12+) hardware blur [RenderEffect] helper.
 * Used as a graceful fallback if neither AGSL nor OpenGL ES optical rendering is active.
 */
@RequiresApi(Build.VERSION_CODES.S)
internal object LiquidGlassHardwareBlurBackend {

    fun createBlurEffect(blurPx: Float): RenderEffect? {
        if (blurPx <= 0.5f) return null
        return try {
            RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        } catch (t: Throwable) {
            LiquidGlassDiagnostics.recordError("HardwareBlur", "RenderEffect blur failed", t)
            null
        }
    }
}
