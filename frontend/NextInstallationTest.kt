package com.armsx2.next

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class NextInstallationTest {
    @Test fun localIsoUriBecomesDecodedNativePath() {
        assertEquals("/storage/emulated/0/NCAA NEXT/game #1.iso", NextInstallation.nativeLaunchPath("file:///storage/emulated/0/NCAA%20NEXT/game%20%231.iso"))
        assertEquals("/storage/1234-5678/NEXT.iso", NextInstallation.nativeLaunchPath("file:///storage/1234-5678/NEXT.iso"))
    }
    @Test fun contentUriAndRawPathsRemainUnchanged() {
        for (path in listOf("content://com.android.externalstorage.documents/document/primary%3ANEXT.iso", "/storage/emulated/0/NEXT.iso", ""))
            assertEquals(path, NextInstallation.nativeLaunchPath(path))
    }
    @Test fun nonlocalOrMalformedFileUrisAreRejected() {
        for (path in listOf("file://server/game.iso", "file:relative.iso", "file:///game.iso?other", "file:///game.iso#fragment", "file:///game%00.iso"))
            assertThrows(IllegalArgumentException::class.java) { NextInstallation.nativeLaunchPath(path) }
    }
    private fun directory(test: (File) -> Unit) {
        val root = Files.createTempDirectory("next-installation-test-").toFile()
        try { test(root) } finally { root.deleteRecursively() }
    }

    @Test fun accessProbePreservesExistingUserFiles() = directory { root ->
        val sentinel = File(root, ".armsx2-write-probe").apply { writeText("user data") }
        assertTrue(NextInstallation.writableDirectory(root.path))
        assertEquals("user data", sentinel.readText())
        assertEquals(listOf(sentinel.name), root.list()!!.toList())
    }

    @Test fun accessProbeDoesNotCreateMissingInstallation() = directory { root ->
        val missing = File(root, "unmounted-card")
        assertFalse(NextInstallation.writableDirectory(missing.path))
        assertFalse(missing.exists())
    }

    @Test fun biosImportDeduplicatesAndPreservesOtherFiles() = directory { root ->
        val original = File(root, "bios.bin").apply { writeText("original") }
        val first = NextBiosStore.store("valid BIOS".byteInputStream(), root) { true }
        val second = NextBiosStore.store("valid BIOS".byteInputStream(), root) { true }
        assertEquals(first, second)
        assertEquals("original", original.readText())
        assertEquals(2, root.list()!!.size)
    }

    @Test fun invalidAndOversizedImportsLeaveNoFiles() = directory { root ->
        assertThrows(IllegalArgumentException::class.java) {
            NextBiosStore.store("bad BIOS".byteInputStream(), root) { false }
        }
        assertThrows(IllegalArgumentException::class.java) {
            NextBiosStore.store(ByteArray(9).inputStream(), root, limit = 8) { true }
        }
        assertTrue(root.list()!!.isEmpty())
    }

    @Test fun corruptedExistingCopyIsNeverReplaced() = directory { root ->
        val stored = NextBiosStore.store("valid BIOS".byteInputStream(), root) { true }
        stored.writeText("user changed this")
        assertThrows(IllegalArgumentException::class.java) {
            NextBiosStore.store("valid BIOS".byteInputStream(), root) { true }
        }
        assertEquals("user changed this", stored.readText())
        assertEquals(1, root.list()!!.size)
    }
}
