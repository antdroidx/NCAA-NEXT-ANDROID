"""Bound conventional interpolation for explicitly selected Legacy replacements."""
from pathlib import Path

POLICY = '''static bool UseLegacyReplacementOpacity(bool legacy, bool replacement, bool texture_alpha,
	bool blend_enabled, bool aa1, bool pabe, bool shuffle, bool color_clamp,
	u32 a, u32 b, u32 c, u32 d)
{
	return legacy && replacement && texture_alpha && blend_enabled && !aa1 && !pabe &&
		!shuffle && color_clamp && a == 0 && b == 1 && c == 0 && d == 1;
}

'''

SETTER = '''
	// Legacy packs can supply conventional opaque alpha=255 to an interpolation
	// which uses alpha/128. Bound the COLOUR blend factor, keeping sampled alpha,
	// alpha tests and framebuffer alpha intact. No dimensions or game IDs select it.
	m_conf.ps.legacy_opacity = UseLegacyReplacementOpacity(
		GSTextureReplacements::UsesLegacyTextureHashing(),
		tex && tex->m_from_hash_cache && tex->m_from_hash_cache->is_replacement,
		m_cached_ctx.TEX0.TCC != 0, PRIM->ABE != 0, PRIM->AA1 != 0,
		env.PABE.PABE != 0, m_texture_shuffle || m_channel_shuffle, env.COLCLAMP.CLAMP != 0,
		m_context->ALPHA.A, m_context->ALPHA.B, m_context->ALPHA.C, m_context->ALPHA.D);
'''

SHADER_HELPER = '''#ifndef PS_LEGACY_OPACITY
#define PS_LEGACY_OPACITY 0
#endif

#if PS_LEGACY_OPACITY
float LegacyOpacityFactor(float factor)
{
	return min(factor, 1.0f);
}
#endif

'''

SHADER_USE = '''#if PS_LEGACY_OPACITY
		// Only the interpolation multiplier is conventional opacity. Color.a
		// remains the GS alpha used by tests, FBA and destination-alpha storage.
		C = LegacyOpacityFactor(C);
#endif

'''


def once(source, old, new):
    if source.count(old) != 1:
        raise RuntimeError('Legacy opacity source drift: ' + old[:100])
    return source.replace(old, new, 1)


def patch(root=Path('.')):
    files = [
        'pcsx2/GS/Renderers/HW/GSRendererHW.cpp',
        'pcsx2/GS/Renderers/Common/GSDevice.h',
        'pcsx2/GS/Renderers/Vulkan/GSDeviceVK.cpp',
        'pcsx2/GS/Renderers/OpenGL/GSDeviceOGL.cpp',
        'bin/resources/shaders/vulkan/tfx.glsl',
        'bin/resources/shaders/opengl/tfx_fs.glsl',
    ]
    contents = {p: (root / p).read_text(encoding='utf-8') for p in files}
    renderer, device, vk, gl, vk_shader, gl_shader = files
    s = contents[renderer]
    anchor = 'void GSRendererHW::EmulateBlending('
    s = once(s, anchor, POLICY + anchor)
    anchor = ('\t// Initialize to default assumption that we do not use dual source blend.\n'
              '\t// Other stages may set this to false (enable dual source blend).\n'
              '\tm_conf.ps.no_color1 = true;')
    s = once(s, anchor, anchor + SETTER)
    # Use the full shader equation: hardware/mixed paths can otherwise introduce
    # unbounded factors after the shader or rewrite the interpolation equation.
    s = once(s, '\t\tGSConfig.UseDebugBlend;', '\t\tGSConfig.UseDebugBlend || m_conf.ps.legacy_opacity;')
    contents[renderer] = s

    # Append into unused selector bits: don't move any existing selector fields.
    anchor = '\t\t\t\tu32 stencil_counter : 1;'
    contents[device] = once(contents[device], anchor, anchor + '\n\t\t\t\tu32 legacy_opacity : 1; // Legacy replacement interpolation factor is bounded to one')
    anchor = '\tAddMacro(ss, "PS_AF_IN_SRC1", sel.af_in_src1);'
    contents[vk] = once(contents[vk], anchor, anchor + '\n\tAddMacro(ss, "PS_LEGACY_OPACITY", sel.legacy_opacity);')
    anchor = '\t\t+ fmt::format("#define PS_BLEND_FACTOR_IN_ALPHA {}\\n", sel.blend_factor_in_alpha)'
    contents[gl] = once(contents[gl], anchor, anchor + '\n\t\t+ fmt::format("#define PS_LEGACY_OPACITY {}\\n", sel.legacy_opacity)')

    for name in [vk_shader, gl_shader]:
        s = contents[name]
        anchor = 'void ps_blend(inout vec4 Color, inout vec4 As_rgba)'
        s = once(s, anchor, SHADER_HELPER + anchor)
        # This also handles As folded to an AFIX constant by EmulateBlending.
        anchor = '// As/Af clamp alpha for Blend mix'
        s = once(s, anchor, SHADER_USE + '\t\t' + anchor)
        contents[name] = s

    # Validate all anchors before writing any file.
    for name, s in contents.items():
        (root / name).write_text(s, encoding='utf-8')


if __name__ == '__main__':
    patch()
    print('Legacy replacement interpolation bounded in Vulkan/OpenGL; texture pixels and stored alpha unchanged')
