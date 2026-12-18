package io.liquidglass.sample.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.liquidglass.core.LiquidGlassDiagnostics
import io.liquidglass.core.LiquidGlassDiagnosticsSnapshot
import io.liquidglass.core.gles.LiquidGlassGlesEngine
import kotlinx.coroutines.delay

/**
 * Live Rendering Diagnostics screen reporting Android version, GPU info, active backend,
 * shader compilation states, frame rate, optical refraction status, and initialization errors.
 */
@Composable
fun DiagnosticsScreen(isDark: Boolean) {
    var snap by remember { mutableStateOf(LiquidGlassDiagnostics.snapshot()) }
    var forceGles by remember { mutableStateOf(LiquidGlassDiagnostics.forceGlesBackend) }

    DisposableEffect(Unit) {
        val listener: (LiquidGlassDiagnosticsSnapshot) -> Unit = { updated ->
            snap = updated
        }
        LiquidGlassDiagnostics.addListener(listener)
        onDispose {
            LiquidGlassDiagnostics.removeListener(listener)
        }
    }

    // Periodically refresh FPS and GLES metrics + warm up GLES info if not queried yet
    LaunchedEffect(Unit) {
        LiquidGlassGlesEngine.warmUp {
            snap = LiquidGlassDiagnostics.snapshot()
        }
        while (true) {
            snap = LiquidGlassDiagnostics.snapshot()
            delay(500L)
        }
    }

    val bgColor = if (isDark) Color(0xFF0E1117) else Color(0xFFF3F4F8)
    val cardColor = if (isDark) Color(0xFF1A1F2B) else Color.White
    val primaryText = if (isDark) Color.White else Color(0xFF111114)
    val secondaryText = if (isDark) Color(0xFFAEB6C4) else Color(0xFF4A5160)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .verticalScroll(rememberScrollState())
            .padding(top = 56.dp, bottom = 112.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Rendering Diagnostics",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = primaryText,
        )

        // Status banner
        val activeColor = if (snap.fullOpticalRefractionActive) Color(0xFF1B8A3D) else Color(0xFFC25E00)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(activeColor.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (snap.fullOpticalRefractionActive) {
                        "Full Optical Refraction: ACTIVE"
                    } else {
                        "Full Optical Refraction: FALLBACK"
                    },
                    color = activeColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
                Text(
                    text = snap.activeBackend.displayName,
                    color = primaryText,
                    fontSize = 13.sp,
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = cardColor),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Device & GPU", fontWeight = FontWeight.SemiBold, color = primaryText, fontSize = 15.sp)
                DiagRow("Android Version", snap.androidVersion, primaryText, secondaryText)
                DiagRow("API Level", "API ${snap.apiLevel}", primaryText, secondaryText)
                DiagRow("Device Model", snap.deviceModel, primaryText, secondaryText)
                DiagRow("GPU Renderer", snap.gpuRenderer, primaryText, secondaryText)
                DiagRow("GPU Vendor", snap.gpuVendor, primaryText, secondaryText)
                DiagRow("OpenGL ES Version", snap.openGlEsVersion, primaryText, secondaryText)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = cardColor),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Backend & Shaders", fontWeight = FontWeight.SemiBold, color = primaryText, fontSize = 15.sp)
                DiagRow("Selected Backend", snap.activeBackend.name, primaryText, secondaryText)
                DiagRow("API Tier", snap.preferredTier.name, primaryText, secondaryText)
                DiagRow("AGSL Shader Status", snap.agslShaderStatus.label, primaryText, secondaryText)
                DiagRow("GLES Shader Status", snap.glesShaderStatus.label, primaryText, secondaryText)
                DiagRow(
                    "Current FPS",
                    if (snap.currentFps > 0f) "%.1f FPS".format(snap.currentFps) else "Sampling...",
                    primaryText,
                    secondaryText,
                )
                DiagRow("GLES Surfaces", snap.activeGlesSurfaces.toString(), primaryText, secondaryText)
                DiagRow("Backdrop Uploads", snap.backdropUploads.toString(), primaryText, secondaryText)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = cardColor),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Force OpenGL ES Backend", color = primaryText, fontWeight = FontWeight.Medium)
                    Text(
                        "Compare GLES optics against AGSL on API 33+",
                        color = secondaryText,
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = forceGles,
                    onCheckedChange = { enabled ->
                        forceGles = enabled
                        LiquidGlassDiagnostics.forceGlesBackend = enabled
                        if (enabled) {
                            LiquidGlassGlesEngine.warmUp {
                                snap = LiquidGlassDiagnostics.snapshot()
                            }
                        } else if (snap.apiLevel >= 33) {
                            LiquidGlassDiagnostics.updateBackend(
                                io.liquidglass.core.LiquidGlassBackend.AGSL,
                                opticalActive = true,
                            )
                        }
                        snap = LiquidGlassDiagnostics.snapshot()
                    },
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = cardColor),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Initialization Errors (${snap.errors.size})",
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText,
                        fontSize = 15.sp,
                    )
                    if (snap.errors.isNotEmpty()) {
                        Button(onClick = { LiquidGlassDiagnostics.clearErrors() }) {
                            Text("Clear", fontSize = 12.sp)
                        }
                    }
                }
                if (snap.errors.isEmpty()) {
                    Text("None — all initialized backends healthy.", color = Color(0xFF1B8A3D), fontSize = 13.sp)
                } else {
                    snap.errors.forEach { err ->
                        Text(
                            text = err,
                            color = Color(0xFFC62828),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun DiagRow(
    label: String,
    value: String,
    primaryText: Color,
    secondaryText: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = secondaryText, fontSize = 13.sp, modifier = Modifier.weight(0.45f))
        Text(
            value,
            color = primaryText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.55f),
        )
    }
}
