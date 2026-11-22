# FinVault pending work

Updated 22 November 2026. Main remains v0.3.8 / versionCode11. Feature-branch
candidates require phone acceptance before main merge or final publication.

## Current follow-up candidate, v0.3.10 / versionCode13

- Full manual run45005226565 passed on exact app source
  748482361cf4a4bf35b3e43af027f4d69072c63b, branch feat/import-safety-followup.
  Actual artifacts independently passed284 release JVM cases with zero failures,
  errors or skips,53 required PNGs and28 exact Android runtime completions.
  Nine verifier fixtures and ten shell-wrapper fixtures also passed locally.
- Signed private test candidate has been uploaded and downloaded back with the
  same SHA-256. Package app.finman, code13 and the existing release certificate
  are verified. The delivered0.3.9 asset is unchanged. The old shared draft has
  an earlier version title; select the exact0.3.10 APK filename, not an old asset.
- Four of seven approved manual Actions runs are consumed. Three remain. The
  additional two were approved22 November14:33. Use only when required, after
  local checks. No automatic CI, merge, release publication or audience change.
- Test signed in-place upgrade without uninstalling or clearing app data, then
  actual Chrome/native-app/IME fill/save/refill, document add/repair/import,
  real backup/restore, and vivo widget add/configure/resize on the phone.
- Settings > Home-screen widgets remains the customization route. Preserve the
  intentional unlocked-session no-repeat-auth behavior and merchant autofill.

## Preserved earlier candidate

The delivered v0.3.9/code12 asset remains frozen on source
7dbb7add463fc84c33bcae95c85987e9c29725dd. Its run44995387685 passed154 JVM cases,
44 required PNGs and16 exact Android runtime cases. No device acceptance has been
recorded. Do not overwrite its asset with the follow-up build.

## Remaining product/research work

- Phone/OEM acceptance and main merge are separate from emulator validation.
- Historical unreferenced encrypted files and recovery copies are retained.
  Choosing a retention/deletion policy requires a user decision before any
  destructive cleanup. No such decision is needed merely to keep them.
- Consider independently verified package/site association beyond explicit local
  autofill consent. Package/title matching is still only a suggestion heuristic.
- Measure R8 keep-rule and list performance before changing behavior.
- Reproduce pinned-list staleness before changing reactive state.
- Optional Drive OAuth setup and real SAF folder/scheduled-backup phone checks.
- Public distribution / Play Store remains undecided. Keep this repository and
  candidate drafts private. Preserve FMB1 support.
