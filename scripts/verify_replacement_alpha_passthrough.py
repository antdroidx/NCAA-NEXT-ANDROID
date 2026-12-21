"""Reject an alpha-test2 build containing the former atlas pixel conversion."""
from pathlib import Path
from patch_conservative_gs import function

SIGNATURE = 'std::optional<GSTextureReplacements::ReplacementTexture> GSTextureReplacements::LoadReplacementTexture('
REFERENCE = Path(__file__).resolve().parents[1] / 'tests/replacement_loader_original.cpp'


def verify(source):
    if 'ShouldNormalizeNCAAAlpha' in source or 'normalize_alpha(' in source:
        raise RuntimeError('Atlas alpha conversion is present in the standalone test')
    original = function(REFERENCE.read_text(encoding='utf-8'), SIGNATURE)
    if function(source, SIGNATURE) != original:
        raise RuntimeError('Replacement loader differs from pinned upstream; inspect pixel handling')


if __name__ == '__main__':
    source = Path('pcsx2/GS/Renderers/HW/GSTextureReplacements.cpp').read_text(encoding='utf-8')
    verify(source)
    print('Standalone alpha test: upstream replacement loader unchanged; atlas alpha conversion absent')
