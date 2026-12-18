package io.liquidglass.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import io.liquidglass.core.LiquidGlassStyle

/**
 * Reusable Liquid Glass container composable suitable for cards, panels, dialogs, toolbars,
 * floating action buttons, navigation pills, or arbitrary nested UI hierarchies.
 */
@Composable
fun LiquidGlassSurface(
    backdrop: LiquidGlassBackdropState,
    modifier: Modifier = Modifier,
    style: LiquidGlassStyle = LiquidGlassStyle.Regular,
    shape: Shape = RoundedCornerShape(24.dp),
    interactive: Boolean = false,
    isDarkTheme: Boolean? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.liquidGlass(
            backdrop = backdrop,
            style = style,
            shape = shape,
            interactive = interactive,
            isDarkTheme = isDarkTheme,
        ),
        contentAlignment = contentAlignment,
        content = content,
    )
}
