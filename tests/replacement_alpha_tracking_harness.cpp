#include <cassert>
#include <cstdint>
#include <utility>
#include <vector>
using u8 = uint8_t;
constexpr std::pair<u8, u8> range(int low, int high)
{
    return {static_cast<u8>(low), static_cast<u8>(high)};
}
struct GSTexture { int pixel_sentinel = 7319; };
struct Source
{
    GSTexture* m_texture;
    std::pair<u8, u8> m_alpha_minmax;
    bool m_valid_alpha_minmax;
};
struct GSTextureCache
{
    struct SourceMap
    {
        std::vector<Source*> m_surfaces;
        void SwapTexture(GSTexture*, GSTexture*, const std::pair<u8, u8>&);
    };
};
// PRODUCTION_BODY
int main()
{
    // Both widening and narrowing matter: stale ranges can incorrectly eliminate
    // alpha tests, select a constant blend factor, or misclassify alpha > 128.
    for (auto bounds : {range(0, 255), range(128, 128), range(0, 128), range(255, 255), range(0, 0)})
    {
        GSTexture original, replacement, unrelated;
        Source a{&original, range(128, 128), true};
        Source b{&original, range(0, 255), false};
        Source c{&unrelated, range(17, 63), false};
        GSTextureCache::SourceMap map{{&a, &b, &c}};
        map.SwapTexture(&original, &replacement, bounds);
        for (auto* s : {&a, &b})
        {
            assert(s->m_texture == &replacement);
            assert(s->m_alpha_minmax == bounds);
            assert(s->m_valid_alpha_minmax);
        }
        assert(c.m_texture == &unrelated);
        assert(c.m_alpha_minmax == range(17, 63));
        assert(!c.m_valid_alpha_minmax);
        // Repeated async replacement of an already replaced cache entry.
        map.SwapTexture(&replacement, &original, range(37, 199));
        assert(a.m_alpha_minmax == range(37, 199));
        assert(a.m_texture == &original && b.m_texture == &original);
        assert(original.pixel_sentinel == 7319 && replacement.pixel_sentinel == 7319);
    }
    GSTexture a, b;
    GSTextureCache::SourceMap empty;
    empty.SwapTexture(&a, &b, range(0, 255));
}
