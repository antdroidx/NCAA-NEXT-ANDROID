# Development log

## 2026-09-29 — M1 source constructor repair

Inspected remote main 9ffe8ead3b965df8916e7ed4b38188254e91157a and
successful Build 16 run 36528955257. The handoff's befc62a commit is not
available in this repository. No source constructor repair was present.

Findings:
- Settings is a 246-field Kotlin data class. Its default constructor adds
  receiver + eight masks + marker: 256 argument words. DEX invoke-range
  encodes only 255. Removing call sites alone leaves an invalid generated
  no-arg constructor in the class.
- The previous audit changed dots to slashes before matching dotted method
  names, making its hazard checks ineffective. It also ignored declarations.
- Build 16 used application ID com.armsx2.ncaanext and versionCode 128014.
- Its successful CI log reports a CACHED KEY certificate SHA-256
  599891bb2245e9c90237c41e7066889cb9c28e11c2f8b5d6af75b10cad3a783f.
  Subsequent APK inspection proved this was NOT the APK's signing certificate.

Repair:
- Convert Settings to a regular class with no primary-constructor defaults.
  fromJson provides explicit defaults; retain verifier-safe JSON updates.
- Generate equals/hashCode for all fields, preserving data-class Float semantics.
- Preserve the crash debugger and display actual process exit diagnostics
  instead of the previous literal "undefined" values.
- Build versionCode 128015, versionName 0.1.9-settings-source-constructor-fix.
- Fail when the existing signing key is missing or has a different certificate.
  No fallback key generation.
- Audit compiled constructor declarations and every packaged DEX. Compare
  ordinary/range invoke word counts to DEX method prototypes.
- Verify signature, manifest, increasing version code, ZIP alignment, crash
  markers, ABI, and exact native-library/resource preservation from Run 6.
- Add Settings JVM regression tests and negative audit tests.

Validation so far: source transformation applied to pinned upstream files;
Python audit regression tests passed. Full Gradle, DEX, APK and device results
must be recorded after execution. No main-menu or 128 MB runtime claim yet.

First repair CI run 36536652192 caught 337 remaining Settings.copy UI calls.
Migrated these compiler-identified sites, with per-file counts that fail on
source drift. Added explicit list/map JSON normalization and a structured-field
regression test. Added an Android API 35 ART smoke test using a separate
app_process harness: the old APK must fail with VerifyError, and the repaired
APK must instantiate/update/round-trip Settings. It does not load ARM JNI or
claim to exercise the Samsung main menu.

Signing remains dependent on the original Actions cache. Missing cache now
fails safely. A durable private backup/secret for that SAME key is still needed;
never publish the keystore as an artifact or generate a replacement silently.

### Actual signing diagnosis

Run 36537937833 passed the build, all four Settings JVM tests, and the compiled
constructor audit. Packaged APK validation then correctly rejected an unexpected
runner-generated debug certificate. Copying the cached key to the conventional
debug.keystore path had not controlled Gradle's actual signer.

Inspection job 109473577980 in run 36588060412 verified Build 16's APK signature:
a7135416c2a58f51d331e5b0b21b2bcdb6983e53b5f6bd19d3f612ac08ec0ef5.
This differs from the cached key. Its matching private key has not been recovered
from the available artifacts. A normal update over Build 16 cannot be promised.
The repaired workflow explicitly configures Gradle's debug signing to the
recoverable NCAA NEXT key (599891bb...), keeps com.armsx2.ncaanext, and rejects
future signer drift. Validation records the one-time Build 16 incompatibility
rather than claiming it passes. Preserve/back up app data before reinstalling.

Run 36588272952 passed compilation, Settings JVM tests, declaration audit,
explicit signing identity, package/version, alignment, native ABI/inventory,
and byte-for-byte core resource checks. DEX inspection exposed a validator
text-decoding issue: dexdump emits modified UTF-8 constants. Decode its display
output with replacement while continuing to inspect original binary DEX data.

## Architecture boundary

This repository is an overlay on ARMSX2-3D
f4904cb5e3b322178e3815683e221f3ab9354d2e. The fast frontend workflow reuses
native libraries from run 36368317970. It does not build or establish a
JDHalfrack v1.7.4029 core. The full native workflow applies targeted texture
hash compatibility and extended-RAM patches to ARMSX2; that does NOT satisfy
the requested exact-core provenance requirement. Do not run that workflow
as the next M1 build. M3 requires a separate architecture review after M1.

## Device acceptance for M1

If the original Build 16 private key is recovered, reassess update signing first.
Otherwise back up app data before the one-time reinstall of validated 0.1.9. Launch
through the splash to the ordinary main menu, open settings, then close
and relaunch. Do not launch NEXT 27 yet. On failure, reopen the app and
copy the crash debugger report; optional adb logcat should include AndroidRuntime
and NCAA_NEXT messages. Installation failures need the exact Android/adb error.


## 2026-09-29 — accepted baseline and game-exit candidate

### Baseline review and merge

Reviewed PR #1 at aeb5e9296eebc546f3f4d7df09d9e5c86cfadae9:
constructor/default/copy repair, 337 call-site migration, structured JSON fields,
crash debugger, explicit signer, declaration and DEX audits, and resource checks.
Run 36592876989 passed both jobs, including Settings JVM tests and API 35 ART
`SETTINGS_ART_SMOKE_OK`. Ten Python audit regression tests also passed locally.
The user reports successful game launch and NCAA NEXT 27 extended-RAM gameplay.
This is user device evidence, not an emulator test performed in this chat.

