# R8 rules for the androidTest APK ONLY (testBuildType = "release"), wired
# via testProguardFiles in app/build.gradle.kts. The test APK is never
# shipped, so size is irrelevant; every dynamically-resolved runner and
# test-infrastructure class must survive.
#
# Failure history that motivates -dontshrink over targeted keeps:
# - Run 44860110096: NoClassDefFoundError Landroidx/tracing/Trace; in
#   AndroidJUnitRunner.onCreate (fixed via proguard-rules.pro keep, carried
#   in the APP dex and resolved by classloader delegation - confirmed at
#   artifact level in run 44870091237's APKs).
# - Run 44870091237: one step further, NoClassDefFoundError Lkotlin/LazyKt;
#   from androidx.test.platform.io.TestDirCalculator - the same class of
#   failure one class later. Targeted keeps = one CI run per missing class.
#
# -dontshrink keeps every class on the androidTest classpath; -dontoptimize
# keeps R8 from rewriting test-infra bytecode. All test-classpath references
# resolve (errorprone annotations arrive via guava), so no missing-class
# build errors are expected; the build job is the check.
-dontshrink
-dontoptimize
