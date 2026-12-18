package io.liquidglass.core

import android.graphics.Color
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LiquidGlassMathTest {

    @Test
    fun `sdRoundedBox returns negative inside, zero on boundary, positive outside`() {
        val inside = LiquidGlassMath.sdRoundedBox(0f, 0f, 100f, 50f, 20f)
        val onRightEdge = LiquidGlassMath.sdRoundedBox(100f, 0f, 100f, 50f, 20f)
        val outside = LiquidGlassMath.sdRoundedBox(120f, 0f, 100f, 50f, 20f)

        assertTrue("Center should be negative, got $inside", inside < 0f)
        assertEquals(0f, onRightEdge, 0.001f)
        assertEquals(20f, outside, 0.001f)
    }

    @Test
    fun `smoothMin blends overlapping SDF values below strict min`() {
        val a = 4f
        val b = 6f
        val blended = LiquidGlassMath.smoothMin(a, b, k = 12f)
        assertTrue("Expected smoothMin < min(a, b), got $blended", blended < minOf(a, b))
        assertEquals(4f, LiquidGlassMath.smoothMin(a, b, k = 0f), 0.001f)
    }

    @Test
    fun `bevelCurve endpoints match optical specification for all profiles`() {
        for (profile in RimProfile.entries) {
            assertEquals("Start of $profile should be 0", 0f, LiquidGlassMath.bevelCurve(0f, profile), 0.001f)
            assertEquals("End of $profile should be 1", 1f, LiquidGlassMath.bevelCurve(1f, profile), 0.001f)
            val mid = LiquidGlassMath.bevelCurve(0.5f, profile)
            assertTrue("Midpoint of $profile should lie in (0, 1), got $mid", mid > 0f && mid < 1f)
        }
        // Toric meniscus has gentler core slope than smooth fillet at u=0.5
        val toricMid = LiquidGlassMath.bevelCurve(0.5f, RimProfile.TORIC)
        val smoothMid = LiquidGlassMath.bevelCurve(0.5f, RimProfile.SMOOTH)
        assertTrue("Expected toric ($toricMid) < smooth ($smoothMid) at u=0.5", toricMid < smoothMid)
    }

    @Test
    fun `lightDirectionVector produces unit length vector`() {
        val (lx, ly) = LiquidGlassMath.lightDirectionVector(-135f)
        val len = kotlin.math.hypot(lx, ly)
        assertEquals(1f, len, 0.0001f)
        assertTrue(lx < 0f && ly < 0f)
    }

    @Test
    fun `detectTier maps SDK levels accurately`() {
        assertEquals(LiquidGlassTier.FULL_AGSL, LiquidGlassCapabilities.detectTier(Build.VERSION_CODES.TIRAMISU))
        assertEquals(LiquidGlassTier.FULL_AGSL, LiquidGlassCapabilities.detectTier(35))
        assertEquals(LiquidGlassTier.HARDWARE_BLUR, LiquidGlassCapabilities.detectTier(Build.VERSION_CODES.S))
        assertEquals(LiquidGlassTier.LEGACY_FROST, LiquidGlassCapabilities.detectTier(Build.VERSION_CODES.R))
        assertEquals(LiquidGlassTier.LEGACY_FROST, LiquidGlassCapabilities.detectTier(Build.VERSION_CODES.N))
    }

    @Test
    fun `accessibility reduction disables refraction and dispersion`() {
        val adapted = LiquidGlassStyle.Clear.adaptForAccessibility(
            reduceTransparency = true,
            isDarkTheme = false,
        )
        assertEquals(0f, adapted.blurRadiusDp, 0.001f)
        assertEquals(0f, adapted.refractionAmountDp, 0.001f)
        assertEquals(0f, adapted.chromaticAberration, 0.001f)
        assertTrue(Color.alpha(adapted.tintColor) > 200)
    }

    @Test
    fun `luminance follows BT709 weights`() {
        assertEquals(0f, LiquidGlassMath.luminance(Color.BLACK), 0.001f)
        assertEquals(1f, LiquidGlassMath.luminance(Color.WHITE), 0.001f)
        assertTrue(abs(LiquidGlassMath.luminance(Color.GREEN) - 0.7152f) < 0.01f)
    }
}
