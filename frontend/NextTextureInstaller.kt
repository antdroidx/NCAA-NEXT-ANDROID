// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import com.armsx2.TextureArchivePath
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipInputStream

/** Source ZIP merge installer. Never swaps or deletes the user's replacements directory. */
class NextTextureInstaller(private val checkpoint: (String) -> Unit = {}, private val freeSpace: (File) -> Long = { it.usableSpace }) {
    data class Progress(val phase: String, val done: Long = 0, val total: Long = 0, val detail: String = "")
    data class Change(val entry: NextTextureEntry, val oldBlob: String?)
    data class Plan(val root: File, val manifest: NextTextureManifest, val changes: List<Change>, val identical: Int) {
        val conflicts get() = changes.count { it.oldBlob != null }
        val added get() = changes.size - conflicts
        fun selected(replace: Boolean) = changes.filter { replace || it.oldBlob == null }
        fun needed(replace: Boolean) = selected(replace).sumOf { it.entry.bytes } + SPACE_MARGIN
    }
    data class Result(val added: Int, val replaced: Int, val preserved: Int, val backup: File, val backupKept: Boolean = true)

    fun plan(root: File, manifest: NextTextureManifest, progress: (Progress) -> Unit, cancelled: () -> Boolean): Plan {
        require(root.isDirectory) { "The selected data folder is unavailable." }
        check(!hasPending(root)) { "Recover the interrupted texture installation first." }
        val replacements = safe(root, NextTextureManifest.DESTINATION)
        if (!replacements.exists()) {
            progress(Progress("Checking existing textures", manifest.entries.size.toLong(), manifest.entries.size.toLong(), "New texture installation"))
            return Plan(root.canonicalFile, manifest, manifest.entries.map { Change(it, null) }, 0)
        }
        require(replacements.isDirectory) { "A file occupies the replacements folder." }
        val changes = ArrayList<Change>()
        var identical = 0
        for ((i, entry) in manifest.entries.withIndex()) {
            cancel(cancelled)
            val file = destination(root, entry.path)
            val old = if (file.exists()) {
                require(file.isFile) { "A folder occupies texture path ${entry.path}" }
                NextTextureManifest.blobHash(file, cancelled)
            } else null
            if (old == entry.blob) identical++ else changes += Change(entry, old)
            if (i % 32 == 0 || i == manifest.entries.lastIndex)
                progress(Progress("Checking existing textures", (i + 1).toLong(), manifest.entries.size.toLong(), entry.path))
        }
        return Plan(root.canonicalFile, manifest, changes, identical)
    }

    fun install(plan: Plan, replace: Boolean, source: () -> InputStream,
                progress: (Progress) -> Unit, cancelled: () -> Boolean, retainBackups: Boolean = true): Result = installStaged(plan, replace, progress, cancelled, retainBackups) { selected, stage ->
        source().use { input -> extract(input, plan.manifest, selected, stage, progress, cancelled) }
    }

    /** Fetch only reviewed changes; reuse exactly the same journal/commit/recovery as ZIP installs. */
    fun installFiles(plan: Plan, replace: Boolean, source: (NextTextureEntry) -> InputStream,
                     progress: (Progress) -> Unit, cancelled: () -> Boolean, retainBackups: Boolean = true): Result = installStaged(plan, replace, progress, cancelled, retainBackups) { selected, stage ->
        val buffer = ByteArray(256 * 1024)
        for ((index, change) in selected.withIndex()) {
            cancel(cancelled)
            val entry = change.entry
            progress(Progress("Downloading selected textures", index.toLong(), selected.size.toLong(), entry.path))
            val dest = safe(stage, entry.path)
            check(dest.parentFile.mkdirs() || dest.parentFile.isDirectory)
            val digest = MessageDigest.getInstance("SHA-1").apply { update("blob ${entry.bytes}\u0000".toByteArray()) }
            var size = 0L
            source(entry).use { input ->
                FileOutputStream(dest).use { output ->
                    while (true) {
                        cancel(cancelled)
                        val n = input.read(buffer)
                        if (n < 0) break
                        size += n
                        require(size <= entry.bytes) { "Texture exceeds expected size: ${entry.path}" }
                        digest.update(buffer, 0, n); output.write(buffer, 0, n)
                    }
                }
            }
            require(size == entry.bytes && NextTextureManifest.hex(digest.digest()) == entry.blob) {
                "Texture integrity check failed: ${entry.path}"
            }
            progress(Progress("Downloading selected textures", (index + 1).toLong(), selected.size.toLong(), entry.path))
        }
    }

