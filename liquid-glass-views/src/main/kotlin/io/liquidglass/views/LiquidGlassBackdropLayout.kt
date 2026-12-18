package io.liquidglass.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
import android.os.Build
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.annotation.RequiresApi

/**
 * Container View that records its background hierarchy into a hardware [RenderNode] on API 29+
 * so sibling or overlay [LiquidGlassFrameLayout] / [LiquidGlassView] instances can refract
 * the live rendered pixels in real time on the GPU.
 */
class LiquidGlassBackdropLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    internal var backdropNode: RenderNode? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        RenderNode("LiquidGlassBackdrop")
    } else {
        null
    }

    init {
        setWillNotDraw(false)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && canvas.isHardwareAccelerated) {
            val node = backdropNode ?: RenderNode("LiquidGlassBackdrop").also { backdropNode = it }
            node.setPosition(0, 0, width, height)
            val rec = node.beginRecording(width, height)
            super.dispatchDraw(rec)
            node.endRecording()
            canvas.drawRenderNode(node)
        } else {
            super.dispatchDraw(canvas)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun requireRenderNode(): RenderNode? = backdropNode
}
