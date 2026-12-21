# Legacy replacement opacity experiment (alpha-test3)

Tests 1 and 2 did not resolve the user's colour faults on the Odin 3 Portal with
Vulkan/Turnip, at Basic or Maximum blending. Test2 omitted the old size-based atlas
conversion. The title becomes briefly correct after START; numbers are dark instead
of red, logos vary with the background, and the white Xbox controller is purple.

## Evidence from the connected device

Captured GS dumps and screenshots of the dark title, team selection, USC uniform
preview and controller selection. The raw captures and pack assets remain local;
they are not committed to this repository. Device: Adreno 830, PurpleVK/Turnip
27.0.0-devel (git-4679de8e41), app 0.2.7-alpha-test2 (128127), Legacy mode, async
replacements enabled, Maximum blending. No rendering settings were changed during
capture. Screens were paused/resumed using the built-in GS dump action.

The title and controller draw both use `(Cs - Cd) * As + Cd`. The title's original
256-entry 32-bit palette has alpha 128 throughout. Its initial replacement image
has alpha 196..255. The original controller palette ranges from 0..128; the white
controller PNG ranges from 0..255. Both captured draws supply vertex alpha 127
with texture modulation, producing alpha 253 when replacement alpha is 255.

The GS blend multiplier is then `253/128`, or 1.9765625. Consequently the destination
term is negative. For a white controller texel modulated to RGB (239,233,219) over
a yellow (255,255,0) destination, the equation yields (223,211,432.9), clipping blue
to 255. This explains a route to the observed purple tint. Over a light background,
dark source channels can instead become negative and clip to black. This is a
specific, measurable compatibility mechanism. The on-device comparison below
tests that mechanism with identical captured GS input.

## Proposed change

Bound the interpolation multiplier to one for conventional opacity in explicitly
selected Legacy replacement mode. This is compatibility behaviour for legacy packs,
not a claim that all PS2 blend factors should be bounded: the GS can legitimately
use alpha above 128 for other effects.

The draw must be a replacement, use texture alpha, enable blending, and use exactly
`(Cs - Cd) * As + Cd` with colour clamping enabled. AA1, PABE and shuffles are
excluded. Current mode, original textures, unblended body draws, additive blends,
destination-alpha blends and fixed-factor blends retain their existing behaviour.
No serial, filename list, pixel-storage format or texture dimension selects it.

Only the colour interpolation factor is bounded. Sampled pixels, texture alpha,
alpha-test inputs and alpha written to the framebuffer remain intact. Thus a body
draw already using vertex alpha 64 does not acquire a second alpha reduction.
Both Vulkan and OpenGL shaders implement the same scalar helper. The CPU forces
the full shader blending path for selected draws, so hardware/mixed optimisation
does not reintroduce an unbounded factor. This also handles source alpha folded
to an AFIX constant by the existing optimiser. The selector bit is appended in
unused space, preserving existing selector field positions when it is zero.

The old atlas conversion remains disabled. The final build guard still requires
the replacement loader to match pinned upstream.

## Verification and remaining limits

The harness compiles the actual production eligibility function and both identical
GLSL scalar helpers (adapted only to use C++ `std::min`). It checks every A/B/C/D
combination, the excluded draw states, all texture-alpha bytes across multiple
vertex alphas and source/destination colours against an independent convex
interpolation reference, and the captured controller example.

The source patch applies to all six pinned renderer/backend/shader files. A local
glslang 16.7.0 check also compiled 64 full Vulkan/OpenGL ES shader variants across
the compatibility flag, source/constant factor selection, render-target alpha
scaling, destination format and alpha-test failure mode. For 32 disabled-path
controls, Vulkan SPIR-V matched upstream byte-for-byte and OpenGL ES preprocessed
shader tokens matched upstream. These checks establish source policy, compilation
and scalar arithmetic; they do not replace GPU tests.

Shader blending can cost additional destination
copies, especially on drivers without ordered framebuffer reads; overlapping
primitives and low-alpha edges require acceptance testing. Check menus, title,
logos, numbers, bodies, gear, fades, effects and Basic/Maximum blending. Stable
release defaults should not change until those checks pass.

This experiment couples opacity compatibility to the existing Legacy replacement
selection. A separate setting may be appropriate before promoting it for packs
that use legacy filenames but intentionally depend on GS factors above one.

## Test3 device comparison (20 December 2026)

GitHub Actions run [50686162446](https://github.com/antdroidx/ARMSX2-EXTENDED-ANDROID/actions/runs/50686162446)
built commit `4aed1a91cd45faa8eafa063fe59d6293e25df4e6`. Independently verified
versionCode 128128, package, ARM64 ABI, production signing certificate, checksum
and all packaged DEX invocation widths. Installed it over Test2 on the connected
Odin with the existing pack and PurpleVK driver. APK SHA-256:
`a611b412b5e4e0bff4f0120d3f365a6327dbdb973806f62edde9f64539d37b02`.

Replayed each of the four captured `.gs.zst` files directly through the Android
frontend under Test2 and Test3. Native logs confirm the captured serial/CRC loaded
the same game INI, replacement directory and Vulkan driver. Test2 reproduced the
reported faults. Tested Test3 with the game override set to Maximum (5), then
Basic (1) through the in-game UI. Both settings produced these visible changes:

| Captured scene | Test2 | Test3, Basic and Maximum |
| --- | --- | --- |
| PRESS START title | Black/clipped background, red-orange artwork | Green background, orange jersey and visible shaded detail |
| Controller selection | White controller tinted purple/blue | White/gray controller with colored Xbox buttons |
| USC logo | Purple over the selection background | Cardinal red |
| USC away uniform | Number 27 nearly black | Number 27 red; body, pants and gear remain visibly opaque in this preview |
| WSU/Washington selection | Logos distorted by their backgrounds | Source colors restored in the captured layout |

The normal library launch also reached the title with the corrected colors at
Basic blending; its speed display showed 100% there. This is a title-screen
observation, not a gameplay performance result. No PCSX2 reference capture,
OpenGL device run, full match, low-alpha edge acceptance, or other-game/current-pack
acceptance has been completed. These observations support this compatibility
mechanism for the reported scenes, not universal PS2 rendering correctness.
Raw captures and pack assets remain local and are not release attachments.
