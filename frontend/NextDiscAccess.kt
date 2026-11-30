// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

/** Metadata probes use the core's global CDVD reader, so they must share the VM ownership lock. */
object NextDiscAccess {
    fun <T> whenIdle(lifecycleLock: Any, isIdle: () -> Boolean, probe: () -> T): T? = synchronized(lifecycleLock) {
        // Hold the lock through the probe: checking once and releasing it would race beginRun().
        if (isIdle()) probe() else null
    }
}
