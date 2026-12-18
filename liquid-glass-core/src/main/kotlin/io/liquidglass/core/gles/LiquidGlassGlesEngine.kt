package io.liquidglass.core.gles

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import io.liquidglass.core.GlassGroupShape
import io.liquidglass.core.LiquidGlassDiagnostics
import io.liquidglass.core.LiquidGlassStyle
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Parameters describing a single or grouped optical Liquid Glass surface rendered via OpenGL ES.
 */
data class GlesRenderParams(
    val backdropId: Long,
    val surfaceOffsetX: Float,
    val surfaceOffsetY: Float,
    val style: LiquidGlassStyle,
    val density: Float,
    val cornerRadiiPx: FloatArray,
    val isDarkTheme: Boolean = false,
    val touchX: Float = -1000f,
    val touchY: Float = -1000f,
    val touchIntensity: Float = 0f,
    val sdfBitmap: Bitmap? = null,
    val sdfRangePx: Float = 32f,
    val groupShapes: List<GlassGroupShape>? = null,
    val mergeRadiusPx: Float = 0f,
)

/**
 * Shared single-thread OpenGL ES engine backing all Android 12 (and fallback/forced GLES)
 * Liquid Glass surfaces in a process.
 *
 * Benefits:
 * - **1 EGL14 context** and **1 compiled shader set** shared across every visible glass surface.
 * - **Shared backdrop textures** keyed by `backdropId` so N surfaces over 1 backdrop upload once.
 * - **Zero main-thread stalls**: all EGL/GLES calls run on a dedicated `HandlerThread`.
 * - **Graceful fallback**: if EGL init or shader compile fails, notifies attached listeners so
 *   the UI falls back cleanly to `HARDWARE_BLUR` / `LEGACY_FROST` without crashing.
 */
object LiquidGlassGlesEngine {

    private class BackdropEntry(
        var texId: Int = 0,
        var width: Int = 0,
        var height: Int = 0,
        var version: Long = 0L,
    )

    private class SurfaceEntry(
        val surfaceId: Long,
        var eglSurface: EGLSurface? = null,
        var width: Int = 0,
        var height: Int = 0,
        var sdfTexId: Int = 0,
        var sdfHash: Int = 0,
        @Volatile var params: GlesRenderParams? = null,
        var onFallback: (() -> Unit)? = null,
    )

    private val lock = Any()
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var eglContext: LiquidGlassEglContext? = null
    private var renderer: LiquidGlassGlesRenderer? = null

    private val backdrops = ConcurrentHashMap<Long, BackdropEntry>()
    private val surfaces = ConcurrentHashMap<Long, SurfaceEntry>()

    @Volatile
    var initFailed: Boolean = false
        private set

    @Volatile
    var isReady: Boolean = false
        private set

    private val initRequested = AtomicBoolean(false)

    // Rolling FPS tracking across rendered GL frames
    private var fpsWindowStartMs = 0L
    private var fpsFrameCount = 0

    private fun ensureHandler(): Handler {
        synchronized(lock) {
            val existing = handler
            if (existing != null && thread?.isAlive == true) return existing
            val ht = HandlerThread("LiquidGlassGL").apply { start() }
            val h = Handler(ht.looper)
            thread = ht
            handler = h
            return h
        }
    }

    /**
     * Triggers lazy EGL + shader initialization on the GL thread.
     */
    fun warmUp(onResult: ((Boolean) -> Unit)? = null) {
        if (isReady) {
            onResult?.invoke(true)
            return
        }
        if (initFailed) {
            onResult?.invoke(false)
            return
        }
        val h = ensureHandler()
        h.post {
            val ok = ensureInitializedOnGlThread()
            onResult?.invoke(ok)
        }
    }

    private fun ensureInitializedOnGlThread(): Boolean {
        if (isReady) return true
        if (initFailed) return false
        initRequested.set(true)

        val egl = LiquidGlassEglContext()
        if (!egl.initialize()) {
            initFailed = true
            notifyAllFallbacks()
            return false
        }
        val r = LiquidGlassGlesRenderer(isEs30 = egl.isEs30)
        if (!r.initialize()) {
            egl.release()
            initFailed = true
            notifyAllFallbacks()
            return false
        }
        eglContext = egl
        renderer = r
        isReady = true
        LiquidGlassDiagnostics.updateBackend(egl.activeBackend, opticalActive = true)
        return true
    }

