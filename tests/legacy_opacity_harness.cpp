#include <algorithm>
#include <cassert>
#include <cmath>
#include <cstdint>
using u32 = uint32_t;
// POLICY
// GLSL_FACTOR
int main()
{
    assert(UseLegacyReplacementOpacity(true, true, true, true, false, false, false, true, 0, 1, 0, 1));
    for (u32 a = 0; a < 3; ++a)
        for (u32 b = 0; b < 3; ++b)
            for (u32 c = 0; c < 3; ++c)
                for (u32 d = 0; d < 3; ++d)
                    assert(UseLegacyReplacementOpacity(true, true, true, true, false, false, false, true, a,b,c,d)
                        == (a == 0 && b == 1 && c == 0 && d == 1));
    // Native/current mode, originals, vertex-only alpha, unblended draws,
    // coverage, PABE, shuffles and wrap arithmetic retain the original path.
    for (unsigned disabled = 0; disabled < 8; ++disabled)
    {
        bool inputs[] = {true, true, true, true, false, false, false, true};
        inputs[disabled] = !inputs[disabled];
        assert(!UseLegacyReplacementOpacity(inputs[0],inputs[1],inputs[2],inputs[3],inputs[4],inputs[5],inputs[6],inputs[7],0,1,0,1));
    }
    // Independent reference: conventional interpolation is a convex combination.
    // Validate after GS modulation, including vertex alpha 64 used by other assets.
    for (int texture = 0; texture <= 255; ++texture)
        for (int vertex : {0, 1, 63, 64, 127, 128, 255})
        {
            const int stored_alpha = std::min(255, texture * vertex / 128);
            const float factor = LegacyOpacityFactor(static_cast<float>(stored_alpha) / 128.0f);
            for (int source : {0, 17, 80, 127, 200, 239, 255})
                for (int destination : {0, 37, 128, 220, 255})
                {
                    const int coverage = std::min(stored_alpha, 128);
                    const int expected = (source * coverage + destination * (128 - coverage)) / 128;
                    const int actual = static_cast<int>(std::trunc(static_cast<float>(source - destination) * factor + static_cast<float>(destination)));
                    assert(actual == expected);
                    assert(actual >= std::min(source, destination) && actual <= std::max(source, destination));
                }
        }
    // Actual captured controller inputs: replacement A=255, vertex A=127.
    const float native_factor = 253.0f / 128.0f;
    assert(static_cast<int>((219 - 0) * native_factor) > 255); // blue clips on yellow
    assert(static_cast<int>((219 - 0) * LegacyOpacityFactor(native_factor)) == 219);
    assert(LegacyOpacityFactor(127.0f / 128.0f) == 127.0f / 128.0f);
    assert(LegacyOpacityFactor(0.0f) == 0.0f);
}
