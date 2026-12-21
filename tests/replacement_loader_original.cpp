// Reference: SgtBilko76/ARMSX2-3D f4904cb5e3b322178e3815683e221f3ab9354d2e
// pcsx2/GS/Renderers/HW/GSTextureReplacements.cpp (GPL-3.0+).
// Keep this body unchanged to verify that decoded replacement pixels pass through.
std::optional<GSTextureReplacements::ReplacementTexture> GSTextureReplacements::LoadReplacementTexture(const TextureName& name, const std::string& filename, bool only_base_image)
{
	ReplacementTextureLoader loader = GetLoader(filename);
	if (!loader)
		return std::nullopt;

	ReplacementTexture rtex;
	if (!loader(filename.c_str(), &rtex, only_base_image))
	{
		Console.Warning("Failed to load replacement texture %s", filename.c_str());
		return std::nullopt;
	}

	SetReplacementTextureAlphaMinMax(rtex);

	return rtex;
}
