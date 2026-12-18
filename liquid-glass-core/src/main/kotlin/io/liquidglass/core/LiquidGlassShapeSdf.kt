package io.liquidglass.core

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Build
import java.nio.ByteBuffer
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Generates GPU-ready Signed Distance Field + outward boundary-normal textures from ANY
 * arbitrary [Path] (circle, rectangle, star, concave, ring with hole, multi-contour, or >8 merged shapes)
 * using the exact Felzenszwalb & Huttenlocher 2D Euclidean Distance Transform (`O(W*H)`).
 *
 * Sign convention (matches `liquid_glass.agsl` & `liquid_glass_group.agsl`):
 *   - **Negative** strictly inside the filled shape (`d < 0`)
 *   - **Zero** on the shape boundary (`d == 0`)
 *   - **Positive** strictly outside the shape (`d > 0`)
 *
 * Texture encoding (`ARGB_8888`, linear color space on API 26+, non-premultiplied):
 *   - R = signed distance clamped to `[-sdfRange, +sdfRange]`, mapped to `[0, 255]`
 *   - G = normalized outward normal X, mapped from `[-1, +1]` to `[0, 255]`
 *   - B = normalized outward normal Y, mapped from `[-1, +1]` to `[0, 255]`
 *   - A = `255`
 */
class LiquidGlassShapeSdf {

    data class SdfTexture(
        val bitmap: Bitmap,
        val shader: BitmapShader,
        val sdfRangePx: Float,
        val widthPx: Int,
        val heightPx: Int,
    )

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val scaleMatrix = Matrix()

    /**
     * Computes a compact SDF+normal texture for [path] at downsampled resolution [downsample].
     * Correctly accounts for bitmap row stride (`rowBytes`), non-uniform X/Y scaling when
     * computing outward normals, and exact `dIn - dOut` signed distance polarity.
     */
    fun generate(
        path: Path,
        widthPx: Int,
        heightPx: Int,
        sdfRangePx: Float = 36f,
        downsample: Float = 0.5f,
    ): SdfTexture {
        val tw = (widthPx * downsample).toInt().coerceIn(8, 512)
        val th = (heightPx * downsample).toInt().coerceIn(8, 512)
        val scaleX = tw.toFloat() / widthPx.coerceAtLeast(1)
        val scaleY = th.toFloat() / heightPx.coerceAtLeast(1)

        val maskBmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ALPHA_8)
        val c = Canvas(maskBmp)
        c.scale(scaleX, scaleY)
        c.drawPath(path, maskPaint)

        // Row-stride-safe extraction from ALPHA_8 bitmap
        val rowBytes = maskBmp.rowBytes
        val rawBuffer = ByteBuffer.allocate(rowBytes * th)
        maskBmp.copyPixelsToBuffer(rawBuffer)
        val raw = rawBuffer.array()
        maskBmp.recycle()

        val binary = BooleanArray(tw * th)
        for (y in 0 until th) {
            val srcRow = y * rowBytes
            val dstRow = y * tw
            for (x in 0 until tw) {
                val alpha = (raw[srcRow + x].toInt() and 0xFF)
                binary[dstRow + x] = alpha >= 128
            }
        }

        val (signedDist, nxField, nyField) = computeSdfField(
            binary = binary,
            w = tw,
            h = th,
            // Convert texture-space pixel gradient accurately under non-uniform scaling
            scaleX = scaleX,
            scaleY = scaleY,
        )

        val n = tw * th
        val avgScale = (scaleX + scaleY) * 0.5f
        val safeRange = (sdfRangePx * avgScale).coerceAtLeast(2f)
        val argb = IntArray(n)

        for (i in 0 until n) {
            val d = signedDist[i]
            val rByte = ((0.5f + d / (2f * safeRange)).coerceIn(0f, 1f) * 255f).toInt()
            val gByte = ((0.5f + nxField[i] * 0.5f).coerceIn(0f, 1f) * 255f).toInt()
            val bByte = ((0.5f + nyField[i] * 0.5f).coerceIn(0f, 1f) * 255f).toInt()
            argb[i] = Color.argb(255, rByte, gByte, bByte)
        }

