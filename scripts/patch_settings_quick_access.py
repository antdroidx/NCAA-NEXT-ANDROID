"""Expose saved touch visibility and memory cards in the settings menu."""
from pathlib import Path
import shutil

overlay = Path(__file__).resolve().parents[1]
root = Path("platforms/android/app/src/main/java/com/armsx2")
shutil.copyfile(overlay / "frontend/SettingsQuickAccess.kt", root / "ui/settings/SettingsQuickAccess.kt")
path = root / "ui/settingshub/SettingsScreen.kt"
src = path.read_text(encoding="utf-8")
for old, new in [
    ("SettingsCategory.General -> AppTab()", """SettingsCategory.General -> androidx.compose.foundation.layout.Column {
            com.armsx2.ui.settings.SettingsQuickAccess(viewModel.uiState.value.game)
            AppTab()
        }"""),
    ("SettingsCategory.Controls -> PadTab(viewModel.settings)", """SettingsCategory.Controls -> androidx.compose.foundation.layout.Column {
            com.armsx2.ui.settings.SettingsQuickAccess(viewModel.uiState.value.game)
            PadTab(viewModel.settings)
        }"""),
]:
    if src.count(old) != 1:
        raise SystemExit("Settings quick-access anchor changed: " + old)
    src = src.replace(old, new, 1)
path.write_text(src, encoding="utf-8")
print("Added memory cards and persisted touch control toggle to settings")
