# ci-harness — host-shell verification for ../ci-instrument.sh

Local-only audit harness. It is never used by CI itself. It reproduces the
exact way reactivecircus/android-emulator-runner@v2 runs the workflow's
`script:` — the action's src/script-parser.ts splits the block into lines
and src/main.ts runs each as a separate `sh -c` — which is why the
workflow's script is a single line (`sh scripts/ci-instrument.sh`) and all
state lives in that checked-in file.

What it uses:
- mock `adb` (bin/adb): install/logcat/instrument behavior injected by env;
  instrumented output comes from fixtures/*.out
- REAL JDK keytool and REAL Android SDK apksigner (set JAVA_HOME /
  ANDROID_HOME in run-harness.sh) against the REAL unsigned CI artifacts
- fixtures: pass, per-test failure, missing class, crash (before and after
  a success marker), zero tests, instrument non-zero exit, missing APKs,
  failing install, missing SDK

Setup: download `app-release-unsigned.apk` and
`app-release-androidTest.apk` from a CI run's artifacts into
`pristine/` (not committed). Then: `./run-harness.sh` (bash).

Expected: 10/10 PASS. The pass case leaves both APKs re-signed with one
throwaway cert; verify with `apksigner verify --print-certs`.
