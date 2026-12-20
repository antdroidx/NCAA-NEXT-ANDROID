# NCAA NEXT 27 for Android

This is an ALL-IN-ONE installer and game launcher for NCAA Next 27. 

This app will:
1. Download and create a NCAA NEXT 27 ISO from the original NCAA 06 Football ISO (user supplied)
2. Download and Update Texture Graphics assets from NCAA NEXT 27 GitHub Repo
3. Automatically set up required PS2 settings, and simplify user settings for emulation
4. Launch Game directly from App Launcher

The App is both an installer, updater, and emulator all-in-one!

Created with the help of CODEX AI tools using source from NCAA Next 27 tools.

----

AI NOTES:

A standalone NCAA NEXT launcher using the ARMSX2 Extended 0.2.5-RC4 engine.
Application ID: `org.ncaanext.android`. It installs alongside ARMSX2 Extended.
Supports NEXT 27 installations on ARM64 Android 8+.
Physical-device gameplay acceptance remains pending.

Version 0.4.0 adds **NCAA NEXT Settings** to the wrapper: Performance, Graphics
Settings, Controls, Hotkeys and On-Screen Options. Performance exposes EE Cycle
Rate and EE Cycle Skip. Graphics groups the requested GPU/driver, resolution,
filtering, display, blending and advanced options in one screen, including custom
Vulkan driver import. All existing Controls, Hotkeys and On-Screen options remain
available. Wide screens show category navigation alongside the settings.
**More emulator tools** retains the full emulator drawer and library.

The NEXT profile defaults are None deinterlacing, hardware/software mipmapping Off,
texture replacement On using Legacy, async On, precache Off, PS2 bilinear/trilinear,
MTVU On, Skip BIOS On, GameDB fixes On and compatibility patches On. Vulkan is the
default unless the profile already explicitly selected another API. A versioned,
one-time migration adds the new defaults to existing profiles without resetting
previously migrated choices. Settings remain editable; profile backups retain the
migration marker and choices. Clearing overrides restores the starting defaults.
PLAY NCAA NEXT also retains its direct-boot policy.

Version 0.3.5 prevents background metadata/achievement probes from opening or
closing the shared ISO reader while a VM is starting, running, paused, or stopping.
An already-running probe finishes before launch can claim the reader. This fixes
the cold-start disc-reader race identified in the failed-boot log.

Version 0.3.4 adds **Replace outdated files without backup** beside the retained-backup
option. Only reviewed conflicting official paths are replaced. Temporary rollback
files protect an interrupted commit and are discarded after a successful update.
PLAY NCAA NEXT explicitly enables direct game boot in both the resolved settings
and staged game INI, so inherited full-BIOS settings cannot redirect it to the
memory-card browser. This boot policy does not rewrite saved emulator settings.

Version 0.3.3 defaults ISO installer downloads and texture checks to the latest
stable official v17 release. Choose an older version manually in either installer;
the choice applies to game and textures. ZIP selection stays manual after the
official download opens in your browser. Existing games are not updated automatically.

Version 0.3.2 adds the missing UDF 1.02 DVD filesystem alongside ISO9660.
See [UDF boot fix and test limits](UDF_BOOT_FIX.md); game boot acceptance remains open.
**Rebuild ISOs created by 0.3.0 or 0.3.1:** updating the app cannot repair an existing image.
The original game and official installer ZIP can be reused without downloading again.
Version 0.3.0 introduced Android ISO creation and a resumable **Setup guide**.
Version 0.2.1 introduced selective texture repair.
Partial network installs download only missing/approved files; fresh full installs
use the complete Source ZIP. See [Phase 3/4 development](PHASE3_4_DEVELOPMENT.md)
for ISO audit findings and the next implementation steps.

To create an ISO, open **Setup guide → Create from original game**. Choose a data
folder, then select your unmodified NCAA Football 06 USA ISO, a PS2 ISO Builder
`install.txt` patch ZIP or the legacy official installer ZIP, and a shared-storage/SD output folder. The app
resolves the actual ISO-INSTALLER.zip asset from GitHub instead of constructing its filename.
Legacy official ZIPs must match GitHub's published size and SHA-256 digest. Patch ZIPs
use the declarative PS2 ISO Builder format: replacements, additions, removals and
optional source/payload SHA-256 checks are reviewed and applied without executing
scripts. The v17.2 example is published at
https://raw.githubusercontent.com/antdroidx/PS2-ISO-Builder/main/examples/NEXT27-v17.2/install.txt.
An older version can be selected explicitly. A downloaded v17.1 installer can also
be verified offline using the bundled recipe. Review requirements before
creating; allow about 6.5 GiB of additional free space for mod staging, output and
safety margin. Source ISO and ZIP stay in place. Non-seekable/cloud ISO providers
are rejected rather than silently copying a disc image. After verification, select
**Use created ISO**, then continue to BIOS and optional textures. Keep your original
until you choose to remove it. Physical boot/gameplay and SD-card acceptance remain open.

**Updates & device** checks app releases, game releases and the texture repository
separately without installing anything. ISO creation snapshots the chosen release
and derives its file inventory from the verified ZIP. Texture checks resolve the
selected release tag to an immutable commit and verify downloaded Git blob hashes.
The bundled inventory is reused when that commit matches. Network errors are shown
without silently switching to an older release. Performance settings remain manual
until measured profiles are available.

## Setup

1. Install the development APK from the build artifact.
2. Select an **already patched** NEXT 27 ISO and confirm its version.
   The app reads the existing file; it does not copy the ISO. Disc serial checks
   identify NCAA Football 06, but cannot prove the patch version.
