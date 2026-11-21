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
