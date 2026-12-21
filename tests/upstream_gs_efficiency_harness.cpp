// Production lookup methods run against counted cache/driver substitutes.
#include <array>
#include <cassert>
#include <cstdint>
#include <cstdio>
#include <map>
#include <memory>
#include <unordered_map>
#include <vector>
using u16 = uint16_t;
using u32 = uint32_t;
using u64 = uint64_t;
struct GSClut {
    std::array<u32, 256> pixels{};
    u32 serial = 0;
    u32 GetReadSerial() const { return serial; }
    operator const u32*() const { return pixels.data(); }
};
struct Renderer { struct { GSClut m_clut; } m_mem; } renderer;
Renderer* g_gs_renderer = &renderer;
constexpr unsigned MAX_CACHED_PALETES = 512;
struct GSTextureCache {
    struct Palette {
        std::vector<u32> pixels;
        bool gpu = false;
        unsigned uploads = 0;
        bool GetPaletteGSTexture() const { return gpu; }
        void InitializeTexture() { assert(!gpu); gpu = true; uploads++; }
    };
    struct PaletteMap {
        struct Map : std::map<std::vector<u32>, std::shared_ptr<Palette>> { void reserve(unsigned) {} };
        std::array<Map, 2> m_maps;
        std::shared_ptr<Palette> m_memo;
        u32 m_memo_serial = 0;
        u16 m_memo_pal = 0;
        unsigned searches = 0;
        std::shared_ptr<Palette> LookupPalette(u16 pal, bool gpu);
        std::shared_ptr<Palette> LookupPalette(const u32* pixels, u16 pal, bool gpu) {
            searches++;
            auto& result = m_maps[pal == 16 ? 0 : 1][std::vector<u32>(pixels, pixels + pal)];
            if (!result) { result = std::make_shared<Palette>(); result->pixels.assign(pixels, pixels + pal); }
            if (gpu && !result->gpu) result->InitializeTexture();
            return result;
        }
        void Clear();
    };
};
// PALETTE_LOOKUP
// PALETTE_CLEAR
using VkPipeline = u64;
constexpr VkPipeline VK_NULL_HANDLE = 0;
struct PipelineSelector {
    u64 low = 0, high = 0;
    bool operator==(const PipelineSelector& p) const { return low == p.low && high == p.high; }
};
unsigned pipeline_hashes = 0;
struct PipelineSelectorHash {
    size_t operator()(const PipelineSelector& p) const { pipeline_hashes++; return size_t(p.low ^ p.high); }
};
struct { template<class... T> void Warning(const char*, T...) {} } Console;
namespace Common { struct Timer {
    using Value = u64;
    static Value GetCurrentValue() { return 0; }
    static double ConvertValueToMilliseconds(Value) { return 0; }
}; }
struct ShaderCache { unsigned flushes = 0; void FlushPipelineCache() { flushes++; } } shader_cache;
ShaderCache* g_vulkan_shader_cache = &shader_cache;
struct GSDeviceVK {
    std::unordered_map<PipelineSelector, VkPipeline, PipelineSelectorHash> m_tfx_pipelines;
    PipelineSelector m_last_tfx_selector = {};
    VkPipeline m_last_tfx_pipeline = VK_NULL_HANDLE;
    u32 m_tfx_pipeline_compile_counter = 0;
    unsigned generation = 1, compiles = 0;
    VkPipeline CreateTFXPipeline(const PipelineSelector& p) {
        compiles++;
        return p.low == 777 ? 0 : generation * 1000000ULL + p.low * 2 + p.high + 1;
    }
    VkPipeline GetTFXPipeline(const PipelineSelector& p);
    void ResetForTest() {
        // DESTROY_RESET
        m_tfx_pipelines.clear();
        generation++;
    }
};
// PIPELINE_LOOKUP
static u32 random_state = 0x12345678;
static u32 random_value() { random_state = random_state * 1664525u + 1013904223u; return random_state; }
int main() {
    auto& clut = renderer.m_mem.m_clut;
    GSTextureCache::PaletteMap palettes;
    auto p = palettes.LookupPalette(16, false);
    for (int i = 0; i < 1000; i++) assert(palettes.LookupPalette(16, false) == p);
    assert(palettes.searches == 1);
    assert(palettes.LookupPalette(16, true) == p && p->uploads == 1);
    assert(palettes.LookupPalette(16, true) == p && p->uploads == 1);
    palettes.LookupPalette(256, false);
    assert(palettes.searches == 2);
    for (int i = 0; i < 20000; i++) {
        const u32 choice = random_value();
        if ((choice & 7) == 0) { clut.pixels[(choice >> 8) & 255] = random_value(); clut.serial++; }
        if ((choice & 127) == 1) clut.serial++; // Reset/rewrite with equal contents.
        if ((choice & 255) == 2) palettes.Clear();
        const u16 count = (choice & 16) ? 16 : 256;
        const bool gpu = (choice & 32) != 0;
        const auto result = palettes.LookupPalette(count, gpu);
        assert(result->pixels == std::vector<u32>(clut.pixels.begin(), clut.pixels.begin() + count));
        assert(!gpu || result->gpu);
        assert(result->uploads <= 1);
    }
    palettes.Clear();
    assert(!palettes.m_memo);
    GSDeviceVK device;
    const PipelineSelector first{10, 0}, alternate_alpha_mode{10, 1ULL << 38};
    const VkPipeline a = device.GetTFXPipeline(first);
    assert(device.GetTFXPipeline(first) == a); // Populate the upstream last-hit entry.
    const unsigned hashes_before = pipeline_hashes;
    for (int i = 0; i < 1000; i++) assert(device.GetTFXPipeline(first) == a);
    assert(pipeline_hashes == hashes_before && device.compiles == 1);
    assert(device.GetTFXPipeline(alternate_alpha_mode) != a);
    assert(device.GetTFXPipeline(first) == a);
    for (int i = 0; i < 20000; i++) {
        if (i % 311 == 0) device.ResetForTest();
        const PipelineSelector key{random_value() & 63, (random_value() & 1) ? 1ULL << 38 : 0};
        const auto value = device.GetTFXPipeline(key);
        assert(value == device.generation * 1000000ULL + key.low * 2 + key.high + 1);
    }
    const PipelineSelector failed{777, 0};
    assert(device.GetTFXPipeline(failed) == 0);
    assert(device.GetTFXPipeline(failed) == 0);
    device.ResetForTest();
    assert(!device.m_last_tfx_pipeline);
    assert(device.GetTFXPipeline(first) != a);
    assert(shader_cache.flushes > 0);
    std::puts("Production palette/pipeline lookups: 40,000 randomized operations, unchanged keys/content, lazy GPU uploads, failed handles, reset and warm-hit hash elimination passed");
}
