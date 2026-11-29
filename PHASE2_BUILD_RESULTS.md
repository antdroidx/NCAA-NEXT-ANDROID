# Phase 2 build and test results — 2026-11-28

## Implementation

- Package remains `org.ncaanext.android`; versionCode `2`, version `0.2.0-phase2`.
- Official pinned Source ZIP download and local Source ZIP import, with the complete
  v17.1 inventory, streamed staging, collision review, protected custom paths,
  retained replacement backups and interrupted-install recovery.
- Foreground service, notification/cancellation, storage estimates and game/root
  guards. An explicit per-game control enables texture loading without changing
  unrelated settings.
- User-supplied shield icon, unchanged source pixels, adaptive padding/mask and
  monochrome fallback. The source PNG and supplied file both have SHA-256
  `c957f5bd11463048e5905dfbce5ddf8b93f08aa2510626ed797ebc5186f1ba6f`.
- No original ISO, BIOS or complete texture pack is bundled. The APK contains
  the 7,093,198-byte verification inventory and the authorized icon artwork.

See [PHASE2_TEXTURES.md](PHASE2_TEXTURES.md) for architecture and the incremental
Git evaluation. The existing RC4 native core and source patch chain remain.

## Repository/source checks

- The pinned official v17.1 tree contains 55,640 eligible textures totaling
  22,645,515,010 bytes. The generator handles GitHub's actually observed truncated
  recursive tree response by walking subtrees.
- Inventory SHA-256:
  `4389ca8ea429164c55844134852da0a1739381acd4d0f57cf012bb54af73e17b`.
- Pinned codeload Source ZIP HEAD returned HTTP 200 and the expected commit filename.
- Independently downloaded one official 132,405-byte image from the pinned commit;
  its Git blob hash and size match the inventory.
- Full source-overlay replay passed. The installer reuses existing texture-path
  validation and HTTPS handling, and does not change native emulation code.

## Automated tests

- Local Windows JVM suite: **69 passed, 1 skipped**, zero failures. The skipped
  test needs permission to create a filesystem symlink on Windows.
- CI Linux JVM suite: **70 passed**, including all 20 new texture installer tests.
- Android API 36 emulator suite: **21 passed, 1 skipped**, zero failures/errors.
  The optional inherited native tar.zst test needs external fixture arguments and
  was skipped; it is not new Source ZIP coverage.
- All **7 new Android tests** passed: ZIP extraction/moves, interrupted-commit
  rollback, pinned manifest/digest/count, symlink protection, ZIP64 entry count
  with 66,000 directories, foreground-service check/install with save preservation,
  and adaptive icon rendering.
- JVM cases cover preservation, explicit replacement backups, identical-file
  skipping, cancellation, space checks, missing/wrong/duplicate/traversal entries,
  unsafe directory payloads, symlinks, process death at multiple commit points,
  orphaned job creation, retryable recovery and concurrent file changes.
- Python audit suite locally: 11 passed, 2 skipped for the absent host C++ compiler;
  CI runs those native/host checks.

The broader Android run exposed inherited test assumptions: the obsolete zero-arg
Settings constructor, global-only PINE fields, float narrowing, newly serialized
shader parameter objects and a missing optional external tar.zst fixture. The test
overlay now follows the existing production contracts; it does not change the
emulator behavior to satisfy those tests. Initial failures and final passing runs
remain in the ignored local logs.

## APK and UI checks

First passing Phase 2 CI:
[46217872929](https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46217872929),
commit `c57087991e5637d196460bb9eee312a8c0a16164`. Its APK/build/audit step took
303 seconds. All 14 native libraries matched the verified RC4 baseline exactly.

That signed APK installed with `adb install -r` over Phase 1, preserving the selected
shared data root. Its certificate matches Phase 1:
`5ebc083bc7172d222baed10a4ad5d53d89bcbcab07ddefc739cb77c863aa4fd2`.
Development signing now comes from a retained encrypted repository secret, not a
branch-scoped cache. A verified local backup is outside the checkout. The temporary
key-transfer workflow was reverted and its encrypted transfer artifact removed;
no private signing key was committed or placed in the APK/release artifact.

On the installed release APK, observed:

- Preserved selected path `/storage/emulated/0/Download/NEXT-QA` after update.
- New texture section, notification permission flow and actual foreground-service
  inspection using the bundled official inventory.
- Correct preflight: 55,640 missing, zero conflicts/identical, about 21.6 GiB required.
- With only 3.9 GiB free on this emulator, installation is disabled before transfer.
- Existing custom-texture sentinel remained unchanged, SHA-256
  `0a9cd4cd09f4cc2a4f970148ba7f21508a006ad1c9b844593860ef9c0cb2a404`.
- Android-rendered shield preview inspected; badge fits the mask without cropping.
- No crash-buffer entries in the observed release UI flow.

Local logs, test XML, UI trees, screenshots and icon previews are under ignored
`artifacts/`. Final APK and verification results are appended below.

## Scope and remaining acceptance

These are synthetic installer fixtures and emulator checks, not a full official-pack
installation or a physical-device result. The complete 21.1 GiB pack was not
transferred/installed in this task. Actual SD-card removal, slow-network timeout,
full-pack texture loading in NEXT, physical controller behavior and performance
remain acceptance work. The RC4 core is unchanged; a 16 KB core is not added.

The user reported that Phase 1 seemed to work fine; device and exercised scenarios
were unspecified. This is recorded as user feedback, not a detailed physical-device
test matrix. Original ISO and BIOS files remain untouched. ISO creation is Phase 3.

## Final candidate

- Actions run [46220469390](https://github.com/antdroidx/NCAA-NEXT-ANDROID/actions/runs/46220469390)
  succeeded from `72ff933afbe38daf246dcd668542db98700d97be`; build/audit took 311 seconds.
- APK: `NCAA-NEXT-Android-0.2.0-phase2.apk`, version code 2, package
  `org.ncaanext.android`, non-debuggable. SHA-256:
  `06e5a8727ec4e5cb569f0463cabbb1cac34cee94731b2383f51771a560e1246b`.
- Downloaded artifact independently passed the APK verifier, signature verification
  and 4 KB zip alignment. All 14 native libraries match RC4 byte for byte;
  the DEX audit checked 203,423 invoke instructions. Bundled inventory digest and
  all 55,640 rows match the pinned manifest. No original game ISO or BIOS bundled.
- Signer SHA-256 remains
  `5ebc083bc7172d222baed10a4ad5d53d89bcbcab07ddefc739cb77c863aa4fd2`.
  Final CI JVM XML records 70 tests, zero failures/errors/skips.
- Final APK installed with `adb install -r` successfully. The selected shared
  data folder and custom-texture sentinel remained unchanged; the launcher now
  displays `0.2.0-phase2`. No crash-buffer entries in the observed flow.
- Local deliverables are in `out/phase2/`, including the APK, verification report,
  checksum and rendered shield icon preview. This documentation-only update
  follows the tested source commit; it changes no APK input.
