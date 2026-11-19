package app.finman.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold and warm startup to the lock screen. The vault starts locked by
 * design, so this measures everything up to the first interactive frame:
 * process start, theme, DB-open deferral, Compose first composition.
 *
 * Scrolling and navigation benchmarks need an unlocked vault with seeded
 * data, which is a deliberate later step (the app locks by design and a
 * benchmark-only unlock path must not weaken the shipped security model).
 * Real scrolling numbers come from JankStats on-device in the meantime.
 *
 * Run on a physical device from app-src:
 *   ./gradlew :benchmark:connectedCheck
 * Results land in benchmark/build/outputs/connected_android_test_additional_output/.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun startupCold() = startup(StartupMode.COLD)

    @Test
    fun startupWarm() = startup(StartupMode.WARM)

    private fun startup(mode: StartupMode) = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = mode,
        iterations = 5,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
        // The lock screen is the first screen; wait until it is drawn.
        device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE).depth(0)), 5_000)
    }

    private companion object {
        const val TARGET_PACKAGE = "app.finman"
    }
}