Merged PR #1 using its exact reviewed head; main merge commit:
`d3b23e8d5f1e41ec947db92a3285c14015d8fe17`.
Created `codex/game-exit-no-intro` from that updated main.
`baseline/known-good.json` pins the accepted APK hash, all 15 native-library
hashes, signer, version, CI run, and commits. A local copy of the accepted artifact
was downloaded before editing. Historical architecture notes below remain relevant:
working NEXT 27 does not establish wholesale JDHalfrack core provenance.

### Reproduction and investigation

User reproduction: during gameplay, press Pause to enter the app menu, then
**Close Game**. No crash report/logcat was available. Consequently, the lifecycle
races below are confirmed source defects, but their responsibility for this
particular device crash is NOT yet confirmed.

Traced the pinned upstream f4904cb5 source across these boundaries:

- `EmulationMenuScreen` calls `MainActivityRuntime.closeGame()` -> `stop()`.
  External-launch preferences may additionally request Activity finish; ordinary
  library-launched Close Game should not destroy the Activity.
- Pause/resume use VMControl while shutdown used a separate VMStop executor.
  A duplicate stop while native was active queued another shutdown. This could
  target teardown twice or run late against a restarted game.
- Game and BIOS run-loop `finally` blocks cleared the stop latch independently
  of the shutdown caller, and both the worker and run-loop could publish STOPPED
  and perform library cleanup. That opens a restart/cleanup race.
- Java `NativeApp.vmSetPaused` rejected stale resume but accepted stale pause
  after STOPPED, allowing a dead session to re-enter PAUSED state.
- `onDestroy` called shutdown again on the UI thread and then killed the process.
  Configuration changes already had an exemption, which is retained.
- JNI shutdown latches stop, changes native state, nudges EE execution, queues
  RequestVMShutdown, then waits up to five seconds for VMState::Shutdown.
  Returning from this JNI call is NOT a join of runVMThread.
- The CPU run loop calls VMManager::Shutdown, which waits for VU/GS, closes SPU2,
  input, devices, disc and memory cards, and closes GS; CPUThreadShutdown then
  waits for savestate writes, joins GS/snapshot work, releases CPU providers and
  SysMemory, and closes native logging. JNI returns only after that path.
- Surface destruction is routed through onNativeSurfaceDestroyed and the
  CPU/GS handoff. Frontend STOPPED must not initiate surface/library transitions
  while the old native run still owns those resources.
- Native shutdown also touches limiter/core state from its JNI caller. Native
  teardown and audio/renderer destruction remain possible independent failure
  sites; no tombstone is available to justify changing the accepted binaries.

### Source repair and diagnostics

Added a tested VmCompletionBarrier used by both game and BIOS paths. It coalesces
stop requests and permits one UI-thread completion only after both JNI run and
shutdown callers return. A native timeout never counts as completed teardown.
Pause/resume/stop now enter through the same Java executor. Closing during boot
waits for an active VM or a cancelled/failed run instead of losing the stop during
Initializing. Existing auto-save behavior is retained. Both stale pause and stale
resume callbacks are rejected while STOPPED. Real Activity destruction requests
the same asynchronous stop rather than a second shutdown/process kill.

Boundary diagnostics go to Android logcat (`NCAA_NEXT`, `VM_EXIT`) and bounded
`logs/shutdown.log`: STOP_REQUEST, STOP_COALESCED, WAIT_BOOT, AUTOSAVE_BEGIN/RETURN,
SHUTDOWN_BEGIN/RETURN, RUN_RETURNED, LIBRARY_READY, RESTART_READY, and exceptions.
The existing crash report now includes this file and a Continue to game library
button. Java exceptions remain visible to the original uncaught-crash handler.

Normal BootSplash startup performs the existing crash check and immediately
forwards to Main. It never creates the intro VideoView or waits on playback.
Intent data, extras, ClipData and URI permissions are retained. Explicit preview
from settings remains available. Android's own launch window remains OS-managed.

### Build and validation plan

Candidate: version 0.1.10-game-exit-no-intro / 128016, package unchanged, pinned
signer unchanged. Fast workflow still reuses Run 6 binaries. In addition to the
existing native/resource comparisons, validation pins native hashes directly to
the device-accepted PR #1 and verifies the exact prior APK hash before checking
update compatibility. The old Build 16 certificate inspection remains separate.
Settings JVM tests, constructor audit, packaged DEX checks, signing, manifest,
ZIP alignment, core resources, and API 35 ART remain required. New JVM tests run
against the actual production barrier, including both completion orders,
duplicate stop, failed boot, repeated sessions, and concurrent returns.

Local pinned-source patch application and lifecycle integration checks passed.
CI/build results and device results are recorded separately below when available.
No physical-device result is claimed by source review or host tests.
See DEVICE_TESTING.md. This PR must stay unmerged until the required device gate
passes. If Close Game still crashes, collect the new boundary log plus Android's
native crash report before choosing a native change.


### Candidate CI result — passed