    /**
     * Uploads or replaces the shared backdrop [Bitmap] for [backdropId] and re-renders
     * any attached glass surfaces sampling that backdrop.
     */
    fun updateBackdropBitmap(backdropId: Long, bitmap: Bitmap, onUploaded: (() -> Unit)? = null) {
        if (initFailed || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            onUploaded?.invoke()
            return
        }
        val copy = try {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } catch (t: Throwable) {
            LiquidGlassDiagnostics.recordError("GLES", "Failed copying backdrop bitmap", t)
            null
        }
        if (copy == null) {
            onUploaded?.invoke()
            return
        }

        val h = ensureHandler()
        h.post {
            try {
                if (!ensureInitializedOnGlThread()) return@post
                val egl = eglContext ?: return@post
                val r = renderer ?: return@post
                if (!egl.makePbufferCurrent()) return@post

                val entry = backdrops.getOrPut(backdropId) { BackdropEntry() }
                entry.texId = r.uploadTexture(entry.texId, copy)
                entry.width = copy.width
                entry.height = copy.height
                entry.version++
                r.invalidateBlurCache()
                LiquidGlassDiagnostics.incrementBackdropUpload()

                // Redraw all surfaces referencing this backdrop
                for (surface in surfaces.values) {
                    val p = surface.params
                    if (p != null && p.backdropId == backdropId) {
                        renderSurfaceOnGlThread(surface, p)
                    }
                }
            } catch (t: Throwable) {
                LiquidGlassDiagnostics.recordError("GLES", "Backdrop upload failed", t)
            } finally {
                if (!copy.isRecycled) copy.recycle()
                onUploaded?.invoke()
            }
        }
    }

    fun attachSurface(
        surfaceId: Long,
        surfaceTexture: SurfaceTexture,
        width: Int,
        height: Int,
        params: GlesRenderParams,
        onFallback: (() -> Unit)? = null,
    ) {
        if (initFailed) {
            onFallback?.invoke()
            return
        }
        val h = ensureHandler()
        h.post {
            try {
                if (!ensureInitializedOnGlThread()) {
                    onFallback?.invoke()
                    return@post
                }
                val egl = eglContext ?: run {
                    onFallback?.invoke()
                    return@post
                }
                val existing = surfaces[surfaceId]
                if (existing?.eglSurface != null) {
                    egl.destroySurface(existing.eglSurface)
                }
                val eglSurface = egl.createWindowSurface(surfaceTexture) ?: run {
                    onFallback?.invoke()
                    return@post
                }
                val entry = (existing ?: SurfaceEntry(surfaceId)).apply {
                    this.eglSurface = eglSurface
                    this.width = width.coerceAtLeast(1)
                    this.height = height.coerceAtLeast(1)
                    this.params = params
                    this.onFallback = onFallback
                }
                surfaces[surfaceId] = entry
                LiquidGlassDiagnostics.setActiveGlesSurfaces(surfaces.size)
                renderSurfaceOnGlThread(entry, params)
            } catch (t: Throwable) {
                LiquidGlassDiagnostics.recordError("GLES", "Failed attaching surface $surfaceId", t)
                onFallback?.invoke()
            }
        }
    }

    fun resizeSurface(surfaceId: Long, width: Int, height: Int) {
        val h = ensureHandler()
        h.post {
            val entry = surfaces[surfaceId] ?: return@post
            entry.width = width.coerceAtLeast(1)
            entry.height = height.coerceAtLeast(1)
            val p = entry.params ?: return@post
            renderSurfaceOnGlThread(entry, p)
        }
    }

    fun updateSurfaceParams(surfaceId: Long, params: GlesRenderParams) {
        val entry = surfaces[surfaceId]
        if (entry != null) {
            entry.params = params
        }
        if (initFailed) return
        val h = ensureHandler()
        h.post {
            val target = surfaces[surfaceId] ?: return@post
            target.params = params
            renderSurfaceOnGlThread(target, params)
        }
    }

