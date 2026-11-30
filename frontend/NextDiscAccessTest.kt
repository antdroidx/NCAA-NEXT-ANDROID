package com.armsx2.next

import com.armsx2.runtime.VmCompletionBarrier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test

class NextDiscAccessTest {
    @Test fun coldBootMetadataMissCannotCloseTheMountedDisc() {
        val gate = VmCompletionBarrier()
        var mounted = true
        gate.beginRun() // Ownership is reserved before the UI says RUNNING or the core has a CRC.
        val metadata = NextDiscAccess.whenIdle(gate, { !gate.running && !gate.stopping }) {
            // Models GameList::PopulateEntryFromPath opening and closing the global ISO reader.
            mounted = false
            "disc metadata"
        }
        assertNull(metadata)
        assertTrue("First boot must retain its mounted ISO", mounted)
    }

    @Test fun probeRemainsBlockedUntilShutdownAndRunLoopBothComplete() {
        val gate = VmCompletionBarrier()
        fun probe() = NextDiscAccess.whenIdle(gate, { !gate.running && !gate.stopping }) { "metadata" }
        gate.beginRun(); gate.requestStop(); gate.stopReturned()
        assertNull(probe())
        gate.runReturned()
        assertNull(probe())
        assertTrue(gate.takeCompletion())
        assertEquals("metadata", probe())
    }

    @Test fun launchWaitsForAnAlreadyRunningProbeToReleaseTheDisc() {
        val gate = VmCompletionBarrier()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val attemptingLaunch = CountDownLatch(1)
        val launched = CountDownLatch(1)
        val probeOwnsDisc = AtomicBoolean(false)
        val overlapped = AtomicBoolean(false)
        val probe = Thread {
            NextDiscAccess.whenIdle(gate, { !gate.running && !gate.stopping }) {
                probeOwnsDisc.set(true); entered.countDown()
                release.await(5, TimeUnit.SECONDS)
                probeOwnsDisc.set(false)
            }
        }
        val launch = Thread {
            attemptingLaunch.countDown()
            synchronized(gate) {
                overlapped.set(probeOwnsDisc.get())
                gate.beginRun(); launched.countDown()
            }
        }
        try {
            probe.start(); assertTrue(entered.await(2, TimeUnit.SECONDS))
            launch.start(); assertTrue(attemptingLaunch.await(2, TimeUnit.SECONDS))
            assertFalse("Launch must wait for the reader to close", launched.await(100, TimeUnit.MILLISECONDS))
            release.countDown(); assertTrue(launched.await(2, TimeUnit.SECONDS))
            assertFalse(overlapped.get())
        } finally {
            release.countDown(); probe.join(3000); if (launch.state != Thread.State.NEW) launch.join(3000)
        }
    }

    @Test fun failedProbeReleasesTheOwnershipLock() {
        val gate = VmCompletionBarrier()
        assertThrows(IllegalStateException::class.java) {
            NextDiscAccess.whenIdle(gate, { true }) { error("unreadable image") }
        }
        val started = CountDownLatch(1)
        val launch = Thread { gate.beginRun(); started.countDown() }
        launch.start(); assertTrue(started.await(2, TimeUnit.SECONDS)); launch.join(3000)
    }
}
