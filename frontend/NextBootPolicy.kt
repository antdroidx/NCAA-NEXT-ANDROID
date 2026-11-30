// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import com.armsx2.config.ConfigStore
import com.armsx2.config.Settings

/** PLAY NCAA NEXT always boots the disc directly, including after a reset or deferred cold launch. */
object NextBootPolicy {
    fun resolved(serial: String?, settings: Settings): Settings =
        if (serial == NextInstallation.SERIAL && !settings.enableFastBoot) settings.withJson { put("enableFastBoot", true) }
        else settings

    // Force an explicit true into the staged game INI even when global already equals true.
    // Otherwise a stale per-game INI can override the base setting during VM initialization.
    fun stageBaseline(settings: Settings): Settings = settings.withJson { put("enableFastBoot", false) }

    fun stage(serial: String?): Boolean {
        if (serial != NextInstallation.SERIAL) return false
        resolved(serial, ConfigStore.resolveForGame(serial))
            .stageGameSettingsIni(stageBaseline(ConfigStore.loadGlobal()), serial)
        return true
    }
}
