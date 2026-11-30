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
    for name in ('NextInstallation.kt', 'NextLauncherScreen.kt', 'NextBiosStore.kt', 'NextTextureManifest.kt', 'NextTextureInstaller.kt', 'NextTextureInstallService.kt', 'NextTextureSection.kt', 'NextIso9660.kt', 'NextUdfBridge.kt', 'NextPatchManifest.kt', 'NextIsoBuilder.kt', 'NextIsoTasks.kt', 'NextIsoSection.kt', 'NextSetupWizard.kt', 'NextUpdatesSection.kt', 'NextGameRelease.kt', 'NextReleaseTextures.kt', 'NextBootPolicy.kt', 'NextDiscAccess.kt', 'NextPerformanceDefaults.kt', 'NextSettingsScreen.kt'):
        shutil.copyfile(OVERLAY / 'frontend' / name, target / name)
    tests = Path('platforms/android/app/src/test/java/com/armsx2/next')
    tests.mkdir(parents=True, exist_ok=True)
    for name in ('NextInstallationTest.kt', 'NextTextureInstallerTest.kt', 'NextIsoBuilderTest.kt', 'NextGameReleaseTest.kt', 'NextReleaseTexturesTest.kt', 'NextBootPolicyTest.kt', 'NextDiscAccessTest.kt', 'NextPerformanceDefaultsTest.kt'):
        shutil.copyfile(OVERLAY / 'frontend' / name, tests / name)
    resources = Path('platforms/android/app/src/test/resources')
    resources.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(OVERLAY / 'frontend/assets/next-iso-v17.1.tsv', resources / 'next-iso-v17.1.tsv')
    device_tests = Path('platforms/android/app/src/androidTest/java/com/armsx2/next')
    device_tests.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(OVERLAY / 'frontend/NextTextureDeviceTest.kt', device_tests / 'NextTextureDeviceTest.kt')
    shutil.copyfile(OVERLAY / 'frontend/NextIsoDeviceTest.kt', device_tests / 'NextIsoDeviceTest.kt')
    shutil.copyfile(OVERLAY / 'frontend/NextSettingsDeviceTest.kt', device_tests / 'NextSettingsDeviceTest.kt')
    inherited_test = Path('platforms/android/app/src/androidTest/java/com/armsx2/ExampleInstrumentedTest.kt')
    inherited_source = once(inherited_test.read_text(), 'val defaults = Settings()', 'val defaults = Settings.fromJson(JSONObject())')
    inherited_source = once(inherited_source, '            val changed = changedValue(serialized.get(key))', '''            // PINE belongs to the process, not a per-game override.
            if (key == "pineEnabled" || key == "pineSlot") {
                val merged = Settings.merge(defaults, JSONObject().put(key, changedValue(serialized.get(key))))
                assertJsonValueEquals("global-only $key changed", serialized.get(key), merged.toJson().get(key))
                assertTrue("global-only $key entered game diff", !Settings.diff(defaults, merged).has(key))
                return@forEach
            }
            val changed = changedValue(serialized.get(key))''')
    inherited_source = once(inherited_source, '        assertEquals(message, expected.toString(), actual.toString())', '''        if (expected is Number && actual is Number && (expected is Double || expected is Float)) {
            assertEquals(message, expected.toDouble(), actual.toDouble(), maxOf(0.000001, kotlin.math.abs(expected.toDouble()) * 0.000001))
        } else assertEquals(message, expected.toString(), actual.toString())''')
    inherited_source = once(inherited_source, '        else -> error("Unsupported JSON value ${value::class.java.name}")', '        is JSONObject -> JSONObject().put("fixture.slangp", JSONObject().put("Strength", 1.5))\n        else -> error("Unsupported JSON value ${value::class.java.name}")')
    inherited_test.write_text(inherited_source)
    optional_fixture = Path('platforms/android/app/src/androidTest/java/com/armsx2/TarZstdStreamInstrumentedTest.kt')
    optional_fixture.write_text(once(optional_fixture.read_text(), '        val fixturePath = args.getString("fixturePath")!!', '''        org.junit.Assume.assumeTrue("Requires an explicitly supplied tar.zst fixture and manifest",
            listOf("fixturePath", "manifestPath", "sha256", "decompressedSizeBytes", "fileCount").any { args.containsKey(it) })
        val fixturePath = args.getString("fixturePath")!!'''))
    assets = ROOT / 'assets'
    for source in (OVERLAY / 'frontend/assets').iterdir():
        shutil.copyfile(source, assets / source.name)
    p = ROOT / 'java/com/armsx2/navigation/AppNavigation.kt'
    s = once(p.read_text(), 'AppRoute.Home -> HomeScreen(', 'AppRoute.Home -> com.armsx2.next.NextHomeScreen(')
    s = once(s, '''                is AppRoute.Settings -> SettingsScreen(
                    initialCategory = destination.category,
                    game = destination.game,
                    onBack = UiNavigator::home,
                    onOpenAbout = { UiNavigator.navigate(AppRoute.About) },
                )''', '''                is AppRoute.Settings -> {
                    val nextGame = destination.game ?: com.armsx2.runtime.MainActivityRuntime.currentGame.value
                    if (nextGame != null && nextGame.serial == com.armsx2.next.NextInstallation.SERIAL) {
                        com.armsx2.next.NextSettingsScreen(nextGame, destination.category, UiNavigator::home)
                    } else SettingsScreen(
                        initialCategory = destination.category, game = destination.game,
                        onBack = UiNavigator::home, onOpenAbout = { UiNavigator.navigate(AppRoute.About) },
                    )
                }''')
    s = once(s, 'AppRoute.ControllerManager -> ControllerManagerScreen(onBack = UiNavigator::home)',
             'AppRoute.ControllerManager -> ControllerManagerScreen(onBack = { UiNavigator.back() })')
    p.write_text(s)
    p = ROOT / 'java/com/armsx2/navigation/AppRoute.kt'
    s = once(p.read_text(), '    fun navigate(destination: AppRoute) {', '''    fun navigate(destination: AppRoute) {
        if (destination != AppRoute.ControllerManager) com.armsx2.next.NextSettingsLinks.clearControllerReturn()''')
    s = once(s, '            AppRoute.Home -> Unit', '''            is AppRoute.Settings -> {
                val settings = route.value as AppRoute.Settings
                val game = settings.game ?: com.armsx2.runtime.MainActivityRuntime.currentGame.value
                route.value = if (game?.serial == com.armsx2.next.NextInstallation.SERIAL && settings.category != SettingsCategory.General)
                    AppRoute.Settings(SettingsCategory.General, game) else AppRoute.Home
                return true
            }
            AppRoute.ControllerManager -> {
                val game = com.armsx2.next.NextSettingsLinks.takeControllerReturn()
                route.value = if (game != null) AppRoute.Settings(SettingsCategory.Controls, game) else AppRoute.Home
                return true
            }
            AppRoute.Home -> Unit''')
    p.write_text(s)
    p = ROOT / 'java/com/armsx2/runtime/MainActivityRuntime.kt'
    s = p.read_text()
    s = once(s, '''                KeyEvent.KEYCODE_BACK -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) handleFrontendBack()''', '''                KeyEvent.KEYCODE_BACK -> {
                    // Android's predictive Back completes this same key on release.
                    // Let Compose own NEXT settings Back; keep gamepad B on the native path.
                    if (kc == KeyEvent.KEYCODE_BACK && com.armsx2.next.NextSettingsLinks.usesPlatformBack()) {
                        return super.dispatchKeyEvent(event)
                    }
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) handleFrontendBack()''')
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
    s = once(s, '        fun isVmStopInProgress(): Boolean = vmStopInProgress', '''        fun isVmStopInProgress(): Boolean = vmStopInProgress
        fun textureInstallAllowed(): Boolean = synchronized(vmLifecycleLock) {
            !vmRunLoopActive && !vmStopInProgress && eState.value != EmuState.RUNNING && eState.value != EmuState.PAUSED
        }
        fun <T> withIdleDiscAccess(probe: () -> T): T? = com.armsx2.next.NextDiscAccess.whenIdle(vmLifecycleLock, {
            nativeReady.value && !vmRunLoopActive && !vmStopInProgress && eState.value == EmuState.STOPPED
        }, probe)''')
    s = once(s, '            m_szGamefile = uri', '            m_szGamefile = com.armsx2.next.NextInstallation.nativeLaunchPath(uri)')
    s = once(s, '            var resolved = com.armsx2.config.ConfigStore.resolveForGame(currentGame.value?.settingsKey)',
             '            var resolved = com.armsx2.next.NextBootPolicy.resolved(currentGame.value?.settingsKey, com.armsx2.config.ConfigStore.resolveForGame(currentGame.value?.settingsKey))')
    s = once(s, '''        private fun stagePerGameSettingsFile(serial: String?) {
            runCatching {''', '''        private fun stagePerGameSettingsFile(serial: String?) {
            runCatching {
                if (com.armsx2.next.NextBootPolicy.stage(serial)) return''')
    for signature in ('        fun launchGame(uri: String, info: GameInfo? = null, external: Boolean = false) {',
                      '        fun startBios() {'):
        s = once(s, signature, signature + '''
            if (com.armsx2.next.NextTextureTasks.blocksLaunch()) {
                instance?.runOnUiThread {
                    android.widget.Toast.makeText(instance, "Finish texture installation or recovery before launching.", android.widget.Toast.LENGTH_LONG).show()
                }
                return
            }''')
    p.write_text(s)
    p = ROOT / 'java/com/armsx2/ui/settings/PadTab.kt'
    p.write_text(once(p.read_text(),
        '"● Editing controls for THIS GAME ($editSerial). Switch to Global up top to change all games."',
        'if (editSerial == com.armsx2.next.NextInstallation.SERIAL) "Editing controls for NCAA NEXT." else "● Editing controls for THIS GAME ($editSerial). Switch to Global up top to change all games."'))
    # These on-demand probes open and close the same global ISO reader as the VM.
    # A cold menu CRC cache miss must not close the disc during EELOAD.
    for relative, expression in (
        ('com/armsx2/DiscIdentity.kt', 'NativeApp.getGameTitle(path)'),
        ('com/armsx2/RaLibrary.kt', 'NativeApp.getAchievementsHashForPath(path)'),
    ):
        p = ROOT / 'java' / relative
        text = p.read_text()
        guarded = f'com.armsx2.runtime.MainActivityRuntime.withIdleDiscAccess {{ {expression} }}'
        p.write_text(once(text, 'runCatching { ' + expression + ' }', 'runCatching { ' + guarded + ' }'))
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
    s = once(s, '''        val global = loadGlobal()
        if (serial == null) return global
        val overrides = loadOverrides(serial) ?: return global''', '''        val global = loadGlobal()
        if (serial == null) return global
        com.armsx2.next.NextPerformanceDefaults.ensure(serial)
        val overrides = loadOverrides(serial) ?: return global''')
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
    s = once(s, 'orElse("@string/app_name")', 'orElse("NCAA NEXT 27")')
    s = once(s, 'buildConfigField("boolean", "IN_APP_UPDATER", "true")',
             'buildConfigField("boolean", "IN_APP_UPDATER", "false")')
    p.write_text(s)
    manifest_path = ROOT / 'AndroidManifest.xml'
    manifest = ET.parse(manifest_path)
    android = '{http://schemas.android.com/apk/res/android}'
    tools = '{http://schemas.android.com/tools}'
    for node in manifest.getroot().findall('uses-permission'):
        if node.get(android + 'name') == 'android.permission.FOREGROUND_SERVICE':
            node.attrib.pop(tools + 'node', None)
    for name in ('FOREGROUND_SERVICE_DATA_SYNC', 'WAKE_LOCK', 'POST_NOTIFICATIONS'):
        manifest.getroot().insert(0, ET.Element('uses-permission', {android + 'name': 'android.permission.' + name}))
    ET.SubElement(manifest.getroot().find('application'), 'service', {
        android + 'name': 'com.armsx2.next.NextTextureInstallService', android + 'exported': 'false',
        android + 'foregroundServiceType': 'dataSync', android + 'stopWithTask': 'false',
    })
    manifest.write(manifest_path, encoding='utf-8', xml_declaration=True)
    # Do not ship a manual update path to the original ARMSX2 package either.
    shutil.copyfile('platforms/android/app/src/play/java/com/armsx2/update/UpdaterEntry.kt',
                    'platforms/android/app/src/github/java/com/armsx2/update/UpdaterEntry.kt')
    for p in (ROOT / 'res').glob('values*/strings.xml'):
        tree = ET.parse(p)
        for node in tree.getroot().findall('string'):
            if node.get('name') in ('app_name', 'app_name_nightly'):
                node.text = 'NCAA NEXT 27'
        tree.write(p, encoding='utf-8', xml_declaration=True)
    # Preserve the user-supplied shield pixels. Android scales/masks the drawable.
    nodpi = ROOT / 'res/drawable-nodpi'
    nodpi.mkdir(exist_ok=True)
    shutil.copyfile(OVERLAY / 'branding/ncaa-next-shield.png', nodpi / 'ncaa_next_shield.png')
    (ROOT / 'res/drawable/ic_next_foreground.xml').write_text('''<inset xmlns:android="http://schemas.android.com/apk/res/android" android:inset="16.667%"><bitmap android:src="@drawable/ncaa_next_shield" android:gravity="fill" android:filter="true" android:antialias="true"/></inset>''')
    (ROOT / 'res/drawable/ic_launcher_background.xml').write_text('''<shape xmlns:android="http://schemas.android.com/apk/res/android"><solid android:color="#050505"/></shape>''')
    (ROOT / 'res/drawable/ic_next_monochrome.xml').write_text('''<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#00000000" android:strokeColor="#FFFFFF" android:strokeWidth="3" android:pathData="M54,24C43,30 34,31 29,32C29,61 33,74 54,85C75,74 79,61 79,32C72,31 63,29 54,24Z"/>
    <path android:fillColor="#FFFFFF" android:pathData="M40,62V39h6l17,15V39h6v23h-6L46,47v15Z"/>
    <path android:fillColor="#FFFFFF" android:pathData="M48,71Q54,64 60,71Q54,78 48,71Z"/>
</vector>''')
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
