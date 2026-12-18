package io.liquidglass.sample.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.liquidglass.compose.LiquidGlassSurface
import io.liquidglass.compose.liquidGlassBackdrop
import io.liquidglass.compose.rememberLiquidGlassBackdrop
import io.liquidglass.core.LiquidGlassStyle
import io.liquidglass.core.RimProfile

/**
 * Interactive optical playground allowing live inspection of every Liquid Glass shader uniform.
 */
@Composable
fun PlaygroundScreen(isDark: Boolean) {
    val backdrop = rememberLiquidGlassBackdrop()

    var refraction by remember { mutableFloatStateOf(24f) }
    var bevelWidth by remember { mutableFloatStateOf(16f) }
    var blurRadius by remember { mutableFloatStateOf(4f) }
    var dispersion by remember { mutableFloatStateOf(0.32f) }
    var specular by remember { mutableFloatStateOf(1.2f) }
    var thickness by remember { mutableFloatStateOf(1.1f) }
    var lightAngle by remember { mutableFloatStateOf(-135f) }
    var profile by remember { mutableStateOf(RimProfile.TORIC) }

    val customStyle = LiquidGlassStyle(
        refractionAmountDp = refraction,
        bevelWidthDp = bevelWidth,
        blurRadiusDp = blurRadius,
        chromaticAberration = dispersion,
        specularIntensity = specular,
        glassThickness = thickness,
        lightAngleDegrees = lightAngle,
        rimProfile = profile,
        tintColor = if (isDark) android.graphics.Color.argb(44, 24, 26, 34) else android.graphics.Color.argb(48, 255, 255, 255),
        isDark = isDark,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color(0xFF0E1117) else Color(0xFFF3F4F8))
            .verticalScroll(rememberScrollState())
            .padding(top = 56.dp, bottom = 112.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Optical Playground",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = if (isDark) Color.White else Color.Black,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .liquidGlassBackdrop(backdrop)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF007AFF), Color(0xFFAF52DE), Color(0xFFFF2D55), Color(0xFFFFCC00), Color(0xFF34C759))
                        )
                    )
            ) {
                val step = 24.dp.toPx()
                var x = 0f
                while (x <= size.width) {
                    drawLine(Color.White.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, size.height), 2f)
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(Color.White.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), 2f)
                    y += step
                }
            }

            LiquidGlassSurface(
                backdrop = backdrop,
                style = customStyle,
                shape = RoundedCornerShape(32.dp),
                interactive = true,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(128.dp),
            ) {
                Text(
                    text = "Live Liquid Glass",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RimProfile.entries.forEach { p ->
                FilterChip(
                    selected = profile == p,
                    onClick = { profile = p },
                    label = { Text(p.name) },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = false,
                onClick = {
                    refraction = 18f; bevelWidth = 16f; blurRadius = 14f; dispersion = 0.12f; specular = 1.05f; thickness = 1.0f; profile = RimProfile.SMOOTH
                },
                label = { Text("Regular Preset") },
            )
            FilterChip(
                selected = false,
                onClick = {
                    refraction = 28f; bevelWidth = 14f; blurRadius = 1.5f; dispersion = 0.34f; specular = 1.25f; thickness = 1.25f; profile = RimProfile.TORIC
                },
                label = { Text("Clear Preset") },
            )
        }

        LabeledSlider("Refraction (${refraction.toInt()} dp)", refraction, 0f..56f, isDark) { refraction = it }
        LabeledSlider("Bevel Width (${bevelWidth.toInt()} dp)", bevelWidth, 4f..48f, isDark) { bevelWidth = it }
        LabeledSlider("Blur Radius (${blurRadius.toInt()} dp)", blurRadius, 0f..32f, isDark) { blurRadius = it }
        LabeledSlider("Chromatic Dispersion (${"%.2f".format(dispersion)})", dispersion, 0f..1f, isDark) { dispersion = it }
        LabeledSlider("Specular Intensity (${"%.2f".format(specular)})", specular, 0f..2f, isDark) { specular = it }
        LabeledSlider("Glass Thickness (${"%.2f".format(thickness)})", thickness, 0.2f..2.5f, isDark) { thickness = it }
        LabeledSlider("Light Angle (${lightAngle.toInt()}°)", lightAngle, -180f..180f, isDark) { lightAngle = it }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    isDark: Boolean,
    onChange: (Float) -> Unit,
) {
    Column {
        Text(label, fontSize = 13.sp, color = if (isDark) Color.LightGray else Color.DarkGray)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
