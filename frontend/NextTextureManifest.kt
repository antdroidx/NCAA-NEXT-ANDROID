// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import com.armsx2.TextureArchivePath
import java.io.File
import java.io.Reader
import java.security.MessageDigest

data class NextTextureEntry(val path: String, val bytes: Long, val blob: String)

class NextTextureManifest(val revision: String, val entries: List<NextTextureEntry>) {
    val byPath = entries.associateBy { it.path }
    val bytes = entries.sumOf { it.bytes }
    init {
        require(revision.matches(Regex("[0-9a-f]{40}")))
        require(entries.isNotEmpty() && entries.size <= 200_000)
        val keys = HashSet<String>()
        for (entry in entries) {
            require(validPath(entry.path)) { "Unsafe texture path: ${entry.path}" }
            require(entry.bytes in 1..(128L * 1024 * 1024)) { "Invalid texture size" }
            require(entry.blob.matches(Regex("[0-9a-f]{40}"))) { "Invalid Git blob ID" }
            require(keys.add(TextureArchivePath.collisionKey(entry.path))) { "Duplicate texture path" }
        }
    }

    companion object {
        const val REVISION = "e6e7704e288f1703c647028cdf13976d697efee3"
        const val ARCHIVE_URL = "https://codeload.github.com/ncaanext/ncaa-next-27/zip/$REVISION"
        const val MANIFEST_SHA256 = "4389ca8ea429164c55844134852da0a1739381acd4d0f57cf012bb54af73e17b"
        const val DESTINATION = "textures/SLUS-21214/replacements"

        fun fileUrl(revision: String, entry: NextTextureEntry): String {
            require(revision.matches(Regex("[0-9a-f]{40}")) && validPath(entry.path))
            val path = "$DESTINATION/${entry.path}".split('/').joinToString("/") {
                java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
            }
            return "https://raw.githubusercontent.com/ncaanext/ncaa-next-27/$revision/$path"
        }

        fun validPath(path: String): Boolean = path.isNotEmpty() &&
            TextureArchivePath.validateTarPath(path) == path &&
            path.none { it in "\\:\u0000\t\r\n" } &&
            !path.split('/').any { it.startsWith('.') || it.equals("user-customs", true) } &&
            TextureArchivePath.isTextureFile(path)

        fun read(revision: String, reader: Reader): NextTextureManifest = reader.buffered().use { input ->
            NextTextureManifest(revision, input.lineSequence().map { line ->
                val fields = line.split('\t', limit = 3)
                require(fields.size == 3) { "Invalid texture manifest row" }
                NextTextureEntry(fields[2], fields[1].toLong(), fields[0])
            }.toList())
        }

        fun hex(bytes: ByteArray): String {
            val digits = "0123456789abcdef"
            return buildString(bytes.size * 2) {
                for (byte in bytes) { val n = byte.toInt() and 255; append(digits[n ushr 4]); append(digits[n and 15]) }
            }
        }

        fun blobHash(file: File, cancel: () -> Boolean = { false }): String {
            val digest = MessageDigest.getInstance("SHA-1")
            digest.update("blob ${file.length()}\u0000".toByteArray())
            file.inputStream().buffered(256 * 1024).use { input ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    if (cancel()) throw java.io.InterruptedIOException("Cancelled")
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return hex(digest.digest())
        }
    }
}
