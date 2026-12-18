package io.liquidglass.compose

import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import io.liquidglass.core.LiquidGlassDiagnostics
import io.liquidglass.core.gles.LiquidGlassGlesEngine
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared GPU backdrop recording layer sampled in real time by overlapping Liquid Glass surfaces.
 *
 * - On **API 33+ (Android 13+)**, AGSL samples [graphicsLayer] directly on the RenderThread.
 * - On **API 24–32 (including Android 12/12L)** or when OpenGL ES is forced/fallback, the layer
 *   periodically snapshots its recorded content into a single shared GLES texture via
 *   [LiquidGlassGlesEngine] so every glass surface over this backdrop shares one upload.
 */
@Stable
class LiquidGlassBackdropState internal constructor(
    val graphicsLayer: GraphicsLayer,
    val backdropId: Long = nextBackdropId.getAndIncrement(),
) {
    /** Top-left offset of the backdrop layer in root window coordinates (px). */
    var rootOffset: Offset by mutableStateOf(Offset.Zero)
        internal set

    /** True once the backdrop has recorded at least one valid hardware frame. */
    @Volatile
    var hasRecordedFrame: Boolean = false
        internal set

    /** Last recorded pixel size of the backdrop. */
    @Volatile
    var backdropSize: IntSize = IntSize.Zero
        internal set

    /** Monotonic counter incremented when the backdrop records a new frame (no Snapshot mutation). */
    internal val frameVersion = AtomicLong(0L)
    internal val isUploading = AtomicBoolean(false)

    /** True while this backdrop is actively recording its subtree — guards against cyclic RenderNode graphs. */
    @Volatile
    var isRecording: Boolean = false
        internal set

    companion object {
        private val nextBackdropId = AtomicLong(1L)
    }
}

/**
 * True when Compose should drive surfaces through the shared OpenGL ES optical engine
 * (API < 33, explicit `forceGlesBackend`, or after an AGSL runtime failure).
 */
internal fun shouldUseGlesBackend(): Boolean {
    if (LiquidGlassGlesEngine.initFailed) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    if (LiquidGlassDiagnostics.forceGlesBackend) return true
    return LiquidGlassDiagnostics.snapshot().agslShaderStatus ==
        io.liquidglass.core.ShaderCompileStatus.FAILED
}

/**
 * Creates and remembers a [LiquidGlassBackdropState] backed by a hardware [GraphicsLayer]
 * and (when running on OpenGL ES) a throttled, coalesced shared texture uploader.
 */
@Composable
fun rememberLiquidGlassBackdrop(): LiquidGlassBackdropState {
    val graphicsLayer = rememberGraphicsLayer()
    val state = remember(graphicsLayer) { LiquidGlassBackdropState(graphicsLayer) }

    DisposableEffect(state.backdropId) {
        onDispose {
            LiquidGlassGlesEngine.releaseBackdrop(state.backdropId)
        }
    }

    // Coalesced backdrop texture pump for the OpenGL ES backend (API 24–32 or fallback/forced GLES)
    LaunchedEffect(state) {
        var lastUploadedVersion = 0L
        var lastUploadTimeMs = 0L
        while (true) {
            withFrameNanos { }
            if (!shouldUseGlesBackend()) {
                kotlinx.coroutines.delay(250L)
                continue
            }
            val currentVersion = state.frameVersion.get()
            val size = state.backdropSize
            val now = SystemClock.uptimeMillis()
            val minIntervalMs = 33L // ~30 Hz max readback to keep UI silky & avoid GPU stalling
            if (
                currentVersion != lastUploadedVersion &&
                state.hasRecordedFrame &&
                size.width > 0 &&
                size.height > 0 &&
                (now - lastUploadTimeMs) >= minIntervalMs &&
                state.isUploading.compareAndSet(false, true)
            ) {
                lastUploadedVersion = currentVersion
                lastUploadTimeMs = now
                try {
                    val imageBitmap = state.graphicsLayer.toImageBitmap()
                    val androidBmp = imageBitmap.asAndroidBitmap()
                    LiquidGlassGlesEngine.updateBackdropBitmap(state.backdropId, androidBmp) {
                        state.isUploading.set(false)
                    }
                } catch (t: Throwable) {
                    state.isUploading.set(false)
                    LiquidGlassDiagnostics.recordError(
                        "BackdropCapture",
                        "Failed snapshotting Compose GraphicsLayer for GLES",
                        t,
                    )
                }
            }
        }
    }

    return state
}

/**
 * Records this composable's rendered content (images, gradients, scrolling lists, animations,
 * and `TextureView`-backed video surfaces) into the shared [backdrop] [GraphicsLayer].
 *
 * Note: Hardware overlay `SurfaceView` buffers bypass Compose/Canvas recording. Use
 * `TextureView` (e.g., Media3 `PlayerView` with `app:surface_type="texture_view"`) when live
 * video frames must refract through Liquid Glass.
 */
fun Modifier.liquidGlassBackdrop(backdrop: LiquidGlassBackdropState): Modifier = this
    .onGloballyPositioned { coordinates ->
        backdrop.rootOffset = coordinates.positionInRoot()
        backdrop.backdropSize = coordinates.size
    }
    .drawWithContent {
        if (backdrop.isRecording) {
            drawContent()
            return@drawWithContent
        }
        backdrop.isRecording = true
        try {
            backdrop.graphicsLayer.record {
                this@drawWithContent.drawContent()
            }
        } finally {
            backdrop.isRecording = false
        }
        backdrop.backdropSize = IntSize(size.width.toInt(), size.height.toInt())
        backdrop.hasRecordedFrame = true
        backdrop.frameVersion.incrementAndGet()
        drawLayer(backdrop.graphicsLayer)
    }
