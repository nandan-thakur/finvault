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
# scope), but R8 strips the androidx.tracing classes from the shrunken test
# APK - nothing in test code references them - and AndroidJUnitRunner.onCreate
# then dies with NoClassDefFoundError androidx.tracing.Trace (run 44860110096,
# logcat FATAL). Keeping them here fixes the test APK; the shipped app is
# unaffected because androidx.test classes are not on the app classpath.
-keep class androidx.test.** { *; }
-keep class androidx.tracing.** { *; }
