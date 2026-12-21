"""Compile the patched production function with range-transition regressions."""
from pathlib import Path
import subprocess
import tempfile
from patch_conservative_gs import function
from patch_replacement_alpha_tracking import NEW, NEW_CALL, NEW_DECL


if __name__ == '__main__':
    path = Path('pcsx2/GS/Renderers/HW/GSTextureCache.cpp')
    source = path.read_text(encoding='utf-8')
    body = function(source, 'void GSTextureCache::SourceMap::SwapTexture(')
    assert body == NEW
    assert NEW_CALL in source
    assert NEW_DECL in path.with_suffix('.h').read_text(encoding='utf-8')
    harness = (Path(__file__).resolve().parents[1] / 'tests/replacement_alpha_tracking_harness.cpp').read_text()
    with tempfile.TemporaryDirectory() as tmp:
        cpp = Path(tmp) / 'alpha.cpp'
        exe = Path(tmp) / 'alpha-test'
        cpp.write_text(harness.replace('// PRODUCTION_BODY', body))
        subprocess.run(['c++', '-std=c++17', '-Wall', '-Wextra', '-Werror', str(cpp), '-o', str(exe)], check=True)
        subprocess.run([str(exe)], check=True, timeout=10)
    print('Production source swap: range transitions, shared sources, unrelated sources and repeat swaps passed')