    private fun installStaged(plan: Plan, replace: Boolean, progress: (Progress) -> Unit,
                              cancelled: () -> Boolean, retainBackups: Boolean, stageFiles: (List<Change>, File) -> Unit): Result = locked(plan.root) { metadata ->
        check(!hasPending(plan.root)) { "Recover the interrupted texture installation first." }
        val selected = plan.selected(replace)
        require(selected.isNotEmpty()) { "No missing textures to install with this choice." }
        require(freeSpace(plan.root) >= plan.needed(replace)) { "Not enough free space for staging and the safety margin." }
        val job = safe(metadata, "job-${UUID.randomUUID()}")
        check(job.mkdir()) { "Cannot create installation staging folder." }
        val stage = safe(job, "staged").apply { check(mkdir()) }
        properties(job, "state.properties", mapOf("phase" to "staging", "revision" to plan.manifest.revision,
            "added" to plan.added.toString(), "replaced" to (if (replace) plan.conflicts else 0).toString(),
            "preserved" to (if (replace) 0 else plan.conflicts).toString(), "retainBackups" to retainBackups.toString()))
        try {
            stageFiles(selected, stage)
            cancel(cancelled)
            // Persist the complete write-ahead plan once, before ANY destination change.
            // Recovery uses the staged-file/backup locations to determine which moves occurred.
            durable(job, "operations.tsv", selected.joinToString("") {
                "${it.entry.blob}\t${it.oldBlob ?: "-"}\t${it.entry.path}\n"
            })
            setPhase(job, "committing")
            progress(Progress("Installing textures", 0, selected.size.toLong(), "Cancellation is disabled while changes are committed."))
            for ((index, change) in selected.withIndex()) {
                val path = change.entry.path
                val target = destination(plan.root, path)
                val current = if (target.exists() && target.isFile) NextTextureManifest.blobHash(target) else null
                require(current == change.oldBlob && (change.oldBlob != null || !target.exists())) {
                    "A texture changed after review: $path. Installation was rolled back."
                }
                if (change.oldBlob != null) {
                    val backup = safe(job, "backup/$path")
                    check(backup.parentFile.mkdirs() || backup.parentFile.isDirectory)
                    Files.move(target.toPath(), backup.toPath())
                    checkpoint("after-backup:$path")
                }
                check(target.parentFile.mkdirs() || target.parentFile.isDirectory)
                Files.move(safe(stage, path).toPath(), target.toPath()) // No REPLACE_EXISTING.
                checkpoint("after-install:$path")
                if (index % 32 == 0 || index == selected.lastIndex)
                    progress(Progress("Installing textures", (index + 1).toLong(), selected.size.toLong(), path))
            }
            durable(job, "manifest.tsv", plan.manifest.entries.joinToString("") { "${it.blob}\t${it.bytes}\t${it.path}\n" })
            setPhase(job, "complete")
            checkpoint("after-complete")
            // Keep rollback possible until the entire verified update has committed.
            // A durable complete state makes interrupted backup removal safe to retry.
            if (!retainBackups) removeOwnedTree(safe(job, "backup"))
            runCatching { removeOwnedTree(stage) }
            Result(plan.added, if (replace) plan.conflicts else 0, if (replace) 0 else plan.conflicts, job, retainBackups)
        } catch (error: Exception) {
            if (phase(job) == "committing") {
                try { rollback(plan.root, job); setPhase(job, "rolledback"); removeOwnedTree(stage) }
                catch (recovery: Exception) {
                    throw IOException("Recovery required. Backups are retained at ${job.path}: ${recovery.message}", error)
                }
            } else if (phase(job) == "staging") {
                // No live files have been touched; cancellation/failure removes only this job.
                removeOwnedTree(job)
            }
            throw error
        }
    }

