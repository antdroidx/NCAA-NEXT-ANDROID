# Phase 1 acceptance plan

Record device model, Android version, page size, SoC, GPU driver, renderer,
game build and app APK hash with each device result. Host/CI results are not
physical-device results. The supplied original ISO is not the patched test game.

| Area | Procedure | Expected result |
| --- | --- | --- |
| Parallel install | Install NEXT while Extended RC4 remains installed | Separate package, icon, preferences and uninstall behavior |
| First start | Open app without game, BIOS or data | NCAA NEXT launcher explains required selections; no game auto-start |
| ISO in place | Choose patched NEXT 27 v17.1 from shared storage | Persistent read grant; no ISO copy/extraction; selected file shown |
| Unsupported ISO | Choose another game, invalid image, empty file | Clear rejection; previous selection retained |
| Version attestation | Select NCAA 06 image | Explicit patched-v17.1 confirmation; serial alone is not claimed to prove patch version |
| Picker cancel | Cancel ISO, BIOS and data pickers | Prior selections and files unchanged |
| BIOS | Pick a valid user-owned BIOS twice | Validated, bounded app-owned copy; duplicate content reused; no existing BIOS overwritten |
| Invalid BIOS | Pick arbitrary/oversized file | Rejected without replacing a working selection |
| Fresh shared data | Choose an empty internal shared folder | Real write probe succeeds; cards/states/textures/settings use that root |
| Existing data | Pick copied test installation containing cards, states, custom texture and settings | Show path and adoption confirmation before initialization; use files in place |
| Adoption cancel | Decline adoption | No selection change and no user file content changes |
| Existing settings | Import frame queue 0, affinity disabled, custom OSD/graphics and per-game overrides | Saved choices preserved; no automatic default migrations |
| Settings access | Open advanced emulator interface | Full settings, GPU driver importer, controllers, touch layout, cards and states accessible |
| ISO launch | Press Play | Existing VM launch path, correct serial/per-game settings, NEXT 27 loads |
| Close/relaunch | Play, close, then Play again | Completion barrier flushes; launcher remains usable; no native teardown race |
| Saves | Create in-game save and save state, close/reopen | Both persist in chosen root; prior files retained |
| SD card | Repeat setup/launch/save on removable storage | Works where OS grants native read/write access |
| SD removal | Unmount selected card, reopen app and attempt launch | Explicit access error/re-selection; no silent Android/data fallback |
| Revoked permission | Revoke all-files and/or ISO grant, reopen app | Access error and recoverable selection UI; stale path not booted |
| Root change | Select a different data root after engine init | Explain restart, persist accepted selection, restart before using new root |
| Custom textures | Hash sentinel custom texture before/after import and launch | No installer replacement; texture replacement modes remain available |
| Driver portability | Import folder referring to original app's private driver | Explain/re-import unavailable driver; no claim private driver binary migrated |
| External launch | Open supported disc URI from another frontend | Existing external-intent behavior retained |
| Offline | Disable network, run already configured installation | Launcher and gameplay do not require update/download services |
| Updates | Inspect app update UI | No ARMSX2 update installed over standalone package |
| 16 KB devices | Attempt only with verified 16 KB native build | Current 4 KB workflow alone does not establish compatibility |

Use disposable copies of saves/settings for destructive scenarios such as
unmounting during writes. Compare hashes for import/cancel scenarios before any
gameplay; running a game is expected to update its active saves and settings.
