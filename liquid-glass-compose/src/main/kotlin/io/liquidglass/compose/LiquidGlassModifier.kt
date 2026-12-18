package io.liquidglass.compose

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.liquidglass.core.LiquidGlassCapabilities
import io.liquidglass.core.LiquidGlassEffectController
import io.liquidglass.core.LiquidGlassPhysics
import io.liquidglass.core.LiquidGlassShadowPainter
import io.liquidglass.core.LiquidGlassShapeSdf
import io.liquidglass.core.LiquidGlassStyle
import io.liquidglass.core.LiquidGlassTier
import kotlin.math.ceil

/**
 * Universal Jetpack Compose modifier applying Apple iOS 26 Liquid Glass optical rendering
 * to any composable component, container, or arbitrary [Shape]/[Path].
 *
 * Phase 2 architecture guarantees:
 * - **Single canonical coordinate space**: Backdrop is recorded with refraction padding
 *   `paddingPx` around the surface bounds (`translate(-offsetX + paddingPx, -offsetY + paddingPx)`),
 *   and the shader samples directly in padded local space with zero double-offset.
 * - **True arbitrary shape optics**: Non-rounded shapes automatically generate a cached
 *   Euclidean Distance Transform SDF + boundary-normal texture on the GPU so refraction,
 *   Fresnel highlights, and edge thickness follow concave/asymmetric boundaries.
 * - **Non-consuming gestures**: Pointer tracking observes `PointerEventPass.Initial` without
 *   consuming events, preserving clicks, drags, scrolls, sliders, and navigation gestures.
 * - **Zero per-frame allocations**: Reuses cached `Path`, `FloatArray(4)`, `RenderEffect`,
 *   `LiquidGlassEffectController`, and `LiquidGlassShadowPainter`.
 */