Run https://github.com/antdroidx/ARMSX2-NCAA-NEXT-ANDROID/actions/runs/36601647401
built commit `1097e9880f212454af8d8446aa329d0095198541` successfully.

- 10 Python audit tests passed.
- 4 Settings JVM tests and 5 production VM completion-barrier JVM tests passed;
  downloaded JUnit XML confirms zero failures/errors/skips.
- Settings compiled declaration audit passed; all 820,584 supported packaged DEX
  invokes passed the structural audit.
- API 35 Android ART: `SETTINGS_ART_SMOKE_OK: class verified, defaults/update/round-trip passed`.
- Package `com.armsx2.ncaanext`, versionCode `128016`, versionName
  `0.1.10-game-exit-no-intro`, pinned signer `599891bb...ad3a783f`.
- Signature, ZIP alignment, launcher/manifest, crash/startup markers passed.
- All 15 native libraries match both Run 6 and accepted PR #1 hashes. All 113
  core resources match. Downloaded candidate APK was independently compared
  against the local accepted PR #1 APK as well.
- Update-compatible with PR #1 (128015); no new signing migration.
- APK SHA-256: `522d8cfdb7e7c8971aa30c0d64d20fb9a44d85245d10d03ba31a9ad4fdb2bf64`.
- Artifact: https://github.com/antdroidx/ARMSX2-NCAA-NEXT-ANDROID/actions/runs/36601647401/artifacts/11050380331

The follow-up documentation commit records these results without changing build
inputs. PR #2 remains draft, unmerged, with no auto-merge. Physical-device
launch/NEXT 27/Close Game/relaunch acceptance remains pending; the exact crash
cause cannot be declared confirmed until that test or a crash trace is available.


## Standalone NCAA NEXT Android — 2026-11-28

Target checkout: `antdroidx/NCAA-NEXT-ANDROID`, imported HEAD
`995dcb0e1ca988426a82f57bc187e657af37a596`, matching original Extended HEAD.
Workspace initially contained only the original ISO; target cloned into `app/`.
Original repository is read-only reference and receives no commits or workflows.

Audit confirms the RC4 overlay, versionCode 128124, pinned upstream
`f4904cb5e3b322178e3815683e221f3ab9354d2e`. Historical
`baseline/known-good.json` is 0.1.9, not RC4 evidence. See ARCHITECTURE.md,
ROADMAP.md and PHASE1_TEST_PLAN.md for architecture, import risks and gates.

Untouched baseline run 46190660061 failed at restoring production signing
secrets, before compilation. Target has no inherited release secrets. Added
explicit development-signing mode on branch `codex/ncaa-next-phase1`; production
signing behavior remains the default. RC4 rebuild run 46190901509 is pending.
No standalone functional patch is applied until the baseline build passes.

Local audit suite: 13 tests, 11 passed, 2 skipped for missing host C++ compiler.
Source overlay replay passed against pinned upstream; lifecycle source verifier
passed. Native texture/atlas/selective host verifiers cannot execute locally
without c++/g++; CI is the execution environment for those checks.
Added `scripts/prepare_source.py` to replay the workflow patch order locally,
using UTF-8 Python subprocesses for Windows compatibility.

Official v17.1 release RC4 APK downloaded as independent reference:
SHA-256 `ef1f3b2377c55cf6df853203e3c8e1ce77a0c85d5fcd80e1ed9cbd2feb32aff2`.
Metadata confirms `com.armsx2.ncaanext`, 128124, 0.2.5-RC4, SDK 26 minimum.
No original ISO or BIOS is added to source/build assets. No physical device
is connected. Emulator UI checks and full rebuild results will be recorded
separately when available.

### Baseline and Phase 1 build results

RC4 baseline run 46190901509 passed. APK SHA-256:
`e9458267f7fb24b94de403b68b81df928620777ae957f6c4c69db0d66bee9d67`.
The Gradle/build audit step took 950 seconds with a cold compiler cache.
Recorded all 14 native hashes and original overlay input hashes in
`baseline/rc4.json`; the historical 0.1.9 manifest remains unchanged.

Phase 1 adds `org.ncaanext.android`, NEXT branding, a dedicated Compose launcher,
ISO pointer selection with SLUS-21214 probe and explicit v17.1 attestation,
bounded/content-addressed BIOS imports, and shared/SD data-root adoption.
The native engine source and JNI names remain unchanged. Settings, original
library, drivers, controller mapping, touch UI, cards and state paths remain.
Adoption requires consent before importing folder settings; saved graphics/OSD,
frame-queue and affinity choices bypass upstream automatic default migrations.
Missing native-accessible data roots no longer fall back to Android/data.
Storage switches after engine init require restart. Inherited ARMSX2 updater
is disabled for this package. The full frontend overlay replay passed; 9,043
native source/input files match the RC4 tree.

First launcher attempts exposed the upstream no-window-modal guard and the
absence of a release-variant unit-test task. Replaced confirmations with existing
controller-aware overlays, registered launcher buttons for controller navigation,
and use `testGithubDebugUnitTest`. No guard was disabled.

