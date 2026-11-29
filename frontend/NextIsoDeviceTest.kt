package com.armsx2.next

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.*
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NextIsoDeviceTest {
    private fun sha(bytes: ByteArray) = NextIso9660.hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    @Test fun androidBuildAndRecoveryPreserveOriginalAndUnrelatedFiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "iso-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val files = mapOf("SYSTEM.CNF" to "BOOT2 = cdrom0:\\SLUS_212.14;1".toByteArray(), "SLUS_212.14" to "original".toByteArray(), "DATA/KEEP.DAT" to "keep".toByteArray())
        val mod = "modded".toByteArray()
        val zip = ByteArrayOutputStream().also { output -> ZipOutputStream(output).use { z -> z.putNextEntry(ZipEntry("installer/mod/SLUS_212.14")); z.write(mod); z.closeEntry() } }.toByteArray()
        val recipe = NextIsoRecipe(files.map { NextIsoFile(it.key, it.value.size.toLong(), sha(it.value)) }, listOf(NextIsoFile("SLUS_212.14", mod.size.toLong(), sha(mod))), zip.size.toLong(), sha(zip))
        val original = File(root, "original.iso")
        val unrelated = File(root, "save.ps2").apply { writeText("save") }
        try {
            FileOutputStream(original).use { out -> NextIso9660.write(ByteArray(16 * 2048), files.map { (path, bytes) -> NextIso9660.Content(path, bytes.size.toLong(), sha(bytes)) { bytes.inputStream() } }, out, { _, _, _ -> }, { false }) }
            val before = sha(original.readBytes())
            val builder = NextIsoBuilder(recipe, { Long.MAX_VALUE })
            val output = FileInputStream(original).use { builder.build(it.channel, { zip.inputStream() }, root, {}, { false }) }
            FileInputStream(output).use { stream ->
                val image = NextIso9660.inspect(stream.channel)
                assertTrue(NextIso9660.rc4DetectsDvd(stream.channel))
                assertArrayEquals(mod, NextIso9660.stream(stream.channel, image.files.getValue("SLUS_212.14")).readBytes())
                assertEquals(3, image.files.size)
            }
            assertEquals(before, sha(original.readBytes())); assertEquals("save", unrelated.readText())
            var cancelled = false
            assertThrows(InterruptedIOException::class.java) { FileInputStream(original).use { builder.build(it.channel, { zip.inputStream() }, root,
                { if (it.phase == "Creating patched ISO") cancelled = true }, { cancelled }) } }
            NextIsoBuilder.discardInterrupted(root)
            assertTrue(output.isFile); assertEquals(before, sha(original.readBytes()))
        } finally { root.deleteRecursively() }
    }
    @Test fun androidBundledIsoRecipeDigestAndFileSet() {
        val recipe = NextIsoTasks.recipe(InstrumentationRegistry.getInstrumentation().targetContext)
        assertEquals(82, recipe.outputs.size); assertEquals(19, recipe.overlay.size)
        assertTrue(recipe.needed > 6L * 1024 * 1024 * 1024)
    }
    @Test fun nativeCoreRecognizesFullCreatedIso() {
        val path = InstrumentationRegistry.getArguments().getString("createdIsoPath")
        assumeTrue("Requires explicitly supplied full generated ISO", path != null)
        val instrumentation = InstrumentationRegistry.getInstrumentation(); val context = instrumentation.targetContext
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")).use { it.readBytes() }
        val fd = android.os.ParcelFileDescriptor.open(File(path!!), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        val serial = kr.co.iefriends.pcsx2.NativeApp.getGameSerialFromFd(fd.detachFd())?.substringAfterLast(':')
        assertEquals(NextInstallation.SERIAL, serial)
    }
    @Test fun nativeBootFilenameReaderAcceptsConvertedCreatedIsoPath() {
        val path = InstrumentationRegistry.getArguments().getString("createdIsoPath")
        assumeTrue("Requires explicit generated image", path != null)
        val instrumentation = InstrumentationRegistry.getInstrumentation(); val context = instrumentation.targetContext
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")).use { it.readBytes() }
        val uri = android.net.Uri.fromFile(File(path!!)).toString()
        assertTrue("Unconverted file URI must reproduce the native filename failure", kr.co.iefriends.pcsx2.NativeApp.getGameTitle(uri).isBlank())
        // Exercise the native filename reader/CRC path, not the descriptor-only serial probe.
        val info = kr.co.iefriends.pcsx2.NativeApp.getGameTitle(NextInstallation.nativeLaunchPath(uri))
        assertTrue("Native filename reader failed: $info", info.contains(NextInstallation.SERIAL))
        assertTrue("Native reader must resolve the boot ELF and a nonzero CRC: $info", info.matches(Regex(".*\\|SLUS-21214 \\([0-9A-Fa-f]{8}\\)")) && !info.endsWith("(00000000)"))
        FileInputStream(File(path)).use { assertTrue("RC4 must detect DVD media", NextIso9660.rc4DetectsDvd(it.channel)) }
    }
    @Test fun explicitFullImageBootSmoke() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Explicit emulator-only boot smoke", args.getString("bootSmoke") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation(); val context = instrumentation.targetContext
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")).use { it.readBytes() }
        val activity = instrumentation.startActivitySync(android.content.Intent(context, com.armsx2.Main::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        val root = File("/storage/emulated/0/Download/NEXT-ISO-BOOT-QA").apply { mkdirs() }
        val iso = File(args.getString("createdIsoPath")!!)
        val runtime = com.armsx2.runtime.MainActivityRuntime
        try {
            instrumentation.runOnMainSync {
                runtime.systemDir.value = root.path
                runtime.prefs.edit().putString("systemDir", root.path).putString(NextInstallation.ISO, android.net.Uri.fromFile(iso).toString()).putString(NextInstallation.ISO_NAME, iso.name).commit()
            }
            NextInstallation.importBios(context, android.net.Uri.fromFile(File("/sdcard/Download/NEXT-QA-BIOS.ROM0")))
            instrumentation.runOnMainSync { runtime.finishSetup() }
            val deadline = System.currentTimeMillis() + 60_000
            while (!runtime.nativeReady.value && System.currentTimeMillis() < deadline) Thread.sleep(100)
            assertTrue("Native initialization did not complete", runtime.nativeReady.value)
            if (args.getString("testOnlyEmulatorOverride") == "true") {
                require(context.packageName.endsWith(".qa") && android.os.Build.MODEL.contains("sdk_gphone"))
                val settings = com.armsx2.config.ConfigStore.resolveForGame(NextInstallation.SERIAL).withJson {
                    put("renderer", args.getString("testRenderer") ?: "auto")
                    put("enableFastBoot", args.getString("testFastBoot") != "false")
                    if (args.getString("testInterpreter") == "true") {
                        put("recEE", false); put("recIOP", false)
                        put("recVU0", false); put("recVU1", false)
                        put("enableFastmem", false)
                    }
                }
                com.armsx2.config.ConfigStore.save(com.armsx2.config.SettingsScope.Game, NextInstallation.SERIAL, settings)
                instrumentation.runOnMainSync {
                    // Instrumentation-only override; never compiled into the application APK.
                    if (runtime.eState.value == com.armsx2.EmuState.EMULATOR_UNSUPPORTED) runtime.eState.value = com.armsx2.EmuState.STOPPED
                }
                println("TEST_ONLY_EMULATOR_OVERRIDE renderer=${settings.renderer} fastBoot=${settings.enableFastBoot}")
            }
            instrumentation.runOnMainSync { runtime.launchGame(android.net.Uri.fromFile(iso).toString(), NextInstallation.gameInfo()) }
            val seconds = args.getString("testSeconds")?.toIntOrNull()?.coerceIn(25, 180) ?: 25
            var earlyFrames = -1L
            for (second in 1..seconds) {
                Thread.sleep(1000)
                if (second == 10 || second == 25 || second == seconds) {
                    if (second == 10) earlyFrames = kr.co.iefriends.pcsx2.NativeApp.getPresentedFrameCount().toLong()
                    println("BOOT_SMOKE seconds=$second state=${runtime.eState.value} serial=${kr.co.iefriends.pcsx2.NativeApp.getGameSerial()} crc=${kr.co.iefriends.pcsx2.NativeApp.getGameCRC()} frames=${kr.co.iefriends.pcsx2.NativeApp.getPresentedFrameCount()}")
                    instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
                        File("/sdcard/Download/NEXT-boot-smoke-$second.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                        bitmap.recycle()
                    }
                }
            }
            assertEquals(com.armsx2.EmuState.RUNNING, runtime.eState.value)
            assertNotEquals("Boot ELF was not executed", "00000000", kr.co.iefriends.pcsx2.NativeApp.getGameCRC())
            assertTrue("Renderer did not present frames", kr.co.iefriends.pcsx2.NativeApp.getPresentedFrameCount() > 0)
            assertTrue("Renderer stalled after startup; visible game still requires screenshot review", kr.co.iefriends.pcsx2.NativeApp.getPresentedFrameCount().toLong() > earlyFrames)
        } finally { instrumentation.runOnMainSync { runtime.stop(saveAutosave = false); activity.finish() } }
    }
    @Test fun explicitFullAndroidServiceBuild() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Explicit full-disc fixture", args.getString("fullIsoBuild") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation(); val context = instrumentation.targetContext
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")).use { it.readBytes() }
        val activity = instrumentation.startActivitySync(android.content.Intent(context, com.armsx2.Main::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        val root = File("/storage/emulated/0/Download/NEXT-ISO-CREATE-QA").apply { mkdirs() }
        NextIsoBuilder.discardInterrupted(root) // Test-owned root; previous stopped runs may leave staging.
        val runtime = com.armsx2.runtime.MainActivityRuntime
        val sentinel = File(root, "memcards/sentinel.txt").apply { parentFile.mkdirs(); writeText("save") }
        val request = org.json.JSONObject().put("original", android.net.Uri.fromFile(File(args.getString("originalIsoPath")!!)).toString())
            .put("installer", android.net.Uri.fromFile(File(args.getString("installerZipPath")!!)).toString()).put("output", root.path).put("release", NextGameRelease.LEGACY.json()).toString()
        fun await() {
            val deadline = System.currentTimeMillis() + 10 * 60_000
            while (NextTextureTasks.busy && System.currentTimeMillis() < deadline) Thread.sleep(100)
            assertFalse("Service timeout", NextTextureTasks.busy)
        }
        try {
            instrumentation.runOnMainSync { runtime.systemDir.value = root.path; runtime.prefs.edit().putString("systemDir", root.path).commit() }
            NextTextureTasks.start(context, "iso-check", request); await()
            assertEquals(NextTextureTasks.state.value.message, request, NextIsoTasks.review.value?.request)
            NextTextureTasks.start(context, "iso-build", request); await()
            val path = runtime.prefs.getString(NextIsoTasks.LAST_OUTPUT, null)
            assertNotNull(NextTextureTasks.state.value.message, path)
            val file = File(path!!); assertTrue(file.isFile)
            assertEquals(3817193472L, file.length())
            FileInputStream(file).use { assertTrue("UDF/ISO payload extents must agree", NextUdfBridge.matchesIso(it.channel)) }
            val fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            assertEquals(NextInstallation.SERIAL, kr.co.iefriends.pcsx2.NativeApp.getGameSerialFromFd(fd.detachFd())?.substringAfterLast(':'))
            assertEquals("save", sentinel.readText()); assertTrue(NextIsoBuilder.pending(root).isEmpty())
            File("/sdcard/Download/NEXT-android-created-path.txt").writeText(path)
        } finally {
            if (NextTextureTasks.busy) { NextTextureTasks.cancel(context); await() }
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
    @Test fun explicitCancelFullBuildStopsService() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Explicit full-disc cancellation fixture", args.getString("fullIsoCancel") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation(); val context = instrumentation.targetContext
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")).use { it.readBytes() }
        val activity = instrumentation.startActivitySync(android.content.Intent(context, com.armsx2.Main::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        val root = File("/storage/emulated/0/Download/NEXT-ISO-CANCEL-QA").apply { mkdirs() }
        val runtime = com.armsx2.runtime.MainActivityRuntime
        val request = org.json.JSONObject().put("original", android.net.Uri.fromFile(File(args.getString("originalIsoPath")!!)).toString())
            .put("installer", android.net.Uri.fromFile(File(args.getString("installerZipPath")!!)).toString()).put("output", root.path).put("release", NextGameRelease.LEGACY.json()).toString()
        fun waitUntil(test: () -> Boolean) { val end = System.currentTimeMillis() + 30_000; while (!test() && System.currentTimeMillis() < end) Thread.sleep(25); assertTrue("Timed out: ${NextTextureTasks.state.value}", test()) }
        try {
            instrumentation.runOnMainSync { runtime.systemDir.value = root.path; runtime.prefs.edit().putString("systemDir", root.path).commit() }
            NextTextureTasks.start(context, "iso-check", request); waitUntil { !NextTextureTasks.busy }
            NextTextureTasks.start(context, "iso-build", request)
            waitUntil { NextTextureTasks.state.value.progress.phase == "Verifying official installer" && NextTextureTasks.state.value.progress.done > 0 }
            NextTextureTasks.cancel(context); waitUntil { !NextTextureTasks.busy }
            val manager = context.getSystemService(android.app.ActivityManager::class.java)
            @Suppress("DEPRECATION")
            fun serviceStopped() = manager.getRunningServices(100).none { it.service.className == NextTextureInstallService::class.java.name }
            waitUntil { serviceStopped() }
            assertTrue(NextTextureTasks.state.value.message, NextTextureTasks.state.value.message.startsWith("ISO creation cancelled."))
            assertTrue(NextIsoBuilder.pending(root).isEmpty())
        } finally {
            if (NextTextureTasks.busy) { NextTextureTasks.cancel(context); waitUntil { !NextTextureTasks.busy } }
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
