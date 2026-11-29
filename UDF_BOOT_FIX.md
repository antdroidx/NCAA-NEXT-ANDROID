# ISO9660/UDF bridge — 0.3.2-phase3

**User acceptance update, November 29:** the user reports that 0.3.2 worked after
rebuilding. This confirms successful boot in the user's reported setup; device,
renderer and gameplay duration were not supplied. It does not change the local
AVD results below or constitute physical-device testing by the development agent.

The user confirmed that a newly created 0.3.1 ISO falls back to the BIOS browser,
while an ImgBurn-created image boots in the same application. This rules out
reusing the old 0.3.0 image as the explanation for that report. The earlier fixes
were insufficient; game boot must not be marked accepted.

## Missing filesystem

Read-only inspection found UDF recognition descriptors (`BEA01`, `NSR02`,
`TEA01`) and a UDF anchor at sector 256 in both the original game and NEXT27.ISO.
The 0.3.0/0.3.1 writer emitted only ISO9660 and used these sectors for other data.
Native ISO9660 serial/ELF probes therefore did not establish PS2 DVD compatibility.

PCSX2 documents DVDs as typically ISO9660 with UDF 1.02 in its
[disc documentation](https://pcsx2.net/docs/setup/discs/). The
[mkps2iso project](https://github.com/N4gtan/mkps2iso) provides a PS2 DVD authoring
reference, including the bridge, descriptors, partition, file entries and anchors.
That reference was inspected locally; no third-party authoring binary is bundled.

`NextUdfBridge.kt` now writes a UDF 1.02 bridge with primary/reserve descriptors,
closed logical volume integrity metadata, sector-256 and final-sector anchors,
file-set and file-entry descriptors, compressed Unicode names, allocation
descriptors and CRC/checksum tags. ISO9660 and UDF share file extents, so game
data is written once. Added metadata costs 666 KiB for this recipe.

The creator checks both namespaces, file lengths and physical extents before
finalizing. Selecting or launching an app-authored ISO without a matching UDF
bridge now requests rebuilding. Existing third-party ISO selection remains intact.
The emulator core, manual settings, saves, BIOS, originals and textures are retained.

## Validation

- JVM: 94 tests, 92 passed, 2 optional/platform skips. Includes missing/corrupt UDF,
  empty-file and multi-sector directory cases. A synthetic ZIP fixture was made
  deterministic after an archive-timestamp-dependent test failure.
- Python: 19 tests, 17 passed, 2 host C++ skips.
- Android regression: 30 tests, 25 passed, 5 opt-in fixture assumptions skipped.
  Full native serial/ELF filename probing ran against the Android-created image.
- Explicit full Android foreground-service creation: passed, 126.359 seconds,
  including all output payload checks and save-sentinel preservation.
- Host and Android generated identical 3,817,193,472-byte images, SHA-256
  `cf44862cb33b9526d60b43787afabf3af17345fa7a230adf17f8ee0a218b013f`.
- Independent pycdlib 1.22.0 read every UDF file and compared its SHA-256/length
  with ISO9660: all 82 files matched. The small synthetic fixture also passed.
  `scripts/audit_next_udf.py` performs this read-only audit without extraction.
  CI now audits the synthetic fixture with that independent reader.
- Fresh pinned-source overlay replay passed; 17 Kotlin/assets plus the runtime
  launch boundary matched the compiled source.
- Signed APK: 50,806,145 bytes, SHA-256
  `bdd464c9c7c669ab3b676634a24f7e3117521e7911faa89e04d72093484130db`.
  Package/version, DEX invocation, manifests, signature and 4 KiB alignment checks
  passed. All 14 native libraries match RC4. No game ISO or BIOS is bundled.

## Rebuild instructions and remaining acceptance

Update to 0.3.2, then create a fresh image from the same original game and official
v17.1 installer ZIP. Neither source needs downloading again. Updating the app does
not add UDF to an existing image. Keep the working ImgBurn image available.

Physical ARM64 Android boot/title/menu/gameplay acceptance remains open. An x86_64
AVD uses ARM64 translation and a QA-only emulator-guard override; its results are
not physical-device results. Filesystem and executable checks alone are not proof
of game boot. No successful desktop or physical-device boot is claimed here.

The explicit 90-second Vulkan/interpreter AVD run loaded CRC `19430209` and
reported frame counts 200 at 10 seconds and 241 at both 25 and 90 seconds.
Basic state/advancing-frame assertions passed, but screenshot review **failed
visual acceptance**: 25- and 90-second output remained black with emulator
controls. No title screen/menu/gameplay pass is claimed. Logs and screenshots are
retained locally under ignored `artifacts/udf-*`; no BIOS or game data is uploaded.
