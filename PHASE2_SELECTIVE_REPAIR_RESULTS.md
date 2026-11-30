# Selective repair correction — 0.2.1-phase2

November 28, 2026. User reported 204 missing, 5 conflicting and 55,431 matching
files while the app downloaded the full snapshot. Confirmed: 0.2.0 staging was
selective, but its Source ZIP network transfer and verification covered all files.

## Result

Partial network installations now request only reviewed missing/approved paths at
the pinned v17.1 commit, with bounded size and Git blob verification. Matching
and unapproved conflicts are never requested. Every selected file is verified
before the existing journaled transaction changes live files. Full-set installs
retain Source ZIP streaming; local ZIPs still require a complete scan. Both are
explicitly disclosed. Failed direct requests never silently fall back to a ZIP.

## Actual validation

- Local JVM: 76 tests, 75 passed, 1 Windows symlink privilege skip, no failures.
  Six added tests include the exact 204/5/55431 plan (only 204 provider calls),
  replacement backups, network failure, size/hash failures, cancellation and URL encoding.
- API 36 Android emulator: 23 tests, 22 passed, 1 optional external tar-fixture skip,
  no failures. All eight NEXT device tests passed, including a live GitHub repair:
  one missing official image downloaded and hash checked, conflicting local file
  preserved. The service took 15.286 seconds for that test including setup/preflight.
- Python: 18 tests, 16 passed, 2 host-C++ compiler skips, no failures. Five new
  read-only ISO audit tests cover hashes, bounds, endian checks, format and cycles.
- Final signed release build succeeded in 85 seconds using existing caches and
  verified RC4 prebuilt native libraries. Initial test/release build took 144 seconds;
  subsequent QA build/suite took 107 seconds. Earlier local command attempts failed
  on task naming, PowerShell property argument parsing and missing ANDROID_HOME;
  corrected before the successful builds. No source change was needed for those errors.
- Independently passed APK metadata/DEX/inventory checks, apksigner verification,
  and 4 KB ZIP alignment. All 14 native libraries match verified RC4 exactly;
  203,637 DEX invokes audited. No original ISO or BIOS bundled.
- Final release installed over 0.2.0 with adb install -r. Selected shared data root
  stayed /storage/emulated/0/Download/NEXT-QA; custom sentinel SHA-256 remained
  0a9cd4cd09f4cc2a4f970148ba7f21508a006ad1c9b844593860ef9c0cb2a404.
  Optional setup guide opened and displayed the current root and incomplete ISO/BIOS
  selections correctly. No crash-buffer entries in the observed release flow.

## Deliverable

`out/phase2-fix/NCAA-NEXT-Android-0.2.1-phase2.apk`, 50,765,674 bytes,
package org.ncaanext.android, versionCode 3. SHA-256:
`56f94efbb354978e81a6299ef90f0cc2549461148fcfa968a7fcc68db2f18251`.
Retained signer SHA-256:
`5ebc083bc7172d222baed10a4ad5d53d89bcbcab07ddefc739cb77c863aa4fd2`.
This is a locally built and tested APK; no new Actions run is claimed for this update.
Logs, XML, inventories and screenshots remain in ignored artifacts.

No physical device, 204-file live transfer, complete official pack installation or
NEXT gameplay test was performed. The exact 204-file case is synthetic; the Android
live network test covers one real official file and a preserved conflict. Network
resume/retries and physical SD-card acceptance remain future work. Phase 3/4 status
is documented separately in PHASE3_4_DEVELOPMENT.md; ISO creation is not implemented.
