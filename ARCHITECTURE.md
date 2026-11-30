# NCAA NEXT Android architecture

## Audit, 2026-11-28

The imported target HEAD `995dcb0e1ca988426a82f57bc187e657af37a596` matches
`antdroidx/ARMSX2-NCAA-NEXT-ANDROID` HEAD exactly. README, release notes and
workflow identify ARMSX2 Extended 0.2.5-RC4, versionCode 128124. The file
`baseline/known-good.json` describes a much older 0.1.9 build; it is historical
evidence, not an RC4 binary manifest.

This repository is a **patch overlay**, not a complete Android checkout. CI
downloads `SgtBilko76/ARMSX2-3D` source pinned to
`f4904cb5e3b322178e3815683e221f3ab9354d2e`, applies the ordered scripts and
patches, then builds `platforms/android` using Gradle 9.4.1, JDK 21, AGP 9.2.1,
Kotlin 2.4.0, Android SDK 37, NDK 28.2.13676358 and CMake 3.31.6. Rust's
`aarch64-linux-android` target and shaderc third-party dependencies are required.
The shipped target is ARM64 with a 4 KB native core. A 16 KB core/device target
is not established by this workflow and must not be claimed supported.

Keep every RC4 patch in its current order: native stop/lifecycle fixes,
Settings constructor/DEX verification, 128 MB EE RAM and selectable fastmem,
64 MB folder cards, texture replacement methods/index/streaming, alpha fix,
NCAA filtering/VU defaults, Vulkan changes and CPU/audio/VIF efficiencies.
Add the standalone frontend overlay after these patches. Do not edit the
original emulator repository or substitute a generic upstream core.

## Frontend and engine boundary

`BootSplashActivity` retains the crash-report gate and intent/URI forwarding.
`Main : MainActivityRuntime` owns Compose, native initialization, controller and
touch input, VM lifecycle, rendering, memory cards and save states.
`navigation/AppNavigation.kt` routes the home, settings, BIOS, controller,
memory-card, save and texture screens. `launchGame` already guards native
initialization and queues launches. External launches probe disc serials to
retain per-game settings.

The NCAA NEXT frontend must call that existing launch path, with the ISO URI and
disc identity, and retain the full settings navigation and original library.
There is no need for a second emulator service or new native launch API.
Use application ID `org.ncaanext.android`; keep the Kotlin/JNI namespace
`com.armsx2` to avoid changing JNI names. Install alongside Extended rather than
updating it in place. Application versioning is independent of game v17.1.

## Storage boundary

The GitHub flavor declares `MANAGE_EXTERNAL_STORAGE`; its custom-folder setup
requests the system grant. The Play flavor intentionally excludes this permission
and only exposes app-specific storage locations. Phase 1 targets GitHub sideload.

`systemDir` persists either a raw path or a legacy SAF tree URI.
`systemDirPosix`, `resolveTreeUriToPosix`, `validateSystemDirWritable` and
`assetCopyRoot` feed a real path to `NativeApp.initializeOnce`. Native
`EmuFolders::DataRoot` holds configs, memory cards, states, textures and caches.
The existing fallback to Android/data must not silently take effect when a
selected NEXT installation becomes unavailable. Check access before initialization
and launch; require re-selection when storage is removed or permission revoked.

ISO reads already use SAF `content://` URIs via JNI in `common/FileSystem.cpp`.
Persist read grants and open the existing ISO in place. Do not copy or extract
multi-gigabyte game images. Shared internal folders and removable volumes are
valid data roots only when Android permits real native reads/writes; cloud
document providers are not native data roots. A SAF grant alone does not grant
native POSIX writes. Android/data owned by another package remains restricted.

BIOS import already probes a file descriptor and makes a small app-owned copy
because native BIOS loading is unreliable from SAF/removable storage. Retain
that compatibility path, bound the copy size, validate it, and use unique or
content-addressed names so no existing file is replaced. Never bundle BIOS or
original-game ISO files.

## Adopting an installation

