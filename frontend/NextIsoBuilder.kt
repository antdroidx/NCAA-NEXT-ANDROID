// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import java.io.*
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipInputStream

data class NextIsoFile(val path: String, val bytes: Long, val sha256: String)
class NextIsoRecipe(val original: List<NextIsoFile>, val overlay: List<NextIsoFile>,
                    val archiveBytes: Long = ARCHIVE_BYTES, val archiveHash: String = ARCHIVE_SHA256,
                    val version: String = "v17.1", val removed: Set<String> = emptySet(),
                    val payloadPaths: Map<String, String> = emptyMap(),
                    val sourceHashes: Map<String, String> = emptyMap()) {
    val outputName = "NCAA_NEXT_27_$version.iso"
    val outputs = (original.associateBy { it.path } + overlay.associateBy { it.path }).values
        .filter { item -> removed.none { item.path == it || item.path.startsWith("$it/") } }
        .sortedBy { it.path }
    val needed = overlay.sumOf { it.bytes } + outputs.sumOf { (it.bytes + 2047) / 2048 * 2048 } + 8L * 1024 * 1024 + NextTextureInstaller.SPACE_MARGIN
    init {
        require(version.matches(Regex("v17\\.[0-9]+(?:\\.[0-9]+)?")))
        require(original.isNotEmpty() && original.size <= 10_000 && overlay.isNotEmpty())
        for (files in listOf(original, overlay)) {
            require(files.map { it.path }.distinct().size == files.size)
            files.forEach { require(it.path.split('/').all { part -> part.matches(Regex("[A-Z0-9_][A-Z0-9_.]{0,30}")) } && it.bytes in 0..0xFFFFFFFFL && it.sha256.matches(Regex("[0-9a-f]{64}"))) }
        }
        require(outputs.any { it.path == "SYSTEM.CNF" } && outputs.any { it.path == "SLUS_212.14" })
    }
    companion object {
        const val ARCHIVE_BYTES = 1347911677L
        const val ARCHIVE_SHA256 = "e3e533e9ccd41adf9d400dc18cf8501d74bbe7a44dea87c3e81b2fe5838fa6c1"
        const val MANIFEST_SHA256 = "969c2b84df9689ecf3d1c88a961c19953dc3d412d5a9557093c45efdf434d458"
        const val DOWNLOAD_URL = "https://github.com/ncaanext/ncaa-next-27/releases/download/v17.1/1-NEXT27-V17.1-ISO-INSTALLER.zip"
        /** Inventory is trusted only after the entire ZIP matches GitHub's published digest. */
        fun fromInstaller(original: List<NextIsoFile>, version: String, bytes: Long, sha256: String,
                          input: InputStream, progress: (Long) -> Unit, cancelled: () -> Boolean): NextIsoRecipe {
            // bytes is an optional progress hint. Archive integrity is determined by SHA-256,
            // not by a mutable GitHub asset size or a CDN Content-Length header.
            require(bytes in 0..(2L * 1024 * 1024 * 1024) && sha256.matches(Regex("[0-9a-f]{64}")))
            val digest = MessageDigest.getInstance("SHA-256")
            var consumed = 0L
            val counted = object : FilterInputStream(input) {
                override fun read(): Int {
                    val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
                }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    NextIso9660.cancel(cancelled)
                    val n = `in`.read(buffer, offset, length)
                    if (n > 0) { consumed += n
                        digest.update(buffer, offset, n); progress(consumed) }
                    return n
                }
            }
            val overlay = mutableListOf<NextIsoFile>(); val seen = HashSet<String>()
            val archiveFiles = linkedMapOf<String, NextIsoFile>(); var manifest: NextPatchManifest? = null; var manifestEntry = ""
            var entries = 0; var ignored = 0L; var expanded = 0L
            val buffer = ByteArray(1024 * 1024)
            ZipInputStream(BufferedInputStream(counted, 256 * 1024)).use { zip ->
                while (true) {
                    NextIso9660.cancel(cancelled)
                    val entry = zip.nextEntry ?: break
                    require(++entries < 1000 && safeEntry(entry.name)) { "Unsupported installer archive layout." }
                    val entryName = entry.name
                    if (!entry.isDirectory && entryName.substringAfterLast('/').equals("install.txt", true)) {
                        require(entry.size in 0..1024 * 1024) { "install.txt exceeds 1 MiB." }
                        val bytesText = ByteArrayOutputStream()
                        while (true) { NextIso9660.cancel(cancelled); val n = zip.read(buffer); if (n < 0) break; bytesText.write(buffer, 0, n) }
                        manifest = NextPatchManifest.read(bytesText.toByteArray()); manifestEntry = entryName
                        zip.closeEntry(); continue
                    }
                    val path = entryName.substringAfter("/mod/", "")
                    // Match the v17 desktop installer's cleanup; helper scripts and QKL placeholders are not disc content.
                    val payload = manifest == null && path.isNotEmpty() && !entry.isDirectory && path != "install.bat" && !path.endsWith(".QKL")
                    if (payload) require(seen.add(path)) { "Invalid or duplicate mod file." }
                    val fileHash = MessageDigest.getInstance("SHA-256"); var size = 0L
                    while (true) {
                        NextIso9660.cancel(cancelled); val n = zip.read(buffer); if (n < 0) break
                        size += n; expanded += n
                        require(expanded <= 4L * 1024 * 1024 * 1024 && size <= 0xFFFFFFFFL) { "Installer contents exceed supported size." }
                        if (!entry.isDirectory) fileHash.update(buffer, 0, n)
                        if (!payload) { ignored += n; require(size <= 8L * 1024 * 1024 && ignored <= 16L * 1024 * 1024 && (!entry.isDirectory || size == 0L)) { "Unexpected installer archive content." } }
                    }
                    if (!entry.isDirectory) {
                        val file = NextIsoFile(path, size, NextIso9660.hex(fileHash.digest()))
                        archiveFiles[entryName] = file
                        if (payload) overlay += file
                    }
                    zip.closeEntry()
                }
                // ZipInputStream may stop before the central directory or trailing bytes.
                // Its buffered read-ahead has already passed through the digest.
                while (counted.read(buffer) >= 0) { }
                val actualArchiveHash = NextIso9660.hex(digest.digest())
                val patch = manifest
                if (patch == null) require(actualArchiveHash == sha256) { "Installer does not match the official $version release. Select the matching ZIP." }
                if (patch != null) {
                    val prefix = manifestEntry.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                    val originalByPath = original.associateBy { it.path }
                    val replacement = mutableListOf<NextIsoFile>(); val payloadPaths = linkedMapOf<String, String>(); val removed = linkedSetOf<String>()
                    patch.operations.forEach { operation ->
                        when (operation.kind) {
                            "replace" -> require(originalByPath[operation.target] != null) { "Replacement target is missing from the source manifest: ${operation.target}" }
                            "add" -> require(originalByPath[operation.target] == null) { "Addition already exists in the source manifest: ${operation.target}" }
                            "remove" -> removed += operation.target
                        }
                        if (operation.kind != "remove") {
                            val payload = requireNotNull(operation.payload); val archiveName = prefix + payload
                            val file = archiveFiles[archiveName] ?: error("Missing ZIP payload: $payload")
                            require(patch.payloadHashes[payload]?.let { it == file.sha256 } != false) { "Installer payload integrity failure: $payload" }
                            replacement += file.copy(path = operation.target); payloadPaths[operation.target] = archiveName
                        }
                    }
                    require(patch.operations.any { it.kind != "remove" })
                    val patchVersion = if (patch.version.isBlank()) version else patch.version.let { if (it.startsWith("v")) it else "v$it" }
                    return NextIsoRecipe(original, replacement, 0L, actualArchiveHash, patchVersion,
                        removed, payloadPaths, patch.sourceHashes)
                }
            }
            require(overlay.any { it.path == "SLUS_212.14" }) { "Installer is missing the NEXT game executable." }
            return NextIsoRecipe(original, overlay, 0L, sha256, version)
        }
        fun safeEntry(name: String): Boolean = name.isNotEmpty() && name.none { it in "\\\u0000\t\r\n:" } &&
            name.split('/').none { it == ".." || it == "." } && !name.startsWith('/')
        fun read(bytes: ByteArray): NextIsoRecipe {
            require(NextIso9660.hex(MessageDigest.getInstance("SHA-256").digest(bytes)) == MANIFEST_SHA256) { "ISO manifest integrity check failed." }
            val rows = bytes.toString(Charsets.UTF_8).lineSequence().filter { it.isNotBlank() }.map {
                val f = it.split('\t'); require(f.size == 4 && f[0] in listOf("original", "overlay"))
                f[0] to NextIsoFile(f[3], f[2].toLong(), f[1])
            }.toList()
            return NextIsoRecipe(rows.filter { it.first == "original" }.map { it.second }, rows.filter { it.first == "overlay" }.map { it.second })
        }
    }
}

