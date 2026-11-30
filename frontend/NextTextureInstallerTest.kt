package com.armsx2.next

import java.io.*
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Assume.assumeNoException
import org.junit.Test

class NextTextureInstallerTest {
    private val revision = "a".repeat(40)
    private val images = linkedMapOf("team/a.png" to "official A".toByteArray(), "team/b.dds" to "official B".toByteArray())
    private fun blob(bytes: ByteArray) = NextTextureManifest.hex(MessageDigest.getInstance("SHA-1").apply {
        update("blob ${bytes.size}\u0000".toByteArray()); update(bytes)
    }.digest())
    private fun manifest() = NextTextureManifest(revision, images.map { NextTextureEntry(it.key, it.value.size.toLong(), blob(it.value)) })
    private fun zip(entries: Map<String, ByteArray> = images, raw: Boolean = false): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { output -> entries.forEach { (path, data) ->
            output.putNextEntry(ZipEntry(if (raw) path else "ncaa-next-27-$revision/${NextTextureManifest.DESTINATION}/$path"))
            output.write(data); output.closeEntry()
        } }
    }.toByteArray()
    private fun fixture(test: (File) -> Unit) {
        val root = Files.createTempDirectory("next-texture-test-").toFile()
        try { test(root) } finally { root.deleteRecursively() }
    }
    private fun target(root: File, path: String) = File(root, "${NextTextureManifest.DESTINATION}/$path")
    private fun put(root: File, path: String, value: String): File = target(root, path).apply { parentFile.mkdirs(); writeText(value) }
    private fun plan(root: File, installer: NextTextureInstaller = NextTextureInstaller()) = installer.plan(root, manifest(), {}, { false })
    private fun install(root: File, replace: Boolean = false, bytes: ByteArray = zip(), installer: NextTextureInstaller = NextTextureInstaller()): NextTextureInstaller.Result {
        return installer.install(plan(root, installer), replace, { bytes.inputStream() }, {}, { false })
    }

    @Test fun freshSourceZipInstallsIntoExactSerialFolder() = fixture { root ->
        val result = install(root)
        assertEquals(2, result.added)
        images.forEach { (path, bytes) -> assertArrayEquals(bytes, target(root, path).readBytes()) }
        assertFalse(NextTextureInstaller.hasPending(root))
        assertTrue(File(result.backup, "manifest.tsv").isFile)
        assertFalse(File(result.backup, "staged").exists())
    }

    @Test fun selectiveRepairRequestsOnly204MissingAndKeepsFiveConflicts() = fixture { root ->
        val bytes = "texture".toByteArray()
        val entries = (0 until 55640).map { NextTextureEntry("team/$it.png", bytes.size.toLong(), blob(bytes)) }
        val changes = entries.take(209).mapIndexed { i, entry ->
            NextTextureInstaller.Change(entry, if (i < 204) null else blob("custom".toByteArray()))
        }
        entries.subList(204, 209).forEach { put(root, it.path, "custom") }
        val p = NextTextureInstaller.Plan(root.canonicalFile, NextTextureManifest(revision, entries), changes, 55431)
        val requested = ArrayList<String>()
        val progress = ArrayList<NextTextureInstaller.Progress>()
        val result = NextTextureInstaller().installFiles(p, false, { requested += it.path; bytes.inputStream() }, progress::add, { false })
        assertEquals(entries.take(204).map { it.path }, requested)
        assertEquals(204, result.added); assertEquals(5, result.preserved)
        assertTrue(progress.filter { it.phase == "Downloading selected textures" }.all { it.total == 204L })
        entries.subList(204, 209).forEach { assertEquals("custom", target(root, it.path).readText()) }
        assertFalse(target(root, entries[209].path).exists())
    }

    @Test fun selectiveRepairBacksUpOnlyApprovedConflicts() = fixture { root ->
        put(root, "team/a.png", "custom edit")
        val requested = ArrayList<String>()
        val result = NextTextureInstaller().installFiles(plan(root), true,
            { requested += it.path; images.getValue(it.path).inputStream() }, {}, { false })
        assertEquals(images.keys.toList(), requested)
        assertEquals("custom edit", File(result.backup, "backup/team/a.png").readText())
        assertEquals(1, result.replaced)
    }

    @Test fun selectiveFailureNeverCommitsEarlierDownloads() = fixture { root ->
        val installer = NextTextureInstaller()
        assertThrows(IOException::class.java) {
            installer.installFiles(plan(root), false, {
                if (it.path == "team/b.dds") throw IOException("Network interrupted")
                images.getValue(it.path).inputStream()
            }, {}, { false })
        }
        assertFalse(target(root, "team/a.png").exists()); assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun selectiveRejectsWrongHashTruncationAndExcessBytes() = fixture { root ->
        for (bytes in listOf("tampered A".toByteArray(), byteArrayOf(1), ByteArray(100))) {
            assertThrows(IllegalArgumentException::class.java) {
                NextTextureInstaller().installFiles(plan(root), false, { bytes.inputStream() }, {}, { false })
            }
            assertFalse(target(root, "team/a.png").exists()); assertFalse(NextTextureInstaller.hasPending(root))
        }
    }

    @Test fun selectiveCancellationStopsRequestsAndKeepsLiveFiles() = fixture { root ->
        var stop = false
        assertThrows(InterruptedIOException::class.java) {
            NextTextureInstaller().installFiles(plan(root), false, { stop = true; images.getValue(it.path).inputStream() }, {}, { stop })
        }
        assertFalse(target(root, "team/a.png").exists()); assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun pinnedFileUrlsEncodeSpacesUnicodeAndPercent() {
        val entry = NextTextureEntry("team/A #é%.png", 1, "a".repeat(40))
        assertEquals("https://raw.githubusercontent.com/ncaanext/ncaa-next-27/$revision/${NextTextureManifest.DESTINATION}/team/A%20%23%C3%A9%25.png",
            NextTextureManifest.fileUrl(revision, entry))
    }

    @Test fun defaultPreservesCollisionsCustomsSavesAndSettings() = fixture { root ->
        val custom = put(root, "team/a.png", "custom edit")
        val user = put(root, "user-customs/my.png", "private custom")
        val save = File(root, "memcards/player.ps2").apply { parentFile.mkdirs(); writeText("SAVE") }
        val settings = File(root, "PCSX2-Android.ini").apply { writeText("settings") }
        val result = install(root)
        assertEquals(1, result.preserved); assertEquals(1, result.added)
        assertEquals("custom edit", custom.readText()); assertEquals("private custom", user.readText())
        assertEquals("SAVE", save.readText()); assertEquals("settings", settings.readText())
    }

    @Test fun approvedReplacementsRetainOriginalBackup() = fixture { root ->
        put(root, "team/a.png", "custom edit")
        val result = install(root, replace = true)
        assertEquals(1, result.replaced)
        assertEquals("custom edit", File(result.backup, "backup/team/a.png").readText())
        assertEquals("official A", target(root, "team/a.png").readText())
    }

    @Test fun matchingFilesAreNotStagedAgain() = fixture { root ->
        put(root, "team/a.png", "official A")
        val p = plan(root)
        assertEquals(1, p.identical); assertEquals(1, p.added)
        assertEquals(images.getValue("team/b.dds").size.toLong() + NextTextureInstaller.SPACE_MARGIN, p.needed(false))
    }

    @Test fun cancellingBeforeExtractionLeavesExistingFilesAlone() = fixture { root ->
        val custom = put(root, "team/a.png", "custom edit")
        val installer = NextTextureInstaller()
        val p = plan(root, installer)
        assertThrows(InterruptedIOException::class.java) {
            installer.install(p, true, { zip().inputStream() }, {}, { true })
        }
        assertEquals("custom edit", custom.readText())
        assertFalse(target(root, "team/b.dds").exists()); assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun insufficientSpaceStopsBeforeOpeningArchive() = fixture { root ->
        val installer = NextTextureInstaller(freeSpace = { 0 })
        var opened = false
        assertThrows(IllegalArgumentException::class.java) {
            installer.install(plan(root, installer), false, { opened = true; zip().inputStream() }, {}, { false })
        }
        assertFalse(opened); assertFalse(target(root, "team/a.png").exists())
    }

    @Test fun incompleteZipNeverChangesLiveTextures() = fixture { root ->
        put(root, "team/a.png", "custom edit")
        assertThrows(IllegalArgumentException::class.java) { install(root, true, zip(images.filterKeys { it == "team/a.png" })) }
        assertEquals("custom edit", target(root, "team/a.png").readText())
        assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun wrongHashNeverChangesLiveTextures() = fixture { root ->
        val changed = images.toMutableMap().apply { this["team/a.png"] = "tampered A".toByteArray() }
        assertThrows(IllegalArgumentException::class.java) { install(root, bytes = zip(changed)) }
        assertFalse(target(root, "team/a.png").exists())
    }

    @Test fun traversalEntryIsRejectedEvenWhenOutsideTextureFolder() = fixture { root ->
        assertThrows(IllegalStateException::class.java) { install(root, bytes = zip(mapOf("ncaa-next-27-$revision/../../escape" to byteArrayOf(1)), raw = true)) }
        assertFalse(File(root, "escape").exists()); assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun caseAliasAndUnknownTextureAreRejected() = fixture { root ->
        assertThrows(IllegalArgumentException::class.java) {
            install(root, bytes = zip(images + ("team/A.png" to "duplicate".toByteArray())))
        }
        assertFalse(target(root, "team/a.png").exists())
    }

    @Test fun duplicateExactZipEntriesAreRejected() = fixture { root ->
        val single = zip(images.filterKeys { it == "team/a.png" })
        val end = single.indices.first { i -> i + 3 < single.size && single[i] == 0x50.toByte() && single[i+1] == 0x4b.toByte() && single[i+2] == 1.toByte() && single[i+3] == 2.toByte() }
        val duplicate = single.copyOfRange(0, end) + single
        assertThrows(IllegalArgumentException::class.java) { install(root, bytes = duplicate) }
        assertFalse(target(root, "team/a.png").exists())
    }

    @Test fun protectedPathsCannotEnterManifest() {
        for (path in listOf("user-customs/a.png", ".hidden/a.png", "../a.png", "C:/a.png")) {
            assertThrows(IllegalArgumentException::class.java) { NextTextureManifest(revision, listOf(NextTextureEntry(path, 1, "b".repeat(40)))) }
        }
    }

    @Test fun symlinkDestinationCannotEscapeInstallation() = fixture { root ->
        val outside = Files.createTempDirectory("next-outside-")
        try {
            val folder = target(root, "team"); folder.parentFile.mkdirs()
            try { Files.createSymbolicLink(folder.toPath(), outside) } catch (error: Exception) { assumeNoException(error) }
            assertThrows(IllegalArgumentException::class.java) { plan(root) }
            assertFalse(Files.exists(outside.resolve("a.png")))
        } finally { outside.toFile().deleteRecursively() }
    }

    private class ProcessDeath : Error("Simulated process death")

    @Test fun zipReplacementWithoutBackupKeepsOnlyUpdatedFiles() = fixture { root ->
        put(root, "team/a.png", "outdated official")
        val custom = put(root, "user-customs/custom.png", "custom")
        val installer = NextTextureInstaller()
        val result = installer.install(plan(root), true, { zip().inputStream() }, {}, { false }, retainBackups = false)
        assertEquals(1, result.replaced); assertFalse(result.backupKept)
        assertArrayEquals(images.getValue("team/a.png"), target(root, "team/a.png").readBytes())
        assertEquals("custom", custom.readText())
        assertFalse(File(result.backup, "backup").exists())
        assertFalse(NextTextureInstaller.hasPending(root))
        assertTrue(NextTextureInstaller.summary(root).contains("without keeping backups"))
    }
    @Test fun selectiveReplacementWithoutBackupDiscardsOldFiles() = fixture { root ->
        put(root, "team/a.png", "outdated official")
        val result = NextTextureInstaller().installFiles(plan(root), true, { images.getValue(it.path).inputStream() }, {}, { false }, retainBackups = false)
        assertEquals(1, result.replaced); assertFalse(File(result.backup, "backup").exists())
        images.forEach { (path, bytes) -> assertArrayEquals(bytes, target(root, path).readBytes()) }
    }
    @Test fun interruptedNoBackupCommitStillRestoresOriginals() = fixture { root ->
        put(root, "team/a.png", "outdated official")
        val installer = NextTextureInstaller(checkpoint = { if (it.startsWith("after-install:")) throw ProcessDeath() })
        assertThrows(ProcessDeath::class.java) {
            installer.installFiles(plan(root), true, { images.getValue(it.path).inputStream() }, {}, { false }, retainBackups = false)
        }
        NextTextureInstaller().recover(root) {}
        assertEquals("outdated official", target(root, "team/a.png").readText())
        assertFalse(NextTextureInstaller.hasPending(root))
    }
    @Test fun interruptedNoBackupCleanupKeepsNewFilesAndRemovesOldOnRecovery() = fixture { root ->
        put(root, "team/a.png", "outdated official")
        val installer = NextTextureInstaller(checkpoint = { if (it == "after-complete") throw ProcessDeath() })
        assertThrows(ProcessDeath::class.java) {
            installer.installFiles(plan(root), true, { images.getValue(it.path).inputStream() }, {}, { false }, retainBackups = false)
        }
        assertTrue(NextTextureInstaller.hasPending(root))
        NextTextureInstaller().recover(root) {}
        assertFalse(NextTextureInstaller.hasPending(root))
        images.forEach { (path, bytes) -> assertArrayEquals(bytes, target(root, path).readBytes()) }
        assertFalse(root.walkTopDown().any { it.name == "backup" && it.isDirectory })
        NextTextureInstaller().recover(root) {}
    }

    @Test fun processDeathAfterBackupCanBeRecovered() = fixture { root ->
        put(root, "team/a.png", "custom edit")
        val installer = NextTextureInstaller(checkpoint = { if (it.startsWith("after-backup:")) throw ProcessDeath() })
        assertThrows(ProcessDeath::class.java) { install(root, true, installer = installer) }
        assertTrue(NextTextureInstaller.hasPending(root))
        NextTextureInstaller().recover(root) {}
        assertEquals("custom edit", target(root, "team/a.png").readText())
        assertFalse(target(root, "team/b.dds").exists()); assertFalse(NextTextureInstaller.hasPending(root))
        NextTextureInstaller().recover(root) {} // Idempotent.
    }

    @Test fun processDeathAfterInstallCanBeRecovered() = fixture { root ->
        put(root, "team/a.png", "custom edit")
        val installer = NextTextureInstaller(checkpoint = { if (it.startsWith("after-install:")) throw ProcessDeath() })
        assertThrows(ProcessDeath::class.java) { install(root, true, installer = installer) }
        NextTextureInstaller().recover(root) {}
        assertEquals("custom edit", target(root, "team/a.png").readText())
        assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun externallyChangedFileIsPreservedAndRecoveryCanRetry() = fixture { root ->
        put(root, "team/a.png", "custom edit")
        val installer = NextTextureInstaller(checkpoint = { if (it.startsWith("after-install:")) throw ProcessDeath() })
        assertThrows(ProcessDeath::class.java) { install(root, true, installer = installer) }
        put(root, "team/a.png", "external change")
        assertThrows(IllegalArgumentException::class.java) { NextTextureInstaller().recover(root) {} }
        assertEquals("external change", target(root, "team/a.png").readText())
        assertTrue(NextTextureInstaller.hasPending(root))
        put(root, "team/a.png", "official A")
        NextTextureInstaller().recover(root) {}
        assertEquals("custom edit", target(root, "team/a.png").readText())
    }

    @Test fun ordinaryCommitFailureRollsBackAutomatically() = fixture { root ->
        put(root, "team/a.png", "custom edit")
        val installer = NextTextureInstaller(checkpoint = { if (it.startsWith("after-install:")) throw IOException("Disk failure") })
        assertThrows(IOException::class.java) { install(root, true, installer = installer) }
        assertEquals("custom edit", target(root, "team/a.png").readText())
        assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun concurrentNewFileIsNotOverwrittenOrDeleted() = fixture { root ->
        val installer = NextTextureInstaller()
        val p = plan(root, installer)
        assertThrows(IllegalArgumentException::class.java) {
            installer.install(p, false, { put(root, "team/a.png", "created after review"); zip().inputStream() }, {}, { false })
        }
        assertEquals("created after review", target(root, "team/a.png").readText())
        assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun directoryPayloadIsRejectedWithoutUnboundedDrain() = fixture { root ->
        assertThrows(IllegalArgumentException::class.java) {
            install(root, bytes = zip(mapOf("ncaa-next-27-$revision/empty/" to byteArrayOf(1)), raw = true))
        }
        assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun processDeathDuringJobCreationIsRecoverable() = fixture { root ->
        val installer = NextTextureInstaller()
        assertThrows(InterruptedIOException::class.java) {
            installer.install(plan(root), false, { zip().inputStream() }, {}, { true })
        }
        val orphan = File(root, ".ncaa-next-textures/job-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        File(orphan, "staged/partial.png").apply { parentFile.mkdirs(); writeText("staged only") }
        assertTrue(NextTextureInstaller.hasPending(root))
        installer.recover(root) {}
        assertFalse(orphan.exists()); assertFalse(NextTextureInstaller.hasPending(root))
    }
}