Adopt the data root in place; do not move saves or textures. Show the selected
folder and explain that starting the emulator will use and update its settings
and saves. Require explicit user acceptance before initializing a populated root.
Cancellation leaves the prior selection and data untouched. Storage changes need
a process restart after native initialization; never attempt an in-process root
switch.

`ConfigStore.reconcileReusedFolder` can restore `armsx2-settings.json` or seed
from `PCSX2-Android.ini`. Preserve saved choices: several upstream migrations
otherwise change frame queues, affinity, OSD and graphics on first use. Also
guard upstream BIOS mirroring and asset copying from replacing user files.
App-private preferences, installed driver binaries and permission grants are not
automatically accessible across Android package IDs. Portable settings and input
profiles can be adopted; drivers must be imported again when their binary lives
in the original app's private storage. Never claim a complete private-app-data
migration from selecting a shared folder.

## Build and updates

Keep the pinned core and existing ccache restore keys. Cache Gradle downloads and
preserve local build directories for incremental work. Development builds restore an
explicit retained development key from an encrypted repository secret, pin its
certificate and record the actual signer. Production still
requires configured encrypted secrets; development APKs are not production releases.
Retain Settings bytecode and packaged DEX audits.

Disable the inherited ARMSX2 application updater in the standalone build. Future
application, game and texture update channels must be separate and must validate
package/signature, version and installation destinations independently.

## Installation services and remaining work

1. Source ZIP texture install: download to staging, validate archive paths and
   available space, detect the archive's top-level directory, show collisions,
   preserve custom textures, then commit into the selected root.
2. Evaluate incremental Git: measure checkout/index size, memory, Android-native
   library support and conflict behavior before choosing Git over file manifests.
3. ISO creation: `NextIso9660` and `NextIsoBuilder` implement bounded logical reads,
   release-hash-verified overlay staging, sequential writing and full output-file
   verification. A separate exclusively owned build directory holds partial output
   and recoverable staging. Input ISO/ZIP stay in place. `NextIsoTasks` uses the
   existing foreground installer service and launch/root guards; no emulator core
   or Windows tool is changed/used. See PHASE3_4_DEVELOPMENT.md for format limits.
   Patch ZIPs with PS2 ISO Builder `install.txt` are parsed by `NextPatchManifest`.
   The same writer maps declared replacements/additions/removals to the source
   inventory, checks optional source and payload hashes, and never executes ZIP
   scripts. Legacy `mod/` installers remain on their existing path.
4. Guided setup persists mode/step and detects existing installation folders under
   the selected root. It reuses consent-based adoption and native game/BIOS checks.
   Update availability queries are separate for app/game/textures; checks do not
   install content. ISO downloads default to GitHub latest; users can select older
   stable v17 releases. Requests snapshot release metadata and derive payload hashes
   only from a ZIP verified against the published asset digest. Texture checks use
   the selected release tag and immutable commit, reusing the bundled inventory
   when possible or building a bounded Git tree inventory. Measured profiles and
   unattended installation remain future work; manual overrides stay authoritative.

## Focused NEXT settings

`NextSettingsScreen` routes through the existing per-game SettingsViewModel and
InGameOverlay save path. Performance and Graphics expose the requested fields;
Controls, Hotkeys and On-Screen reuse upstream tabs. Controller device management
returns to NEXT Controls. Shared hotkeys/device preferences retain their original
scope. Platform Back owns NEXT settings key-back events, while gamepad B keeps
the native frontend path, avoiding Android predictive-Back double navigation.
`NextPerformanceDefaults` migrates raw profile JSON to version 2 once, preserving
the first preset's later edits and explicit graphics API choices. The native core
and the accepted cold-start disc-reader guard remain unchanged.

## Verification limits

CI compilation, host tests, APK metadata/signature/DEX audits and emulator UI
checks are distinct from physical ARM64 gameplay tests. NEXT 27 v17.1 gameplay,
SD-card behavior, driver performance, touch/controller input, Close/Reset and
save persistence require a physical-device acceptance pass. Record actual results
in DEVELOPMENT_LOG.md and the corresponding phase build-results document.
