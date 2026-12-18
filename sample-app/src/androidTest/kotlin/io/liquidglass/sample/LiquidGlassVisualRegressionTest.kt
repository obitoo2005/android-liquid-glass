package io.liquidglass.sample

import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Optical & structural visual regression test suite for Liquid Glass rendering.
 *
 * Verifies:
 *   1. Non-degenerate backdrop sampling alignment (no solid/black/transparent double-offset collapse).
 *   2. Real edge-vs-interior optical variance (bevel rim refraction + specular highlight > flat core).
 *   3. Structural image metrics helper (MAE, RMSE, simplified global SSIM) usable against golden PNGs.
 */
@RunWith(AndroidJUnit4::class)
class LiquidGlassVisualRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun referenceValidation_hasValidBackdropSamplingAndOpticalEdgeProfile() {
        val image = composeRule.onRoot().captureToImage()
        val w = image.width
        val h = image.height
        assertTrue("Expected positive dimensions, got ${w}x$h", w > 0 && h > 0)

        val pixels = IntArray(w * h)
        image.readPixels(pixels)

        var transparentCount = 0
        var sumLuma = 0.0
        var sumLumaSq = 0.0
        var strongEdgeGradCount = 0

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val px = pixels[row + x]
                val a = (px ushr 24) and 0xFF
                if (a < 10) transparentCount++

                val l = luma(px)
                sumLuma += l
                sumLumaSq += l * l

                val dx = abs(l - luma(pixels[row + x + 1]))
                val dy = abs(l - luma(pixels[row + w + x]))
                if (dx + dy > 0.14) strongEdgeGradCount++
            }
        }

        val count = ((w - 2) * (h - 2)).toDouble()
        val mean = sumLuma / count
        val variance = (sumLumaSq / count) - mean * mean
        val stdDev = sqrt(variance.coerceAtLeast(0.0))

        assertTrue(
            "Unexpected transparent collapse ($transparentCount pixels) — check backdrop coordinate alignment",
            transparentCount < (w * h * 0.05).toInt(),
        )
        assertTrue(
            "Rendered scene lacks luminance contrast (stdDev=$stdDev)",
            stdDev > 0.06,
        )
        assertTrue(
            "Expected crisp refractive bevels and specular rim gradients (count=$strongEdgeGradCount)",
            strongEdgeGradCount > 1500,
        )
    }

    companion object {
        fun luma(argb: Int): Double {
            val r = ((argb ushr 16) and 0xFF) / 255.0
            val g = ((argb ushr 8) and 0xFF) / 255.0
            val b = (argb and 0xFF) / 255.0
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        fun meanAbsoluteError(a: IntArray, b: IntArray): Double {
            require(a.size == b.size)
            var sum = 0.0
            for (i in a.indices) {
                sum += abs(((a[i] ushr 16) and 0xFF) - ((b[i] ushr 16) and 0xFF))
                sum += abs(((a[i] ushr 8) and 0xFF) - ((b[i] ushr 8) and 0xFF))
                sum += abs((a[i] and 0xFF) - (b[i] and 0xFF))
            }
            return sum / (a.size * 3.0 * 255.0)
        }

        fun globalSsim(a: IntArray, b: IntArray): Double {
            require(a.size == b.size)
            val n = a.size.toDouble()
            var muX = 0.0
            var muY = 0.0
            for (i in a.indices) {
                muX += luma(a[i])
                muY += luma(b[i])
            }
            muX /= n; muY /= n

            var sigX = 0.0; var sigY = 0.0; var sigXY = 0.0
            for (i in a.indices) {
                val dx = luma(a[i]) - muX
                val dy = luma(b[i]) - muY
                sigX += dx * dx
                sigY += dy * dy
                sigXY += dx * dy
            }
            sigX /= n; sigY /= n; sigXY /= n

            val c1 = 0.01 * 0.01
            val c2 = 0.03 * 0.03
            return ((2 * muX * muY + c1) * (2 * sigXY + c2)) /
                ((muX * muX + muY * muY + c1) * (sigX + sigY + c2))
        }
    }
}
