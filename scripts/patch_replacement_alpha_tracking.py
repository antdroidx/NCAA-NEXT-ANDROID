"""Keep live sources' alpha metadata coherent when async replacements arrive."""
from pathlib import Path

OLD = '''void GSTextureCache::SourceMap::SwapTexture(GSTexture* old_tex, GSTexture* new_tex)
{
	for (auto s : m_surfaces)
	{
		if (s->m_texture == old_tex)
			s->m_texture = new_tex;
	}
}'''

NEW = '''void GSTextureCache::SourceMap::SwapTexture(GSTexture* old_tex, GSTexture* new_tex,
	const std::pair<u8, u8>& alpha_minmax)
{
	for (auto s : m_surfaces)
	{
		if (s->m_texture == old_tex)
		{
			s->m_texture = new_tex;
			// The replacement bytes and the range used by alpha-test/blend
			// optimizations must change together, including already cached sources.
			s->m_alpha_minmax = alpha_minmax;
			s->m_valid_alpha_minmax = true;
		}
	}
}'''

DECL = '\t\tvoid SwapTexture(GSTexture* old_tex, GSTexture* new_tex);'
NEW_DECL = '''		void SwapTexture(GSTexture* old_tex, GSTexture* new_tex,
			const std::pair<u8, u8>& alpha_minmax);'''
CALL = '\tm_src.SwapTexture(it->second.texture, tex);'
NEW_CALL = '\tm_src.SwapTexture(it->second.texture, tex, alpha_minmax);'


def patch(source, header):
    # Validate every anchor before changing either file. Reject unexpected callers.
    for text, anchor in ((source, OLD), (source, CALL), (header, DECL)):
        if text.count(anchor) != 1:
            raise RuntimeError('Replacement alpha tracking source drift: ' + anchor[:100])
    if source.count('SwapTexture(') != 2:
        raise RuntimeError('Unexpected SwapTexture callers; inspect their metadata contract')
    return source.replace(OLD, NEW, 1).replace(CALL, NEW_CALL, 1), header.replace(DECL, NEW_DECL, 1)


if __name__ == '__main__':
    cpp = Path('pcsx2/GS/Renderers/HW/GSTextureCache.cpp')
    hdr = cpp.with_suffix('.h')
    source, header = patch(cpp.read_text(encoding='utf-8'), hdr.read_text(encoding='utf-8'))
    cpp.write_text(source, encoding='utf-8')
    hdr.write_text(header, encoding='utf-8')
    print('Async replacement texture and live-source alpha metadata now update together')
