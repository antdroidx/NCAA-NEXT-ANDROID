# Standalone NCAA NEXT Android versioning

Package `org.ncaanext.android` uses versionCode `11`, versionName
`0.4.0-settings` (following 0.3.6: code 10, 0.3.5: code 9, 0.3.4: code 8, 0.3.3: code 7, 0.3.2: code 6, 0.3.1: code 5, 0.3.0: code 4, 0.2.1: code 3, Phase 2: code 2, Phase 1: code 1). It installs alongside Extended and has its own update order.
Increase versionCode for every newly distributed standalone APK. The application
version is independent of NEXT 27 game release version. Development builds use the
explicit development signer; production needs durable encrypted signing material.

## Inherited ARMSX2 Extended engine reference


Release candidate 0.2.5-RC4 uses Android versionCode 128124, following test6
(128123) and published RC3 (128117). Package and production certificate remain
unchanged. Increase versionCode for each newly distributed APK.

The experimental_fastmem workflow input retains its historical name and defaults
to true, explicitly approved by the user for public RC4 to match test6. Saved and
per-game Fastmem Off choices remain respected. Set the input false only for a
separate diagnostic soft-memory build.
