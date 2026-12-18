package io.liquidglass.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.liquidglass.compose.components.LiquidGlassTabBar
import io.liquidglass.compose.liquidGlassBackdrop
import io.liquidglass.compose.rememberLiquidGlassBackdrop
import io.liquidglass.core.LiquidGlassStyle
import io.liquidglass.sample.ui.AppleReferenceValidationScreen
import io.liquidglass.sample.ui.DemoGalleryScreen
import io.liquidglass.sample.ui.DiagnosticsScreen
import io.liquidglass.sample.ui.PlaygroundScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            var isDark by remember { mutableStateOf(false) }
            var selectedTab by remember { mutableIntStateOf(0) }
            val backdrop = rememberLiquidGlassBackdrop()

            MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Shared live backdrop recorded on the GPU for the floating tab bar
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .liquidGlassBackdrop(backdrop)
                    ) {
                        when (selectedTab) {
                            0 -> AppleReferenceValidationScreen(
                                isDark = isDark,
                                onToggleTheme = { isDark = !isDark },
                            )
                            1 -> DemoGalleryScreen(isDark = isDark)
                            2 -> PlaygroundScreen(isDark = isDark)
                            3 -> DiagnosticsScreen(isDark = isDark)
                        }
                    }

                    LiquidGlassTabBar(
                        backdrop = backdrop,
                        items = listOf("Reference", "Gallery", "Play", "Diag"),
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                        style = if (isDark) LiquidGlassStyle.RegularDark else LiquidGlassStyle.Regular,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}
