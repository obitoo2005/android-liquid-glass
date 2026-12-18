package io.liquidglass.compose.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.liquidglass.compose.LiquidGlassBackdropState
import io.liquidglass.compose.LiquidGlassSurface
import io.liquidglass.core.LiquidGlassPhysics
import io.liquidglass.core.LiquidGlassStyle

/**
 * Pill or custom-shaped Liquid Glass action button with elastic spring press feedback.
 */
@Composable
fun LiquidGlassButton(
    backdrop: LiquidGlassBackdropState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: LiquidGlassStyle = LiquidGlassStyle.Regular,
    shape: Shape = CircleShape,
    content: @Composable () -> Unit,
) {
    LiquidGlassSurface(
        backdrop = backdrop,
        style = style,
        shape = shape,
        interactive = true,
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * Floating iOS 26-style Liquid Glass bottom tab bar with fluid spring-animated active pill
 * (matches Photos app reference `1000762576.jpg`).
 */
@Composable
fun LiquidGlassTabBar(
    backdrop: LiquidGlassBackdropState,
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: LiquidGlassStyle = LiquidGlassStyle.Regular,
    height: Dp = 56.dp,
    activeColor: Color = Color(0xFF007AFF),
) {
    LiquidGlassSurface(
        backdrop = backdrop,
        style = style,
        shape = CircleShape,
        modifier = modifier
            .height(height)
            .padding(horizontal = 4.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(4.dp),
        ) {
            val count = items.size.coerceAtLeast(1)
            val tabWidth = maxWidth / count
            val pillOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex.coerceIn(0, count - 1),
                animationSpec = spring(
                    dampingRatio = LiquidGlassPhysics.MORPH_DAMPING_RATIO,
                    stiffness = LiquidGlassPhysics.MORPH_STIFFNESS,
                ),
                label = "LiquidGlassTabPill",
            )

            // Active pill indicator gliding smoothly beneath the selected tab
            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f)),
            )

            Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                items.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) activeColor else Color.Black.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Slider featuring a Clear Liquid Glass capsule thumb refracting the colored track beneath it
 * (matches optical reference `1000762575.jpg`).
 */
@Composable
fun LiquidGlassSlider(
    backdrop: LiquidGlassBackdropState,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    trackBrush: Brush = Brush.horizontalGradient(
        listOf(Color(0xFF007AFF), Color(0xFFAF52DE), Color(0xFFFF2D55), Color(0xFFFFCC00), Color(0xFF34C759))
    ),
    thumbWidth: Dp = 44.dp,
    thumbHeight: Dp = 28.dp,
) {
    val clamped = value.coerceIn(0f, 1f)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(thumbHeight + 12.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val newValue = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onValueChange(newValue)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val travel = (maxWidth - thumbWidth).coerceAtLeast(0.dp)
        // Colored track behind glass thumb
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(trackBrush),
        )
        // Refracting clear glass capsule thumb riding over track
        LiquidGlassSurface(
            backdrop = backdrop,
            style = LiquidGlassStyle.Clear,
            shape = CircleShape,
            interactive = true,
            modifier = Modifier
                .offset(x = travel * clamped)
                .size(width = thumbWidth, height = thumbHeight),
        ) {}
    }
}

/**
 * Toggle switch with a Clear Liquid Glass capsule thumb refracting the active track color
 * (matches green toggle optical reference `1000762575.jpg`).
 */
@Composable
fun LiquidGlassToggle(
    backdrop: LiquidGlassBackdropState,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = Color(0xFF34C759),
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 28.dp else 2.dp,
        animationSpec = spring(
            dampingRatio = LiquidGlassPhysics.MORPH_DAMPING_RATIO,
            stiffness = LiquidGlassPhysics.MORPH_STIFFNESS,
        ),
        label = "LiquidGlassToggleThumb",
    )

    Box(
        modifier = modifier
            .size(width = 68.dp, height = 34.dp)
            .clip(CircleShape)
            .background(if (checked) activeColor else Color.Gray.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        LiquidGlassSurface(
            backdrop = backdrop,
            style = LiquidGlassStyle.Droplet,
            shape = CircleShape,
            interactive = true,
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(width = 38.dp, height = 30.dp),
        ) {}
    }
}

/**
 * Floating iOS 26-style Liquid Glass dialog sheet (matches `1000762574.jpg`).
 */
@Composable
fun LiquidGlassDialog(
    backdrop: LiquidGlassBackdropState,
    message: String,
    dismissLabel: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Int = android.graphics.Color.rgb(0, 122, 255),
) {
    LiquidGlassSurface(
        backdrop = backdrop,
        style = LiquidGlassStyle.Regular,
        shape = RoundedCornerShape(32.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
        ) {
            Text(
                text = message,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                color = Color(0xFF111114),
                fontWeight = FontWeight.Normal,
            )
            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LiquidGlassButton(
                    backdrop = backdrop,
                    onClick = onDismiss,
                    style = LiquidGlassStyle.Regular,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = dismissLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF111114),
                    )
                }
                LiquidGlassButton(
                    backdrop = backdrop,
                    onClick = onConfirm,
                    style = LiquidGlassStyle.tinted(accentColor, tintStrength = 0.88f),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = confirmLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
