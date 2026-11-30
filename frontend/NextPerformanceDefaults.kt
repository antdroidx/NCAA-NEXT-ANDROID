// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import com.armsx2.config.ConfigStore
import org.json.JSONObject

/** Seed a NEXT profile once. Saved choices remain editable and are never forced each boot. */
object NextPerformanceDefaults {
    private const val MARKER = "_ncaaNextPerformanceDefaultsVersion"
    fun seed(existing: JSONObject?): JSONObject? {
        val version = existing?.optInt(MARKER, 0) ?: 0
        if (version >= 2) return null
        return JSONObject(existing?.toString() ?: "{}").apply {
            if (version < 1) {
                put("deinterlaceMode", 1) // None/Off; 0 is Automatic.
                put("hwMipmap", false)
                put("mipmapSw", false)
                put("loadTextureReplacements", true)
                put("loadTextureReplacementsAsync", true)
                put("textureFiltering", 2) // PS2 bilinear.
                put("triFilter", 1) // PS2 trilinear; -1 is Automatic.
                put("mtvu", true)
            }
            put("textureReplacementMethod", 1) // Explicit Legacy, rather than Auto.
            put("precacheTextureReplacements", false)
            put("enableFastBoot", true)
            put("enableGameFixes", true)
            put("enablePatches", true)
            if (!has("renderer")) put("renderer", "vulkan")
            put(MARKER, 2) // Travels with the profile backup; later edits and restores keep their choices.
        }
    }

    @Synchronized fun ensure(serial: String?) {
        if (serial != NextInstallation.SERIAL) return
        val update = seed(ConfigStore.loadOverrides(serial)) ?: return
        ConfigStore.saveOverrides(serial, update)
    }
}
