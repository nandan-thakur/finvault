#!/bin/sh
# FinVault CI emulator instrumentation script (POSIX sh - the runner uses
# dash, and reactivecircus/android-emulator-runner executes multi-line
# `script:` blocks LINE BY LINE in separate shells, so this file is invoked
# as a single line and owns its own state).
#
# Flow: re-sign the unsigned CI APKs with a throwaway job-local key
# (instrumentation requires app + test signatures to match; the real
# release key never enters CI), install, run the instrumented suite, and
# enforce fail-closed evidence gates.
set -eu

SDK="${ANDROID_HOME:-/usr/local/lib/android/sdk}"

ls -la apk/
APP_APK=$(ls apk/app-release*.apk | grep -iv androidtest | head -1)
TEST_APK=$(ls apk/*androidTest*.apk | head -1)
echo "app APK: $APP_APK"
echo "test APK: $TEST_APK"
if [ -z "$APP_APK" ] || [ -z "$TEST_APK" ]; then
  echo "::error::expected APKs not found in apk/"
  exit 1
fi

APKSIGNER=$(ls "$SDK"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)
if [ -z "$APKSIGNER" ] || [ ! -x "$APKSIGNER" ]; then
  echo "::error::apksigner not found or not executable under $SDK/build-tools"
  exit 1
fi
echo "apksigner: $APKSIGNER"
keytool -genkeypair -keystore ci-test.keystore -storepass android \
  -keypass android -alias ci -keyalg RSA -keysize 2048 -validity 1 \
  -dname "CN=CI"
"$APKSIGNER" sign --ks ci-test.keystore --ks-pass pass:android \
  --key-pass pass:android --ks-key-alias ci "$APP_APK"
"$APKSIGNER" sign --ks ci-test.keystore --ks-pass pass:android \
  --key-pass pass:android --ks-key-alias ci "$TEST_APK"

timeout 120 adb install -r "$APP_APK"
timeout 120 adb install -r "$TEST_APK"

adb logcat -c
(adb logcat -v threadtime > "$GITHUB_WORKSPACE/logcat.txt" 2>&1 &)

code=0
timeout 300 adb shell am instrument -w -r \
  app.finman.test/androidx.test.runner.AndroidJUnitRunner \
  > instrument.out 2>&1 || code=$?
cat instrument.out
# Synthetic emulator-only visual evidence if a UI assertion fails.
adb pull /sdcard/Android/data/app.finman/files/widget-diagnostics "$GITHUB_WORKSPACE/widget-diagnostics" || true
pkill -f "adb logcat" || true
if [ "$code" -ne 0 ]; then exit "$code"; fi

# Success must be proven, not assumed. Raw (-r) output ends with
# INSTRUMENTATION_CODE: -1 on overall success; some runner versions also
# stream an "OK (n tests)" summary - accept either marker. Both
# instrumented classes must be NAMED (a nonzero aggregate could hide a
# silently absent class), and no per-test failure/error code may appear.
if ! grep -qE 'OK \([1-9][0-9]* tests?\)|INSTRUMENTATION_CODE: -1' instrument.out; then
  echo "::error::no instrumentation success marker in output"
  exit 1
fi
if ! grep -q 'CoreRuntimeTest' instrument.out; then
  echo "::error::CoreRuntimeTest did not execute (named evidence absent)"
  exit 1
fi
if ! grep -q 'PortableBackupInstrumentedTest' instrument.out; then
  echo "::error::PortableBackupInstrumentedTest did not execute (named evidence absent)"
  exit 1
fi
for cls in RestoreSchemaInstrumentedTest WidgetRoutingInstrumentedTest; do
  if ! grep -q "$cls" instrument.out; then
    echo "::error::$cls did not execute"
    exit 1
  fi
done
if grep -qE 'INSTRUMENTATION_STATUS_CODE: -[0-9]' instrument.out; then
  echo "::error::failing/errored instrumented test present"
  exit 1
fi
# A mid-run process crash can still end with a benign-looking stream; the
# raw output's shortMsg/"Process crashed" lines are the only reliable tell.
if grep -qE 'Process crashed|shortMsg=' instrument.out; then
  echo "::error::instrumentation reported a process crash or shortMsg"
  exit 1
fi
echo "instrumentation gates passed"
