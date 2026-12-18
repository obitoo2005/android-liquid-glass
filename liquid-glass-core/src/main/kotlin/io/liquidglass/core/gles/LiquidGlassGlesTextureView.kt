package io.liquidglass.core.gles

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight hardware-accelerated [TextureView] displaying an optical Liquid Glass surface
 * rendered by the shared [LiquidGlassGlesEngine] (single EGL14 context & shared backdrop texture).
 *
 * Designed for direct use inside Jetpack Compose `AndroidView` and traditional Android View hierarchies.
 */
class LiquidGlassGlesTextureView(
    context: Context,
) : TextureView(context), TextureView.SurfaceTextureListener {

    private val surfaceId: Long = nextSurfaceId.getAndIncrement()
    private var attachedTexture: SurfaceTexture? = null
    private var latestParams: GlesRenderParams? = null
    var onFallbackRequested: (() -> Unit)? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun updateParams(params: GlesRenderParams) {
        latestParams = params
        if (attachedTexture != null) {
            LiquidGlassGlesEngine.updateSurfaceParams(surfaceId, params)
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        attachedTexture = surface
        val p = latestParams ?: return
        LiquidGlassGlesEngine.attachSurface(
            surfaceId = surfaceId,
            surfaceTexture = surface,
            width = width,
            height = height,
            params = p,
            onFallback = onFallbackRequested,
        )
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        LiquidGlassGlesEngine.resizeSurface(surfaceId, width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        attachedTexture = null
        LiquidGlassGlesEngine.detachSurface(surfaceId)
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        // Frame already presented via eglSwapBuffers on GL thread
    }

    override fun onDetachedFromWindow() {
        attachedTexture = null
        LiquidGlassGlesEngine.detachSurface(surfaceId)
        super.onDetachedFromWindow()
    }

    companion object {
        private val nextSurfaceId = AtomicLong(1L)
    }
}
