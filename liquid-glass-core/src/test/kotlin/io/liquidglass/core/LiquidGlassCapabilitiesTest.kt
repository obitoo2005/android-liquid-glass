package io.liquidglass.core

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassCapabilitiesTest {

    @Test
    fun `selectBackend chooses AGSL on API 33+ when available and not forced`() {
        val backend = LiquidGlassCapabilities.selectBackend(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            agslAvailable = true,
            glesAvailable = true,
            glesIsEs30 = true,
            forceGles = false,
        )
        assertEquals(LiquidGlassBackend.AGSL, backend)
    }

    @Test
    fun `selectBackend chooses OpenGL ES 3 on Android 12 when GLES available`() {
        assertEquals(
            LiquidGlassBackend.OPEN_GL_ES_3,
            LiquidGlassCapabilities.selectBackend(
                sdkInt = Build.VERSION_CODES.S,
                agslAvailable = false,
                glesAvailable = true,
                glesIsEs30 = true,
                forceGles = false,
            ),
        )
        assertEquals(
            LiquidGlassBackend.OPEN_GL_ES_3,
            LiquidGlassCapabilities.selectBackend(
                sdkInt = Build.VERSION_CODES.S_V2,
                agslAvailable = false,
                glesAvailable = true,
                glesIsEs30 = true,
                forceGles = false,
            ),
        )
    }

    @Test
    fun `selectBackend falls back to ES 2 then hardware blur then legacy frost`() {
        assertEquals(
            LiquidGlassBackend.OPEN_GL_ES_2,
            LiquidGlassCapabilities.selectBackend(
                sdkInt = Build.VERSION_CODES.S,
                agslAvailable = false,
                glesAvailable = true,
                glesIsEs30 = false,
                forceGles = false,
            ),
        )
        assertEquals(
            LiquidGlassBackend.HARDWARE_BLUR,
            LiquidGlassCapabilities.selectBackend(
                sdkInt = Build.VERSION_CODES.S,
                agslAvailable = false,
                glesAvailable = false,
                glesIsEs30 = false,
                forceGles = false,
            ),
        )
        assertEquals(
            LiquidGlassBackend.LEGACY_FROST,
            LiquidGlassCapabilities.selectBackend(
                sdkInt = Build.VERSION_CODES.R,
                agslAvailable = false,
                glesAvailable = false,
                glesIsEs30 = false,
                forceGles = false,
            ),
        )
    }

    @Test
    fun `diagnostics records and clears errors safely`() {
        LiquidGlassDiagnostics.clearErrors()
        LiquidGlassDiagnostics.recordError("UnitTest", "Sample error")
        val snap = LiquidGlassDiagnostics.snapshot()
        assertTrue(snap.errors.isNotEmpty())
        assertTrue(snap.errors.first().contains("Sample error"))
        LiquidGlassDiagnostics.clearErrors()
        assertTrue(LiquidGlassDiagnostics.snapshot().errors.isEmpty())
    }
}
