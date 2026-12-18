package io.liquidglass.core

import android.os.Build
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Active rendering backend selected at runtime after capability probing and initialization.
 */
enum class LiquidGlassBackend(val displayName: String) {
    AGSL("AGSL RuntimeShader (API 33+)"),
    OPEN_GL_ES_3("OpenGL ES 3.0 Optical Engine"),
    OPEN_GL_ES_2("OpenGL ES 2.0 Optical Engine"),
    HARDWARE_BLUR("Hardware RenderEffect Blur (Fallback)"),
    LEGACY_FROST("Canvas Frost (Legacy Fallback)"),
}

/**
 * Compilation state for a shader backend.
 */
enum class ShaderCompileStatus(val label: String) {
    NOT_STARTED("Not started"),
    COMPILING("Compiling"),
    COMPILED("Compiled"),
    FAILED("Failed"),
    UNSUPPORTED("Unsupported on this API"),
}

/**
 * Immutable snapshot of device, GPU, shader, backend, and frame-rate diagnostics.
 */
data class LiquidGlassDiagnosticsSnapshot(
    val androidVersion: String,
    val apiLevel: Int,
    val deviceModel: String,
    val gpuRenderer: String,
    val gpuVendor: String,
    val openGlEsVersion: String,
    val preferredTier: LiquidGlassTier,
    val activeBackend: LiquidGlassBackend,
    val agslShaderStatus: ShaderCompileStatus,
    val glesShaderStatus: ShaderCompileStatus,
    val fullOpticalRefractionActive: Boolean,
    val currentFps: Float,
    val backdropUploads: Long,
    val activeGlesSurfaces: Int,
    val errors: List<String>,
)

/**
 * Thread-safe, zero-dependency runtime diagnostics tracker for Liquid Glass backends.
 * Records initialization errors gracefully instead of crashing the host app.
 */
object LiquidGlassDiagnostics {

    private const val MAX_ERRORS = 20

    @Volatile
    private var gpuRenderer: String = "Pending GL initialization"

    @Volatile
    private var gpuVendor: String = "Unknown"

    @Volatile
    private var openGlEsVersion: String = "Unknown"

    @Volatile
    private var activeBackend: LiquidGlassBackend = initialBackend()

    @Volatile
    private var agslShaderStatus: ShaderCompileStatus =
        if (safeSdkInt() >= Build.VERSION_CODES.TIRAMISU) ShaderCompileStatus.NOT_STARTED
        else ShaderCompileStatus.UNSUPPORTED

    @Volatile
    private var glesShaderStatus: ShaderCompileStatus = ShaderCompileStatus.NOT_STARTED

    @Volatile
    private var fullOpticalRefractionActive: Boolean = false

    @Volatile
    private var currentFps: Float = 0f

    private val backdropUploads = AtomicLong(0L)
    private val activeGlesSurfaces = AtomicInteger(0)
    private val errorLog = CopyOnWriteArrayList<String>()
    private val listeners = CopyOnWriteArrayList<(LiquidGlassDiagnosticsSnapshot) -> Unit>()

    private fun safeSdkInt(): Int = try {
        Build.VERSION.SDK_INT
    } catch (_: Throwable) {
        0
    }

    private fun safeRelease(): String = try {
        Build.VERSION.RELEASE ?: "Unknown"
    } catch (_: Throwable) {
        "Unknown"
    }

    private fun safeModel(): String = try {
        val mfr = (Build.MANUFACTURER ?: "").trim()
        val mdl = (Build.MODEL ?: "").trim()
        if (mdl.startsWith(mfr, ignoreCase = true)) mdl else "$mfr $mdl".trim()
    } catch (_: Throwable) {
        "Unknown"
    }

    private fun initialBackend(): LiquidGlassBackend = when {
        safeSdkInt() >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassBackend.AGSL
        safeSdkInt() >= Build.VERSION_CODES.S -> LiquidGlassBackend.HARDWARE_BLUR
        else -> LiquidGlassBackend.LEGACY_FROST
    }

    /** Optional user override for testing/forcing OpenGL ES even on API 33+ devices. */
    @Volatile
    var forceGlesBackend: Boolean = false

    fun updateGpuInfo(renderer: String, vendor: String, glVersion: String) {
        gpuRenderer = renderer
        gpuVendor = vendor
        openGlEsVersion = glVersion
        notifyListeners()
    }

    fun updateBackend(backend: LiquidGlassBackend, opticalActive: Boolean) {
        activeBackend = backend
        fullOpticalRefractionActive = opticalActive
        notifyListeners()
    }

    fun updateAgslStatus(status: ShaderCompileStatus) {
        agslShaderStatus = status
        if (status == ShaderCompileStatus.COMPILED && !forceGlesBackend) {
            activeBackend = LiquidGlassBackend.AGSL
            fullOpticalRefractionActive = true
        }
        notifyListeners()
    }

    fun updateGlesStatus(status: ShaderCompileStatus) {
        glesShaderStatus = status
        notifyListeners()
    }

    fun updateFps(fps: Float) {
        currentFps = fps
    }

    fun incrementBackdropUpload() {
        backdropUploads.incrementAndGet()
    }

    fun setActiveGlesSurfaces(count: Int) {
        activeGlesSurfaces.set(count)
    }

    fun recordError(source: String, message: String, throwable: Throwable? = null) {
        val detail = if (throwable != null) {
            "[$source] $message (${throwable::class.java.simpleName}: ${throwable.message ?: "no detail"})"
        } else {
            "[$source] $message"
        }
        errorLog.add(0, detail)
        while (errorLog.size > MAX_ERRORS) {
            errorLog.removeAt(errorLog.lastIndex)
        }
        try {
            android.util.Log.e("LiquidGlass", detail, throwable)
        } catch (_: Throwable) {
            // Ignore in JVM unit tests
        }
        notifyListeners()
    }

    fun clearErrors() {
        errorLog.clear()
        notifyListeners()
    }

    fun snapshot(): LiquidGlassDiagnosticsSnapshot {
        val sdk = safeSdkInt()
        return LiquidGlassDiagnosticsSnapshot(
            androidVersion = safeRelease(),
            apiLevel = sdk,
            deviceModel = safeModel(),
            gpuRenderer = gpuRenderer,
            gpuVendor = gpuVendor,
            openGlEsVersion = openGlEsVersion,
            preferredTier = LiquidGlassCapabilities.detectTier(sdk),
            activeBackend = activeBackend,
            agslShaderStatus = agslShaderStatus,
            glesShaderStatus = glesShaderStatus,
            fullOpticalRefractionActive = fullOpticalRefractionActive,
            currentFps = currentFps,
            backdropUploads = backdropUploads.get(),
            activeGlesSurfaces = activeGlesSurfaces.get(),
            errors = errorLog.toList(),
        )
    }

    fun addListener(listener: (LiquidGlassDiagnosticsSnapshot) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (LiquidGlassDiagnosticsSnapshot) -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        val snap = snapshot()
        for (l in listeners) {
            try {
                l(snap)
            } catch (_: Throwable) {
                // Never propagate listener exceptions into rendering
            }
        }
    }
}
