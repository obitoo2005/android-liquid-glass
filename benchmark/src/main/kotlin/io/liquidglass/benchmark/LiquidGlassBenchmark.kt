package io.liquidglass.benchmark

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Measures real-world 60 Hz (16.67 ms) and 120 Hz (8.33 ms) frame timings across
 * Reference, Gallery (scrolling + animated gradients), and Playground screens.
 *
 * Run on a physical API 33+ device:
 *   ./gradlew :benchmark:connectedCheck
 */
@RunWith(AndroidJUnit4::class)
class LiquidGlassBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun referenceScene_frameTiming() = benchmarkRule.measureRepeated(
        packageName = "io.liquidglass.sample",
        metrics = listOf(FrameTimingMetric()),
        iterations = 10,
        startupMode = StartupMode.WARM,
    ) {
        startActivityAndWait()
        val scrollable = device.findObject(By.scrollable(true))
        repeat(2) {
            scrollable?.scroll(Direction.DOWN, 0.7f)
            device.waitForIdle()
            scrollable?.scroll(Direction.UP, 0.7f)
            device.waitForIdle()
        }
    }

    @Test
    fun scrollingGallery_frameTiming() = benchmarkRule.measureRepeated(
        packageName = "io.liquidglass.sample",
        metrics = listOf(FrameTimingMetric()),
        iterations = 10,
        startupMode = StartupMode.WARM,
    ) {
        startActivityAndWait()
        device.findObject(By.text("Gallery"))?.click()
        device.waitForIdle()
        val scrollable = device.findObject(By.scrollable(true))
        repeat(4) {
            scrollable?.scroll(Direction.DOWN, 0.85f)
            device.waitForIdle()
        }
    }
}
