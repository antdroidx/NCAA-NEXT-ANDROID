package com.armsx2.next

import com.armsx2.config.Settings
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NextBootPolicyTest {
    @Test fun nextLaunchForcesDirectBootWithoutChangingStoredSettings() {
        val original = Settings.fromJson(JSONObject().put("enableFastBoot", false).put("eeCycleRate", -1))
        val boot = NextBootPolicy.resolved(NextInstallation.SERIAL, original)
        assertTrue(boot.enableFastBoot); assertFalse(original.enableFastBoot)
        val before = original.toJson().apply { remove("enableFastBoot") }.toString()
        assertEquals(before, boot.toJson().apply { remove("enableFastBoot") }.toString())
        assertEquals("true", boot.emittedKeys()["EmuCore/EnableFastBoot"])
    }
    @Test fun biosAndOtherGamesKeepTheirBootChoice() {
        val settings = Settings.fromJson(JSONObject().put("enableFastBoot", false))
        assertSame(settings, NextBootPolicy.resolved(null, settings))
        assertSame(settings, NextBootPolicy.resolved("SLUS-00000", settings))
    }
    @Test fun directBootIsExplicitInGameLayerEvenWhenGlobalAlreadyEnablesIt() {
        val global = Settings.fromJson(JSONObject().put("enableFastBoot", true))
        val baseline = NextBootPolicy.stageBaseline(global)
        assertTrue(global.enableFastBoot); assertFalse(baseline.enableFastBoot)
        val effective = NextBootPolicy.resolved(NextInstallation.SERIAL, global).emittedKeys()
        val base = baseline.emittedKeys()
        assertEquals(setOf("EmuCore/EnableFastBoot"), effective.keys.filter { effective[it] != base[it] }.toSet())
    }
}
