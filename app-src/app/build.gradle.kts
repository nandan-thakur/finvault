import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("io.github.takahirom.roborazzi")
}

android {
    namespace = "app.finman"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.finman"
        minSdk = 29
        targetSdk = 34
        versionCode = 9
        versionName = "0.3.6"
        // Instrumented tests run against the minified release build, so R8
        // keep-rule gaps in crypto/DB paths fail on CI's emulator instead
        // of in a user's vault.
        testBuildType = "release"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Fixed debug keystore (base64, committed as text): every CI build signs
    // with the same cert, so updates install cleanly and the SHA-1 is stable
    // for the Google Cloud OAuth client (Drive backup).
    // SHA-1: 25:35:1C:3A:52:08:9E:30:74:8F:8E:8C:38:C6:0B:75:F3:5A:A7:6D
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            // R8 + resource shrinking on. Keep rules for libraries that use
            // reflection live in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // androidTest APK is never shipped: no shrinking/optimization
            // there at all (see proguard-test.pro for the failure history).
            testProguardFiles("proguard-test.pro")
            // Release signing: dedicated release keystore committed
            // ENCRYPTED (PKCS12, AES-256); passwords come ONLY from the
            // environment, never from the repo. Without
            // FINVAULT_KEYSTORE_PASSWORD set (e.g. CI), release builds
            // stay unsigned and are signed locally after verification.
            val releasePw = providers.environmentVariable("FINVAULT_KEYSTORE_PASSWORD").orNull
            if (releasePw != null) {
                signingConfig = signingConfigs.maybeCreate("release").apply {
                    storeFile = rootProject.file("../keystore/finvault-release.p12")
                    storePassword = releasePw
                    keyAlias = "finvault-release"
                    keyPassword = providers.environmentVariable("FINVAULT_KEY_PASSWORD").orNull ?: releasePw
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/*.SF",
                "META-INF/*.DSA",
                "META-INF/*.RSA",
                // Multi-release jar versioned entries: Android dexes the base
                // classes; versioned copies only cause duplicate-path conflicts.
                "META-INF/versions/**",
            )
        }
    }
}

dependencies {
    // Shared design language (Step 2 extraction: theme, motion, FinDesign
    // components, Inter fonts). Values are unchanged from the in-app copies.
    implementation(project(":designsystem"))

    val composeBom = platform("androidx.compose:compose-bom:2024.10.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Shimmer skeleton loading (shared design language, DESIGN_LANGUAGE.md
    // §3): pinned to 1.3.2, the release based on Compose 1.7.3 matching
    // BOM 2024.10.00. Do not bump to 1.3.3+ / 1.4.x / 1.5.x without a BOM
    // upgrade — each shimmer release is tied to a Compose version.
    implementation("com.valentinilk.shimmer:compose-shimmer:1.3.2")

    // Encrypted database: Room over SQLCipher
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("androidx.sqlite:sqlite-ktx:2.4.0")
    implementation("net.zetetic:android-database-sqlcipher:4.5.4")
    ksp("androidx.room:room-compiler:2.6.1")

    // Biometric unlock
    implementation("androidx.biometric:biometric:1.1.0")

    // Inline autofill (keyboard-strip suggestions): InlineSuggestionUi /
    // UiVersions. NOTE: there is no stable 1.2.0 of this artifact — the
    // 1.2 line stopped at 1.2.0-beta01, so 1.3.0 is the current stable.
    // No new packaging excludes needed: the AAR's only META-INF file is
    // META-INF/androidx/autofill/autofill/LICENSE.txt, a path unique to
    // this artifact, so it cannot collide with another jar.
    implementation("androidx.autofill:autofill:1.3.0")

    // Camera card scan: CameraX + on-device ML Kit text recognition (Play Services)
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")

    // NFC card reading: battle-tested open-source EMV contactless reader
    // (devnied/EMV-NFC-Paycard-Enrollment, Apache 2.0). Pure Java, no Context needed.
    implementation("com.github.devnied.emvnfccard:library:3.2.0")

    // Encrypted Drive backup: Google Sign-In + Drive API + Argon2id (BouncyCastle)
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("com.google.apis:google-api-services-drive:v3-rev20260916-2.0.0") {
        exclude(group = "org.apache.httpcomponents")
    }
    implementation("com.google.api-client:google-api-client-android:2.9.1") {
        exclude(group = "org.apache.httpcomponents")
    }
    implementation("com.google.http-client:google-http-client-android:2.2.0") {
        exclude(group = "org.apache.httpcomponents")
    }
    implementation("com.google.http-client:google-http-client-gson:2.2.0") {
        exclude(group = "org.apache.httpcomponents")
    }
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")

    // JankStats: per-frame jank logging for the jitter investigation
    // (redesign plan Phase 0). Logs to logcat only; nothing leaves the device.
    implementation("androidx.metrics:metrics-performance:1.0.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // JVM screenshot tests (Roborazzi/Robolectric): render real composables
    // to PNGs on the JVM, no emulator, no biometric path. The compose host
    // activity is registered in the SHADOW PackageManager inside the test
    // class (see SettingsScreenshotTest), so nothing test-only enters any
    // shipped manifest - ui-test-manifest stays debug-only.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.43.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.43.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")

    // On-device runtime regression tests (CoreRuntimeTest), run by CI's
    // emulator job against the minified release build.
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

// ---- Fixed debug keystore (see comment above) ----
val finmanDebugKeystoreBase64 = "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"

tasks.register("ensureDebugKeystore") {
    val ks = file("debug.keystore")
    outputs.file(ks)
    doLast {
        if (!ks.exists()) {
            ks.writeBytes(Base64.getMimeDecoder().decode(finmanDebugKeystoreBase64))
        }
    }
}
tasks.named("preBuild") { dependsOn("ensureDebugKeystore") }

// Screenshot record mode is set EXPLICITLY on the forked test JVM when CI
// asks for it (-Pfinvault.recordScreenshots=true), never implied by task
// graph wiring alone: that indirection is what produced green CI runs
// with zero recorded PNGs (captureRoboImage is a no-op outside record
// mode). The tests assert this property is set before capturing.
tasks.withType<Test>().configureEach {
    if (providers.gradleProperty("finvault.recordScreenshots").orNull == "true") {
        systemProperty("roborazzi.test.record", "true")
    }
}

// Bounded serial JVM validation for small local build hosts.
tasks.withType<Test>().configureEach {
    if (providers.gradleProperty("finvault.boundedTests").orNull == "true") {
        maxHeapSize = "448m"
        maxParallelForks = 1
        forkEvery = 1
        jvmArgs("-XX:MaxMetaspaceSize=192m", "-XX:ActiveProcessorCount=2")
    }
}
