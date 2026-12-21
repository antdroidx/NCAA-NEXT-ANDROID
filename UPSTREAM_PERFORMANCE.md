# Upstream performance comparison, 20 December 2026

Extended alpha-test3 builds the SgtBilko76/ARMSX2-3D fork at
`f4904cb5e3b322178e3815683e221f3ab9354d2e` (23 September). This is not a
checkout of current ARMSX2/ARMSX2. Main was inspected at
`cfc31261f047a79147de508d16b574cca1b7b891`; its latest stable release was
[3.0.4](https://github.com/ARMSX2/ARMSX2/releases/tag/3.0.4).
Dates do not establish how many commits the divergent fork is behind.

The user reports 130% or more emulation speed at 2x without the limiter. The
connected Odin's earlier 3x/Maximum/AA1 log contains roughly 51–60 FPS samples.
These are not matched scenes or a controlled emulator comparison. Resolution
sensitivity makes rendering work a priority, but does not measure the alpha
compatibility path's overhead by itself.

## Prepared backports: perf-test1

Branch `codex/upstream-performance-test` retains alpha-test3 and adds:

| Upstream commit | Confirmed missing in the pinned source | Change |
| --- | --- | --- |
| [7a07f32e](https://github.com/ARMSX2/ARMSX2/commit/7a07f32e4fdad8edeb5a5bd81e017d74d62f1fa0) | No CLUT read serial, last-palette memo or last-TFX-pipeline memo | Skip repeated palette hashes and pipeline hash-map searches when the input key is unchanged |
| [b6b8460b](https://github.com/ARMSX2/ARMSX2/commit/b6b8460bb4c22db36a98f707d9b5e19b1272b818) | `ActivateCommandBuffer` calls `vmaSetCurrentFrameIndex` | Update VMA once at begin-present, including skipped and surfaceless frames, avoiding repeated driver budget queries per command buffer |

These are adaptations of the upstream changes, attributed here and in the patch
script. The pipeline memo compares the existing complete selector, including the
Legacy opacity bit. DestroyResources invalidates it before destroying TFX pipelines.
The palette memo is keyed by expanded-CLUT read serial and palette size. Reset and
expanded-palette rewrites advance the serial; Clear drops the memo before the maps.
Lazy GPU palette initialization still occurs when a CPU-only hit later needs a
GPU texture. Failed pipeline handles remain failed; the compile/cache persistence
path is unchanged. VMA's internal allocation-triggered budget refresh is unchanged.

The test harness executes the production lookup and palette-clear methods against
counted cache/driver substitutes. It compares palette bytes and pipeline identity
with independent expectations across 40,000 randomized operations, palette sizes,
rewrites, resets, GPU upgrades, high selector bits and failed handles. Warm repeated
hits must avoid hash-map work. Source checks pin CLUT serial updates, full-selector
comparison, resource destruction order and VMA placement. It passes MSVC C++17
with warnings as errors and compiles for Android ARM64. CI additionally runs it
under ASan/UBSan and builds the complete APK. These checks do not exercise a real
Vulkan driver or Android resource destruction, nor establish an FPS improvement.

All alpha-test3 shader/policy and metadata repairs remain. The old atlas alpha
conversion remains disabled. The final loader passthrough guard still runs.
No settings, internal resolution, 128 MB support, memory cards or controls are
changed by this backport. The per-draw memory-budget call removal and lookup
caches reduce CPU/driver bookkeeping; they do not reduce pixel count at 3x.

## Larger candidates, requiring a separate integration

1. **Adreno 8xx / Turnip in-pass feedback with barriers.**
   [170ba005](https://github.com/ARMSX2/ARMSX2/commit/170ba0058beb1c4a8e0a38ea445ef7db83c9992a)
   selects a declared feedback loop with per-draw barriers instead of render-target
   copies on 8xx. Upstream reports Adreno 830 replay tests with fewer copies/passes
   and game-dependent gains. This closely matches the Odin's hardware and the copy
   path its log selects. Our fork lacks the newer self-read road-policy plumbing;
   removing its driver workaround alone is not this port. Preserve barriers and
   test the actual PurpleVK build, corrected title/controller/numbers, overlaps,
   DATE and gameplay. No NEXT gain is established by upstream's other-game tests.
2. **Texture-lookup memoization and invalidation generations.**
   [927beecf](https://github.com/ARMSX2/ARMSX2/commit/927beecf1f6e)
   remembers a draw's lookup and negative invalidations. It comes with later
   generation/coherency corrections (5e14107e, 7561c8de, 184ec588, b5c633ee).
   Port the dependency and correction series, including its differential tests;
   skipping invalidation incorrectly can return stale textures or alpha metadata.
3. **Vulkan readback scheduling.**
   [6ada8fd8](https://github.com/ARMSX2/ARMSX2/commit/6ada8fd89ef9) and
   [1d39ca93](https://github.com/ARMSX2/ARMSX2/commit/1d39ca93c204)
   adjust mid-frame submissions around readback waits. Requires the intervening
   renderer scheduling changes and a NEXT trace showing readback stalls. It is
   distinct from the render-target copies used for shader blending.
4. **Kept target snapshots.**
   [c3b18507](https://github.com/ARMSX2/ARMSX2/commit/c3b18507d6a9e10e7bb875f016a8dcd0eb2160b7)
   reuses copies only while the alpha bits read remain valid. It does not generally
   reuse copies for arbitrary color blending: those readers still copy privately.
   Thus it is not a direct cure for every copy forced by our opacity compatibility.

Newer ARM64 recompiler and thread-placement work also warrants a dependency audit,
but the current resolution-sensitive result makes the graphics candidates more
direct. Extended already includes fastmem, the ARM64 VIF copy backport, replacement
streaming/index efficiencies and bounded audio-affinity retries; those should not
be counted again as new upstream gains.

Dynamic pacing trades rendered frame rate for game speed in supported games;
frame generation adds displayed frames. Neither establishes faster execution of
NEXT's emulated workload. A full base update also requires revalidating Extended's
128 MB mappings and frontend/Settings bytecode fixes, not merely changing the
download URL.

## Device acceptance

Compare perf-test1 against alpha-test3 at the same resolution, driver, blending,
AA1, pack, power mode and temperatures. Use repeatable gameplay, warmed texture
and pipeline caches and several interleaved runs. Measure uncapped emulation
speed/frame time, not just capped 60 FPS. Check cold boot, save/load, repeated
close/relaunch and all four alpha scenes. A faster replay alone is not proof of
faster gameplay. Keep perf-test1 experimental until this comparison is complete.

## Build result

[Actions 50702127505](https://github.com/antdroidx/ARMSX2-EXTENDED-ANDROID/actions/runs/50702127505)
passed at `3888795f26f9c5934415c64701d2237c7374e0ae`, including source/host
checks, ASan/UBSan lookup tests, Android ARM64 compilation, full release build,
signing and APK bytecode audits. Downloaded and independently verified the
production certificate, package/version (128129 / 0.2.7-perf-test1), ARM64 ABI,
checksum and all packaged DEX invocation widths. Build metadata confirms
`upstreamGsEfficiency=true`, `legacyReplacementOpacity=true` and
`atlasAlphaConversion=false`.

APK SHA-256: `be74f3835fc080f787c068679b65ed32516baa10d6e5753a1f8271f2ec5a1b3b`.
This APK has not been installed or benchmarked on the connected Odin; no device
speed gain or cache/resource-lifecycle acceptance is claimed yet.

Additional CPU candidates inspected, not included: upstream
[eeac21ee](https://github.com/ARMSX2/ARMSX2/commit/eeac21eeb31bd827e0354c645d895ebe474b4340)
reduces IOP callee-saved register traffic under a checked register-pool contract;
[514d6dfd](https://github.com/ARMSX2/ARMSX2/commit/514d6dfdce238b024ec83e4d1272610964a9ab06)
batches COP2 MAC/STATUS updates across runs and touches synchronization seams,
allocator pools and compile-state snapshots. Their dependencies and guest-state
equivalence need their own audit; the IOP commit's M2 measurements are not Android
or NEXT results.
