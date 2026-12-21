"""Backport ARMSX2 7a07f32e and b6b8460b without changing rendering policy."""
from pathlib import Path
from patch_conservative_gs import function

UPSTREAM = (
    '7a07f32e4fdad8edeb5a5bd81e017d74d62f1fa0',
    'b6b8460bb4c22db36a98f707d9b5e19b1272b818',
)
FILES = (
    'pcsx2/GS/GSClut.cpp', 'pcsx2/GS/GSClut.h',
    'pcsx2/GS/Renderers/HW/GSTextureCache.cpp',
    'pcsx2/GS/Renderers/HW/GSTextureCache.h',
    'pcsx2/GS/Renderers/Vulkan/GSDeviceVK.cpp',
    'pcsx2/GS/Renderers/Vulkan/GSDeviceVK.h',
)
PALETTE = '''std::shared_ptr<GSTextureCache::Palette> GSTextureCache::PaletteMap::LookupPalette(u16 pal, bool need_gs_texture)
{
	const GSClut& clut = g_gs_renderer->m_mem.m_clut;
	if (m_memo && m_memo_pal == pal && m_memo_serial == clut.GetReadSerial())
	{
		if (need_gs_texture && !m_memo->GetPaletteGSTexture())
			m_memo->InitializeTexture();
		return m_memo;
	}
	std::shared_ptr<Palette> palette = LookupPalette(clut, pal, need_gs_texture);
	m_memo = palette;
	m_memo_pal = pal;
	m_memo_serial = clut.GetReadSerial();
	return palette;
}'''
FRAME_CALL = '\tvmaSetCurrentFrameIndex(m_allocator, static_cast<u32>(m_next_fence_counter));'


def once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError('Upstream GS efficiency source drift: ' + old[:95])
    return text.replace(old, new, 1)


def patch(root=Path('.')):
    sources = {p: (root / p).read_text(encoding='utf-8') for p in FILES}
    clut, clut_h, cache, cache_h, vk, vk_h = FILES
    s = sources[clut]
    for signature, anchor in [
        ('void GSClut::Reset()', '\tm_read.dirty = true;'),
        ('void GSClut::Read32(', '\t\tm_read.adirty = true;'),
    ]:
        body = function(s, signature)
        s = once(s, body, once(body, anchor, anchor + '\n' + ('\t' if 'Reset' in signature else '\t\t') + 'm_read_serial++;'))
    sources[clut] = s
    s = once(sources[clut_h], '\t} m_read = {};', '\t} m_read = {};\n\tu32 m_read_serial = 0; // Expanded-palette generation (upstream 7a07f32e).')
    s = once(s, '\tGSClut(GSLocalMemory* mem);', '\tGSClut(GSLocalMemory* mem);\n\tu32 GetReadSerial() const { return m_read_serial; }')
    sources[clut_h] = s
    body = function(sources[cache], 'std::shared_ptr<GSTextureCache::Palette> GSTextureCache::PaletteMap::LookupPalette(u16')
    s = once(sources[cache], body, PALETTE)
    body = function(s, 'void GSTextureCache::PaletteMap::Clear()')
    anchor = 'void GSTextureCache::PaletteMap::Clear()\n{\n'
    s = once(s, body, once(body, anchor, anchor + '\tm_memo.reset();\n'))
    sources[cache] = s
    anchor = '\t\tstd::array<std::unordered_map<PaletteKey, std::shared_ptr<Palette>, PaletteKeyHash, PaletteKeyEqual>, 2> m_maps;'
    sources[cache_h] = once(sources[cache_h], anchor, anchor + '''
		// Last palette lookup, invalidated by expanded CLUT rewrites and Clear().
		std::shared_ptr<Palette> m_memo;
		u32 m_memo_serial = 0;
		u16 m_memo_pal = 0;''')
    s = sources[vk]
    body = function(s, 'VkPipeline GSDeviceVK::GetTFXPipeline(')
    anchor = 'VkPipeline GSDeviceVK::GetTFXPipeline(const PipelineSelector& p)\n{\n'
    replacement = once(body, anchor, anchor + '''
	if (m_last_tfx_pipeline != VK_NULL_HANDLE && p == m_last_tfx_selector)
		return m_last_tfx_pipeline;

''')
    replacement = once(replacement, '\tif (it != m_tfx_pipelines.end())\n\t\treturn it->second;', '''	if (it != m_tfx_pipelines.end())
	{
		m_last_tfx_selector = p;
		m_last_tfx_pipeline = it->second;
		return it->second;
	}''')
    s = once(s, body, replacement)
    body = function(s, 'void GSDeviceVK::DestroyResources()')
    s = once(s, body, once(body, '\tfor (auto& it : m_tfx_pipelines)', '\tm_last_tfx_pipeline = VK_NULL_HANDLE;\n\tfor (auto& it : m_tfx_pipelines)'))
    body = function(s, 'void GSDeviceVK::ActivateCommandBuffer(')
    removal = '\n\t// using the lower 32 bits of the fence index should be sufficient here, I hope...\n' + FRAME_CALL
    s = once(s, body, once(body, removal, ''))
    body = function(s, 'GSDevice::PresentResult GSDeviceVK::DoBeginPresent(')
    s = once(s, body, once(body, '\tif (frame_skip)', '''	// Upstream b6b8460b: update VMA once per frame, including skipped/surfaceless
	// frames. Per-command-buffer calls can query driver heap budgets repeatedly.
''' + FRAME_CALL + '\n\n\tif (frame_skip)'))
    sources[vk] = s
    anchor = '\tstd::unordered_map<PipelineSelector, VkPipeline, PipelineSelectorHash> m_tfx_pipelines;'
    sources[vk_h] = once(sources[vk_h], anchor, anchor + '''
	PipelineSelector m_last_tfx_selector = {};
	VkPipeline m_last_tfx_pipeline = VK_NULL_HANDLE;''')
    # Validate every anchor before writing any file.
    for path, contents in sources.items():
        (root / path).write_text(contents, encoding='utf-8')


if __name__ == '__main__':
    patch()
    print('Upstream GS lookup caches and once-per-frame VMA update applied; rendering/alpha policy unchanged')