CI run 46194998139 at `e2dfb93c9a8626ff1575b4e4bef91441cb7a7f7f` passed.
Build/audit step: 318 seconds using the hash-verified RC4 native artifact.
APK SHA-256: `fab5752cd0c22abc71454d1159b2bb678787923bee5ac886479978a17af42771`.
All 14 packaged native binaries match RC4 exactly; 201,627 DEX invokes passed
the structural audit. Settings declarations and signing passed. Local Windows
frontend build also passed; all 50 JVM tests passed, including 5 new tests for
BIOS deduplication, bounded/rejected imports, existing-file protection and
non-destructive storage probing.

Emulator: disposable API 36 x86_64 Google Play image with ARM64 translation.
Installed original official RC4 and standalone package side by side. Observed
NEXT launcher, disabled Play without valid setup, ISO-picker cancellation,
valid BIOS import using the user-provided ROM0, invalid BIOS rejection retaining
the valid selection, invalid ISO rejection, Android all-files permission flow,
folder adoption/cancellation and persistence after force-stop/relaunch.
Custom-texture sentinel SHA-256 remained
`0a9cd4cd09f4cc2a4f970148ba7f21508a006ad1c9b844593860ef9c0cb2a404`.
App external-files directory contained logs only during incomplete setup; no
second memcard/texture/state installation was created there.

The BIOS ZIP was extracted only to ignored QA artifacts and the disposable
emulator. BIOS and original ISO remain outside the repository and APK assets.
No patched NEXT ISO was supplied. No gameplay, Close/Reset, save persistence,
physical SD-card behavior, GPU-driver performance or physical-device test is
claimed. Those acceptance cases remain pending in PHASE1_TEST_PLAN.md.
Final theme/readability iteration and final artifact hashes are recorded in
PHASE1_BUILD_RESULTS.md.

### Final delivery and signing correction

Update testing caught implicit debug-signer drift in internal candidates.
Explicitly bound release signing to the cached development keystore via generated
properties. Final run 46199109492 passed at commit 7db4edf; package
`org.ncaanext.android`, 1 / 0.1.0-phase1. APK SHA-256:
`74ef0e1d3a9dd2ae5c039b03f0e502c60ff72a7c2bae3d108fa11c99e2be47d4`.
All 14 native libraries match RC4; 201,699 DEX invokes pass. Downloaded APK
signature, ZIP alignment and native/DEX audits independently passed locally.
The final APK installs and reinstalls as an update in the disposable emulator,
preserving the selected shared data directory. Portrait/landscape UI inspection
and scroll access passed with no recorded crash. See PHASE1_BUILD_RESULTS.md
for full evidence and explicit device/gameplay limitations.

The development signing cache is not durable production signing storage. A
production release needs independent retained encrypted key material and backup.
Original emulator production credentials were never read or copied.

## Phase 2 — textures and supplied shield icon, 2026-11-28

User reported that Phase 1 seems to work fine and authorized the next phase.
Device/test scope was unspecified, so physical acceptance is not inferred.
User additionally supplied the NCAA NEXT shield PNG for the app icon; its pixels
are preserved, with Android XML safe-zone padding/masking and a themed fallback.
The Android-rendered icon preview passed inspection.

Implemented pinned official v17.1 Source ZIP download/import with a complete
55,640-image inventory (22,645,515,010 bytes), streaming directly into staging on
the selected volume. The generator handles truncated GitHub tree results.
Existing/custom files are kept by default; replacement requires explicit consent
and retains backups. Protected user-customs/hidden paths are not written.
File hashes, byte limits, ZIP CRC, duplicate/traversal checks and full inventory
coverage precede commit. A durable write plan supports rollback and process-death
recovery; game launches/BIOS boots and root changes are blocked during the task.
The task runs in a foreground service with progress, notification and cancellation.
An explicit game-scoped button enables texture loading without changing other
settings. Incremental Git evaluation is documented in PHASE2_TEXTURES.md.

Branch-scoped Actions key caches would break Phase 1 update compatibility.
Transferred only this standalone app's existing development key using temporary
owner-only envelope encryption, verified its Phase 1 certificate, retained it in
an encrypted repository secret and a local backup outside the checkout. The
temporary workflow was reverted, private transfer key removed and transfer artifact
deleted. Original emulator production credentials were not read or copied. CI
now fails on missing/mismatched development key instead of generating a new one.

First passing Phase 2 CI: 46217872929 at c570879, build/audit 303 seconds, all
14 native libraries identical to the verified RC4 baseline. CI JVM tests: 70
passed. Windows JVM: 69 passed, 1 symlink-privilege skip. Android API 36 emulator:
21 passed, 1 optional external-tar-fixture skip, including all 7 new tests. New
Android tests cover real filesystem moves/recovery, symlinks, a ZIP64 entry-count
fixture, foreground-service orchestration and icon rendering. Inherited Android
tests needed updates for existing Settings constructor/global-field/float/shader
object contracts and optional fixture requirements; production emulation behavior
was not changed.

The signed update installed over Phase 1 and preserved the shared root. Official
inventory preflight correctly showed 55,640 missing files and 21.6 GiB staging
requirement; installation stayed disabled with the emulator's 3.9 GiB free. The
custom-texture sentinel hash stayed unchanged. No observed release UI crash.
Complete-pack transfer/installation and physical SD/gameplay tests remain pending.
See PHASE2_BUILD_RESULTS.md for final hashes, test scope and deliverable evidence.

