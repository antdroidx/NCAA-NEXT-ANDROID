package com.armsx2.next

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Executes on Android's ZIP implementation and real filesystem, with tiny synthetic fixtures. */
class NextTextureDeviceTest {
    private val revision = "a".repeat(40)
    private val bytes = "device fixture".toByteArray()
    private fun manifest(): NextTextureManifest {
        val digest = MessageDigest.getInstance("SHA-1").apply { update("blob ${bytes.size}\u0000".toByteArray()); update(bytes) }
        return NextTextureManifest(revision, listOf(NextTextureEntry("team/a.png", bytes.size.toLong(), NextTextureManifest.hex(digest.digest()))))
    }
    private fun archive() = ByteArrayOutputStream().also { buffer -> ZipOutputStream(buffer).use {
        it.putNextEntry(ZipEntry("ncaa-next-27-$revision/${NextTextureManifest.DESTINATION}/team/a.png"))
        it.write(bytes); it.closeEntry()
    } }.toByteArray()
    private fun fixture(block: (File) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "next-device-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        try { block(root) } finally { root.deleteRecursively() }
    }
    private fun target(root: File) = File(root, "${NextTextureManifest.DESTINATION}/team/a.png")

    @Test fun androidZipAndMoveInstallPreserveCustomFile() = fixture { root ->
        val unrelated = File(root, "memcards/sentinel.ps2").apply { parentFile.mkdirs(); writeText("save") }
        val installer = NextTextureInstaller()
        installer.install(installer.plan(root, manifest(), {}, { false }), false, { archive().inputStream() }, {}, { false })
        assertArrayEquals(bytes, target(root).readBytes()); assertEquals("save", unrelated.readText())
        assertFalse(NextTextureInstaller.hasPending(root))
    }

    private class ProcessDeath : Error()
    @Test fun androidRecoveryRestoresOriginalAfterInterruptedCommit() = fixture { root ->
        target(root).apply { parentFile.mkdirs(); writeText("original") }
        val installer = NextTextureInstaller(checkpoint = { if (it.startsWith("after-install:")) throw ProcessDeath() })
        try { installer.install(installer.plan(root, manifest(), {}, { false }), true, { archive().inputStream() }, {}, { false }); fail("Expected simulated interruption") }
        catch (_: ProcessDeath) { }
        assertTrue(NextTextureInstaller.hasPending(root))
        NextTextureInstaller().recover(root) {}
        assertEquals("original", target(root).readText()); assertFalse(NextTextureInstaller.hasPending(root))
    }