    fun detachSurface(surfaceId: Long) {
        val entry = surfaces.remove(surfaceId) ?: return
        LiquidGlassDiagnostics.setActiveGlesSurfaces(surfaces.size)
        val h = handler ?: return
        h.post {
            try {
                if (entry.sdfTexId != 0) {
                    renderer?.deleteTexture(entry.sdfTexId)
                    entry.sdfTexId = 0
                }
                eglContext?.destroySurface(entry.eglSurface)
                entry.eglSurface = null
            } catch (_: Throwable) {
                // Safe cleanup
            }
        }
    }

    fun releaseBackdrop(backdropId: Long) {
        val entry = backdrops.remove(backdropId) ?: return
        val h = handler ?: return
        h.post {
            if (entry.texId != 0) {
                eglContext?.makePbufferCurrent()
                renderer?.deleteTexture(entry.texId)
                entry.texId = 0
            }
        }
    }

    private fun renderSurfaceOnGlThread(entry: SurfaceEntry, params: GlesRenderParams) {
        val egl = eglContext ?: return
        val r = renderer ?: return
        val eglSurface = entry.eglSurface ?: return
        val backdrop = backdrops[params.backdropId] ?: return
        if (backdrop.texId == 0 || entry.width <= 0 || entry.height <= 0) return

        try {
            if (!egl.makeCurrent(eglSurface)) {
                return
            }

            // Lazily upload arbitrary SDF bitmap when present and changed
            val sdfBmp = params.sdfBitmap
            if (sdfBmp != null && !sdfBmp.isRecycled) {
                val hash = System.identityHashCode(sdfBmp)
                if (hash != entry.sdfHash || entry.sdfTexId == 0) {
                    entry.sdfTexId = r.uploadTexture(entry.sdfTexId, sdfBmp)
                    entry.sdfHash = hash
                }
            } else if (entry.sdfTexId != 0) {
                r.deleteTexture(entry.sdfTexId)
                entry.sdfTexId = 0
                entry.sdfHash = 0
            }

            val groupShapes = params.groupShapes
            if (groupShapes != null && groupShapes.isNotEmpty()) {
                r.drawGroupSurface(
                    viewportW = entry.width,
                    viewportH = entry.height,
                    backdropTexId = backdrop.texId,
                    backdropW = backdrop.width,
                    backdropH = backdrop.height,
                    surfaceOffsetX = params.surfaceOffsetX,
                    surfaceOffsetY = params.surfaceOffsetY,
                    style = params.style,
                    shapes = groupShapes,
                    mergeRadiusPx = params.mergeRadiusPx,
                    density = params.density,
                    sdfTexId = entry.sdfTexId,
                    sdfRangePx = params.sdfRangePx,
                    isDarkTheme = params.isDarkTheme,
                )
            } else {
                r.drawSingleSurface(
                    viewportW = entry.width,
                    viewportH = entry.height,
                    backdropTexId = backdrop.texId,
                    backdropW = backdrop.width,
                    backdropH = backdrop.height,
                    surfaceOffsetX = params.surfaceOffsetX,
                    surfaceOffsetY = params.surfaceOffsetY,
                    style = params.style,
                    density = params.density,
                    cornerRadiiPx = params.cornerRadiiPx,
                    sdfTexId = entry.sdfTexId,
                    sdfRangePx = params.sdfRangePx,
                    touchX = params.touchX,
                    touchY = params.touchY,
                    touchIntensity = params.touchIntensity,
                    isDarkTheme = params.isDarkTheme,
                )
            }

            egl.swapBuffers(eglSurface)
            recordFrameFps()
        } catch (t: Throwable) {
            LiquidGlassDiagnostics.recordError("GLES", "Render frame error on surface ${entry.surfaceId}", t)
        }
    }

    private fun recordFrameFps() {
        val now = SystemClock.uptimeMillis()
        if (fpsWindowStartMs == 0L) {
            fpsWindowStartMs = now
            fpsFrameCount = 0
        }
        fpsFrameCount++
        val elapsed = now - fpsWindowStartMs
        if (elapsed >= 500L) {
            val fps = fpsFrameCount * 1000f / elapsed.toFloat()
            LiquidGlassDiagnostics.updateFps(fps)
            fpsWindowStartMs = now
            fpsFrameCount = 0
        }
    }

    private fun notifyAllFallbacks() {
        for (s in surfaces.values) {
            try {
                s.onFallback?.invoke()
            } catch (_: Throwable) {
            }
        }
    }
}