    private fun extract(input: InputStream, manifest: NextTextureManifest, selected: List<Change>, stage: File,
                        progress: (Progress) -> Unit, cancelled: () -> Boolean) {
        val wanted = selected.map { it.entry.path }.toHashSet()
        val seen = HashSet<String>()
        var wrapper: String? = null
        var entries = 0
        var decoded = 0L
        var ignored = 0L
        ZipInputStream(BufferedInputStream(input, 256 * 1024)).use { zip ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                cancel(cancelled)
                val entry = zip.nextEntry ?: break
                require(++entries <= 200_000) { "Too many archive entries." }
                require(entry.name.none { it in "\\:\u0000\t\r\n" }) { "Unsafe archive path." }
                val clean = TextureArchivePath.validateTarPath(entry.name) ?: error("Unsafe archive path.")
                val parts = clean.split('/')
                val root = parts.first()
                require(root.startsWith("ncaa-next-27-") && root.length > "ncaa-next-27-".length) { "Choose the official NCAA NEXT 27 GitHub Source ZIP." }
                if (wrapper == null) wrapper = root
                require(wrapper == root) { "Archive contains multiple roots." }
                if (entry.isDirectory) {
                    require(zip.read() == -1) { "Directory entry contains unexpected data." }
                    zip.closeEntry(); continue
                }
                val prefix = "$root/${NextTextureManifest.DESTINATION}/"
                val relative = clean.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)
                val expected = relative?.let(manifest.byPath::get)
                if (relative != null && NextTextureManifest.validPath(relative)) {
                    require(expected != null) { "Texture is not part of pinned v17.1: $relative" }
                }
                if (expected != null) require(seen.add(expected.path)) { "Duplicate texture in ZIP: ${expected.path}" }
                val limit = expected?.bytes ?: 64L * 1024 * 1024
                if (entry.size >= 0) require(entry.size <= limit && (expected == null || entry.size == expected.bytes)) { "Archive size mismatch." }
                val digest = expected?.let { MessageDigest.getInstance("SHA-1").apply { update("blob ${it.bytes}\u0000".toByteArray()) } }
                val output = expected?.takeIf { it.path in wanted }?.let {
                    val dest = safe(stage, it.path)
                    check(dest.parentFile.mkdirs() || dest.parentFile.isDirectory)
                    FileOutputStream(dest)
                }
                var size = 0L
                try {
                    while (true) {
                        cancel(cancelled)
                        val n = zip.read(buffer)
                        if (n < 0) break
                        size += n; decoded += n
                        require(size <= limit && decoded <= manifest.bytes + IGNORED_LIMIT) { "Archive exceeds expected size." }
                        if (expected == null) { ignored += n; require(ignored <= IGNORED_LIMIT) { "Too much non-texture archive content." } }
                        digest?.update(buffer, 0, n)
                        output?.write(buffer, 0, n)
                    }
                } finally { output?.close() }
                zip.closeEntry() // CRC / truncated-entry validation is performed by ZipInputStream.
                if (expected != null) {
                    require(size == expected.bytes && NextTextureManifest.hex(digest!!.digest()) == expected.blob) {
                        "Texture integrity check failed: ${expected.path}"
                    }
                    if (seen.size % 16 == 0 || seen.size == manifest.entries.size)
                        progress(Progress("Downloading / verifying textures", seen.size.toLong(), manifest.entries.size.toLong(), expected.path))
                }
            }
        }
        require(seen.size == manifest.entries.size) { "Incomplete Source ZIP: verified ${seen.size} of ${manifest.entries.size} textures." }
    }

    fun recover(root: File, progress: (Progress) -> Unit) = locked(root) { metadata ->
        for (job in jobs(metadata).filter { phase(it) !in TERMINAL || pendingBackupRemoval(it) }) {
            progress(Progress("Recovering interrupted installation", detail = job.name))
            if (pendingBackupRemoval(job)) {
                removeOwnedTree(safe(job, "backup"))
                removeOwnedTree(safe(job, "staged"))
                continue // The update committed; never restore the outdated files during cleanup.
            }
            if (phase(job) == "unknown" && !safe(job, "operations.tsv").exists() && !safe(job, "backup").exists()) {
                removeOwnedTree(job) // Process died during job creation, before a write plan existed.
                continue
            }
            require(phase(job) in setOf("staging", "committing")) { "Unrecognized recovery state at ${job.path}; files were left untouched." }
            if (phase(job) == "committing") rollback(root, job)
            // Once rollback succeeds, only app-owned staged files are discarded.
            removeOwnedTree(safe(job, "staged"))
            setPhase(job, "rolledback")
        }
    }

    private fun rollback(root: File, job: File) {
        val operations = safe(job, "operations.tsv")
        require(operations.isFile) { "Installation journal is missing." }
        val rows = operations.readLines().map { line ->
            val fields = line.split('\t', limit = 3)
            require(fields.size == 3 && NextTextureManifest.validPath(fields[2])) { "Invalid recovery journal." }
            require(fields[0].matches(Regex("[0-9a-f]{40}")) && (fields[1] == "-" || fields[1].matches(Regex("[0-9a-f]{40}"))))
            fields
        }
        for ((newHash, oldHash, path) in rows.asReversed()) {
            val target = destination(root, path)
            val staged = safe(job, "staged/$path")
            val backup = safe(job, "backup/$path")
            if (backup.exists()) {
                require(backup.isFile && NextTextureManifest.blobHash(backup) == oldHash) { "Backup changed: $path" }
                if (target.exists()) {
                    require(!staged.exists() && target.isFile && NextTextureManifest.blobHash(target) == newHash) {
                        "File changed outside the installer; kept both copies: $path"
                    }
                    check(target.delete())
                }
                check(target.parentFile.mkdirs() || target.parentFile.isDirectory)
                Files.move(backup.toPath(), target.toPath())
            } else if (!staged.exists()) {
                // A move happened. Do not erase an externally modified file, or lose a missing backup.
                if (oldHash != "-") {
                    require(target.isFile && NextTextureManifest.blobHash(target) == oldHash) { "Original backup is missing: $path" }
                    continue // Already restored during an earlier recovery attempt.
                }
                if (target.exists()) {
                    require(target.isFile && NextTextureManifest.blobHash(target) == newHash) { "File changed outside the installer: $path" }
                    check(target.delete())
                }
            }
        }
    }

    companion object {
        const val SPACE_MARGIN = 512L * 1024 * 1024
        private const val IGNORED_LIMIT = 512L * 1024 * 1024
        private const val OWNER = "NCAA NEXT texture installer v1\n"
        private val TERMINAL = setOf("complete", "rolledback")

        fun safe(root: File, relative: String): File {
            require(relative.isNotEmpty() && !relative.startsWith('/') && relative.none { it in "\\:\u0000\t\r\n" })
            val parts = relative.split('/')
            require(parts.none { it in listOf("", ".", "..") })
            var file = root.canonicalFile
            for (part in parts) {
                file = File(file, part)
                require(!Files.isSymbolicLink(file.toPath())) { "Symbolic links are not supported in installation paths." }
            }
            require(file.canonicalPath.startsWith(root.canonicalPath + File.separator))
            return file
        }

        private fun destination(root: File, relative: String): File {
            require(NextTextureManifest.validPath(relative))
            return safe(root, "${NextTextureManifest.DESTINATION}/$relative")
        }
        private fun jobs(metadata: File) = metadata.listFiles().orEmpty().filter { it.isDirectory && it.name.matches(Regex("job-[0-9a-f-]{36}")) }
        private fun readProperties(job: File): Properties = Properties().apply { safe(job, "state.properties").inputStream().use(::load) }
        private fun phase(job: File): String = runCatching { readProperties(job).getProperty("phase") }.getOrDefault("unknown")
        private fun pendingBackupRemoval(job: File): Boolean = phase(job) == "complete" &&
            readProperties(job).getProperty("retainBackups", "true") == "false" && safe(job, "backup").exists()
        private fun checkOwner(metadata: File) {
            require(safe(metadata, "owner").readText() == OWNER) { "Installer metadata folder is not owned by NCAA NEXT." }
        }
        fun hasPending(root: File): Boolean = runCatching {
            val metadata = safe(root, ".ncaa-next-textures")
            if (!metadata.exists()) false else { checkOwner(metadata); jobs(metadata).any { phase(it) !in TERMINAL || pendingBackupRemoval(it) } }
        }.getOrDefault(true)
        fun summary(root: File): String {
            val metadata = safe(root, ".ncaa-next-textures")
            if (!metadata.exists()) return "No installation recorded by this app. Existing textures are kept."
            checkOwner(metadata)
            if (hasPending(root)) return "Interrupted installation found. Recover it before playing or installing."
            val last = jobs(metadata).filter { phase(it) == "complete" }.maxByOrNull { it.lastModified() }
                ?: return "No completed texture installation recorded."
            val p = readProperties(last)
            val backup = if (p.getProperty("replaced", "0").toInt() > 0) {
                if (p.getProperty("retainBackups", "true") == "false") "\nReplaced without keeping backups."
                else "\nBackups: ${last.path}/backup"
            } else ""
            return "Textures: ${p.getProperty("added")} added, ${p.getProperty("replaced")} replaced, ${p.getProperty("preserved")} local files preserved.$backup"
        }
        private fun <T> locked(root: File, block: (File) -> T): T {
            val metadata = safe(root, ".ncaa-next-textures")
            if (metadata.mkdir()) durable(metadata, "owner", OWNER) else checkOwner(metadata)
            RandomAccessFile(safe(metadata, "lock"), "rw").channel.use { channel ->
                val lock = channel.tryLock() ?: error("Another texture installation is already active.")
                try { return block(metadata) } finally { lock.release() }
            }
        }
        private fun removeOwnedTree(root: File) {
            if (!Files.exists(root.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
            Files.walkFileTree(root.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
                override fun visitFile(path: java.nio.file.Path, attributes: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                    Files.delete(path); return java.nio.file.FileVisitResult.CONTINUE
                }
                override fun postVisitDirectory(path: java.nio.file.Path, error: IOException?): java.nio.file.FileVisitResult {
                    if (error != null) throw error
                    Files.delete(path); return java.nio.file.FileVisitResult.CONTINUE
                }
            }) // NO FOLLOW_LINKS: even unexpected links in staging cannot escape cleanup.
        }
        private fun durable(root: File, name: String, text: String) {
            val temporary = safe(root, "$name.tmp")
            FileOutputStream(temporary).use { output -> output.write(text.toByteArray()); output.fd.sync() }
            val target = safe(root, name)
            try { Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
            catch (_: java.nio.file.AtomicMoveNotSupportedException) { Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING) }
        }
        private fun properties(root: File, name: String, values: Map<String, String>) = durable(root, name,
            StringWriter().also { writer -> Properties().apply { putAll(values) }.store(writer, null) }.toString())
        private fun setPhase(job: File, value: String) {
            val properties = readProperties(job).apply { setProperty("phase", value) }
            durable(job, "state.properties", StringWriter().also { properties.store(it, null) }.toString())
        }
        private fun cancel(cancelled: () -> Boolean) { if (cancelled()) throw InterruptedIOException("Cancelled; no installation changes committed.") }
    }
}
