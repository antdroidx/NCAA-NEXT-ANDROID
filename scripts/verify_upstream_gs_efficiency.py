"""Execute production cache lookups and pin VMA placement/lifetime wiring."""
from pathlib import Path
import subprocess
import tempfile
from patch_conservative_gs import function
from patch_upstream_gs_efficiency import FRAME_CALL, FILES, PALETTE


def generated_harness(root=Path('.')):
    sources = {p: (root / p).read_text(encoding='utf-8') for p in FILES}
    clut, clut_h, cache, cache_h, vk, vk_h = [sources[p] for p in FILES]
    assert clut.count('m_read_serial++;') == 2
    assert 'm_read_serial++;' in function(clut, 'void GSClut::Reset()')
    assert 'm_read_serial++;' in function(clut, 'void GSClut::Read32(')
    assert 'u32 GetReadSerial() const { return m_read_serial; }' in clut_h
    for field in ['m_memo;', 'm_memo_serial = 0;', 'm_memo_pal = 0;']:
        assert field in cache_h
    lookup = function(cache, 'std::shared_ptr<GSTextureCache::Palette> GSTextureCache::PaletteMap::LookupPalette(u16')
    assert lookup == PALETTE
    clear = function(cache, 'void GSTextureCache::PaletteMap::Clear()')
    assert clear.index('m_memo.reset();') < clear.index('map.clear();')
    destroy = function(vk, 'void GSDeviceVK::DestroyResources()')
    reset = 'm_last_tfx_pipeline = VK_NULL_HANDLE;'
    assert destroy.index(reset) < destroy.index('for (auto& it : m_tfx_pipelines)')
    assert 'PipelineSelector m_last_tfx_selector = {};' in vk_h
    assert 'VkPipeline m_last_tfx_pipeline = VK_NULL_HANDLE;' in vk_h
    # The real selector compares the whole key, including the alpha compatibility bit.
    assert 'operator==(const PipelineSelector& p) const { return BitEqual(*this, p); }' in vk_h
    assert vk.count('vmaSetCurrentFrameIndex(') == 1
    assert 'vmaSetCurrentFrameIndex(' not in function(vk, 'void GSDeviceVK::ActivateCommandBuffer(')
    present = function(vk, 'GSDevice::PresentResult GSDeviceVK::DoBeginPresent(')
    assert present.index('PresentResult::DeviceLost') < present.index(FRAME_CALL) < present.index('if (frame_skip)') < present.index('if (!m_swap_chain)')
    harness = (Path(__file__).resolve().parents[1] / 'tests/upstream_gs_efficiency_harness.cpp').read_text()
    return (harness.replace('// PALETTE_LOOKUP', lookup).replace('// PALETTE_CLEAR', clear)
            .replace('// PIPELINE_LOOKUP', function(vk, 'VkPipeline GSDeviceVK::GetTFXPipeline('))
            .replace('// DESTROY_RESET', reset))


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as tmp:
        cpp = Path(tmp) / 'lookups.cpp'
        exe = Path(tmp) / 'lookups'
        cpp.write_text(generated_harness())
        subprocess.run(['c++', '-std=c++17', '-Wall', '-Wextra', '-Werror',
                        '-fsanitize=address,undefined', '-fno-omit-frame-pointer',
                        str(cpp), '-o', str(exe)], check=True)
        subprocess.run([str(exe)], check=True, timeout=20)
    print('VMA update is once per present, including skipped/surfaceless frames; cache lifetimes verified')
