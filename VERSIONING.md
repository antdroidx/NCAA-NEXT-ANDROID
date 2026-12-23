# Standalone NCAA NEXT Android versioning

Package `org.ncaanext.android` uses versionCode `19`, versionName
`0.4.8`, following 0.4.7 (code 18). Its emulator core is ARMSX2 Extended 0.2.7.
It installs alongside Extended and has its own update order.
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
