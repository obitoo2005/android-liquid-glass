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
import androidx.compose.ui.graphics.Color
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
import io.liquidglass.core.GlassGroupShape
import io.liquidglass.core.LiquidGlassEffectController
import io.liquidglass.core.LiquidGlassShadowPainter
import io.liquidglass.core.LiquidGlassShapeSdf
import io.liquidglass.core.LiquidGlassStyle
import kotlin.math.ceil

/**
 * Container rendering multiple [GlassGroupShape] surfaces using ONE padded local coordinate
 * pass with polynomial smooth-minimum (`smin`) metaball merging:
 * - Fast analytical `smin` shader path for `<= 8` shapes.
 * - Unlimited shape count via cached EDT [LiquidGlassShapeSdf] union path for `> 8` shapes.
 * - Graceful translucent frosted + rim highlight fallback on Android 7.0–12L (API 24–32).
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
    val density = LocalDensity.current.density
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = isDarkTheme ?: systemDark
    val controller = remember { LiquidGlassEffectController() }
    val shadowPainter = remember { LiquidGlassShadowPainter() }
    val sdfGenerator = remember { LiquidGlassShapeSdf() }
    val unionPath = remember { AndroidPath() }
    val groupLayer = rememberGraphicsLayer()

    var groupRootPos by remember { mutableStateOf(Offset.Zero) }
    var cachedSdf by remember { mutableStateOf<LiquidGlassShapeSdf.SdfTexture?>(null) }
    var cachedKey by remember { mutableStateOf(0) }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                groupRootPos = coords.positionInRoot()
            }
            .drawWithContent {
                if (shapes.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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

                    val paddedW = ceil(size.width + paddingPx * 2f).toInt().coerceAtLeast(1)
                    val paddedH = ceil(size.height + paddingPx * 2f).toInt().coerceAtLeast(1)

                    // Single canonical translation with refraction padding (no double-offset)
                    groupLayer.record(size = IntSize(paddedW, paddedH)) {
                        translate(left = -offsetX + paddingPx, top = -offsetY + paddingPx) {
                            drawLayer(backdrop.graphicsLayer)
                        }
                    }
                    groupLayer.renderEffect = mergeEffect.asComposeRenderEffect()

                    translate(left = -paddingPx, top = -paddingPx) {
                        drawLayer(groupLayer)
                    }
                } else if (shapes.isNotEmpty()) {
                    // Graceful fallback for API 24–32 grouped surfaces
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
