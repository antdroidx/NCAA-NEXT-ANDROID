# Phase 3 and 4 development start

Started November 28, 2026, following the user's authorization. The selective
texture-repair correction takes priority in the 0.2.1 APK. Phase 3 is preparatory;
Android ISO creation is not exposed yet. Phase 4 starts with a setup checklist,
not an automated installer or measured performance presets.

## Official installer audit

Inspected the [v17.1 release](https://github.com/ncaanext/ncaa-next-27/releases/tag/v17.1)
asset `1-NEXT27-V17.1-ISO-INSTALLER.zip` (asset ID 775891666), 1,347,911,677 bytes.
Downloaded only to ignored local artifacts and independently checked SHA-256:
`e3e533e9ccd41adf9d400dc18cf8501d74bbe7a44dea87c3e81b2fe5838fa6c1`.
It has 31 ZIP entries, 2,628,436,307 uncompressed bytes including tools/scripts,
and 22 mod payload files excluding install.bat. Internal folder/readme names still
mention NEXT26; identify the release by pinned asset/digest, not those strings.

The current START.bat mounts/extracts the original ISO, copies the mod overlay,
removes DATA/*.qkl, MMNCDEMO, NETGUI, EACN, ONLINE, DATA/CAFE*.DAT and named online/
dorm assets, then invokes ImgBurn to rebuild a new ISO. It is a file-based process,
not a whole-image binary diff. The older
[creator repository](https://github.com/ncaanext/ncaa-next-iso-creator) has the same
general model, but is not the release specification. No downloaded scripts or
executables were run. ImgBurn is a Windows executable and no redistribution
license was present in the inspected archive/repository metadata. Do not bundle it
or attempt to execute Windows tooling on Android; dependency/license review stays open.

## Supplied images: read-only findings

`scripts/audit_next_iso.py` reads ISO9660 metadata and optionally hashes files
without extracting/copying game data or altering images. It rejects out-of-bounds
extents, endian mismatches, directory cycles and unsupported layouts. It currently
supports 2048-byte-sector primary ISO9660 and rejects multi-extent files; it is a
development audit tool, not Android creation code or proof of bootability.

| Input | Image bytes | Files | Volume label |
| --- | ---: | ---: | --- |
| NCAA_06_Football_Original.iso | 3,610,574,848 | 364 | empty |
| NEXT27.ISO | 3,817,209,856 | 85 | NEXT27 |

Both have SYSTEM.CNF and SLUS_212.14. The supplied patched example removes 279
paths, changes 20 file contents and relocates all 85 retained files. This supports
using logical file identities/extents rather than assuming a particular dump layout.
It does not prove that every possible dump is supported.

Compared all 22 official mod payloads against the patched example: 17 match by
SHA-256; five differ: DATA/ANIMDATA.DAT, DATA/LEAGUE.DAT, DATA/STRMDATA.DB,
DATA/UIS_ALL.DAT and SLUS_212.14. The example also retains zero-byte QKL entries
that the release script deletes. Treat it as an example, not the canonical v17.1
output. Use the verified official release payload for release-specific checks.
Detailed inventories/hashes remain in ignored artifacts/phase3-reference; neither
ISO nor their game contents are committed or bundled.

## Phase 3 implementation sequence

1. Specify supported original-image layouts, boot metadata and required original
   file identities. Check logical contents; whole-image hashes may be diagnostic
   but cannot be the only gate for differently laid-out valid dumps.
2. Build/test an ISO9660 reader and Android seekable input adapter. Keep the original
   in place. Non-seekable providers need a disclosed temporary-copy policy and storage
   estimate before proceeding.
3. Pin installer metadata/digest and derive a reviewed overlay/removal manifest.
   Reuse texture install path, hash, staging, progress and recovery concepts without
   changing the emulator core or running Windows scripts.
4. Implement a streaming ISO9660 writer: retained original files come directly from
   source extents; replacement payloads come from verified staging. Avoid extracting
   an entire original disc tree. Write a separate temporary output on user-selected
   shared storage/SD, verify, then finalize without overwriting an existing file.
5. Support cancellation, process death, disk-full and removable-media interruption.
   Never alter the source, saves or settings. Clean only owned temporary outputs.
6. Verify output filesystem, payload hashes, boot metadata and unchanged original
   file contents; test actual boot and gameplay before enabling the feature. Resolve
   any PS2 layout/ordering constraints from evidence, not assumptions about ImgBurn.

## Phase 4 initial implementation and remaining work

0.2.1 adds an optional Setup guide in the launcher. It shows current data-folder,
patched-game and BIOS selections, explains optional textures and uses the existing
readiness checks before reporting required files accessible. Existing pickers,
adoption consent and full emulator settings remain the authoritative actions.

Next steps are a resumable wizard with separate existing-installation/create-new
paths, user-selected storage and explicit replacement review. Add Phase 3 only once
its verification gates pass. Automatic existing-installation discovery is not done.

Performance profiles require measured physical-device evidence for each SoC/game
configuration. Record devices, renderer/drivers, workload and results; preview each
profile's exact setting changes and apply only on explicit choice. Keep global and
per-game manual overrides. No invented presets or automatic tuning ship here.

Independent app/game/texture update channels need separate pinned compatibility
metadata and availability checks. A new app version must not silently update the
game, replace custom textures or change emulator settings. This remains future work.