    @Test fun bundledManifestIsCompleteAndMatchesPinnedDigest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manifest = NextTextureInstallService.loadManifest(context)
        assertEquals(55640, manifest.entries.size)
        assertEquals(22_645_515_010L, manifest.bytes)
        assertEquals(NextTextureManifest.REVISION, manifest.revision)
    }

    @Test fun androidSymlinkCannotEscapeDataRoot() = fixture { root ->
        val outside = File(root, "outside").apply { mkdirs() }
        File(outside, "sentinel").writeText("keep")
        val parent = target(root).parentFile
        parent.parentFile.mkdirs()
        java.nio.file.Files.createSymbolicLink(parent.toPath(), outside.toPath())
        try {
            NextTextureInstaller().plan(root, manifest(), {}, { false })
            fail("Symlink should be rejected")
        } catch (_: IllegalArgumentException) { }
        assertEquals("keep", File(outside, "sentinel").readText())
        java.nio.file.Files.delete(parent.toPath())
    }

    @Test fun androidZip64EntryCountIsSupported() = fixture { root ->
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { output ->
            repeat(66_000) { index ->
                output.putNextEntry(ZipEntry("ncaa-next-27-$revision/dirs/$index/"))
                output.closeEntry()
            }
            output.putNextEntry(ZipEntry("ncaa-next-27-$revision/${NextTextureManifest.DESTINATION}/team/a.png"))
            output.write(bytes); output.closeEntry()
        }
        val installer = NextTextureInstaller()
        installer.install(installer.plan(root, manifest(), {}, { false }), false, { buffer.toByteArray().inputStream() }, {}, { false })
        assertArrayEquals(bytes, target(root).readBytes())
    }

    @Test fun foregroundServiceChecksAndInstallsWithoutChangingSaves() = fixture { root ->
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")).use { it.readBytes() }
        val activity = instrumentation.startActivitySync(android.content.Intent(context, com.armsx2.Main::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        val previousRoot = com.armsx2.runtime.MainActivityRuntime.systemDir.value
        val previousState = NextTextureTasks.state.value
        // Test-only reflection supplies a tiny manifest; no fixture override is shipped in the app.
        val field = NextTextureInstallService::class.java.getDeclaredField("cachedManifest").apply { isAccessible = true }
        val previousManifest = field.get(null)
        val source = File(root, "source.zip").apply { writeBytes(archive()) }
        val save = File(root, "memcards/sentinel.ps2").apply { parentFile.mkdirs(); writeText("save") }
        val cache = File(root, "cache/texture-index-v1-aaaaaaaaaaaaaaaa.idx").apply { parentFile.mkdirs(); writeText("derived") }
        try {
            instrumentation.runOnMainSync { com.armsx2.runtime.MainActivityRuntime.systemDir.value = root.canonicalPath }
            field.set(null, manifest())
            NextTextureTasks.start(context, "check", android.net.Uri.fromFile(source).toString())
            awaitTask()
            assertNotNull(NextTextureTasks.state.value.plan)
            NextTextureTasks.start(context, "install")
            awaitTask()
            assertArrayEquals(bytes, target(root).readBytes())
            assertEquals("save", save.readText()); assertFalse(cache.exists())
            assertFalse(NextTextureInstaller.hasPending(root))
            assertTrue(NextTextureTasks.state.value.message.startsWith("Textures installed:"))
        } finally {
            if (NextTextureTasks.busy) { NextTextureTasks.cancel(context); awaitTask() }
            field.set(null, previousManifest)
            NextTextureTasks.state.value = previousState
            instrumentation.runOnMainSync { com.armsx2.runtime.MainActivityRuntime.systemDir.value = previousRoot; activity.finish() }
        }
    }

    private fun awaitTask() {
        val deadline = System.currentTimeMillis() + 30_000
        while (NextTextureTasks.busy && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertFalse("Background task timed out: ${NextTextureTasks.state.value}", NextTextureTasks.busy)
    }

    @Test fun selectiveServiceDownloadsOneOfficialFileAndPreservesConflict() = fixture { root ->
        org.junit.Assume.assumeTrue("Explicit live GitHub test", InstrumentationRegistry.getArguments().getString("liveGitHub") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")).use { it.readBytes() }
        val activity = instrumentation.startActivitySync(android.content.Intent(context, com.armsx2.Main::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        val previousRoot = com.armsx2.runtime.MainActivityRuntime.systemDir.value
        val previousState = NextTextureTasks.state.value
        val field = NextTextureInstallService::class.java.getDeclaredField("cachedManifest").apply { isAccessible = true }
        val previousManifest = field.get(null)
        val official = NextTextureInstallService.loadManifest(context).entries.first { it.bytes < 200_000 }
        val conflict = File(root, "${NextTextureManifest.DESTINATION}/selective-test/preserve.png").apply { parentFile.mkdirs(); writeText("custom") }
        val digest = NextTextureManifest.hex(MessageDigest.getInstance("SHA-1").apply { update("blob 8\u0000official".toByteArray()) }.digest())
        try {
            instrumentation.runOnMainSync { com.armsx2.runtime.MainActivityRuntime.systemDir.value = root.canonicalPath }
            field.set(null, NextTextureManifest(NextTextureManifest.REVISION, listOf(official, NextTextureEntry("selective-test/preserve.png", 8, digest))))
            NextTextureTasks.start(context, "check"); awaitTask()
            assertEquals(1, NextTextureTasks.state.value.plan!!.added)
            assertEquals(1, NextTextureTasks.state.value.plan!!.conflicts)
            NextTextureTasks.start(context, "install"); awaitTask()
            val installed = File(root, "${NextTextureManifest.DESTINATION}/${official.path}")
            assertTrue(NextTextureTasks.state.value.message, installed.isFile)
            assertEquals(official.bytes, installed.length())
            assertEquals(official.blob, NextTextureManifest.blobHash(installed))
            assertEquals("custom", conflict.readText())
            assertTrue(NextTextureTasks.state.value.message, NextTextureTasks.state.value.message.startsWith("Textures installed: 1 added, 0 replaced, 1 local files kept."))
        } finally {
            if (NextTextureTasks.busy) { NextTextureTasks.cancel(context); awaitTask() }
            field.set(null, previousManifest); NextTextureTasks.state.value = previousState
            instrumentation.runOnMainSync { com.armsx2.runtime.MainActivityRuntime.systemDir.value = previousRoot; activity.finish() }
        }
    }

    @Test fun renderAdaptiveShieldIconPreview() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = context.applicationInfo.loadIcon(context.packageManager)
        assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
        val bitmap = android.graphics.Bitmap.createBitmap(512, 512, android.graphics.Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 512, 512)
        icon.draw(android.graphics.Canvas(bitmap))
        File(context.getExternalFilesDir(null), "next-shield-icon-preview.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
