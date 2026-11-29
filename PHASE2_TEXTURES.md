# Phase 2 — verified NCAA NEXT texture installation

## Source and inventory

The app targets the [official v17.1 texture repository](https://github.com/ncaanext/ncaa-next-27/tree/v17.1)
at commit `e6e7704e288f1703c647028cdf13976d697efee3`. It does not follow a moving
`main` branch or label every future pack compatible with the current game.

The bundled inventory contains **55,640 textures**, **22,645,515,010 bytes**
(about 21.1 GiB), excluding protected `user-customs`, hidden paths and non-texture
metadata. It contains paths, sizes and Git blob IDs, not the images themselves.
Its SHA-256 is `4389ca8ea429164c55844134852da0a1739381acd4d0f57cf012bb54af73e17b`.
The generator walks subtrees when GitHub truncates a recursive tree response;
the top-level recursive response was in fact truncated during this audit.
Generation uses authenticated `gh` locally; the app requires neither a GitHub
account nor an embedded token.

The official `installer-data.json` reports `total_size: 22.5`, but also contains
explicitly legacy release variables referring to NEXT 26. The installer uses the
pinned complete inventory instead of those legacy version/path fields. A HEAD
request to the pinned codeload ZIP returned HTTP 200 and the expected commit ZIP
filename. The server did not declare a compressed Content-Length, so the UI
reports verified file progress rather than inventing a download size.

## User flow

1. Choose the existing shared/SD data root in the launcher.
2. Check official v17.1 textures, or select a previously downloaded official
   Source ZIP. This first checks local files and shows missing, conflicting and
   matching counts. A fresh root avoids a redundant 55,640-file filesystem scan.
3. Review staging space. A fresh install needs about 21.6 GiB including a 512 MiB
   margin. Existing installations stage only missing files and approved changes.
4. The default action installs missing files while keeping existing conflicts.
   A separate confirmation permits replacing conflicting official paths after
   backup; the UI shows their count and sample paths.
5. Enable texture loading explicitly for NCAA NEXT if desired. This updates only
   its `SLUS-21214` game setting; it does not change performance profiles or other
   saved options. This control becomes available after emulator setup completes.

`user-customs`, hidden paths, unrelated textures, save files and emulator settings
are outside the installer's write set. Keeping conflicting files can preserve
intentional edits, but means the destination is not a byte-exact official pack;
the completion record reports how many local files were preserved.

## Streaming and integrity

The installer reuses the existing HTTPS redirect helper and texture path/collision
policy. The original catalog installer's whole-folder swap is deliberately not
used for this merge flow, since a folder swap would replace custom contents.

ZIP entries stream into app-owned staging on the selected data volume, with no
downloaded archive copy and no second full extraction copy. Files that already
match do not get staged again. For each official image, the installer verifies
the expected byte count and Git blob hash (`SHA-1("blob <size>\0" + bytes)`). ZIP
CRC checks and a complete manifest count also apply. SHA-1 here matches Git's
content identity; it is not advertised as a modern independent publisher signature.

Archive paths are validated before filtering, including metadata and directory
entries. Absolute/parent/backslash paths, duplicate or case/Unicode-equivalent
destinations, unexpected official textures, payload-bearing directory entries,
oversized entries and incomplete/wrong-version archives are rejected. Non-texture
data has separate bounds. Existing destination symlinks are rejected; cleanup
uses a filesystem walk without following links. ZIP64 entry-count behavior is
tested on Android with a synthetic archive exceeding 65,535 entries.

The entire Source ZIP still transfers even when only some files need staging.
HTTP transfer resume and incremental network updates are not implemented here.
A user-selected ZIP stays in its original location; the installer does not delete
user archives.

## Commit and recovery

The reserved `.ncaa-next-textures` folder has an ownership marker and a file lock.
Each job gets a unique directory containing state, staged files, a durable write
plan, the inventory, and retained backups of approved replacements. Existing
unowned metadata folders are not silently cleared.

Only after the complete incoming inventory verifies does the installer commit.
The full operation list is flushed before the first move. Before each change it
checks that the destination still matches the reviewed local hash. Originals
move to backup; staged files move into place without a replace-existing flag.
Game launches, BIOS boots and data-root changes are blocked while installation
is active. Cache invalidation targets the existing generated texture-index names.

Ordinary commit failures trigger rollback. After process interruption, the
launcher detects a pending job and offers recovery before play. Recovery uses
the journal, staged-file locations and hashes to restore originals. If another
program modified a file after the interruption, recovery keeps that file and the
backup and reports the conflict rather than overwriting it. Interrupted staging
is discarded; there is no automatic re-download or claim of transfer resume.
Completed replacement backups are retained; automatic backup deletion and a
general undo/repair UI remain maintenance work.

This is process-interruption recovery with integrity checks, not a guarantee
against every filesystem or hardware power-loss failure. If storage becomes
unavailable, restore access before attempting recovery. Use one writer at a time
for the same installation.

## Android lifecycle

A non-exported `dataSync` foreground service owns the operation, notification,
cancellation and bounded partial wake lock. The work does not belong to a screen
coroutine and therefore is not abandoned when that screen unmounts. Cancellation
is available during inspection/streaming; it is disabled during commit/recovery.
Android 15+ applies a six-hour background data-sync limit; the timeout handler
requests cancellation and stops the service, leaving the journal available for
recovery if the process is terminated. See Android's [service type](https://developer.android.com/develop/background-work/services/fgs/service-types#data-sync)
and [timeout](https://developer.android.com/develop/background-work/services/fgs/timeout) documentation.

## Incremental Git evaluation

The [official desktop downloader](https://github.com/ncaanext/ncaanext-textures-downloader-v2)
uses Git for initial setup and has GitHub tree/blob-based comparison/update code,
including handling truncated trees and protecting user-customs. That code is a
useful behavioral reference, but its Tauri/Rust desktop application and bundled
Windows Git are not Android components.

| Strategy | Storage/network implications | Android implications |
| --- | --- | --- |
| Source ZIP merge, implemented for full installations/local archives | No persistent ZIP or Git object store; stages only needed files, transfers the whole snapshot | Reuses Java streaming ZIP, existing HTTPS/path helpers and native directory access |
| Native Git or JGit checkout | Keeps a working tree plus object/index data; shallow/filter/sparse options reduce history but do not eliminate current-image object storage | Adds Git integration, pack/index memory, cleanup and conflict semantics; must benchmark on actual SD storage |
| Pinned manifest plus selected-file downloads, implemented in 0.2.1 repairs | Transfers/stages only missing or explicitly approved conflicting files; no Git store | Reuses bundled pinned manifest and transaction journal; failures stop without full-archive fallback |

Measured audit inputs: 55,640 tracked official images totaling 21.1 GiB; GitHub's
repository metadata reported `size=11007353` KiB (about 10.5 GiB). The latter is
GitHub's repository-size field, not a measured shallow clone, archive size or
Android memory benchmark. No full Git clone or Git performance comparison was
performed. The next update experiment should compare manifest deltas against
shallow filtered Git on a physical device before adding a Git runtime. For now,
the manifest approach avoids creating a permanent Git object store alongside
the installed texture collection.

## Branding and signing

The app icon uses the supplied shield PNG without altering its pixels. Android
XML applies safe-zone padding, a dark background and adaptive mask; a monochrome
shield fallback supports themed icons. The original file remains unchanged.

Version `0.2.1-phase2` / code `3` updates the Phase 1 and Phase 2 packages. The same standalone
development certificate is retained in an encrypted repository secret and a
local backup. CI fails when the expected key is unavailable or its certificate
differs; branch cache eviction no longer silently changes update identity.
The original emulator's production key is not used. These remain development
APKs, and production distribution still needs its own signing policy.

## Selective repair correction (0.2.1)

The 0.2.0 network source always streamed the complete archive, even when preflight
selected only 204 missing files. Staging was selective, but bandwidth/CPU were not.
For a partial network installation, 0.2.1 opens only selected paths from
raw.githubusercontent.com at the inventory's exact commit. Each response is bounded
by the expected length and verified against its Git blob hash before any live move.
Default repairs never request matching files or conflicting files. Approved conflicts
reuse backup/rollback semantics. All selected downloads must finish before commit.
Progress counts selected files; transfer choice and size are disclosed before starting.
When every official file is selected, the full archive remains more efficient than
55,640 HTTP requests. User-selected ZIPs still require a complete local archive scan.
There is no silent fallback from direct downloads to the full archive. Network errors
discard this attempt's staging; resuming incomplete downloads is not yet implemented.
