package io.liquidglass.sample.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.liquidglass.compose.LiquidGlassGroup
import io.liquidglass.compose.LiquidGlassSurface
import io.liquidglass.compose.components.LiquidGlassButton
import io.liquidglass.compose.components.LiquidGlassDialog
import io.liquidglass.compose.components.LiquidGlassSlider
import io.liquidglass.compose.components.LiquidGlassToggle
import io.liquidglass.compose.liquidGlassBackdrop
import io.liquidglass.compose.rememberLiquidGlassBackdrop
import io.liquidglass.core.GlassGroupShape
import io.liquidglass.core.LiquidGlassStyle

/**
 * Controlled visual validation scenes closely matching the 4 attached Apple iOS 26 references:
 * 1. Optical study on perspective grid (sliders, menu card, `+` FAB, toggle, merged capsules)
 * 2. Light alert dialog with Regular & Tinted action pills
 * 3. Control Center dark frosted glass grid
 */
@Composable
fun AppleReferenceValidationScreen(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
) {
    val gridBackdrop = rememberLiquidGlassBackdrop()
    val dialogBackdrop = rememberLiquidGlassBackdrop()
    var sliderVal by remember { mutableFloatStateOf(0.45f) }
    var toggleChecked by remember { mutableStateOf(true) }
    val density = LocalDensity.current.density

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color(0xFF0E1117) else Color(0xFFECEEF3))
            .verticalScroll(rememberScrollState())
            .padding(top = 56.dp, bottom = 108.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "iOS 26 Optical Validation",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White else Color(0xFF111114),
            )
            LiquidGlassButton(
                backdrop = dialogBackdrop,
                onClick = onToggleTheme,
                style = if (isDark) LiquidGlassStyle.RegularDark else LiquidGlassStyle.Regular,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Brightness6,
                    contentDescription = "Toggle theme",
                    tint = if (isDark) Color.White else Color(0xFF111114),
                )
            }
        }

        // --- Scene 1: Optical Grid Study (Reference 1000762575.jpg) ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp),
        ) {
            // Crisp calibrated grid background recorded on a SIBLING layer (no cyclic RenderNode)
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .liquidGlassBackdrop(gridBackdrop)
                    .background(if (isDark) Color(0xFF181C24) else Color(0xFFF3F4F7))
            ) {
                val step = 28.dp.toPx()
                val lineColor = if (isDark) Color(0x22FFFFFF) else Color(0x22000000)
                var x = 0f
                while (x <= size.width) {
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                LiquidGlassSlider(
                    backdrop = gridBackdrop,
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Clear menu card refracting grid lines at bevel
                    LiquidGlassSurface(
                        backdrop = gridBackdrop,
                        style = LiquidGlassStyle.Clear,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.size(width = 128.dp, height = 112.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("○  One", color = if (isDark) Color.White else Color.Black, fontSize = 14.sp)
                            Text("△  Two", color = if (isDark) Color.White else Color.Black, fontSize = 14.sp)
                            Text("□  Three", color = if (isDark) Color.White else Color.Black, fontSize = 14.sp)
                        }
                    }

                    // Circular droplet `+` FAB with caustic halo
                    LiquidGlassSurface(
                        backdrop = gridBackdrop,
                        style = LiquidGlassStyle.Droplet,
                        shape = CircleShape,
                        interactive = true,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add",
                            tint = if (isDark) Color.White else Color.Black,
                        )
                    }

                    LiquidGlassToggle(
                        backdrop = gridBackdrop,
                        checked = toggleChecked,
                        onCheckedChange = { toggleChecked = it },
                    )
                }

                // Organic smooth-min merged capsule pair
                LiquidGlassGroup(
                    backdrop = gridBackdrop,
                    style = LiquidGlassStyle.Clear,
                    mergeRadius = 22.dp,
                    shapes = listOf(
                        GlassGroupShape(
                            centerX = 86f * density,
                            centerY = 34f * density,
                            halfWidth = 42f * density,
                            halfHeight = 22f * density,
                            cornerRadius = 22f * density,
                        ),
                        GlassGroupShape(
                            centerX = 146f * density,
                            centerY = 34f * density,
                            halfWidth = 42f * density,
                            halfHeight = 26f * density,
                            cornerRadius = 26f * density,
                        ),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp),
                )
            }
        }

        // --- Scene 2: Alert Dialog & Action Pills (Reference 1000762574.jpg) ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Sibling background layer recorded cleanly without including the dialog/buttons
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .liquidGlassBackdrop(dialogBackdrop)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFFE6ECF5),
                                Color(0xFFDDE3EF),
                                Color(0xFFCED8EA),
                            )
                        )
                    ),
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LiquidGlassDialog(
                    backdrop = dialogBackdrop,
                    message = "Explore new tools that will let your apps flourish.",
                    dismissLabel = "Cancel",
                    confirmLabel = "Accept",
                    onDismiss = {},
                    onConfirm = {},
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LiquidGlassButton(
                        backdrop = dialogBackdrop,
                        onClick = {},
                        style = LiquidGlassStyle.Regular,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFF007AFF))
                            Spacer(Modifier.size(4.dp))
                            Text("Play", color = Color(0xFF007AFF), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    LiquidGlassButton(
                        backdrop = dialogBackdrop,
                        onClick = {},
                        style = LiquidGlassStyle.tinted(android.graphics.Color.rgb(0, 122, 255), 0.88f),
                    ) {
                        Text("Plant Seed", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