3. Select a data folder in internal shared storage or on a supported SD card.
   Grant Android file access when requested. To adopt an existing installation,
   select its root containing `memcards`, `sstates`, `textures` and settings.
   Review and accept the folder/settings adoption prompt. Files stay in place.
4. Extract any BIOS ZIP first, then select your own PS2 BIOS image (for example ROM0).
   The app validates a bounded, content-addressed copy
   in private internal storage; it does not replace existing BIOS files.
5. Press **Play NCAA NEXT**. Use **Emulator settings & controls** for the full
   existing settings interface, GPU drivers, controller mapping, touch controls,
   memory cards and save states. The full emulator library remains available.

Changing the data root after engine initialization requires an app restart.
Missing media or revoked access must be resolved before launch; the app does
not silently switch an existing installation to Android/data. Folder adoption
cannot read another app's private preferences or driver binaries. Portable
settings can be restored from the folder; private GPU drivers need re-import.
Do not run two emulator apps against the same saves at the same time.

6. In **NEXT 27 TEXTURES**, check the selected official release pack or select a downloaded
   GitHub Source ZIP. Review missing/conflicting counts and storage requirements.
   Keep existing files by default, or explicitly approve replacements with backups.
   Once setup is complete, use **Enable textures for NCAA NEXT** if texture loading
   is disabled. Other emulator settings remain unchanged.

No original game ISO or PS2 BIOS is bundled. Texture images are downloaded only
when requested. The APK includes a texture verification inventory and can resolve
new inventories from the selected official release. ISO creation and selective repair
require explicit user actions; unattended game installation and automatic APK updates
are not enabled. The local original ISO supplied
for development remains untouched.

## Build

This is an ordered patch overlay on pinned upstream
`SgtBilko76/ARMSX2-3D@f4904cb5e3b322178e3815683e221f3ab9354d2e`.
The original emulator repository is not modified.

Run **Full ARMSX2 NCAA NEXT Native Build** with:

- `standalone_frontend=true`
- `enhancements=cpu-audio`, `experimental_fastmem=true` (RC4 defaults)
- `development_signing=true` for an update-compatible development APK; production requires separate signing secrets
- `reuse_rc4_native=true` for frontend iteration using hash-verified RC4 binaries
- `reuse_rc4_native=false` for a complete native build

The clean RC4 rebuild is recorded in [baseline/rc4.json](baseline/rc4.json).
Frontend iteration verifies that all recorded overlay inputs are unchanged and
that every packaged native library matches that baseline. The build cache and
original Actions artifact supply the verified APK; if both expire, use a full
native build and establish a new verified baseline before reusing its binaries.
The standalone development key is retained in encrypted repository secret
`NCAA_NEXT_DEVELOPMENT_KEYSTORE_BASE64` and backed up outside this checkout. CI
pins its certificate to preserve Phase 1 update compatibility across branches.
A missing/different key fails the build instead of silently creating a new signer.
Production distribution still requires its own signing policy and secure backup.

For local work, extract the pinned upstream ZIP, then run. Local builds use the
local signer; use a separate application ID for QA, or configure the retained
standalone key before attempting to update a CI-signed installation:

```text
python -X utf8 scripts/prepare_source.py PATH_TO_SOURCE --standalone
python -X utf8 scripts/prepare_prebuilt_rc4.py VERIFIED_RC4_APK PATH_TO_SOURCE
```

Build from `PATH_TO_SOURCE/platforms/android` with JDK 21 and Android SDK 37:

```text
./gradlew :app:assembleGithubRelease :app:testGithubDebugUnitTest -Parmsx2.applicationId=org.ncaanext.android -Parmsx2.appLabel="NCAA NEXT" -Parmsx2.versionCode=2 -Parmsx2.versionName=0.2.0-phase2
```

Omit the prebuilt preparation step for a full native build; that also needs the
NDK, CMake, Rust Android target and shaderc dependencies from the workflow.
See [architecture](ARCHITECTURE.md), [roadmap](ROADMAP.md),
[development log](DEVELOPMENT_LOG.md), [acceptance plan](PHASE1_TEST_PLAN.md)
and [inherited RC4 engine notes](RELEASE_NOTES_RC4.md).

The native engine retains 128 MB EE RAM, selectable fastmem, upstream folder-card geometry,
Auto/Legacy/Current texture methods, index and streaming changes, NCAA filtering
defaults, CPU/audio/VIF improvements and the RC4 lifecycle fixes. Known inherited
issue: NEXT Press Start artwork can appear too dark. The current workflow builds
a 4 KB core; 16 KB device compatibility is not established.

## Phase 2 texture installation

The pinned v17.1 inventory contains 55,640 official textures (22,645,515,010
bytes, about 21.1 GiB). A new installation needs about 21.6 GiB free including
staging margin. An existing installation stages only missing files and approved
replacements. The Source ZIP still transfers as a whole; this is not an incremental
network updater.

The background task verifies Git blob hashes while streaming directly into
staging on the selected volume. It keeps no extra ZIP copy. It never writes to
`user-customs` or hidden folders. Approved replacements keep their originals in
`.ncaa-next-textures/job-.../backup`; backups are retained. Interrupted downloads
can be discarded with **Recover interrupted installation**; interrupted commits
restore originals from the journal. Automatic transfer resume is not included.

The shield app icon uses the supplied artwork unchanged, with Android adaptive
mask padding and a themed monochrome fallback. See [Phase 2 architecture and Git
evaluation](PHASE2_TEXTURES.md) and [Phase 2 validation](PHASE2_BUILD_RESULTS.md).
