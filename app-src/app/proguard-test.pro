# R8 rules for the androidTest APK ONLY (testBuildType = "release"), wired
# via testProguardFiles in app/build.gradle.kts. The test APK is never
# shipped, so size is irrelevant.
#
# Failure history (corrected 21 Nov 2026 ~11:30 IST after the local AGP 8.6.0
# reproduction audit; an earlier version of this header claimed R8 full mode
# ignores -dontshrink - that claim was WRONG and is retracted):
# - Run 44860110096: NoClassDefFoundError Landroidx/tracing/Trace; fixed via an
#   APP-side keep in proguard-rules.pro (carried in the app dex, resolved by
#   instrumentation classloader delegation; artifact-verified in 44870091237).
# - Run 44870091237 (HEAD 6e8717f, NO testProguardFiles present - AGP default,
#   which itself injects a universal test-APK keep): NoClassDefFoundError
#   Lkotlin/LazyKt; from androidx.test.platform.io.TestDirCalculator.
# - Run 44871557422 (HEAD c3217eb, this file carried -dontshrink -dontoptimize):
#   identical crash; the two runs' test APKs are MD5-identical.
#
# Settled mechanism (repro: merged config shows testProguardFiles IS consumed
# and AGP injects its own "-keep class * {*;}" for the test APK; seeds.txt
# contains junit/hamcrest but ZERO kotlin classes): AGP passes app-shared
# dependencies (kotlin-stdlib, kotlinx-coroutines, androidx.core) to the
# androidTest R8 task as LIBRARY inputs, never program inputs, so no rule in
# this file can retain them - the test APK resolves them from the app dex at
# runtime. The LazyKt fix therefore lives APP-side in proguard-rules.pro
# (-keep class kotlin.** / kotlinx.coroutines.**, commit b06a595).
#
# What this file still does: keeps every androidTest-only class (test code,
# junit, runner, hamcrest) intact for JUnit reflection and per-test result
# names, and stops R8 rewriting test-infra bytecode. This mirrors what AGP
# injects by default; stated explicitly so the intent survives AGP changes.
-keep class ** { *; }
-dontoptimize