/** Separate, exclusively-owned output directory. Never mutates source, installation or user files. */
class NextIsoBuilder(private val recipe: NextIsoRecipe, private val freeSpace: (File) -> Long = { it.usableSpace }) {
    data class Progress(val phase: String, val done: Long = 0, val total: Long = 0, val detail: String = "")
    fun inspect(source: FileChannel, cancelled: () -> Boolean = { false }): NextIso9660.Image {
        val image = NextIso9660.inspect(source, cancelled)
        recipe.original.forEach { require(image.files[it.path]?.size == it.bytes) { "Unsupported original game content: ${it.path}. Use an unmodified NCAA Football 06 USA dump." } }
        for (path in listOf("SYSTEM.CNF", "SLUS_212.14")) {
            val expected = recipe.original.first { it.path == path }
            require(hash(NextIso9660.stream(source, image.files.getValue(path)), expected.bytes, cancelled) == expected.sha256) { "Original game validation failed: $path. Select an unmodified USA NCAA Football 06 ISO." }
        }
        recipe.sourceHashes.forEach { (path, expected) ->
            val actual = image.files[path] ?: error("Manifest source file is missing: $path")
            require(hash(NextIso9660.stream(source, actual), actual.size, cancelled) == expected) { "Manifest source hash mismatch: $path" }
        }
        return image
    }
    fun build(source: FileChannel, archive: () -> InputStream, outputRoot: File,
              progress: (Progress) -> Unit, cancelled: () -> Boolean): File {
        require(outputRoot.isDirectory && !Files.isSymbolicLink(outputRoot.toPath())) { "Output folder unavailable." }
        check(pending(outputRoot).isEmpty()) { "Discard the interrupted ISO build before creating another." }
        require(freeSpace(outputRoot) >= recipe.needed) { "Not enough free space for output, mod staging and safety margin." }
        progress(Progress("Validating original game")); val original = inspect(source, cancelled)
        progress(Progress("Verifying official installer", 0, recipe.archiveBytes))
        archive().use { require(hash(it, recipe.archiveBytes, cancelled) { progress(Progress("Verifying official installer", it, recipe.archiveBytes)) } == recipe.archiveHash) { "Installer does not match the official NEXT 27 ${recipe.version} release. Download the correct ZIP." } }
        NextIso9660.cancel(cancelled)
        val job = NextTextureInstaller.safe(outputRoot, "NCAA-NEXT-build-${UUID.randomUUID()}")
        check(job.mkdir())
        // Ownership is established before any large output. Unknown folders are never cleaned.
        FileOutputStream(File(job, "owner")).use { it.write(OWNER.toByteArray()); it.fd.sync() }
        val stage = File(job, "payload").apply { check(mkdir()) }
        val partial = File(job, "${recipe.outputName}.partial")
        try {
            status(job, "staging")
            extract(archive, stage, progress, cancelled)
            val overlays = recipe.overlay.associateBy { it.path }
            val ordered = recipe.outputs.sortedBy { original.files[it.path]?.offset ?: Long.MAX_VALUE }
            val contents = ordered.map { expected ->
                NextIso9660.Content(expected.path, expected.bytes, expected.sha256) {
                    if (expected.path in overlays) NextTextureInstaller.safe(stage, expected.path).inputStream()
                    else NextIso9660.stream(source, original.files.getValue(expected.path))
                }
            }
            check(partial.createNewFile())
            status(job, "writing")
            val bytes = FileOutputStream(partial).use { output ->
                NextIso9660.write(NextIso9660.read(source, 0, 16 * 2048), contents, output,
                    { done, total, detail -> progress(Progress("Creating patched ISO", done, total, detail)) }, cancelled)
            }
            require(partial.length() == bytes)
            status(job, "verifying")
            FileInputStream(partial).use { output ->
                val built = NextIso9660.inspect(output.channel, cancelled)
                require(NextIso9660.rc4DetectsDvd(output.channel)) { "Output would be misidentified as CD media by RC4." }
                require(NextUdfBridge.matchesIso(output.channel)) { "Output DVD UDF and ISO9660 filesystems do not match." }
                require(built.files.keys == recipe.outputs.map { it.path }.toSet()) { "Output file inventory mismatch." }
                val total = recipe.outputs.sumOf { it.bytes }; var done = 0L
                for (expected in recipe.outputs) {
                    val actual = built.files.getValue(expected.path)
                    require(actual.size == expected.bytes && hash(NextIso9660.stream(output.channel, actual), expected.bytes, cancelled) {
                        progress(Progress("Verifying patched ISO", done + it, total, expected.path))
                    } == expected.sha256) { "Output verification failed: ${expected.path}" }
                    done += expected.bytes
                }
                require(NextIso9660.read(output.channel, 0, 16 * 2048).contentEquals(NextIso9660.read(source, 0, 16 * 2048)))
            }
            NextIso9660.cancel(cancelled)
            progress(Progress("Finalizing ISO"))
            val complete = File(job, recipe.outputName)
            require(!complete.exists())
            Files.move(partial.toPath(), complete.toPath())
            status(job, "complete")
            runCatching { remove(stage) } // Verified output survives optional staging cleanup failure.
            return complete
        } catch (error: Exception) {
            // No source or installation files were ever written. Preserve uncertain completed output.
            if (!File(job, recipe.outputName).exists()) runCatching { remove(stage); Files.deleteIfExists(partial.toPath()); status(job, "discarded") }
            throw error
        }
    }
    private fun extract(archive: () -> InputStream, stage: File, progress: (Progress) -> Unit, cancelled: () -> Boolean) {
        val expected = recipe.overlay.associateBy { it.path }
        val expectedArchives = if (recipe.payloadPaths.isEmpty()) emptyMap() else recipe.payloadPaths.entries.associate { it.value to it.key }
        val seen = HashSet<String>(); var entries = 0; var ignored = 0L
        archive().use { source -> ZipInputStream(BufferedInputStream(source, 256 * 1024)).use { zip ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                NextIso9660.cancel(cancelled); val entry = zip.nextEntry ?: break
                require(++entries < 1000 && entry.name.none { it in "\\\u0000\t\r\n:" } && entry.name.split('/').none { it == ".." || it == "." } && !entry.name.startsWith('/'))
                val path = if (expectedArchives.isEmpty()) entry.name.substringAfter("/mod/", "") else expectedArchives[entry.name]
                val file = path?.let(expected::get)
                if (file == null) {
                    // Bound ignored material too: a provider could change its contents between opens.
                    var size = 0L
                    while (true) { NextIso9660.cancel(cancelled); val n = zip.read(buffer); if (n < 0) break
                        size += n; ignored += n
                        require(size <= 8L * 1024 * 1024 && ignored <= 16L * 1024 * 1024 && (!entry.isDirectory || size == 0L)) { "Unexpected installer archive content." }
                    }
                    zip.closeEntry(); continue
                }
                require(!entry.isDirectory && seen.add(path))
                val target = NextTextureInstaller.safe(stage, path)
                check(target.parentFile.mkdirs() || target.parentFile.isDirectory)
                FileOutputStream(target).use { output ->
                    var size = 0L; var reported = 0L; val digest = MessageDigest.getInstance("SHA-256")
                    progress(Progress("Staging patch payload", 0, file.bytes, path))
                    while (true) {
                        NextIso9660.cancel(cancelled); val n = zip.read(buffer); if (n < 0) break
                        size += n; require(size <= file.bytes); digest.update(buffer, 0, n); output.write(buffer, 0, n)
                        if (size - reported >= 4L * 1024 * 1024 || size == file.bytes) {
                            progress(Progress("Staging patch payload", size, file.bytes, path)); reported = size
                        }
                    }
                    require(size == file.bytes && NextIso9660.hex(digest.digest()) == file.sha256) { "Installer payload integrity failure: $path" }
                    output.fd.sync()
                }
                zip.closeEntry()
            }
        } }
        require(seen == expected.keys) { "Installer is missing expected patch payload files." }
    }
    companion object {
        private const val OWNER = "NCAA NEXT ISO builder v1\n"
        private fun status(job: File, phase: String) {
            FileOutputStream(NextTextureInstaller.safe(job, "state.properties")).use { out ->
                Properties().apply { setProperty("phase", phase) }.store(out, null); out.fd.sync()
            }
        }
        fun pending(root: File): List<File> = root.listFiles().orEmpty().filter {
            it.name.matches(Regex("NCAA-NEXT-build-[0-9a-f-]{36}")) && it.isDirectory && !Files.isSymbolicLink(it.toPath()) &&
                runCatching { NextTextureInstaller.safe(it, "owner").readText() == OWNER && Properties().apply {
                    NextTextureInstaller.safe(it, "state.properties").inputStream().use(::load)
                }.getProperty("phase").let { phase -> phase !in setOf("complete", "discarded") || (phase == "complete" && NextTextureInstaller.safe(it, "payload").exists()) } }.getOrDefault(
                    runCatching { NextTextureInstaller.safe(it, "owner").readText() == OWNER }.getOrDefault(false))
        }
        fun discardInterrupted(root: File) {
            for (job in pending(root)) {
                // A verified/finalized file is never deleted, even if process death preceded status.
                if (job.listFiles().orEmpty().any { it.name.matches(Regex("NCAA_NEXT_27_v17\\.[0-9]+(?:\\.[0-9]+)?\\.iso")) && it.isFile }) { remove(NextTextureInstaller.safe(job, "payload")); status(job, "complete"); continue }
                remove(NextTextureInstaller.safe(job, "payload"))
                job.listFiles().orEmpty().filter { it.name.matches(Regex("NCAA_NEXT_27_v17\\.[0-9]+(?:\\.[0-9]+)?\\.iso\\.partial")) }.forEach { Files.deleteIfExists(it.toPath()) }
                status(job, "discarded")
            }
        }
        private fun remove(root: File) {
            if (!Files.exists(root.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
            Files.walkFileTree(root.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
                override fun visitFile(path: java.nio.file.Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult { Files.delete(path); return java.nio.file.FileVisitResult.CONTINUE }
                override fun postVisitDirectory(path: java.nio.file.Path, error: IOException?): java.nio.file.FileVisitResult { if (error != null) throw error; Files.delete(path); return java.nio.file.FileVisitResult.CONTINUE }
            })
        }
        private fun hash(input: InputStream, expected: Long, cancelled: () -> Boolean, progress: (Long) -> Unit = {}): String = input.use {
            val digest = MessageDigest.getInstance("SHA-256"); val buffer = ByteArray(1024 * 1024); var total = 0L
            while (true) { NextIso9660.cancel(cancelled); val n = it.read(buffer); if (n < 0) break
                total += n; if (expected > 0) require(total <= expected) { "Input exceeds expected length." }; digest.update(buffer, 0, n); progress(total) }
            if (expected > 0) require(total == expected) { "Input is truncated or unsupported." }; NextIso9660.hex(digest.digest())
        }
    }
}
