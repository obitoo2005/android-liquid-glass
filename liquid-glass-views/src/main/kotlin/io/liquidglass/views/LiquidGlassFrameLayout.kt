package io.liquidglass.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderNode
import android.os.Build
import android.util.AttributeSet
import android.widget.FrameLayout
import io.liquidglass.core.LiquidGlassCapabilities
import io.liquidglass.core.LiquidGlassEffectController
import io.liquidglass.core.LiquidGlassShadowPainter
import io.liquidglass.core.LiquidGlassStyle
import io.liquidglass.core.LiquidGlassTier
import kotlin.math.ceil

/**
 * Reusable Android ViewGroup container wrapping any traditional View hierarchy inside an
 * authentic hardware-accelerated Liquid Glass surface.
 *
 * Uses the canonical **padded local surface coordinate space** so backdrop refraction has
 * full exterior margin and zero double-offset translation artifacts.
 */
open class LiquidGlassFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    var style: LiquidGlassStyle = LiquidGlassStyle.Regular
        set(value) {
            field = value
            controller.invalidate()
            invalidate()
        }

    var cornerRadiusPx: Float = 24f * resources.displayMetrics.density
        set(value) {
            field = value
            invalidate()
        }

    private var backdropLayout: LiquidGlassBackdropLayout? = null
    private val controller = LiquidGlassEffectController()
    private val shadowPainter = LiquidGlassShadowPainter()
    private val clipPath = Path()
    private val boundsRect = RectF()
    private val radiiBuffer = FloatArray(4)
    private val surfaceLoc = IntArray(2)
    private val backdropLoc = IntArray(2)
    private val tier: LiquidGlassTier = LiquidGlassCapabilities.detectTier()

    private val glassNode: RenderNode? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        RenderNode("LiquidGlassSurface")
    } else {
        null
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false

        attrs?.let {
            val ta = context.obtainStyledAttributes(it, R.styleable.LiquidGlassFrameLayout)
            try {
                val preset = ta.getInt(R.styleable.LiquidGlassFrameLayout_lgPreset, 0)
                var base = when (preset) {
                    1 -> LiquidGlassStyle.Clear
                    2 -> LiquidGlassStyle.Droplet
                    3 -> LiquidGlassStyle.RegularDark
                    else -> LiquidGlassStyle.Regular
                }
                val density = resources.displayMetrics.density
                cornerRadiusPx = ta.getDimension(
                    R.styleable.LiquidGlassFrameLayout_lgCornerRadius,
                    24f * density,
                )
                if (ta.hasValue(R.styleable.LiquidGlassFrameLayout_lgBevelWidth)) {
                    base = base.copy(bevelWidthDp = ta.getDimension(R.styleable.LiquidGlassFrameLayout_lgBevelWidth, base.bevelWidthDp * density) / density)
                }
                if (ta.hasValue(R.styleable.LiquidGlassFrameLayout_lgRefractionAmount)) {
                    base = base.copy(refractionAmountDp = ta.getDimension(R.styleable.LiquidGlassFrameLayout_lgRefractionAmount, base.refractionAmountDp * density) / density)
                }
                if (ta.hasValue(R.styleable.LiquidGlassFrameLayout_lgBlurRadius)) {
                    base = base.copy(blurRadiusDp = ta.getDimension(R.styleable.LiquidGlassFrameLayout_lgBlurRadius, base.blurRadiusDp * density) / density)
                }
                if (ta.hasValue(R.styleable.LiquidGlassFrameLayout_lgGlassThickness)) {
                    base = base.copy(glassThickness = ta.getFloat(R.styleable.LiquidGlassFrameLayout_lgGlassThickness, base.glassThickness))
                }
                if (ta.hasValue(R.styleable.LiquidGlassFrameLayout_lgChromaticAberration)) {
                    base = base.copy(chromaticAberration = ta.getFloat(R.styleable.LiquidGlassFrameLayout_lgChromaticAberration, base.chromaticAberration))
                }
                if (ta.hasValue(R.styleable.LiquidGlassFrameLayout_lgSpecularIntensity)) {
                    base = base.copy(specularIntensity = ta.getFloat(R.styleable.LiquidGlassFrameLayout_lgSpecularIntensity, base.specularIntensity))
                }
                if (ta.hasValue(R.styleable.LiquidGlassFrameLayout_lgTintColor)) {
                    base = base.copy(tintColor = ta.getColor(R.styleable.LiquidGlassFrameLayout_lgTintColor, base.tintColor))
                }
                style = base
            } finally {
                ta.recycle()
            }
        }
    }

    fun bindBackdrop(backdrop: LiquidGlassBackdropLayout) {
        backdropLayout = backdrop
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 1f || h < 1f) {
            super.dispatchDraw(canvas)
            return
        }

        shadowPainter.drawShadow(canvas, 0f, 0f, w, h, cornerRadiusPx, style, density)

        boundsRect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

        val backdrop = backdropLayout
        val sourceNode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) backdrop?.backdropNode else null

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            canvas.isHardwareAccelerated &&
            sourceNode != null &&
            backdrop != null &&
            glassNode != null
        ) {
            getLocationOnScreen(surfaceLoc)
            backdrop.getLocationOnScreen(backdropLoc)
            val offsetX = (surfaceLoc[0] - backdropLoc[0]).toFloat()
            val offsetY = (surfaceLoc[1] - backdropLoc[1]).toFloat()
            val paddingPx = ceil(controller.computePaddingPx(style, density))
            val paddedW = ceil(w + paddingPx * 2f).toInt().coerceAtLeast(1)
            val paddedH = ceil(h + paddingPx * 2f).toInt().coerceAtLeast(1)

            radiiBuffer[0] = cornerRadiusPx
            radiiBuffer[1] = cornerRadiusPx
            radiiBuffer[2] = cornerRadiusPx
            radiiBuffer[3] = cornerRadiusPx

            val effect = controller.buildSingleSurfaceEffect(
                style = style,
                widthPx = w,
                heightPx = h,
                paddingPx = paddingPx,
                density = density,
                cornerRadiiPx = radiiBuffer,
            )

            glassNode.setPosition(0, 0, paddedW, paddedH)
            glassNode.setRenderEffect(effect)
            val rec = glassNode.beginRecording(paddedW, paddedH)
            // Single canonical translation with refraction padding (zero double-offset)
            rec.translate(-offsetX + paddingPx, -offsetY + paddingPx)
            rec.drawRenderNode(sourceNode)
            glassNode.endRecording()

            canvas.save()
            canvas.clipPath(clipPath)
            canvas.translate(-paddingPx, -paddingPx)
            canvas.drawRenderNode(glassNode)
            if (tier == LiquidGlassTier.HARDWARE_BLUR) {
                canvas.translate(paddingPx, paddingPx)
                canvas.drawColor(style.tintColor)
            }
            canvas.restore()

            if (tier == LiquidGlassTier.HARDWARE_BLUR) {
                shadowPainter.drawFallbackRim(canvas, 0f, 0f, w, h, cornerRadiusPx, style, density)
            }
        } else {
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawColor(style.tintColor)
            canvas.restore()
            shadowPainter.drawFallbackRim(canvas, 0f, 0f, w, h, cornerRadiusPx, style, density)
        }

        super.dispatchDraw(canvas)
    }
}
