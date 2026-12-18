package io.liquidglass.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin mirror of the AGSL optical math for unit testing, hit-testing, and CPU fallback.
 */
object LiquidGlassMath {

    /**
     * Signed distance from point ([px], [py]) to a rounded box centered at origin with
     * half extents ([halfW], [halfH]) and corner radius [radius].
     * Negative inside, 0 on boundary, positive outside.
     */
    fun sdRoundedBox(px: Float, py: Float, halfW: Float, halfH: Float, radius: Float): Float {
        val r = min(radius, min(halfW, halfH)).coerceAtLeast(0f)
        val qx = abs(px) - halfW + r
        val qy = abs(py) - halfH + r
        val outside = hypot(max(qx, 0f), max(qy, 0f))
        val inside = min(max(qx, qy), 0f)
        return inside + outside - r
    }

    /**
     * Polynomial smooth-minimum (Inigo Quilez) for organic liquid merging of two SDFs.
     */
    fun smoothMin(a: Float, b: Float, k: Float): Float {
        if (k <= 0.001f) return min(a, b)
        val h = max(k - abs(a - b), 0f) / k
        return min(a, b) - h * h * k * 0.25f
    }

    /**
     * Optical bevel curve evaluated at normalized rim coordinate [u] in [0, 1].
     * Returns 0 at interior plateau and 1 at outer boundary.
     */
    fun bevelCurve(u: Float, profile: RimProfile): Float {
        val c = u.coerceIn(0f, 1f)
        return when (profile) {
            RimProfile.TORIC -> 1f - sqrt(max(0f, 1f - c * c))
            RimProfile.SMOOTH -> 0.25f * c + 0.75f * c * c
            RimProfile.DROPLET -> c.pow(1.6f)
        }
    }

    /**
     * Converts light direction angle in degrees into a normalized 2D vector (dx, dy).
     */
    fun lightDirectionVector(angleDegrees: Float): Pair<Float, Float> {
        val rad = Math.toRadians(angleDegrees.toDouble())
        return cos(rad).toFloat() to sin(rad).toFloat()
    }

    /**
     * Computes ITU-R BT.709 relative luminance for an ARGB color integer.
     */
    fun luminance(argb: Int): Float {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }
}
