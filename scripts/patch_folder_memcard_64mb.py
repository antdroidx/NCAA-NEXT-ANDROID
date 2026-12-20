"""Verify upstream folder-card geometry; historical filename kept for build compatibility."""
from pathlib import Path

path = Path("pcsx2/SIO/Memcard/MemoryCardFolder.cpp")
src = path.read_text()

# Passing zero preserves the stored geometry and leaves new cards unformatted until
# the guest formats them. Do not resize cards or flush a synthetic superblock at open.
expected = """void FolderMemoryCard::Open(const bool enableFiltering, std::string filter)
{
\tOpen(EmuConfig.FullpathToMcd(m_slot), EmuConfig.Mcd[m_slot], 0, enableFiltering, std::move(filter), false);
}"""
if src.count(expected) != 1 or "NCAA_NEXT_FOLDER_CARD_CLUSTERS" in src:
    raise SystemExit("Folder-card open differs from upstream; refusing forced geometry")

print("Verified upstream folder-card geometry; no capacity override applied")
