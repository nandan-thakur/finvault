# R8 rules for the androidTest APK ONLY (testBuildType = "release"), wired
# via testProguardFiles in app/build.gradle.kts. The test APK is never
# shipped, so size is irrelevant; every dynamically-resolved runner and
# test-infrastructure class must survive.
#
# Failure history:
# - Run 44860110096: NoClassDefFoundError Landroidx/tracing/Trace; in
#   AndroidJUnitRunner.onCreate (fixed via proguard-rules.pro keep, carried
#   in the APP dex and resolved by classloader delegation; artifact-verified
#   in run 44870091237).
# - Runs 44870091237 AND 44871557422: NoClassDefFoundError Lkotlin/LazyKt;
#   (androidx.test.platform.io.TestDirCalculator). The first fix attempt
#   (-dontshrink -dontoptimize in this file) had NO effect: R8 full mode
#   (default since AGP 8) ignores those flags - run 44871557422's test APK
#   came out stripped at ~689KB with LazyKt still absent (dexdump-verified).
#
# What full mode DOES honor: -keep. The universal keep below is the
# full-mode-safe equivalent of "do not shrink the test APK": every class on
# the androidTest classpath stays, names intact (needed for JUnit reflection
# and per-test result names). All test-classpath references resolve
# (errorprone annotations arrive via guava), so no missing-class build
# errors are expected; the build job remains the check. NOT yet
# build-validated locally (full-app R8 OOMs the 2GB sandbox).
-keep class ** { *; }
-dontoptimize