Final candidate run 46220469390 succeeded from 72ff933 (311-second build/audit).
All 70 CI JVM tests passed. Downloaded APK SHA-256 is
06e5a8727ec4e5cb569f0463cabbb1cac34cee94731b2383f51771a560e1246b.
Independent local APK/DEX/inventory, signature and 4 KB alignment checks passed;
all 14 native libraries still match RC4. Final signed update installed successfully,
preserving selected shared root and custom sentinel. Version footer is corrected
to 0.2.0-phase2. Deliverables are under ignored out/phase2. This final log update
changes documentation only; full-pack and physical-device acceptance remain open.

## November 28, 2026 — selective repair and Phase 3/4 start

User reported 204 missing, 5 conflicting, 55,431 matching textures and a transfer
that appeared to process the entire pack. Confirmed 0.2.0 only selected staging;
the network path still downloaded and verified the full Source ZIP. Added pinned
raw individual-file downloads for partial installs, selected-file progress and
explicit transfer disclosure. Default repairs never request conflicts/matches;
every selected response is length/hash checked before the existing journaled
commit. Full-set installs retain the ZIP path. No archive fallback on network
failure. Original saves/settings/protected custom paths retain existing safeguards.

New regression reproduces the exact 204/5/55431 plan and verifies only 204 requests;
also covers approved backups, hash/truncation/oversize rejection, interruption,
cancellation and URL escaping. Local JVM: 75 passed, 1 symlink privilege skip.
Android API 36 emulator: 22 passed, 1 optional external-fixture skip. This includes
a live GitHub foreground-service selective repair: one official image downloaded
and verified, conflicting local file preserved. Python: 16 passed, 2 host-C++ skips.

Phase 3 started with verified v17.1 installer audit and a read-only ISO9660 comparison
tool. Supplied original: 364 files; NEXT27.ISO: 85, 20 changed contents, 279 removed,
all retained files relocated. Official installer is overlay/rebuild, not binary diff.
17 of 22 mod files match the example; five differ including executable, so the
example is not a canonical v17.1 output. Original images remain untouched and
unbundled. Phase 4 starts with an optional launcher setup checklist. Full creation,
automated wizard, measured SoC profiles and update channels remain open, detailed
in PHASE3_4_DEVELOPMENT.md. No physical-device test or full-pack install claimed.

Final 0.2.1 local signed release built in 85 seconds; SHA-256
56f94efbb354978e81a6299ef90f0cc2549461148fcfa968a7fcc68db2f18251.
APK/DEX/inventory, signing and alignment checks passed with all 14 native hashes
unchanged. Update installed over 0.2.0, retained shared root/custom sentinel;
setup guide verified in release UI. Detailed evidence and limitations:
PHASE2_SELECTIVE_REPAIR_RESULTS.md. No new Actions run claimed for this local APK.

## November 28, 2026 — Phase 3 builder and Phase 4 guided flow

Implemented a bounded Kotlin ISO9660 reader/writer, pinned metadata-only recipe,
verified installer extraction, direct original-extent streaming, independent new
output folders, full output hash checks, progress/cancellation and interrupted-build
discard. Original ISO/installer are read in place; copyrighted payloads/BIOS remain
unbundled. Official v17.1 payloads resolve the supplied NEXT27.ISO discrepancies;
82 files are expected after official removals. No Windows executable or emulator
core changes. A reordered original-layout regression passes.

Full host reconstruction and separate Android foreground-service reconstruction
produced identical 3,816,511,488-byte images, SHA-256
dbac2e696d165f1a193624ad8db3abf9b8f6f7d8a3c7dfe4f2ebe864f4f3c5c3.
Independent Python parsing verified all 82 lengths/hashes; original system area
preserved. Full Android service test passed in 148.863s, native SLUS-21214 recognition
passed, save sentinel retained and staging removed. Android service cancellation
passed in 3.596s and verifies service teardown after the newer cancellation command.
UI state updates are throttled; integrity/cancellation checks remain per read.

Phase 4 adds persistent import/create mode and six-step setup, selected-root folder
detection, reused adoption consent/native pickers, optional textures and independent
app/game/texture availability checks. Checks never apply updates or settings.
Manual performance controls remain authoritative; measured SoC profiles are pending.

Final regression: JVM 85 passed/2 skips (87), Android 25 passed/4 optional skips (29),
Python 16 passed/2 host-C++ skips (18); separate full host and Android creation tests
also passed. Initial low-space fixtures were rerun on a dedicated 16 GiB emulator.
The first long Android build was intentionally stopped to address excessive inflater
progress updates; next-run owned-staging cleanup and successful rebuild were observed.
An optional boot smoke test FAILED at the unchanged EMULATOR_UNSUPPORTED guard;
it requests physical hardware. No boot/gameplay success or physical test claimed.

Signed release 0.3.0-phase3/code 4 built locally with retained development signer.
Final build 88s, APK SHA-256
0f9756cfb46048533d10d8b904ef88c50200f9607005b1c4828d510532ab6051.
All 14 native hashes match RC4, 205,732 DEX invokes audited, both metadata manifest
digests and signature/4 KB alignment checks passed. Fresh pinned upstream overlay
replay passed and all 16 Kotlin/asset inputs match the compiled tree. No new Actions
run claimed. Actual release UI validated SAF original/ZIP/output selections,
364-file/6.5 GiB preflight, creation consent, cold-restart wizard resume, memcards
detection/sentinel preservation, and independent live update responses. Detailed
results and remaining physical-device/SD/gameplay/profile acceptance are documented
in PHASE3_BUILD_RESULTS.md and PHASE3_4_DEVELOPMENT.md. APK is under out/phase3.