        val sdfBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Bitmap.createBitmap(
                tw,
                th,
                Bitmap.Config.ARGB_8888,
                false,
                ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB),
            ).apply {
                setPixels(argb, 0, tw, 0, 0, tw, th)
            }
        } else {
            Bitmap.createBitmap(argb, tw, th, Bitmap.Config.ARGB_8888)
        }

        val shader = BitmapShader(sdfBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
        scaleMatrix.reset()
        scaleMatrix.setScale(
            widthPx.toFloat() / tw.toFloat(),
            heightPx.toFloat() / th.toFloat(),
        )
        shader.setLocalMatrix(scaleMatrix)

        return SdfTexture(
            bitmap = sdfBitmap,
            shader = shader,
            sdfRangePx = sdfRangePx,
            widthPx = widthPx,
            heightPx = heightPx,
        )
    }

    companion object {
        /**
         * Pure Kotlin SDF + outward unit normal computation (unit-testable on JVM without Android Bitmap).
         *
         * Returns Triple(signedDist, normalX, normalY) where:
         *   - `signedDist[i] = dIn - dOut`  (negative inside, 0 on boundary, positive outside)
         *   - `(normalX[i], normalY[i])` points strictly **outward** across the boundary
         */
        fun computeSdfField(
            binary: BooleanArray,
            w: Int,
            h: Int,
            scaleX: Float = 1f,
            scaleY: Float = 1f,
        ): Triple<FloatArray, FloatArray, FloatArray> {
            val n = w * h
            val insideField = FloatArray(n)
            val outsideField = FloatArray(n)
            val inf = 1e12f

            for (i in 0 until n) {
                if (binary[i]) {
                    insideField[i] = 0f   // distance to nearest inside pixel is 0 when inside
                    outsideField[i] = inf // distance to nearest outside pixel computed by EDT
                } else {
                    insideField[i] = inf  // distance to nearest inside pixel computed by EDT
                    outsideField[i] = 0f  // distance to nearest outside pixel is 0 when outside
                }
            }

            edt2d(insideField, w, h)
            edt2d(outsideField, w, h)

            val signedDist = FloatArray(n)
            for (i in 0 until n) {
                val dIn = sqrt(insideField[i])
                val dOut = sqrt(outsideField[i])
                // FIXED: negative inside (-dOut), positive outside (+dIn)
                signedDist[i] = dIn - dOut
            }

            val nx = FloatArray(n)
            val ny = FloatArray(n)
            for (y in 0 until h) {
                val y0 = (y - 1).coerceAtLeast(0)
                val y1 = (y + 1).coerceAtMost(h - 1)
                for (x in 0 until w) {
                    val x0 = (x - 1).coerceAtLeast(0)
                    val x1 = (x + 1).coerceAtMost(w - 1)
                    val idx = y * w + x
                    // Apply chain rule for non-uniform scaling (scaleX != scaleY)
                    val gx = (signedDist[y * w + x1] - signedDist[y * w + x0]) * scaleX
                    val gy = (signedDist[y1 * w + x] - signedDist[y0 * w + x]) * scaleY
                    val len = hypot(gx, gy)
                    if (len > 1e-4f) {
                        nx[idx] = gx / len
                        ny[idx] = gy / len
                    } else {
                        nx[idx] = 0f
                        ny[idx] = -1f
                    }
                }
            }

            return Triple(signedDist, nx, ny)
        }

        private fun edt2d(grid: FloatArray, w: Int, h: Int) {
            val maxDim = maxOf(w, h)
            val f = FloatArray(maxDim)
            val d = FloatArray(maxDim)
            val v = IntArray(maxDim)
            val z = FloatArray(maxDim + 1)

            for (x in 0 until w) {
                for (y in 0 until h) f[y] = grid[y * w + x]
                edt1d(f, d, v, z, h)
                for (y in 0 until h) grid[y * w + x] = d[y]
            }
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) f[x] = grid[rowOff + x]
                edt1d(f, d, v, z, w)
                for (x in 0 until w) grid[rowOff + x] = d[x]
            }
        }

        private fun edt1d(f: FloatArray, d: FloatArray, v: IntArray, z: FloatArray, n: Int) {
            var k = 0
            v[0] = 0
            z[0] = Float.NEGATIVE_INFINITY
            z[1] = Float.POSITIVE_INFINITY
            for (q in 1 until n) {
                var s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2f * q - 2f * v[k])
                while (s <= z[k]) {
                    k--
                    s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2f * q - 2f * v[k])
                }
                k++
                v[k] = q
                z[k] = s
                z[k + 1] = Float.POSITIVE_INFINITY
            }
            k = 0
            for (q in 0 until n) {
                while (z[k + 1] < q) k++
                val diff = q - v[k]
                d[q] = diff * diff + f[v[k]]
            }
        }
    }
}
