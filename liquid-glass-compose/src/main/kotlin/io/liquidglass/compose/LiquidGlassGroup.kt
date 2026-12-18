package io.liquidglass.compose

import android.graphics.Path as AndroidPath
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.liquidglass.core.GlassGroupShape
import io.liquidglass.core.LiquidGlassEffectController
import io.liquidglass.core.LiquidGlassShadowPainter
import io.liquidglass.core.LiquidGlassShapeSdf
import io.liquidglass.core.LiquidGlassStyle
import io.liquidglass.core.gles.GlesRenderParams
import io.liquidglass.core.gles.LiquidGlassGlesTextureView
import kotlin.math.ceil

/**
 * Container rendering multiple [GlassGroupShape] surfaces using smooth-minimum (`smin`)
 * organic metaball merging:
 * - **API 33+**: AGSL `RuntimeShader` group pass (falls back to GLES if unavailable/forced).
 * - **API 24–32 (including Android 12/12L)**: Full **OpenGL ES 3.0 / 2.0** `smin` group merging
 *   and fluid shape morphing via [LiquidGlassGlesTextureView].
 * - **Safe Fallback**: Translucent shadows + specular rim strokes if optical backends fail.
 */
@Composable
fun LiquidGlassGroup(
    backdrop: LiquidGlassBackdropState,
    shapes: List<GlassGroupShape>,
    modifier: Modifier = Modifier,
    style: LiquidGlassStyle = LiquidGlassStyle.Clear,
    mergeRadius: Dp = 20.dp,
    isDarkTheme: Boolean? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = isDarkTheme ?: systemDark
    val useGles = shouldUseGlesBackend()
    var glesFallback by remember { mutableStateOf(false) }

    val controller = remember { LiquidGlassEffectController() }
    val shadowPainter = remember { LiquidGlassShadowPainter() }
    val sdfGenerator = remember { LiquidGlassShapeSdf() }
    val unionPath = remember { AndroidPath() }
    val groupLayer = rememberGraphicsLayer()

    var groupRootPos by remember { mutableStateOf(Offset.Zero) }
    var groupSize by remember { mutableStateOf(IntSize.Zero) }
    var cachedSdf by remember { mutableStateOf<LiquidGlassShapeSdf.SdfTexture?>(null) }
    var cachedKey by remember { mutableStateOf(0) }

    if (useGles && !glesFallback && shapes.isNotEmpty()) {
        val sdfTexture = if (shapes.size > 8 && groupSize.width > 4 && groupSize.height > 4) {
            val key = shapes.hashCode() * 31 + groupSize.width
            if (key != cachedKey || cachedSdf == null) {
                try {
                    unionPath.reset()
                    for (s in shapes) {
                        unionPath.addRoundRect(
                            s.centerX - s.halfWidth,
                            s.centerY - s.halfHeight,
                            s.centerX + s.halfWidth,
                            s.centerY + s.halfHeight,
                            s.cornerRadius,
                            s.cornerRadius,
                            AndroidPath.Direction.CW,
                        )
                    }
                    val gen = sdfGenerator.generate(
                        path = unionPath,
                        widthPx = groupSize.width,
                        heightPx = groupSize.height,
                        sdfRangePx = (style.bevelWidthDp * density * 2.2f).coerceAtLeast(24f),
                    )
                    cachedSdf = gen
                    cachedKey = key
                    gen
                } catch (_: Throwable) {
                    null
                }
            } else {
                cachedSdf
            }
        } else {
            null
        }

        val params = GlesRenderParams(
            backdropId = backdrop.backdropId,
            surfaceOffsetX = groupRootPos.x - backdrop.rootOffset.x,
            surfaceOffsetY = groupRootPos.y - backdrop.rootOffset.y,
            style = style,
            density = density,
            cornerRadiiPx = FloatArray(4),
            isDarkTheme = effectiveDark,
            sdfBitmap = sdfTexture?.bitmap,
            sdfRangePx = sdfTexture?.sdfRangePx ?: 32f,
            groupShapes = shapes,
            mergeRadiusPx = with(densityObj) { mergeRadius.toPx() },
        )

        Box(
            modifier = modifier
                .onGloballyPositioned { coords ->
                    groupRootPos = coords.positionInRoot()
                    groupSize = coords.size
                },
        ) {
            AndroidView(
                modifier = Modifier.matchParentSize(),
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
        return
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                groupRootPos = coords.positionInRoot()
                groupSize = coords.size
            }
            .drawWithContent {
                if (backdrop.isRecording) {
                    io.liquidglass.core.LiquidGlassDiagnostics.recordError(
                        "CycleGuard",
                        "Skipped recursive group backdrop sample: place Modifier.liquidGlassBackdrop() on a sibling layer.",
                    )
                    drawContent()
                    return@drawWithContent
                }
                if (shapes.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && controller.isAgslAvailable()) {
                    val paddingPx = ceil(controller.computePaddingPx(style, density))
                    val offsetX = groupRootPos.x - backdrop.rootOffset.x
                    val offsetY = groupRootPos.y - backdrop.rootOffset.y

                    val sdfTexture = if (shapes.size > 8) {
                        val key = shapes.hashCode() * 31 + size.width.toInt()
                        if (key != cachedKey || cachedSdf == null) {
                            unionPath.reset()
                            for (s in shapes) {
                                unionPath.addRoundRect(
                                    s.centerX - s.halfWidth,
                                    s.centerY - s.halfHeight,
                                    s.centerX + s.halfWidth,
                                    s.centerY + s.halfHeight,
                                    s.cornerRadius,
                                    s.cornerRadius,
                                    AndroidPath.Direction.CW,
                                )
                            }
                            val gen = sdfGenerator.generate(
                                path = unionPath,
                                widthPx = size.width.toInt().coerceAtLeast(1),
                                heightPx = size.height.toInt().coerceAtLeast(1),
                                sdfRangePx = (style.bevelWidthDp * density * 2.2f).coerceAtLeast(24f),
                            )
                            cachedSdf = gen
                            cachedKey = key
                            gen
                        } else {
                            cachedSdf
                        }
                    } else {
                        null
                    }

                    val mergeEffect = controller.buildGroupMergeEffect(
                        style = style,
                        groupWidthPx = size.width,
                        groupHeightPx = size.height,
                        paddingPx = paddingPx,
                        shapes = shapes,
                        mergeRadiusPx = mergeRadius.toPx(),
                        density = density,
                        sdfTexture = sdfTexture,
                        isDarkTheme = effectiveDark,
                    )

                    if (mergeEffect != null) {
                        val paddedW = ceil(size.width + paddingPx * 2f).toInt().coerceAtLeast(1)
                        val paddedH = ceil(size.height + paddingPx * 2f).toInt().coerceAtLeast(1)

                        groupLayer.record(size = IntSize(paddedW, paddedH)) {
                            translate(left = -offsetX + paddingPx, top = -offsetY + paddingPx) {
                                drawLayer(backdrop.graphicsLayer)
                            }
                        }
                        groupLayer.renderEffect = mergeEffect.asComposeRenderEffect()

                        translate(left = -paddingPx, top = -paddingPx) {
                            drawLayer(groupLayer)
                        }
                        drawContent()
                        return@drawWithContent
                    }
                }

                if (shapes.isNotEmpty()) {
                    // Graceful fallback for API 24–32 when GLES is unavailable
                    drawIntoCanvas { canvas ->
                        for (s in shapes) {
                            shadowPainter.drawShadow(
                                canvas = canvas.nativeCanvas,
                                left = s.centerX - s.halfWidth,
                                top = s.centerY - s.halfHeight,
                                right = s.centerX + s.halfWidth,
                                bottom = s.centerY + s.halfHeight,
                                cornerRadiusPx = s.cornerRadius,
                                style = style,
                                density = density,
                            )
                            shadowPainter.drawFallbackRim(
                                canvas = canvas.nativeCanvas,
                                left = s.centerX - s.halfWidth,
                                top = s.centerY - s.halfHeight,
                                right = s.centerX + s.halfWidth,
                                bottom = s.centerY + s.halfHeight,
                                cornerRadiusPx = s.cornerRadius,
                                style = style,
                                density = density,
                            )
                        }
                    }
                }
                drawContent()
            },
        content = content,
    )
}
