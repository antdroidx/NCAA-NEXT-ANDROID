# NCAA NEXT Android roadmap

## Phase 1 — standalone launcher

- [x] Clone target independently; confirm imported RC4 source baseline.
- [x] Audit build/patch ordering, Compose frontend, SAF and native storage.
- [x] Document architecture and storage/import constraints.
- [x] Start untouched baseline build; identify missing target signing secrets.
- [x] Add explicit development-signing mode without changing emulator behavior.
- [x] Verify a complete RC4 baseline APK build.
- [x] Establish independent package ID and NCAA NEXT branding.
- [x] Implement launcher, existing ISO/BIOS/data selection and direct launch.
- [x] Keep full emulator settings, library, drivers, input, saves and cards.
- [x] Confirm adoption before initialization; preserve existing files/settings.
- [x] Build and audit Phase 1 APK; provide artifact and exact results.
- [ ] Physical ARM64 device acceptance for NEXT 27 v17.1.

## Phase 2 — textures

- [x] GitHub Source ZIP installation with staging, traversal protection, storage
      estimates, cancellation and collision review.
- [x] Preserve custom overrides; installation manifest and rollback/recovery.
- [x] Compare incremental Git checkout/update costs against manifest downloads.
- [x] Repair partial installations with pinned individual-file downloads, accurate
      selected-file progress and explicit full-ZIP transfer disclosure.

- [ ] Full official-pack installation and NEXT gameplay acceptance on physical storage.

## Phase 3 — Android ISO creation

- [x] Start official v17.1 installer audit and read-only original/patched ISO comparison.
- [x] Establish file-based overlay/rebuild approach; do not require identical dump layout.
- [x] Audit official v17.1 installer; implement ISO9660 in Kotlin without bundling Windows tools.
- [x] Use the verified official payload as the release reference; retain supplied NEXT27.ISO as an example.
- [x] Validate logical original content; rebuild a separate image with progress and cancellation.
- [x] Verify every output file and keep original; owned staging cleanup and interrupted-build discard.
- [ ] Physical-device boot/gameplay and SD-card interruption acceptance.
- [x] Correct generated DVD metadata and local-file native launch handoff (0.3.1).
- [x] Add missing UDF 1.02 bridge sharing ISO extents; independently audit all payloads (0.3.2).
- [ ] Confirm repaired ISO reaches game title/menu; AVD attempts remain inconclusive.
- [x] User reports successful boot with the UDF-enabled 0.3.2 creator; device details unspecified.
- [x] Accept PS2 ISO Builder `install.txt` patch manifests with replace/add/remove operations and optional SHA-256 checks.

## Phase 4 — guided installation and profiles

- [x] Add optional setup guide/checklist using current selections and accessibility checks.
- [x] Resumable guided setup with existing-folder detection and import/create routes.
- [ ] Fully automated asset acquisition and expanded installation discovery.
- [ ] SoC profiles backed by measured device evidence; full manual overrides.
- [x] Separate app/game/texture availability checks and pinned compatibility metadata.
- [x] Latest stable v17 ISO/texture release selection with manual older-version override and verified payloads.
- [ ] Measured profile catalog and unattended asset acquisition.

## Phase 5 — maintenance

- [ ] Installation verification and repair with explicit replacement permission.
- [ ] Save/card/settings backup and restore, integrity checks and recovery UI.
- [ ] Device matrix, upstream compatibility checks and reproducible release signing.

## Wrapper settings experience

- [x] User confirmed 0.3.5 resolves cold-start BIOS fallback; keep it as the working baseline.
- [x] NEXT default preset: None deinterlacing, mipmapping Off, texture replacement On,
  async texture loading On, PS2 bilinear/trilinear, MTVU On; later choices remain editable.
- [x] Implement the supplied five-category wrapper settings menu, GPU driver import,
  advanced graphics grouping and responsive category navigation.
- [x] Add Legacy replacement, precache Off, Skip BIOS/GameDB/patches On and Vulkan
  defaults with a versioned migration that retains earlier customized choices.
- [ ] Physical-device settings, custom GPU driver and gameplay acceptance.
