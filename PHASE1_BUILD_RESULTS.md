# Phase 1 build and test results — 2026-11-28

## Verified RC4 baseline

- Imported commit: `995dcb0e1ca988426a82f57bc187e657af37a596`, matching original Extended HEAD.
- Pinned upstream: `f4904cb5e3b322178e3815683e221f3ab9354d2e`.
- Untouched target workflow [46190660061](https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46190660061)
  failed before compilation because target signing secrets were absent.
- Rebuild with explicit development signing:
  [46190901509](https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46190901509), **passed**.
- Native compile/APK/audit step: **950 seconds**. RC4 manifest and all 14 native hashes:
  [baseline/rc4.json](baseline/rc4.json).
- Independently installed the official v17.1 RC4 APK on the emulator; setup opened.

## Standalone build

- Package `org.ncaanext.android`; version `0.1.0-phase1`, versionCode `1`.
- Development signed; not a production release. The original app's signing key is not used.
- First passing CI build:
  [46194998139](https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46194998139), commit `e2dfb93c9a8626ff1575b4e4bef91441cb7a7f7f`.
- Build/APK/audit step: **318 seconds** using verified RC4 native binaries.
- All **14 native libraries** match the clean RC4 baseline exactly. Settings declaration
  audit, APK signature verification and **201,627 DEX invocation** checks passed.
- Source comparison found **zero differences across 9,043 native source/input files**
  between the RC4 source and standalone overlay replay.
- Launcher theme revision: CI
  [46198055982](https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46198055982), commit `2ca600a`.
  This candidate passed its audits, but an in-place install test exposed changing
  default debug signers. It is an internal test artifact, not the deliverable.
- Corrected signing explicitly in `7db4edf`: release signing now reads the cached
  keystore through `armsx2_keystore.properties`. Final results are appended below.

## Local build and tests

- Windows build uses the pinned Gradle wrapper, JDK 21 toolchain and Android SDK 37.
- First frontend build: **8m08s**, including initial dependency/platform setup.
- Final incremental rebuild: **1m31s**, 35 tasks executed, 42 up-to-date.
- **50 JVM tests passed**, zero failures/errors/skips: 5 new installation/storage tests,
  44 inherited texture/catalog/installer/state tests and the inherited example test.
- Python audit suite: 11 passed locally, 2 skipped for missing host C++ compiler.
  CI executes the host C++ and native source verifiers.
- Initial launcher iterations hit the controller-modal guard and an unavailable
  release-unit-test task. Both were corrected; the guard remains enabled and the
  tests run on `testGithubDebugUnitTest`.

## Emulator evidence

Disposable API 36 Google Play x86_64 image, advertising ARM64 translation; this
is not a physical Android device. UI-tree snapshots, screenshots, build logs and
test XML/JSON are kept under ignored `artifacts/` in the local checkout.

Observed on the passing CI APK:

- Independent install alongside `com.armsx2.ncaanext`; both packages remain installed.
- NCAA NEXT launcher, scrollable setup and disabled Play before required selections.
- Cancelled ISO picker returns without changing the selection.
- Imported the ROM0 BIOS from the user-provided ZIP; native BIOS validation succeeded.
- Invalid BIOS rejected; previous valid BIOS selection retained.
- Invalid ISO rejected with a title/serial error.
- Android all-files settings, folder picker and adoption confirmation work.
- Cancelling adoption leaves the data-root selection unset.
- Accepting adoption retains the shared-storage path and BIOS across force-stop/relaunch.
- Custom-texture sentinel hash unchanged after cancellation/adoption/relaunch:
  `0a9cd4cd09f4cc2a4f970148ba7f21508a006ad1c9b844593860ef9c0cb2a404`.
- In incomplete setup, the app's external-files tree contains logs only; no secondary
  memory-card/texture/state installation appeared there.
- Revoking all-files access and relaunching retains the selection and leaves launch disabled.
  This is an incomplete-setup access check, not a full-game storage-removal test.
- No crash-buffer entries during the observed flows.

The supplied BIOS ZIP and original ISO were not committed, bundled or modified.
Only a small extracted BIOS test copy was placed in ignored QA artifacts and the
disposable emulator. BIOS ZIP extraction is currently a user/developer preparation
step; the app selects an extracted BIOS image.

## Outstanding device acceptance

No patched NEXT 27 v17.1 ISO was supplied. Direct-launch code delegates to the
existing VM lifecycle with `SLUS-21214` per-game identity, but an end-to-end NEXT
game boot has **not** been tested in this task. Native engine compatibility is
inherited from RC4; this is not new v17.1 gameplay evidence.

Physical ARM64 gameplay, Close/Reset/relaunch, saves and save states, actual SD-card
removal/reinsertion, controllers/touch input and GPU-driver performance remain
pending. The current workflow packages a 4 KB core; 16 KB device compatibility is
not established. See [PHASE1_TEST_PLAN.md](PHASE1_TEST_PLAN.md).

## Signing lifecycle

Early internal candidates used Gradle's implicit debug keystore, whose location
differed from the explicitly cached file. Android correctly rejected an update
when those certificates differed; no existing app data was replaced. The workflow
now binds the release signer explicitly. Initial incompatible QA packages were
installed only in the disposable emulator and are not the deliverable.

The development keystore remains an Actions cache asset. Production distribution
requires durable encrypted signing material and a backup; cache retention alone
is not a production signing lifecycle. No original emulator production key was
read or copied.

## Final deliverable

- CI [46199109492](https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46199109492): **passed**.
- APK source commit: `7db4edfff733ab2f259310ef6331233d6a4d1be0`.
- Artifact: `NCAA-NEXT-Android-0.1.0-phase1.apk`, 49,117,705 bytes.
- SHA-256: `74ef0e1d3a9dd2ae5c039b03f0e502c60ff72a7c2bae3d108fa11c99e2be47d4`.
- Signing certificate: CN=NCAA NEXT Development, SHA-256
  `5ebc083bc7172d222baed10a4ad5d53d89bcbcab07ddefc739cb77c863aa4fd2`.
- Build/APK/audit step: **406 seconds**. All 14 native libraries still match
  verified RC4; **201,699 DEX invocation checks passed**.
- Independently verified downloaded APK signature, ZIP alignment, metadata,
  native hashes and DEX structure on Windows.
- Installed final APK in the disposable emulator. Reinstalled with `adb install -r`:
  **success**, selected shared data root remained intact.
- Final portrait and landscape screens inspected; status-bar contrast fixed,
  setup controls reachable by scrolling, no crash-buffer entries. Sentinel
  texture hash remains unchanged.
- Local deliverable, checksum, signature/audit reports, screenshots and JVM-test
  summary are under ignored `out/`. No APK or game/BIOS data is committed.

The final documentation commit records these results without changing application
source. This remains a development APK; physical NEXT gameplay acceptance and
production signing remain outstanding.