Final signed install-r upgrade from 0.2.1/code 3 to 0.3.0/code 4 passed in the
original QA emulator. Selected shared root /storage/emulated/0/Download/NEXT-QA
and the custom-texture sentinel SHA-256 0a9cd4cd...cb2a404 were preserved. No
observed release crash in the upgrade/launcher flow.

## 2026-11-29 — ISO boot hotfix and actual game checks

User confirmed both the created-image handoff and manual picker launch failed.
Corrected two defects: sector padding was incorrectly included in ISO directory
logical lengths, triggering RC4's CD-image heuristic; created file URIs were
passed directly to a native filesystem boundary expecting absolute paths.
Added old-authored-image rebuild guards and regression coverage, preserving
content-URI support, originals, user data and all 14 unchanged RC4 native libraries.

Built signed 0.3.1-phase3/code 5, SHA-256
c9490c93da4410e552cdffe96cc56387d8f2dd4148d32228f52a60fb6640e54e.
JVM 90 passed/2 skipped, Python 17 passed/2 skipped, normal Android 26 passed/4
optional skipped. Explicit full Android creation and native filename/ELF probes
passed. Host/Android corrected ISO hashes match; upgrade retained root/save sentinel.
Detailed architecture, hashes, evidence and rebuild instructions: ISO_BOOT_FIX.md.

At the user's request, attempted actual rendering on the API36 x86_64 AVD with
ARM64 translation. A QA-only instrumentation override bypassed the unsupported
emulator guard; production code retains it. SwiftShader and host GPU renderer
attempts failed initialization or crashed. Host Vulkan plus interpreter mode
loaded CRC 19430209 but screenshots showed black output and stalled frame counts.
No visible game, gameplay, or physical-device success claimed. Native state/CRC
checks alone are explicitly insufficient; game boot remains an open acceptance item.

## 2026-11-29 — missing DVD UDF filesystem

User confirmed a fresh 0.3.1-created image reaches BIOS setup/browser, while an
ImgBurn image boots in the same app. Compared the original, working NEXT27.ISO and
generated image: the writer omitted UDF entirely. Added a UDF 1.02 bridge sharing
ISO9660 payload extents, bounded pre-finalization namespace/extent checks, and a
rebuild guard for older authored ISO-only images. No emulator core changes.

JVM 92 passed/2 skipped; Python 17 passed/2 skipped; Android 25 passed/5 opt-in
skips. Full Android service creation passed in 126.359s. Host/Android image SHA-256
cf44862cb33b9526d60b43787afabf3af17345fa7a230adf17f8ee0a218b013f matches.
Independent pycdlib decoded and hashed all 82 UDF files against ISO9660; all match.
Synthetic independent-reader validation added to CI; deterministic ZIP timestamps
fix a fixture-only intermittent hash mismatch. Fresh source replay matches.

Built signed 0.3.2-phase3/code 6, 50,806,145 bytes, SHA-256
bdd464c9c7c669ab3b676634a24f7e3117521e7911faa89e04d72093484130db.
Package, signature, alignment, manifests, DEX and unchanged RC4 library audit passed.
Detailed architecture, evidence and remaining actual-boot acceptance: UDF_BOOT_FIX.md.

The 90-second corrected-image AVD attempt loaded the ELF and presented startup
frames but then stalled at 241 frames. Visual review still showed black output.
Basic state/frame assertions passed; that does not satisfy actual-game acceptance.
Do not mark the UDF correction as physical-device boot verified.

## 2026-11-29 — user confirms UDF creator works; desktop extraction

User reported "this worked" with 0.3.2 after the UDF correction. Record successful
user-reported boot; device/model/renderer and gameplay duration remain unspecified.
The agent's AVD black-screen result remains documented; no agent physical-device
test is claimed. The user requested a separate desktop tool, named PS2-ISO-Builder,
then clarified add/remove/replace editing of existing ISO contents. Independent
source repository: https://github.com/antdroidx/PS2-ISO-Builder. The desktop code
reuses the working ISO/UDF creator; Android emulator/native code is unchanged.
# Latest release selection (0.3.3)

Replaced the v17.1-only download flow with official GitHub release metadata.
The ISO installer defaults to latest stable v17, permits explicit older versions,
and uses the actual asset filename. Requests snapshot release metadata; requirement
checks derive payload inventories only after verifying the entire ZIP against
GitHub's published size/SHA-256. Builds verify the ZIP again and verify every output
file. Desktop helper scripts and deleted QKL placeholders are excluded. Output
filenames and interrupted-build cleanup now support the selected version.

Texture checks follow the same release choice, resolve immutable tag commits,
and reuse the bundled inventory or enumerate bounded Git trees with truncated-tree
fallback. Downloads retain Git blob validation and existing custom-file protections.
No unattended game replacement or APK updater was added. Standalone CI version
is now 0.3.3-phase3 / code 7. Initial local validation did not produce a signed APK.

