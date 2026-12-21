"""Exercise the production policy and both actual GLSL factor helpers."""
from pathlib import Path
import subprocess
import tempfile
from patch_conservative_gs import function
from patch_legacy_opacity import POLICY, SETTER, SHADER_HELPER, SHADER_USE


def generated_harness(root=Path('.')):
    renderer = (root / 'pcsx2/GS/Renderers/HW/GSRendererHW.cpp').read_text(encoding='utf-8')
    policy = function(renderer, 'static bool UseLegacyReplacementOpacity(')
    assert policy == POLICY.rstrip()
    assert SETTER in renderer
    assert 'GSConfig.UseDebugBlend || m_conf.ps.legacy_opacity;' in renderer
    helpers = []
    for path in ['bin/resources/shaders/vulkan/tfx.glsl', 'bin/resources/shaders/opengl/tfx_fs.glsl']:
        s = (root / path).read_text(encoding='utf-8')
        assert SHADER_HELPER in s and SHADER_USE in s
        helpers.append(function(s, 'float LegacyOpacityFactor('))
    assert helpers[0] == helpers[1]
    device = (root / 'pcsx2/GS/Renderers/Common/GSDevice.h').read_text(encoding='utf-8')
    assert 'u32 legacy_opacity : 1;' in device
    for path in ['pcsx2/GS/Renderers/Vulkan/GSDeviceVK.cpp', 'pcsx2/GS/Renderers/OpenGL/GSDeviceOGL.cpp']:
        s = (root / path).read_text(encoding='utf-8')
        assert 'PS_LEGACY_OPACITY' in s and 'sel.legacy_opacity' in s
    harness = (Path(__file__).resolve().parents[1] / 'tests/legacy_opacity_harness.cpp').read_text()
    return harness.replace('// POLICY', policy).replace('// GLSL_FACTOR', helpers[0].replace('min(', 'std::min('))


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as tmp:
        cpp = Path(tmp) / 'opacity.cpp'
        exe = Path(tmp) / 'opacity-test'
        cpp.write_text(generated_harness())
        subprocess.run(['c++','-std=c++17','-Wall','-Wextra','-Werror',str(cpp),'-o',str(exe)],check=True)
        subprocess.run([str(exe)],check=True,timeout=20)
    print('Legacy opacity: equation scope, excluded draw states, all byte alphas, background independence and captured controller case passed')
