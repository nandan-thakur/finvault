# ProGuard/R8 rules for the release build.
# Room, SQLCipher, CameraX, ML Kit, the EMV reader and the autofill library
# ship their own consumer rules; the rules below cover what they do not.

# --- Google Drive backup (google-api-client + generated Drive models) ---
# Model fields are bound by reflection through @Key annotations.
-keep class com.google.api.services.drive.** { *; }
-keep class com.google.api.client.** { *; }
-keepclassmembers class * {
    @com.google.api.client.util.Key <fields>;
}
-dontwarn com.google.api.client.**
-dontwarn org.apache.http.**

# --- BouncyCastle (Argon2id backup passphrase KDF) ---
-dontwarn org.bouncycastle.**
-keep class org.bouncycastle.jcajce.provider.** { *; }

# --- slf4j: R8-reported missing class, the optional logger binder only
# (referenced from org.slf4j.LoggerFactory.bind in google-http-client/EMV).
# No binding is shipped and none is needed on Android; scoped to exactly
# the verified missing class rather than the whole namespace.
-dontwarn org.slf4j.impl.StaticLoggerBinder

# --- SQLCipher ---
-keep class net.sqlcipher.** { *; }
-dontwarn net.sqlcipher.**

# --- ML Kit text recognition (card scanning) ---
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# --- androidx.test runner (CI instrumentation runs against the minified release) ---
# androidx.test:runner:1.6.2 declares androidx.tracing:tracing:1.1.0 (compile
# scope). In the shrunken test APK (testBuildType = "release") the runner and
# androidx.test.platform.tracing.* survive, but the androidx.tracing library
# classes are stripped (definition-level dex scan of run 44860110096's actual
# test APK: only a dangling reference string remains), so
# AndroidJUnitRunner.onCreate dies with NoClassDefFoundError
# androidx.tracing.Trace on device. Keeping just the tracing library resolves
# the chain; the already-kept runner classes need no rule of their own. The
# shipped app is unaffected: androidx.tracing is only a test-runner
# dependency, not on the app classpath.
# VALIDATED at artifact level by run 44870091237: the class is defined in
# the app dex (dexdump scan of the run's actual APKs) and the runner cleared
# tracing resolution on device.
-keep class androidx.tracing.** { *; }
# The androidx.test internals reference these CLASS-retention annotations that
# may be absent from the androidTest R8 input; the real app classpath carries
# them via guava (google-api-client), this is a safety belt only.
-dontwarn com.google.errorprone.annotations.**

# --- kotlin-stdlib / coroutines for the instrumented test runtime (run 44871557422 crash) ---
# Root cause, settled by a local AGP 8.6.0 mini-reproduction (21 Nov 2026):
# for the androidTest R8 invocation AGP passes dependencies shared with the
# app (kotlin-stdlib, kotlinx-coroutines, androidx.core, ...) as LIBRARY
# inputs, not program inputs. The test APK is expected to resolve them from
# the app dex at runtime (the instrumentation classloader delegates to the
# app APK - the delegation path already proven by androidx.tracing in run
# 44870091237). Evidence from the repro's merged config
# (outputs/mapping/releaseAndroidTest/configuration.txt): the
# testProguardFiles -dontshrink WAS consumed, AGP even injects its own
# universal "-keep class * {*;}" for the test APK, and seeds.txt still
# contains ZERO kotlin classes while junit/hamcrest are fully seeded - keep
# rules cannot retain what was never an input. The CI crash on kotlin.LazyKt
# (referenced by androidx.test's Kotlin-compiled TestDirCalculator, unused by
# app code so stripped from the app dex by full-mode R8) follows exactly.
# Test-side keeps (0d5de62, ec29ce6) could never have fixed this.
# Fix validated end-to-end in the same repro: adding this keep to the APP
# rules puts kotlin.LazyKt (plus 996 other kotlin classes) into the app dex.
# kotlinx.coroutines is kept for the same reason: the androidTest sources
# import kotlinx.coroutines.runBlocking while app code only touches
# suspend/launch paths, so runBlocking would be stripped from the app dex
# the same way LazyKt was.
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