Validation: Android Kotlin and test compilation passed in the prepared UDF replay
tree. Gradle NEXT tests: 61 tests, zero failures, two optional fixture tests skipped.
Independent JVM run: 53 tests passed. Live GitHub metadata selected the renamed
1-NEXT27-V17.2-ISO-INSTALLER.zip (1,348,205,279 bytes), whose SHA-256 matched
73e1fc32250a2dea029c93996b249da0ff57c3ade5b99ab07ebc72b0c33f9d24.
Built a separate v17.2 ISO from the local original without changing the source;
all output hashes passed. Independent pycdlib audit matched all 82 ISO/UDF files
and payloads (3,820,001,280-byte image). Live texture lookup resolved 55,640 files
at e6e7704e288f1703c647028cdf13976d697efee3, shared by v17.1 and v17.2.
Evidence is under ignored artifacts/release-selection. Physical v17.2 gameplay
and on-device UI acceptance were not performed for this change.

Online APK build: GitHub Actions run 46322218526 completed successfully for commit
1cd4c78d7c24458d016f584045626266b47c58c7. CI ran 106 JVM tests with zero
failures and one optional skip, and passed APK/DEX/native/signing checks. Artifact
NCAA-NEXT-Android-0.3.3-phase3.apk has SHA-256
b482ba1ef2ebe742f8d89536b197841e9b67533b324b4b74c0989a4c22906f55.
It uses the retained development certificate
5ebc083bc7172d222baed10a4ad5d53d89bcbcab07ddefc739cb77c863aa4fd2,
matching the 0.3.2 APK, and versionCode 7. All RC4 native hashes match. Downloaded
and checksum-verified under ignored out/latest-releases-online. This is an
update-compatible development build, not a production-signed public release.
Run: https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46322218526

## Texture replacement and direct NEXT boot (0.3.4)

Added an explicit no-retained-backup replacement option alongside backup-and-replace.
Both Source ZIP and selective file installation pass the choice through the service
and journal. Old files remain available only for rollback until commit completes;
no-backup completion deletes them. Recovery rolls back interrupted commits, but
finishes deletion after an already-complete update without restoring outdated files.
Old journal entries retain their previous backup behavior. Summary text reports the
chosen backup behavior and no longer labels all installations v17.1.

NEXT startup now resolves EnableFastBoot=true for SLUS-21214 and explicitly stages
that key into the game INI even when global already enables it, preventing inherited
full-BIOS settings or stale INI values from winning during initialization. It uses
an in-memory settings copy and leaves saved preferences, other games, and BIOS
launch unchanged. The runtime hook covers deferred cold launch and reset too.
Physical-device reproduction of the reported intermittent BIOS browser remains
unavailable; tests cover the settings emitted to the core rather than proving
on-device boot behavior.

Standalone CI version: 0.3.4-phase3 / code 8. Local Android compilation and 68 NEXT
tests passed (zero failures, two optional skips). Standalone JVM texture/ISO/release
suite: 57 tests with zero failures. Added regression coverage for ZIP/file no-backup
replacement, interrupted commit rollback, completed-update cleanup after process
death, explicit direct-boot emission, and preservation of unrelated settings.

Online 0.3.4 build: run 46325839914 succeeded for commit
97d95d095af1c68d6a6f732386e4667dc20143b1. CI completed 113 tests with zero
failures and one optional skip; APK/DEX/native audits passed. Downloaded APK
SHA-256: d10ea4f3ffce8d8f42d59e6311230e3dc2b90adac2a9758de98d07ab6a926f8d.
VersionCode 8 and the retained development signing certificate match the expected
update lineage. All native hashes still match RC4. The APK is saved under ignored
out/direct-boot-online. Intermittent BIOS-browser behavior still needs physical
user-device confirmation; settings-level regression checks passed.
https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46325839914

## Cold-start ISO reader ownership (0.3.5)

The user's failed-first-boot log proves the selected ISO and fast-boot settings
are valid: RUNVM_PATH is nonempty, SLUS-21214 and the 7,245,824-byte ELF are
recognized, and BOOTSHAPE reports fastboot=1, src=0, disctype=0x14, nvm=1. At
5.7504 seconds EELOAD then fails reading sector 16, disables fast boot, and loads
an empty ELF. Subsequent reads report a zero-block ISO. This contradicts the
earlier settings-only diagnosis.

DiscIdentity.resolve falls back to getGameTitle while the running CRC is still
zero on cold start. The native title fallback calls PopulateEntryFromPath, which
opens/closes the GLOBAL CDVD reader. The emulation menu requests this CRC during
startup. A process-lifetime metadata cache explains why a second launch works.

Added withIdleDiscAccess using the SAME vmLifecycleLock as beginRun. Guarded
DiscIdentity's native title probe and RaLibrary's image hash probe. The lock is
held from the idle check until the native probe returns, preventing a check/use
race. VM ownership is reserved before the queued run begins; probes are refused
until both shutdown/run return and the UI completion barrier releases ownership.
Cached metadata and live-VM CRC reads remain available. No native library changed.

Local Android compilation and 72 NEXT tests passed (zero failures, two optional
skips). Four new regression tests simulate the cold metadata cache miss closing a
mounted disc, cover shutdown gating, prove an in-flight probe serializes with
launch, and ensure exceptions release the lock. Physical-device cold-start
acceptance remains pending. Standalone version is 0.3.5-phase3 / code 9.

