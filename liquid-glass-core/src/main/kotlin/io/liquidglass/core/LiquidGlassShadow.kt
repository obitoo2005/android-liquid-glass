package io.liquidglass.core

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

/**
 * Draws soft multi-layered ambient drop shadow and optional subtle caustic halo underneath
 * Liquid Glass elements using standard Android [Canvas] APIs (works on all API levels 24+).
 */
class LiquidGlassShadowPainter {

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val causticPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rimStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val scratchRect = RectF()

    /**
     * Paints the ambient shadow and optional caustic halo beneath the rounded rectangle bounds.
     */
    fun drawShadow(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadiusPx: Float,
        style: LiquidGlassStyle,
        density: Float,
    ) {
        val elevPx = style.shadowElevationDp * density
        if (elevPx > 0.5f && style.shadowAlpha > 0.005f) {
            val offsetY = elevPx * 0.28f
            shadowPaint.color = Color.argb(
                (style.shadowAlpha.coerceIn(0f, 1f) * 255f).toInt(),
                0,
                0,
                0,
            )
            shadowPaint.maskFilter = BlurMaskFilter(elevPx * 0.85f, BlurMaskFilter.Blur.NORMAL)
            scratchRect.set(left, top + offsetY, right, bottom + offsetY)
            canvas.drawRoundRect(scratchRect, cornerRadiusPx, cornerRadiusPx, shadowPaint)
        }

        // Subtle luminous caustic halo visible under Clear glass buttons/thumbs
        if (style.causticGlowAlpha > 0.005f) {
            val glowRadius = (style.bevelWidthDp * 0.7f * density).coerceAtLeast(4f)
            causticPaint.color = Color.argb(
                (style.causticGlowAlpha.coerceIn(0f, 1f) * 255f).toInt(),
                255,
                255,
                255,
            )
            causticPaint.maskFilter = BlurMaskFilter(glowRadius, BlurMaskFilter.Blur.NORMAL)
            scratchRect.set(left + 2f, top + 2f, right - 2f, bottom - 2f)
            canvas.drawRoundRect(scratchRect, cornerRadiusPx, cornerRadiusPx, causticPaint)
        }
    }

    /**
     * Draws a crisp procedural specular rim highlight for fallback tiers (API 24–32).
     */
    fun drawFallbackRim(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadiusPx: Float,
        style: LiquidGlassStyle,
        density: Float,
    ) {
        val strokePx = (1.1f * density).coerceAtLeast(1f)
        rimStrokePaint.strokeWidth = strokePx
        rimStrokePaint.color = Color.argb(
            ((style.specularIntensity * 0.55f).coerceIn(0f, 1f) * 255f).toInt(),
            255,
            255,
            255,
        )
        val inset = strokePx * 0.5f
        scratchRect.set(left + inset, top + inset, right - inset, bottom - inset)
        canvas.drawRoundRect(scratchRect, cornerRadiusPx, cornerRadiusPx, rimStrokePaint)
    }
}
