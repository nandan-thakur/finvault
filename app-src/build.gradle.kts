// Top-level build file for the FinMan project.
plugins {
    // 8.6.0: minimum AGP for androidx.metrics:metrics-performance:1.0.0
    // (JankStats). Staged toolchain upgrades continue separately.
    id("com.android.application") version "8.6.0" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.25" apply false
    id("io.github.takahirom.roborazzi") version "1.43.1" apply false
}
