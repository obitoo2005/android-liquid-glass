package io.liquidglass.sample.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

/**
 * Showcases Liquid Glass over live animated gradients, high-contrast photo-tile scrolling grids,
 * and dark Control Center-style panels (Reference `1000762573.jpg`).
 */
@Composable
fun DemoGalleryScreen(isDark: Boolean) {
    val backdrop = rememberLiquidGlassBackdrop()
    val transition = rememberInfiniteTransition(label = "AnimatedBackdrop")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(
            animation = tween(7000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "GradientShift",
    )

    val tilePalette = listOf(
        Color(0xFF0A84FF), Color(0xFFFF375F), Color(0xFF30D158),
        Color(0xFFFF9F0A), Color(0xFFBF5AF2), Color(0xFF64D2FF),
        Color(0xFFFFD60A), Color(0xFF5E5CE6), Color(0xFFFF6482),
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Live scrolling & animated backdrop recorded every frame
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdrop(backdrop)
                .background(
                    Brush.linearGradient(
                        colors = if (isDark) {
                            listOf(Color(0xFF0B2E59), Color(0xFF1F163E), Color(0xFF0C3B4E))
                        } else {
                            listOf(Color(0xFFFF8A80), Color(0xFFFFD180), Color(0xFF80D8FF))
                        },
                        start = Offset(shift, 0f),
                        end = Offset(0f, 1200f - shift),
                    )
                ),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 56.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(36) { index ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .background(
                                color = tilePalette[index % tilePalette.size].copy(alpha = 0.85f),
                                shape = RoundedCornerShape(16.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "#${index + 1}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                    }
                }
            }
        }

        // Floating Control Center-style Liquid Glass cluster hovering above live scrolling content
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LiquidGlassSurface(
                    backdrop = backdrop,
                    style = LiquidGlassStyle.RegularDark,
                    shape = RoundedCornerShape(28.dp),
                    interactive = true,
                    modifier = Modifier
                        .weight(1f)
                        .height(128.dp),
                ) {
                    Text("Connectivity", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                LiquidGlassSurface(
                    backdrop = backdrop,
                    style = LiquidGlassStyle.RegularDark,
                    shape = RoundedCornerShape(28.dp),
                    interactive = true,
                    modifier = Modifier
                        .weight(1f)
                        .height(128.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Backseat Driver", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Kane Brown", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                listOf("Lock", "Bell", "Calc", "Cam").forEach { label ->
                    LiquidGlassSurface(
                        backdrop = backdrop,
                        style = LiquidGlassStyle.Clear.copy(isDark = true),
                        shape = CircleShape,
                        interactive = true,
                        modifier = Modifier.size(62.dp),
                    ) {
                        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
