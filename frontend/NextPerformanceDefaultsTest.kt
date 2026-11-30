package com.armsx2.next

import com.armsx2.config.Settings
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NextPerformanceDefaultsTest {
    @Test fun requestedDefaultsReachTheCorrectNativeKeys() {
        val seeded = NextPerformanceDefaults.seed(null)!!
        val settings = Settings.merge(Settings.fromJson(JSONObject()), seeded)
        val native = settings.emittedKeys()
        assertEquals("1", native["EmuCore/GS/deinterlace_mode"])
        assertEquals("false", native["EmuCore/GS/hw_mipmap"])
        assertEquals("false", native["EmuCore/GS/mipmap"])
        assertEquals("true", native["EmuCore/GS/LoadTextureReplacements"])
        assertEquals("true", native["EmuCore/GS/LoadTextureReplacementsAsync"])
        assertEquals("2", native["EmuCore/GS/filter"])
        assertEquals("1", native["EmuCore/GS/TriFilter"])
        assertEquals("true", native["EmuCore/Speedhacks/vuThread"])
    }

    @Test fun existingProfileGetsDefaultsWithoutChangingOtherFieldsOrOriginalObject() {
        val existing = JSONObject().put("deinterlaceMode", 0).put("mtvu", false)
            .put("renderer", "opengl").put("upscaleFloat", 2.0).put("eeCycleRate", -1)
        val before = existing.toString()
        val seeded = NextPerformanceDefaults.seed(existing)!!
        assertEquals(before, existing.toString())
        assertEquals(1, seeded.getInt("deinterlaceMode")); assertTrue(seeded.getBoolean("mtvu"))
        assertEquals("opengl", seeded.getString("renderer"))
        assertEquals(2.0, seeded.getDouble("upscaleFloat"), 0.0)
        assertEquals(-1, seeded.getInt("eeCycleRate"))
    }

    @Test fun laterUserChoicesAreKeptAndResetProfileGetsDefaultsAgain() {
        val profile = NextPerformanceDefaults.seed(null)!!
            .put("loadTextureReplacements", false).put("mtvu", false).put("triFilter", 0)
        assertNull(NextPerformanceDefaults.seed(profile))
        assertNull(NextPerformanceDefaults.seed(JSONObject(profile.toString()))) // Restored profile stays customized.
        assertFalse(profile.getBoolean("mtvu")); assertEquals(0, profile.getInt("triFilter"))
        assertNotNull(NextPerformanceDefaults.seed(null))
    }

    @Test fun unrelatedSettingsAndOtherGamesAreNotChanged() {
        NextPerformanceDefaults.ensure(null)
        NextPerformanceDefaults.ensure("SLUS-00000") // Must return without accessing Android preferences.
        val base = Settings.fromJson(JSONObject().put("memoryCardSlot1Filename", "my-save.ps2").put("enableFastBoot", false))
        val updated = Settings.merge(base, NextPerformanceDefaults.seed(null)!!)
        val changed = Settings.diff(base, updated).keys().asSequence().toSet()
        assertTrue(setOf("deinterlaceMode", "hwMipmap", "mipmapSw", "loadTextureReplacements",
            "loadTextureReplacementsAsync", "textureFiltering", "triFilter", "mtvu").containsAll(changed))
        assertEquals("my-save.ps2", updated.memoryCardSlot1Filename)
        assertFalse(updated.enableFastBoot)
    }
}
