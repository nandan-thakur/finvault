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

# Preserve boot/package-install evidence before clearing the live capture.
adb logcat -d > "$GITHUB_WORKSPACE/emulator-startup-logcat.txt"
adb logcat -c
(adb logcat -v threadtime > "$GITHUB_WORKSPACE/logcat.txt" 2>&1 &)

# A launcher ANR covered every UI assertion in run44992915835. Settle boot
# broadcasts, use the locally inspected360x800dp viewport, and put Settings
# in front before stopping ONLY the unused emulator launcher. Never suppress
# FinVault ANRs, skip UI assertions, or restart instrumentation automatically.
timeout 45 adb shell am wait-for-broadcast-idle
adb shell wm size 720x1600
adb shell wm density 320
timeout 45 adb shell am start -W -a android.settings.SETTINGS
adb shell am force-stop com.android.launcher3
adb shell input keyevent KEYCODE_WAKEUP
timeout 45 adb shell am wait-for-broadcast-idle

code=0
timeout 300 adb shell am instrument -w -r \
  app.finman.test/androidx.test.runner.AndroidJUnitRunner \
  > instrument.out 2>&1 || code=$?
cat instrument.out
# Synthetic emulator-only visual evidence if a UI assertion fails.
adb pull /sdcard/Android/data/app.finman/files/widget-diagnostics "$GITHUB_WORKSPACE/widget-diagnostics" || true
pkill -f "adb logcat" || true
if [ "$code" -ne 0 ]; then exit "$code"; fi

# Verify exact completed test identities, not class-name substrings.
python3 scripts/ci-verify.py instrument instrument.out