Online 0.3.5 build succeeded: run 46328802332, source commit
256e269af8b0e292aab07574218e46b9e5273ed4. CI ran 117 tests with zero
failures and one optional skip. APK/DEX/native audits passed. Downloaded and
checksum-verified APK: out/cold-start-online/NCAA-NEXT-Android-0.3.5-phase3.apk.
SHA-256: 3f488cc698dca2ebc45cc0d629228d2b5bec69cd3702d413347193d7e89bc083.
VersionCode 9; retained development signer matches prior builds; all native
libraries match RC4. Physical first-launch confirmation remains pending.
https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46328802332

## NEXT performance defaults (0.3.6)

User confirmed the 0.3.5 cold-start fix works; retain that source/native/signing
lineage as the working baseline. The next UI phase is a simpler wrapper settings
menu focused on performance and user experience, with its contents pending the
user's list. No new settings menu layout is introduced in this change.

Added a one-time preset for new and existing SLUS-21214 profiles: deinterlacing
None/Off (enum 1, not Auto=0), hardware/software mipmapping false, replacement
textures true, async texture loading true, bilinear PS2 (2), trilinear PS2 (1),
and MTVU true. Other fields and other games remain unchanged. The defaults are
stored as editable per-game overrides, not re-forced on every launch. A private
version marker travels with the profile backup and survives normal override saves;
restores therefore retain later user choices. Clearing game overrides reseeds the
preset. ConfigStore applies it before resolving the NEXT game settings.

Local Android compilation and 76 NEXT tests passed: zero failures, two optional
skips. Tests check the actual emitted native keys and values, preservation of
unrelated settings, one-time application, restored custom profiles, reset behavior,
and exclusion of other games. Standalone version: 0.3.6-phase3 / code 10.

Online 0.3.6 build succeeded: run 46330813527, source commit
7e40254f7166d0f238870f6a10470bbe01e9780e. CI completed 121 tests with zero
failures and one optional skip; APK/DEX/native audits passed. Downloaded APK:
out/performance-defaults-online/NCAA-NEXT-Android-0.3.6-phase3.apk.
SHA-256: 34597e6fafe911bbacc9465493afba9d35ab54b01e73f3f22e3fd27987559ce7.
VersionCode 10; retained development signing certificate matches the working
0.3.5 baseline, and all native library hashes match RC4. Physical-device preset
UI confirmation remains pending. The new settings menu awaits the user's list.
https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46330813527


## 2026-11-29 — focused wrapper settings (0.4.0)

Implemented the supplied settings list with five routes: Performance, Graphics
Settings, Controls, Hotkeys and On-Screen Options. Graphics includes custom Vulkan
driver import, the requested display/filtering/blending options and Anti-Blur,
Sync to Host Refresh and Dithering. Reused full upstream input/OSD tabs; shared
hotkeys and device preferences retain upstream scope. Launcher opens the NEXT
profile directly, including before ISO selection; full tools remain accessible.
Compact controller-friendly choice dialogs keep the graphics list readable.
Wide displays show a scrolling category sidebar.

Preset migration v2 adds Legacy replacement, precache Off, Skip BIOS On, GameDB
fixes On, compatibility patches On and a Vulkan default. Profiles migrated to v1
retain later changes to the first preset and an explicitly selected graphics API.
The accepted cold-start fix and RC4 native libraries are unchanged.

Local debug and instrumentation APK compilation passed. 77 NEXT JVM tests:
zero failures/errors, two optional fixture skips. Isolated API36 AVD package
org.ncaanext.android.settingsqa passed the opt-in defaults/persistence fixture.
ADB UI-tree and screenshot checks covered portrait root, both Performance
controls, compact graphics chooser, all graphics groups, full Controls groups,
Hotkeys, On-Screen Options and wide landscape navigation. Changing NEXT texture
filtering to Nearest persisted across reopening while global filtering stayed
PS2. Driver download/import controls were present; actual custom-driver execution
requires a supported physical GPU. No BIOS/game boot was attempted for UI QA.

A hardware Back press initially traversed two routes: native key-down handling
and Android predictive Back completion both navigated. Stack traces identified
both callers. NEXT settings now delegate KEYCODE_BACK to Compose while gamepad B
keeps native handling. Rechecked controller manager -> Controls -> category root
with one Back press per step. No crash-buffer entries during the final review.
Online APK build and audit results follow below when available.

Online build succeeded: run 46339061790, source commit
ebb204ca5a61163472a4cb5e452bb4f93c4dea11. CI completed 122 JVM tests,
zero failures/errors and 1 optional skip. APK/DEX/native audits passed.
Downloaded APK hash independently matches the report: a7b624b73b9ead6fed6daf2d86916bc38c3d6c21633f8c2448d82de77787073d.
All 14 native libraries match RC4 exactly, and retained development certificate
5ebc083bc7172d222baed10a4ad5d53d89bcbcab07ddefc739cb77c863aa4fd2 matches
prior working builds. App ID org.ncaanext.android; version 0.4.0-settings/code 11.
APK: out/settings-menu-online/NCAA-NEXT-Android-0.4.0-settings.apk.
https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46339061790
