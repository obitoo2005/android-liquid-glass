package io.liquidglass.compose

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.liquidglass.core.LiquidGlassCapabilities
import io.liquidglass.core.LiquidGlassPhysics
import io.liquidglass.core.LiquidGlassShadowPainter
import io.liquidglass.core.LiquidGlassShapeSdf
import io.liquidglass.core.LiquidGlassStyle
import io.liquidglass.core.gles.GlesRenderParams
import io.liquidglass.core.gles.LiquidGlassGlesTextureView

/**
 * Reusable Liquid Glass container composable suitable for cards, panels, dialogs, toolbars,
 * floating action buttons, navigation pills, or arbitrary nested UI hierarchies.
 *
 * Automatically chooses the best optical rendering backend with zero API differences for callers:
 * - **API 33+ (Android 13+)**: AGSL `RuntimeShader` + `RenderEffect` (falls back to GLES on error).
 * - **API 24–32 (including Android 12/12L)**: Full **OpenGL ES 3.0 / 2.0** optical engine
 *   rendered through a shared EGL14 context and [LiquidGlassGlesTextureView].
 * - **Safe Fallback**: If both optical backends fail to initialize, renders hardware blur
 *   (API 31–32) or translucent frost (API 24–30) without crashing.
 */
@Composable
fun LiquidGlassSurface(
    backdrop: LiquidGlassBackdropState,
    modifier: Modifier = Modifier,
    style: LiquidGlassStyle = LiquidGlassStyle.Regular,
    shape: Shape = RoundedCornerShape(24.dp),
    interactive: Boolean = false,
    isDarkTheme: Boolean? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val useGles = shouldUseGlesBackend()
    var glesFallback by remember { mutableStateOf(false) }

    if (!useGles || glesFallback) {
        Box(
            modifier = modifier.liquidGlass(
                backdrop = backdrop,
                style = style,
                shape = shape,
                interactive = interactive,
                isDarkTheme = isDarkTheme,
            ),
            contentAlignment = contentAlignment,
            content = content,
        )
        return
    }

    val context = LocalContext.current
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val layoutDirection = LocalLayoutDirection.current
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = isDarkTheme ?: systemDark
    val a11y = LocalLiquidGlassAccessibility.current
    val reduceMotion = a11y.reduceMotion || LiquidGlassCapabilities.isReduceMotionEnabled(context)

    val effectiveStyle = remember(style, a11y.reduceTransparency, effectiveDark) {
        style.adaptForAccessibility(
            reduceTransparency = a11y.reduceTransparency,
            isDarkTheme = effectiveDark,
        )
    }

    val shadowPainter = remember { LiquidGlassShadowPainter() }
    val sdfGenerator = remember { LiquidGlassShapeSdf() }
    var cachedSdfTexture by remember { mutableStateOf<LiquidGlassShapeSdf.SdfTexture?>(null) }
    var cachedSdfKey by remember { mutableStateOf(0) }

    var surfaceRootPos by remember { mutableStateOf(Offset.Zero) }
    var surfaceSize by remember { mutableStateOf(IntSize.Zero) }
    var isPressed by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset(-1000f, -1000f)) }

    val pressScale by animateFloatAsState(
        targetValue = if (interactive && isPressed && !reduceMotion) {
            LiquidGlassPhysics.DEFAULT_PRESS_SCALE
        } else {
            1f
        },
        animationSpec = spring(
            dampingRatio = LiquidGlassPhysics.PRESS_DAMPING_RATIO,
            stiffness = LiquidGlassPhysics.PRESS_STIFFNESS,
        ),
        label = "LiquidGlassGlesPressScale",
    )

    val touchIntensity by animateFloatAsState(
        targetValue = if (interactive && isPressed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = LiquidGlassPhysics.HIGHLIGHT_DAMPING_RATIO,
            stiffness = LiquidGlassPhysics.HIGHLIGHT_STIFFNESS,
        ),
        label = "LiquidGlassGlesTouchIntensity",
    )

    val radiiPx = remember { FloatArray(4) }
    val sizeF = Size(surfaceSize.width.toFloat(), surfaceSize.height.toFloat())
    val isAnalyticalRounded = if (surfaceSize.width > 0 && surfaceSize.height > 0) {
        extractRadiiForSurface(shape, sizeF, densityObj, radiiPx)
    } else {
        true
    }
    val avgRadius = (radiiPx[0] + radiiPx[1] + radiiPx[2] + radiiPx[3]) * 0.25f

    val sdfTexture = if (!isAnalyticalRounded && surfaceSize.width > 4 && surfaceSize.height > 4) {
        val key = (shape.hashCode() * 31 + surfaceSize.width) * 31 + surfaceSize.height
        if (key != cachedSdfKey || cachedSdfTexture == null) {
            try {
                val outline = shape.createOutline(sizeF, layoutDirection, densityObj)
                val path = Path().apply { addOutline(outline) }
                val gen = sdfGenerator.generate(
                    path = path.asAndroidPath(),
                    widthPx = surfaceSize.width,
                    heightPx = surfaceSize.height,
                    sdfRangePx = (effectiveStyle.bevelWidthDp * density * 2.2f).coerceAtLeast(24f),
                )
                cachedSdfTexture = gen
                cachedSdfKey = key
                gen
            } catch (_: Throwable) {
                null
            }
        } else {
            cachedSdfTexture
        }
    } else {
        null
    }

    val params = GlesRenderParams(
        backdropId = backdrop.backdropId,
        surfaceOffsetX = surfaceRootPos.x - backdrop.rootOffset.x,
        surfaceOffsetY = surfaceRootPos.y - backdrop.rootOffset.y,
        style = effectiveStyle,
        density = density,
        cornerRadiiPx = radiiPx.copyOf(),
        isDarkTheme = effectiveDark,
        touchX = touchPos.x,
        touchY = touchPos.y,
        touchIntensity = touchIntensity,
        sdfBitmap = sdfTexture?.bitmap,
        sdfRangePx = sdfTexture?.sdfRangePx ?: 32f,
    )

    val interactionMod = if (interactive) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val first = event.changes.firstOrNull()
                    if (first != null) {
                        touchPos = first.position
                        isPressed = event.changes.any { it.pressed }
                    } else {
                        isPressed = false
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(interactionMod)
            .onGloballyPositioned { coords ->
                surfaceRootPos = coords.positionInRoot()
                surfaceSize = coords.size
            }
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                clip = false
            }
            .drawBehind {
                if (size.width >= 1f && size.height >= 1f) {
                    drawIntoCanvas { canvas ->
                        shadowPainter.drawShadow(
                            canvas = canvas.nativeCanvas,
                            left = 0f,
                            top = 0f,
                            right = size.width,
                            bottom = size.height,
                            cornerRadiusPx = avgRadius,
                            style = effectiveStyle,
                            density = density,
                        )
                    }
                }
            },
        contentAlignment = contentAlignment,
    ) {
        AndroidView(
            modifier = Modifier
                .matchParentSize()
                .clip(shape),
            factory = { ctx ->
                LiquidGlassGlesTextureView(ctx).apply {
                    onFallbackRequested = {
                        post { glesFallback = true }
                    }
                    updateParams(params)
                }
            },
            update = { view ->
                view.updateParams(params)
            },
        )
        content()
    }
}

private fun extractRadiiForSurface(
    shape: Shape,
    size: Size,
    density: Density,
    out: FloatArray,
): Boolean {
    if (shape === CircleShape) {
        val r = minOf(size.width, size.height) * 0.5f
        out[0] = r; out[1] = r; out[2] = r; out[3] = r
        return true
    }
    if (shape is RoundedCornerShape) {
        out[0] = shape.topStart.toPx(size, density)
        out[1] = shape.topEnd.toPx(size, density)
        out[2] = shape.bottomEnd.toPx(size, density)
        out[3] = shape.bottomStart.toPx(size, density)
        return true
    }
    val fallback = minOf(size.width, size.height) * 0.25f
    out[0] = fallback; out[1] = fallback; out[2] = fallback; out[3] = fallback
    return false
}
