# Phase 3 creation and Phase 4 guided setup — 0.3.0-phase3

**Superseded:** physical-device feedback found a BIOS fallback in generated images.
The 0.3.0 writer's padded directory-length metadata causes incompatible CD/DVD
classification in RC4's image reader, and its created-file URI needs conversion at
the native launch boundary. Use 0.3.1 and rebuild old generated images. The file/hash
checks below were real, but were insufficient to establish boot compatibility.
See ISO_BOOT_FIX.md for the correction and current validation results.

November 28, 2026. Development APK, package `org.ncaanext.android`, versionCode 4.

## Implemented behavior

- Android-native file-based ISO reconstruction from a supported unmodified NCAA
  Football 06 USA ISO plus the exact official v17.1 installer ZIP. No binary diff,
  Windows tool, ISO/BIOS bundle, or emulator-core modification.
- Original/ZIP stay in place. Logical file identities/hashes allow different ISO
  file locations. Only 19 official payload files are staged; retained original files
  stream directly from input extents. Estimated additional space is about 6.5 GiB.
- New UUID build folder, partial output, whole-installer and per-file hashes,
  full output verification, cancellation, owned staging cleanup and explicit
  interrupted-build discard. No existing ISO/save/settings file is replaced.
- Resumable six-step import/create wizard, selected-root installation detection,
  existing adoption consent, BIOS and optional texture steps; full emulator controls
  remain available. Created output becomes selected only on explicit user action.
- Separate user-triggered application/game/texture availability checks and pinned
  compatibility information. Checks install nothing and change no settings.
- Manual performance settings; no unsupported SoC recommendations were invented.

## Full original/release fixture results

The supplied original image and BIOS ZIP were never opened for writing. The official
installer asset was downloaded to ignored local artifacts, matched its published
SHA-256, and was read as data; no bundled Windows scripts/executables were run.

The pure Kotlin builder produced a full image on the Windows JVM. An independent
Python ISO parser checked all 82 file lengths/hashes against the metadata recipe.
The system area matched the supplied original. The separate Android foreground-
service integration test then rebuilt the complete image inside an API 36 emulator:
**passed in 148.863 seconds**, including source/installer checks, staging, output
writing/re-read verification, native serial recognition, save sentinel preservation
and staging cleanup. The output has 82 files and is 3,816,511,488 bytes.

Host and Android whole-image SHA-256 were identical:
`dbac2e696d165f1a193624ad8db3abf9b8f6f7d8a3c7dfe4f2ebe864f4f3c5c3`.
The native RC4 reader identified SLUS-21214. This is file/format/serial verification,
not a physical-device gameplay result.

The supplied NEXT27.ISO remains a reference example; its five different payloads and
three retained zero-byte QKL entries are not used as the canonical output. The recipe
uses the verified v17.1 release files and official removals. Details and format limits
are in PHASE3_4_DEVELOPMENT.md.

## Tests and APK validation

- JVM suite: 87 tests, 85 passed, 2 skipped (Windows symlink privilege and optional
  full-disc fixture). The full-disc fixture was separately enabled and passed in
  the initial 10-test ISO suite. Current regressions also accept reordered original
  file locations, reject unsupported/corrupt images and wrong installer/source
  hashes, test space preflight, cancellation, separate outputs and recovery.
- Final Android regression: 29 cases, 25 passed, 4 optional cases skipped (external
  tar fixture, explicit boot, full build and full-build cancellation). Includes live
  selective texture repair and native recognition of the full generated ISO.
- Explicit full Android creation: 1 passed, 148.863 seconds, as above.
- Explicit foreground-service cancellation: 1 passed, 3.596 seconds. Cancellation
  during installer verification left no pending build and stopped the service,
  including the newer cancellation start command. Original input was retained.
- Python suite: 18 tests, 16 passed, 2 skipped for unavailable host C++ compiler.
- Final signed release compilation succeeded in 88 seconds using cached dependencies
  and verified RC4 prebuilt native binaries. Earlier complete release compilation
  took 127 seconds; subsequent targeted packaging/QA builds reused caches.
- APK audit passed: independent application ID/version/non-debuggable launcher,
  both pinned metadata manifests, no original ISO/BIOS, all 14 native libraries
  byte-identical to RC4, and 205,732 DEX invoke instructions checked.
- APK signature verification and 4 KB ZIP alignment passed. Same Phase 1/2 development
  certificate SHA-256:
  `5ebc083bc7172d222baed10a4ad5d53d89bcbcab07ddefc739cb77c863aa4fd2`.

Final APK `out/phase3/NCAA-NEXT-Android-0.3.0-phase3.apk`, 50,797,349 bytes. SHA-256:
`0f9756cfb46048533d10d8b904ef88c50200f9607005b1c4828d510532ab6051`.
This APK was built/tested locally. No new Actions run is claimed. The workflow is
updated to build the same version and apply the same overlay on pinned upstream.

## Release UI observations

On the actual signed release, Android's file picker selected the original ISO and
official ZIP with persisted grants. Selected shared root adoption showed its consent
prompt and detected memcards; the sentinel remained `save`. ISO requirements showed
364 source files, 6.5 GiB required and 8.6 GiB available. The creation confirmation
described separate output; cancelling the dialog did not start a build.

A cold restart retained setup step 3, create mode, original/installer selections and
output folder. Availability checks separately returned: no published application
release, latest game v17.1, texture revision current. Device identification displayed
Google/ranchu/Android 16 and manual performance settings. Logs/screenshots/UI trees
remain under ignored artifacts; no crash in these observed release flows.

The final APK also installed with `adb install -r` over the existing signed
0.2.1-phase2/code 3 installation in the original QA emulator. The launcher retained
`/storage/emulated/0/Download/NEXT-QA`; the custom texture sentinel's before/after
SHA-256 remained
`0a9cd4cd09f4cc2a4f970148ba7f21508a006ad1c9b844593860ef9c0cb2a404`.

## Failures encountered and acceptance limits

An initial small emulator ran out of staging safety-margin space after the full image
was copied in. Installer regressions correctly refused writes, and low-storage cache
eviction disrupted synthetic fixtures. Repeated those checks on a dedicated 16 GiB
emulator; the final regression passed as reported. A later cancellation fixture also
hit the correct storage preflight after the first completed image used the remaining
space; removing only that test-owned output allowed the cancellation check to pass.

The first full Android run was intentionally force-stopped while investigating
excessive inflater-read UI updates. Its owned interrupted staging was discarded on
the next run. Progress now reports per 4 MiB of staged content and throttles state
updates to 10 Hz, while checking cancellation/hash/size on every read. The restarted
full Android run passed. A fresh source extraction needed Windows long-path handling;
the pinned upstream overlay replay subsequently passed.

**Boot smoke attempt did not pass:** the unchanged ARMSX2 Android-emulator detection
sets EMULATOR_UNSUPPORTED and displays "Please use a physical device". The explicit
test expected RUNNING and failed at that existing guard. It was not bypassed and no
gameplay/boot success is claimed. Physical ARM64 boot/gameplay, controller/save behavior,
SD-card removal/power loss and SoC performance measurements remain acceptance work.
Full official texture-pack installation also remains untested.

Creation requires the supported logical original file set and seekable local storage.
Nonseekable providers, unsupported raw/multi-extent layouts and modified retained
files are rejected. Recovery discards unfinished owned work rather than resuming
bytes. Completed ISO metadata can be recovered through the normal ISO picker if a
process terminates before the app stores its last-output pointer. Automatic installer
acquisition, wider discovery, update application and measured SoC profiles remain open.
