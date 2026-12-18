package io.liquidglass.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

/**
 * Shared GPU backdrop recording layer sampled in real time by overlapping Liquid Glass surfaces.
 *
 * Uses pure [GraphicsLayer] recording without mutating Snapshot state inside draw passes,
 * preventing unnecessary recompositions and redraw feedback loops.
 */
@Stable
class LiquidGlassBackdropState internal constructor(
    val graphicsLayer: GraphicsLayer,
) {
    /** Top-left offset of the backdrop layer in root window coordinates (px). */
    var rootOffset: Offset by mutableStateOf(Offset.Zero)
        internal set

    /** True once the backdrop has recorded at least one valid hardware frame. */
    @Volatile
    var hasRecordedFrame: Boolean = false
        internal set
}

/**
 * Creates and remembers a [LiquidGlassBackdropState] backed by a hardware [GraphicsLayer].
 */
@Composable
fun rememberLiquidGlassBackdrop(): LiquidGlassBackdropState {
    val graphicsLayer = rememberGraphicsLayer()
    return remember(graphicsLayer) { LiquidGlassBackdropState(graphicsLayer) }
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
    }
    .drawWithContent {
        backdrop.graphicsLayer.record {
            this@drawWithContent.drawContent()
        }
        backdrop.hasRecordedFrame = true
        drawLayer(backdrop.graphicsLayer)
    }
