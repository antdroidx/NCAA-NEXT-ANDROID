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
- [ ] Audit official v17.1 installer files and ISO creator dependencies/licensing.
- [ ] Resolve five payload mismatches between supplied NEXT27.ISO and v17.1 installer;
      establish release-specific verification before enabling creation.
- [ ] Validate original image; patch to a separate output with progress and cancellation.
- [ ] Verify output and retain original until the user chooses to remove it.

## Phase 4 — guided installation and profiles

- [x] Add optional setup guide/checklist using current selections and accessibility checks.
- [ ] Automated setup wizard with existing-installation detection.
- [ ] SoC profiles backed by measured device evidence; full manual overrides.
- [ ] Separate app/game/texture update channels and compatibility metadata.

## Phase 5 — maintenance

- [ ] Installation verification and repair with explicit replacement permission.
- [ ] Save/card/settings backup and restore, integrity checks and recovery UI.
- [ ] Device matrix, upstream compatibility checks and reproducible release signing.
