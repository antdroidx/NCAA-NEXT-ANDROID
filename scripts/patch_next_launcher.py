"""Add the standalone NEXT frontend after all RC4 patches. Native core unchanged."""
from pathlib import Path
import shutil
import xml.etree.ElementTree as ET

OVERLAY = Path(__file__).resolve().parents[1]
ROOT = Path('platforms/android/app/src/main')


def once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError(f'NEXT overlay expected one anchor: {old[:100]!r}')
    return text.replace(old, new, 1)


def patch():
    target = ROOT / 'java/com/armsx2/next'
    target.mkdir(parents=True, exist_ok=True)
    for name in ('NextInstallation.kt', 'NextLauncherScreen.kt', 'NextBiosStore.kt'):
        shutil.copyfile(OVERLAY / 'frontend' / name, target / name)
    tests = Path('platforms/android/app/src/test/java/com/armsx2/next')
    tests.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(OVERLAY / 'frontend/NextInstallationTest.kt', tests / 'NextInstallationTest.kt')
    p = ROOT / 'java/com/armsx2/navigation/AppNavigation.kt'
    p.write_text(once(p.read_text(), 'AppRoute.Home -> HomeScreen(',
                     'AppRoute.Home -> com.armsx2.next.NextHomeScreen('))
    p = ROOT / 'java/com/armsx2/runtime/MainActivityRuntime.kt'
    s = p.read_text()
    s = once(s, 'File(context.getExternalFilesDir(null) ?: context.dataDir, "bios")',
             'File(context.filesDir, "bios")')
    s = once(s, 'if (setupComplete.value && !romsAccessible(this, romsDirs.value)) {',
             '''if (setupComplete.value && (!com.armsx2.next.NextInstallation.dataAccessible(this) ||
            (prefs.getString(com.armsx2.next.NextInstallation.ISO, null) == null && !romsAccessible(this, romsDirs.value)))) {''')
    s = once(s, '''        if (emucoreInitDone) return
        emucoreInitDone = true''', '''        if (emucoreInitDone) return
        // Never create a second installation when a selected SD/shared folder disappears.
        if (!com.armsx2.next.NextInstallation.dataAccessible(applicationContext)) {
            setupComplete.value = false
            return
        }
        emucoreInitDone = true''')
    s = once(s, '                com.armsx2.ui.onboarding.OnboardingScreen()', '''                com.armsx2.next.NextLauncherScreen(
                    onOpenMenu = { setupEditorVisible.value = false },
                    onOpenLibrary = { setupEditorVisible.value = false },
                )''')
    s = once(s, 'val effectiveBios = resolved.biosFilename.takeIf { it.isNotBlank() }',
             'val effectiveBios = resolved.biosFilename.takeIf { it.isNotBlank() && instance?.let { ctx -> File(internalBiosDir(ctx), it).isFile } == true }')
    s = once(s, '''            return custom?.takeIf { validateSystemDirWritable(it) }
                ?: context.getExternalFilesDir(null)?.absolutePath
                ?: context.dataDir.absolutePath''', '''            check(custom != null && validateSystemDirWritable(custom)) {
                "NCAA NEXT data folder unavailable; re-select it in the launcher."
            }
            return custom''')
    # Automatic migrations can override explicit frame-queue and CPU-affinity choices.
    for method in ('migrateLowLatencyOff', 'migrateAffinityPerfCores'):
        old = f'        runCatching {{ com.armsx2.config.ConfigStore.{method}(applicationContext) }}'
        s = once(s, old, f'        // NEXT: preserve saved choices; skip automatic {method}.')
    # Never mirror imported BIOS files over an existing user's BIOS or NVRAM.
    s = once(s, 'if (!dst.exists() || dst.length() != f.length()) copyFileViaTemp(f, dst)',
             'if (!dst.exists()) copyFileViaTemp(f, dst)')
    s = once(s, '                        MainActivity.copyFile(p_context, srcPath, destPath)',
             '                        if (!File(destPath).exists()) MainActivity.copyFile(p_context, srcPath, destPath)')
    p.write_text(s)
    p = ROOT / 'java/com/armsx2/config/ConfigStore.kt'
    s = p.read_text()
    s = once(s, '    fun loadGlobal(): Settings {', '''    fun loadGlobal(): Settings {
        // Standalone imports retain explicit saved graphics and OSD choices.
        MainActivityRuntime.prefs.edit {
            putBoolean(KEY_BLEND_BASIC_MIGRATED, true)
            putBoolean(KEY_ADRENO_FBFETCH_MIGRATED, true)
            putBoolean(KEY_OSD_OFF_MIGRATED, true)
            putBoolean(KEY_OSD_SCALE_MIGRATED, true)
            putBoolean(KEY_QUEST_HW_DOWNLOAD_MIGRATED, true)
        }''')
    p.write_text(s)
    p = ROOT / 'java/kr/co/iefriends/pcsx2/NativeApp.java'
    s = p.read_text()
    s = once(s, '''        if (chosen != null && !MainActivityRuntime.Companion.validateSystemDirWritable(chosen)) {
            chosen = null;
        }'''.replace('    ', '\t'), '''		if (chosen == null || !MainActivityRuntime.Companion.validateSystemDirWritable(chosen)) {
			throw new IllegalStateException("NCAA NEXT data folder unavailable; re-select it in the launcher.");
		}''')
    p.write_text(s)
    p = Path('platforms/android/app/build.gradle.kts')
    s = p.read_text()
    s = once(s, 'orElse("com.armsx2")', 'orElse("org.ncaanext.android")')
    s = once(s, 'orElse("@string/app_name")', 'orElse("NCAA NEXT")')
    s = once(s, 'buildConfigField("boolean", "IN_APP_UPDATER", "true")',
             'buildConfigField("boolean", "IN_APP_UPDATER", "false")')
    p.write_text(s)
    # Do not ship a manual update path to the original ARMSX2 package either.
    shutil.copyfile('platforms/android/app/src/play/java/com/armsx2/update/UpdaterEntry.kt',
                    'platforms/android/app/src/github/java/com/armsx2/update/UpdaterEntry.kt')
    for p in (ROOT / 'res').glob('values*/strings.xml'):
        tree = ET.parse(p)
        for node in tree.getroot().findall('string'):
            if node.get('name') in ('app_name', 'app_name_nightly'):
                node.text = 'NCAA NEXT'
        tree.write(p, encoding='utf-8', xml_declaration=True)
    # Code-native NEXT monogram keeps the standalone launcher identifiable.
    drawable = ROOT / 'res/drawable/ic_next_foreground.xml'
    drawable.write_text('''<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#09151B" android:pathData="M0,0h108v108h-108z"/>
    <path android:fillColor="#7FE3BE" android:pathData="M27,76V32h10l23,29V32h12v44H61L39,47v29z"/>
    <path android:fillColor="#FFFFFF" android:pathData="M26,82h49v3H26z"/>
</vector>''')
    (ROOT / 'res/drawable/ic_next_monochrome.xml').write_text('''<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108"><path android:fillColor="#FFFFFF" android:pathData="M27,76V32h10l23,29V32h12v44H61L39,47v29z"/></vector>''')
    for name in ('ic_launcher.xml', 'ic_launcher_round.xml'):
        p = ROOT / 'res/mipmap-anydpi-v26' / name
        tree = ET.parse(p)
        ns = '{http://schemas.android.com/apk/res/android}'
        tree.getroot().find('foreground').set(ns + 'drawable', '@drawable/ic_next_foreground')
        tree.getroot().find('monochrome').set(ns + 'drawable', '@drawable/ic_next_monochrome')
        tree.write(p, encoding='utf-8', xml_declaration=True)
    print('Applied independent NCAA NEXT launcher, branding and guarded storage/import flow')


if __name__ == '__main__':
    patch()
