package com.armsx2.next

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.armsx2.GameInfo
import com.armsx2.config.ConfigStore
import com.armsx2.navigation.AppRoute
import com.armsx2.navigation.SettingsCategory
import com.armsx2.navigation.UiNavigator
import com.armsx2.runtime.MainActivityRuntime as Runtime
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit, isolated UI fixture. No BIOS, ISO, game boot or production-package mutation. */
@RunWith(AndroidJUnit4::class)
class NextSettingsDeviceTest {
    @Test fun openSettingsForReviewAndCheckPersistence() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Requires the separate emulator UI package and explicit argument",
            context.packageName.endsWith(".settingsqa") && args.getString("settingsUi") == "true")
        instrumentation.startActivitySync(Intent(context, com.armsx2.Main::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        val game = GameInfo(Uri.parse("file:///sdcard/NEXT-settings-test.iso"), "NCAA NEXT 27", NextInstallation.SERIAL, extension = "ISO")
        instrumentation.runOnMainSync {
            val root = context.getExternalFilesDir(null)!!.apply { mkdirs() }
            Runtime.prefs.edit().putString("systemDir", root.path).putBoolean("setupComplete", true)
                .putString(NextInstallation.ISO, game.uri.toString()).commit()
            Runtime.systemDir.value = root.path
            Runtime.setupComplete.value = true
            Runtime.setupEditorVisible.value = false
        }
        Thread.sleep(1500) // Let setup's asynchronous initialization settle before selecting a route.
        instrumentation.runOnMainSync {
            if (Runtime.eState.value == com.armsx2.EmuState.EMULATOR_UNSUPPORTED) Runtime.eState.value = com.armsx2.EmuState.STOPPED
            val category = args.getString("category")?.let { runCatching { SettingsCategory.valueOf(it) }.getOrNull() }
                ?: SettingsCategory.General
            UiNavigator.navigate(AppRoute.Settings(category, game))
        }
        instrumentation.waitForIdleSync()
        args.getString("expectedTextureFiltering")?.toInt()?.let { expected ->
            assertEquals(expected, ConfigStore.resolveForGame(NextInstallation.SERIAL).textureFiltering)
            assertEquals(2, ConfigStore.loadGlobal().textureFiltering)
        }
        val current = ConfigStore.resolveForGame(NextInstallation.SERIAL)
        assertEquals(1, current.textureReplacementMethod)
        assertFalse(current.precacheTextureReplacements)
        assertTrue(current.enableFastBoot); assertTrue(current.enableGameFixes); assertTrue(current.enablePatches)
        if (args.getString("holdUi") == "true") {
            val done = java.io.File(context.filesDir, "settings-qa-done")
            done.delete()
            val deadline = System.currentTimeMillis() + 15 * 60_000L
            while (!done.exists() && System.currentTimeMillis() < deadline) Thread.sleep(100)
            assertTrue("UI review must finish within fifteen minutes", done.exists())
        }
    }
}
