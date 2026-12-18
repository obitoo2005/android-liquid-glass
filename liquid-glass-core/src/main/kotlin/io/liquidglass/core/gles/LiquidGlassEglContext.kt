package io.liquidglass.core.gles

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import io.liquidglass.core.LiquidGlassBackend
import io.liquidglass.core.LiquidGlassDiagnostics

/**
 * Manages an [EGL14] display, config, context (preferring OpenGL ES 3.0 with automatic
 * OpenGL ES 2.0 fallback), a 1x1 pbuffer fallback surface for offscreen setup, and
 * per-[SurfaceTexture] window surfaces.
 *
 * All EGL calls must run on the owning GL thread. Errors are captured into
 * [LiquidGlassDiagnostics] instead of crashing the host app.
 */
class LiquidGlassEglContext {

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var pbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    var isEs30: Boolean = false
        private set

    var gpuRenderer: String = "Unknown"
        private set

    var gpuVendor: String = "Unknown"
        private set

    var glVersion: String = "Unknown"
        private set

    var isInitialized: Boolean = false
        private set

    val activeBackend: LiquidGlassBackend
        get() = if (isEs30) LiquidGlassBackend.OPEN_GL_ES_3 else LiquidGlassBackend.OPEN_GL_ES_2

    fun initialize(): Boolean {
        if (isInitialized) return true
        return try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay === EGL14.EGL_NO_DISPLAY) {
                LiquidGlassDiagnostics.recordError("EGL", "eglGetDisplay returned EGL_NO_DISPLAY")
                return false
            }

            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                LiquidGlassDiagnostics.recordError("EGL", "eglInitialize failed: 0x${EGL14.eglGetError().toString(16)}")
                release()
                return false
            }

            // Try ES 3.0 first, fall back cleanly to ES 2.0
            if (!createContextForVersion(es3 = true)) {
                LiquidGlassDiagnostics.recordError("EGL", "ES 3.0 config unavailable, falling back to ES 2.0")
                if (!createContextForVersion(es3 = false)) {
                    LiquidGlassDiagnostics.recordError("EGL", "Neither ES 3.0 nor ES 2.0 EGL context could be created")
                    release()
                    return false
                }
            }

            // Create a 1x1 pbuffer so shader compilation and texture upload can run even before any window surface attaches
            val pbufferAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE,
            )
            pbufferSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbufferAttribs, 0)
            if (pbufferSurface === EGL14.EGL_NO_SURFACE) {
                LiquidGlassDiagnostics.recordError("EGL", "eglCreatePbufferSurface failed: 0x${EGL14.eglGetError().toString(16)}")
                release()
                return false
            }

            if (!makePbufferCurrent()) {
                LiquidGlassDiagnostics.recordError("EGL", "Initial eglMakeCurrent failed: 0x${EGL14.eglGetError().toString(16)}")
                release()
                return false
            }

            gpuRenderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown"
            gpuVendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
            glVersion = GLES20.glGetString(GLES20.GL_VERSION) ?: "Unknown"

            LiquidGlassDiagnostics.updateGpuInfo(gpuRenderer, gpuVendor, glVersion)
            isInitialized = true
            true
        } catch (t: Throwable) {
            LiquidGlassDiagnostics.recordError("EGL", "Unexpected EGL initialization failure", t)
            release()
            false
        }
    }

    private fun createContextForVersion(es3: Boolean): Boolean {
        val renderableBit = if (es3) EGL_OPENGL_ES3_BIT_KHR else EGL14.EGL_OPENGL_ES2_BIT
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, renderableBit,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 0,
            EGL14.EGL_STENCIL_SIZE, 0,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            return false
        }
        val config = configs[0] ?: return false
        val ctxAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, if (es3) 3 else 2,
            EGL14.EGL_NONE,
        )
        val ctx = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (ctx === EGL14.EGL_NO_CONTEXT) {
            return false
        }
        eglConfig = config
        eglContext = ctx
        isEs30 = es3
        return true
    }

    fun createWindowSurface(surfaceTexture: SurfaceTexture): EGLSurface? {
        if (!isInitialized || eglConfig == null) return null
        return try {
            val attribs = intArrayOf(EGL14.EGL_NONE)
            val surface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surfaceTexture, attribs, 0)
            if (surface === EGL14.EGL_NO_SURFACE) {
                LiquidGlassDiagnostics.recordError(
                    "EGL",
                    "eglCreateWindowSurface failed: 0x${EGL14.eglGetError().toString(16)}",
                )
                null
            } else {
                surface
            }
        } catch (t: Throwable) {
            LiquidGlassDiagnostics.recordError("EGL", "Exception creating window surface", t)
            null
        }
    }

    fun makeCurrent(surface: EGLSurface): Boolean {
        if (!isInitialized || surface === EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglMakeCurrent(eglDisplay, surface, surface, eglContext)
    }

    fun makePbufferCurrent(): Boolean {
        if (eglDisplay === EGL14.EGL_NO_DISPLAY || pbufferSurface === EGL14.EGL_NO_SURFACE || eglContext === EGL14.EGL_NO_CONTEXT) {
            return false
        }
        return EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
    }

    fun swapBuffers(surface: EGLSurface): Boolean {
        if (!isInitialized || surface === EGL14.EGL_NO_SURFACE) return false
        val ok = EGL14.eglSwapBuffers(eglDisplay, surface)
        if (!ok) {
            val err = EGL14.eglGetError()
            if (err != EGL14.EGL_SUCCESS) {
                LiquidGlassDiagnostics.recordError("EGL", "eglSwapBuffers failed: 0x${err.toString(16)}")
            }
        }
        return ok
    }

    fun destroySurface(surface: EGLSurface?) {
        if (surface == null || surface === EGL14.EGL_NO_SURFACE || eglDisplay === EGL14.EGL_NO_DISPLAY) return
        try {
            if (EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW) == surface) {
                if (pbufferSurface !== EGL14.EGL_NO_SURFACE) {
                    EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
                } else {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                }
            }
            EGL14.eglDestroySurface(eglDisplay, surface)
        } catch (_: Throwable) {
            // Safe cleanup
        }
    }

    fun release() {
        try {
            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (pbufferSurface !== EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, pbufferSurface)
                }
                if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                }
                EGL14.eglTerminate(eglDisplay)
            }
        } catch (_: Throwable) {
            // Safe cleanup
        } finally {
            pbufferSurface = EGL14.EGL_NO_SURFACE
            eglContext = EGL14.EGL_NO_CONTEXT
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglConfig = null
            isInitialized = false
        }
    }

    companion object {
        private const val EGL_OPENGL_ES3_BIT_KHR = 0x0040
    }
}