fun Modifier.liquidGlass(
    backdrop: LiquidGlassBackdropState,
    style: LiquidGlassStyle = LiquidGlassStyle.Regular,
    shape: Shape = RoundedCornerShape(24.dp),
    interactive: Boolean = false,
    isDarkTheme: Boolean? = null,
): Modifier = composed {
    val context = LocalContext.current
    val density = LocalDensity.current.density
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

    val tier = remember { LiquidGlassCapabilities.detectTier() }
    val controller = remember { LiquidGlassEffectController() }
    val shadowPainter = remember { LiquidGlassShadowPainter() }
    val sdfGenerator = remember { LiquidGlassShapeSdf() }
    val sampledLayer = rememberGraphicsLayer()

    // Cached mutable drawing buffers to eliminate per-frame heap allocations
    val cachedPath = remember { Path() }
    val cachedRadii = remember { FloatArray(4) }
    var cachedSdfTexture by remember { mutableStateOf<LiquidGlassShapeSdf.SdfTexture?>(null) }
    var cachedSdfKey by remember { mutableStateOf(0) }

    var surfaceRootPos by remember { mutableStateOf(Offset.Zero) }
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
        label = "LiquidGlassPressScale",
    )

    val touchIntensity by animateFloatAsState(
        targetValue = if (interactive && isPressed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = LiquidGlassPhysics.HIGHLIGHT_DAMPING_RATIO,
            stiffness = LiquidGlassPhysics.HIGHLIGHT_STIFFNESS,
        ),
        label = "LiquidGlassTouchIntensity",
    )

    // Observe press & continuous drag on Initial pass WITHOUT consuming pointer events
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

    this
        .then(interactionMod)
        .onGloballyPositioned { coords ->
            surfaceRootPos = coords.positionInRoot()
        }
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
            clip = false
        }
        .drawWithContent {
            if (size.width < 1f || size.height < 1f) {
                drawContent()
                return@drawWithContent
            }

            val outline = shape.createOutline(size, layoutDirection, this)
            cachedPath.reset()
            cachedPath.addOutline(outline)

            val isAnalyticalRounded = extractCornerRadiiInto(shape, size, this, cachedRadii)
            val avgRadius = (cachedRadii[0] + cachedRadii[1] + cachedRadii[2] + cachedRadii[3]) * 0.25f

            // 1. Soft multi-layer ambient drop shadow & subtle caustic glow beneath surface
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

            val offsetX = surfaceRootPos.x - backdrop.rootOffset.x
            val offsetY = surfaceRootPos.y - backdrop.rootOffset.y

            // Guard against cyclic RenderNode graphs (which cause native libhwui SIGSEGV stack overflow)
            if (backdrop.isRecording) {
                io.liquidglass.core.LiquidGlassDiagnostics.recordError(
                    "CycleGuard",
                    "Skipped recursive backdrop sample: place Modifier.liquidGlassBackdrop() on a sibling layer, not an ancestor of glass surfaces.",
                )
                drawContent()
                return@drawWithContent
            }

            // 2. Optical GPU rendering pass
            val useAgsl = controller.isAgslAvailable()
            if (tier != LiquidGlassTier.LEGACY_FROST && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val paddingPx = ceil(controller.computePaddingPx(effectiveStyle, density))

                // For arbitrary Compose Shapes/Paths, lazily generate & cache an EDT SDF texture
                val sdfTexture = if (!isAnalyticalRounded && useAgsl) {
                    val key = (shape.hashCode() * 31 + size.width.toInt()) * 31 + size.height.toInt()
                    if (key != cachedSdfKey || cachedSdfTexture == null) {
                        val gen = sdfGenerator.generate(
                            path = cachedPath.asAndroidPath(),
                            widthPx = size.width.toInt().coerceAtLeast(1),
                            heightPx = size.height.toInt().coerceAtLeast(1),
                            sdfRangePx = (effectiveStyle.bevelWidthDp * density * 2.2f).coerceAtLeast(24f),
                        )
                        cachedSdfTexture = gen
                        cachedSdfKey = key
                        gen
                    } else {
                        cachedSdfTexture
                    }
                } else {
                    null
                }

                val renderEffect = controller.buildSingleSurfaceEffect(
                    style = effectiveStyle,
                    widthPx = size.width,
                    heightPx = size.height,
                    paddingPx = paddingPx,
                    density = density,
                    cornerRadiiPx = cachedRadii,
                    sdfTexture = sdfTexture,
                    touchX = touchPos.x,
                    touchY = touchPos.y,
                    touchIntensity = touchIntensity,
                    isDarkTheme = effectiveDark,
                )

                val paddedW = ceil(size.width + paddingPx * 2f).toInt().coerceAtLeast(1)
                val paddedH = ceil(size.height + paddingPx * 2f).toInt().coerceAtLeast(1)

                // Single canonical translation: backdrop pixel behind local (x, y) lands at (x + pad, y + pad)
                sampledLayer.record(size = IntSize(paddedW, paddedH)) {
                    translate(left = -offsetX + paddingPx, top = -offsetY + paddingPx) {
                        drawLayer(backdrop.graphicsLayer)
                    }
                }
                sampledLayer.renderEffect = renderEffect?.asComposeRenderEffect()

                val isFallbackBlur = !useAgsl || tier == LiquidGlassTier.HARDWARE_BLUR
                clipPath(cachedPath) {
                    // Draw shifted back by -paddingPx so logical glass area aligns 1:1 with surface bounds
                    translate(left = -paddingPx, top = -paddingPx) {
                        drawLayer(sampledLayer)
                    }
                    if (isFallbackBlur) {
                        drawRect(color = Color(effectiveStyle.tintColor))
                    }
                }

                if (isFallbackBlur) {
                    drawIntoCanvas { canvas ->
                        shadowPainter.drawFallbackRim(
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
            } else {
                // Legacy API 24–30 graceful frosted glass fallback
                clipPath(cachedPath) {
                    val baseTint = Color(effectiveStyle.tintColor)
                    drawRect(color = baseTint.copy(alpha = (baseTint.alpha + 0.35f).coerceAtMost(0.92f)))
                }
                drawIntoCanvas { canvas ->
                    shadowPainter.drawFallbackRim(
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

            // 3. Draw foreground content sharply above the optical glass surface
            drawContent()
        }
}

/**
 * Extracts rounded corner radii into [out] without allocating.
 * Returns `true` if the shape is an exact analytical rounded-rect/circle,
 * or `false` if it is an arbitrary path requiring an EDT SDF distance texture.
 */
private fun extractCornerRadiiInto(
    shape: Shape,
    size: Size,
    density: androidx.compose.ui.unit.Density,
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
