// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Bounded, validated, non-replacing storage of user-supplied BIOS images. */
object NextBiosStore {
    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun store(input: InputStream, directory: File, limit: Long = 16L * 1024 * 1024, validate: (File) -> Boolean): File {
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create the BIOS folder." }
        val temporary = File.createTempFile(".next-bios-", ".tmp", directory)
        try {
            input.use { source ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var size = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        size += count
                        require(size <= limit) { "BIOS file exceeds the size limit." }
                        output.write(buffer, 0, count)
                    }
                    require(size > 0) { "BIOS file is empty." }
                }
            }
            require(validate(temporary)) { "The selected file is not a valid PS2 BIOS." }
            val digest = hash(temporary)
            val target = File(directory, "next-$digest.bin")
            if (target.exists()) {
                require(hash(target) == digest) { "Existing BIOS copy failed its integrity check. It was not overwritten." }
            } else {
                temporary.copyTo(target) // overwrite=false, including a concurrent creation
            }
            return target
        } finally {
            temporary.delete()
        }
    }
}
