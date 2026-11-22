#!/bin/bash
# Host-shell harness for scripts/ci-instrument.sh. Simulates the
# reactivecircus/android-emulator-runner invocation exactly: one line,
# executed as sh -c from the workspace root, with mock adb on PATH and the
# real JDK keytool + real Android SDK apksigner.
H="$(cd "$(dirname "$0")" && pwd)"
cd "$H"
W=$H/work
PASS=0; FAIL=0
JDK=${JAVA_HOME:-$HOME/jdk17}
SDK=${ANDROID_HOME:-$HOME/android-sdk}

mkdir -p "$W/scripts" "$H/pristine"
cp "$H/../ci-instrument.sh" "$W/scripts/ci-instrument.sh"
cp "$H/../ci-verify.py" "$H/../validation-contract.json" "$W/scripts/"

reset_work() {
  rm -f "$W"/ci-test.keystore "$W"/instrument.out "$W"/logcat.txt "$W"/adb-calls.log
  rm -rf "$W/apk"; mkdir -p "$W/apk"
  [ "$1" != "noapk" ] && cp "$H"/pristine/*.apk "$W/apk/"
}

run_case() { # name expected_code expected_substring [env...]
  local name="$1" want_code="$2" want_re="$3"; shift 3
  reset_work "${RESET_MODE:-apk}"
  local out rc
  out=$(cd "$W" && env "$@" \
        PATH="$H/bin:$JDK/bin:/usr/local/bin:/usr/bin:/bin" \
        JAVA_HOME="$JDK" \
        GITHUB_WORKSPACE="$W" \
        sh -c 'sh scripts/ci-instrument.sh' 2>&1)
  rc=$?
  local ok=1
  [ "$rc" = "$want_code" ] || { echo "FAIL[$name]: exit $rc, wanted $want_code"; ok=0; }
  if [ -n "$want_re" ]; then
    echo "$out" | grep -q "$want_re" || { echo "FAIL[$name]: output missing /$want_re/"; ok=0; }
  fi
  if [ "$ok" = 1 ]; then echo "PASS[$name] (exit $rc)"; PASS=$((PASS+1)); else
    echo "$out" | tail -8; FAIL=$((FAIL+1)); fi
}

export ANDROID_HOME="$SDK"
RESET_MODE=apk   run_case pass 0 "instrumentation gates passed" MOCK_INSTRUMENT_OUT=$H/fixtures/pass.out
RESET_MODE=apk   run_case fail-status 1 "failing, skipped or errored instrumented test" MOCK_INSTRUMENT_OUT=$H/fixtures/fail-status.out
RESET_MODE=apk   run_case missing-class 1 "instrumented names/count mismatch" MOCK_INSTRUMENT_OUT=$H/fixtures/missing-class.out
RESET_MODE=apk   run_case crash 1 "process crash or shortMsg" MOCK_INSTRUMENT_OUT=$H/fixtures/crash.out
RESET_MODE=apk   run_case zero-tests 1 "unnamed test completion" MOCK_INSTRUMENT_OUT=$H/fixtures/zero-tests.out
RESET_MODE=apk   run_case instrument-exit 1 "." MOCK_INSTRUMENT_OUT=$H/fixtures/pass.out MOCK_INSTRUMENT_CODE=1
RESET_MODE=noapk run_case missing-apks 1 "expected APKs not found" MOCK_INSTRUMENT_OUT=$H/fixtures/pass.out
RESET_MODE=apk   run_case install-fail 1 "injected install failure" MOCK_INSTRUMENT_OUT=$H/fixtures/pass.out MOCK_ADB_INSTALL_FAIL=1
RESET_MODE=apk   run_case no-sdk-env 1 "apksigner not found" MOCK_INSTRUMENT_OUT=$H/fixtures/pass.out ANDROID_HOME=

RESET_MODE=apk   run_case crash-after-marker 1 "process crash or shortMsg" MOCK_INSTRUMENT_OUT=$H/fixtures/crash-after-marker.out

echo "== $PASS passed, $FAIL failed =="
[ "$FAIL" = 0 ]
