"""Make the pause-menu touch switch use the persisted visibility preference."""
from pathlib import Path

path = Path("platforms/android/app/src/main/java/com/armsx2/ui/emulation/EmulationMenuViewModel.kt")
src = path.read_text()
old = """        com.armsx2.ui.touch.TouchControls.visible.value = enabled"""
new = """        // Save the master visibility mode so taps, resumes and app restarts respect Off.
        com.armsx2.ui.touch.TouchControls.ensureLoaded()
        com.armsx2.ui.touch.TouchControls.setVisibilityMode(if (enabled) 11 else 0)"""
if src.count(old) != 1:
    raise SystemExit("Unexpected touch toggle; review before patching")
path.write_text(src.replace(old, new, 1))
print("Pause-menu touch visibility now persists Off / Auto")
