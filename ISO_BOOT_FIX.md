# ISO boot hotfix — 0.3.1-phase3

**Superseded:** the user reported that newly built 0.3.1 images still reach the
BIOS browser while an ImgBurn image boots. See [the 0.3.2 UDF correction](UDF_BOOT_FIX.md).

The 0.3.0 ISO creator and created-image handoff had two separate defects. The
hotfix corrects both, but actual game boot and gameplay remain unverified.

## Corrections

- The ISO writer recorded a sector-padded root-directory length (2048 bytes).
  RC4's InputIsoFile media heuristic interprets that value as CD media. The
  writer now records the logical directory length (322 bytes for this recipe)
  while retaining sector padding on disk. The generated image is detected as DVD.
- Created images were handed to the native core as `file://` URIs. Its filename
  path accepts ordinary filesystem paths or Android content URIs. The frontend
  now decodes local file URIs before native launch, including previously saved
  selections. Content URIs remain supported.
- Selection and launch reject images authored by the old creator with the bad
  media metadata and explain that they must be rebuilt.

Install the updated APK, then rebuild an ISO created by 0.3.0 using the original
game and official installer ZIP. Updating the app alone does not repair that ISO.
The original game, BIOS, existing settings, saves and custom textures are retained.

## Validation

- JVM suite: 92 tests, 90 passed, 2 optional/platform skips.
- Python suite: 19 tests, 17 passed, 2 host C++ skips.
- Android suite: 30 tests, 26 passed, 4 opt-in fixture skips.
- Explicit full Android foreground-service ISO creation passed (81.021 seconds).
  All 82 output files and system area were checked; the save sentinel survived.
- A separate native filename test passed on the Android-created image: serial
  SLUS-21214 and a nonzero boot ELF CRC were resolved through the native reader.
- Host and Android builds produced the same 3,816,511,488-byte image, SHA-256
  `b9712d543df6ea8b4b81200693e9e24633448d4fd6b99c1e9253d2eb6b2e6533`.
  Independent comparison found no payload changes or relocated files versus the
  earlier generated image; the correction changes filesystem metadata.
- Signed APK: 50,798,829 bytes, SHA-256
  `c9490c93da4410e552cdffe96cc56387d8f2dd4148d32228f52a60fb6640e54e`.
  All 14 native libraries match the RC4 baseline. Signing, alignment, manifest,
  DEX invocation and no-bundled-game/BIOS checks passed. Fresh overlay replay passed.
- Installing over 0.3.0 retained the selected shared data root and save sentinel.

## Actual game boot attempts

Testing used an x86_64 Android API 36 AVD translating the unchanged ARM64 core,
not a physical ARM64 device. The production emulator-detection guard was retained.
An opt-in instrumentation-only override was confined to the `.qa` package to
attempt real rendering; it is not included in the release APK.

Default SwiftShader OpenGL failed graphics initialization, SwiftShader Vulkan
terminated the host emulator, and host-NVIDIA OpenGL/software attempts aborted
on the GS thread. Host-NVIDIA Vulkan initialized its renderer but then crashed
on the CPU thread. The logs show the game ELF being read, which is not proof of
executing the game or reaching its title screen. These attempts do not establish
whether the repaired image boots on supported hardware. No physical-device or
gameplay success is claimed. Raw evidence is retained under ignored `artifacts/`.

An additional Vulkan run with EE/IOP/VU recompilers and fastmem disabled loaded
ELF CRC `19430209` and reported RUNNING, but its frame count stayed at 44 between
10, 25 and 90 seconds. The 25- and 90-second screenshots were byte-identical and
showed a black game area with emulator controls,
not a title/menu. This is a failed visual acceptance check even if basic native
state assertions pass. The smoke test now also requires advancing frame counts;
screenshots must still be reviewed before claiming actual game boot.
The stricter test compiled successfully; its rerun lost the AVD connection before
completion, so no passing result is claimed for that test revision.

## Remaining acceptance

Verify the repaired image reaches the NCAA NEXT title/menu and gameplay on a
supported ARM64 Android device. Keep physical-device boot, SD-card interruption,
and gameplay acceptance open until observed.
