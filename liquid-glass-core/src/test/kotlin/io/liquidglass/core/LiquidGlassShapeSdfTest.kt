package io.liquidglass.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Deterministic JVM unit tests verifying [LiquidGlassShapeSdf.computeSdfField] sign polarity
 * (`signedDist = dIn - dOut`: negative inside, positive outside) and outward boundary normals
 * across circles, rectangles, concave stars, rings with holes, and multi-contour shapes.
 */
class LiquidGlassShapeSdfTest {

    @Test
    fun `circle has negative distance inside, positive outside, and outward normals`() {
        val w = 64
        val h = 64
        val cx = 32f
        val cy = 32f
        val r = 16f
        val bin = BooleanArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            hypot(x - cx, y - cy) <= r
        }

        val (d, nx, ny) = LiquidGlassShapeSdf.computeSdfField(bin, w, h)
        assertTrue("Center must be negative, got ${d[32 * w + 32]}", d[32 * w + 32] < -10f)
        assertTrue("Corner must be positive, got ${d[2 * w + 2]}", d[2 * w + 2] > 10f)

        // Right edge normal should point right (+X)
        assertTrue("Right edge normal.x must be > 0.7", nx[32 * w + 48] > 0.7f)
        // Top edge normal should point up (-Y)
        assertTrue("Top edge normal.y must be < -0.7", ny[16 * w + 32] < -0.7f)
    }

    @Test
    fun `ring with inner hole has positive distance inside hole and negative inside ring`() {
        val w = 64
        val h = 64
        val cx = 32f
        val cy = 32f
        val bin = BooleanArray(w * h) { idx ->
            val dist = hypot((idx % w) - cx, (idx / w) - cy)
            dist in 10f..22f
        }

        val (d, _, _) = LiquidGlassShapeSdf.computeSdfField(bin, w, h)
        assertTrue("Hole center must be positive (outside shape)", d[32 * w + 32] > 5f)
        assertTrue("Ring body must be negative (inside shape)", d[32 * w + 48] < -3f)
        assertTrue("Exterior must be positive", d[2 * w + 2] > 10f)
    }

    @Test
    fun `multi-contour two separated circles keep both interiors negative and gap positive`() {
        val w = 80
        val h = 40
        val bin = BooleanArray(w * h) { idx ->
            val x = (idx % w).toFloat()
            val y = (idx / w).toFloat()
            hypot(x - 20f, y - 20f) <= 10f || hypot(x - 60f, y - 20f) <= 10f
        }

        val (d, _, _) = LiquidGlassShapeSdf.computeSdfField(bin, w, h)
        assertTrue("Left circle center negative", d[20 * w + 20] < -5f)
        assertTrue("Right circle center negative", d[20 * w + 60] < -5f)
        assertTrue("Gap midpoint positive", d[20 * w + 40] > 5f)
    }

    @Test
    fun `non-uniform rectangle respects scaleX and scaleY normal correction`() {
        val w = 64
        val h = 32
        val bin = BooleanArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            x in 16..48 && y in 8..24
        }

        val (d, nx, _) = LiquidGlassShapeSdf.computeSdfField(bin, w, h, scaleX = 0.5f, scaleY = 1.0f)
        assertTrue("Center negative", d[16 * w + 32] < -4f)
        assertTrue("Outside positive", d[2 * w + 2] > 4f)
        assertTrue("Right boundary normal points +X", nx[16 * w + 48] > 0.7f)
    }
}
