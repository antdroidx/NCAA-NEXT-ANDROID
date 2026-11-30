// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import com.armsx2.GameInfo
import com.armsx2.runtime.MainActivityRuntime as Runtime
import java.io.File
import kr.co.iefriends.pcsx2.NativeApp

/** Installation pointers only. ISOs, textures, cards and states stay in place. */
object NextInstallation {
    const val ISO = "next.iso"
    const val ISO_NAME = "next.isoName"
    const val SERIAL = "SLUS-21214"

    /** Native FileSystem accepts POSIX paths/content URIs; file:// is not a POSIX path. */
    fun nativeLaunchPath(value: String): String {
        if (!value.startsWith("file:", ignoreCase = true)) return value
        val uri = java.net.URI(value)
        require(uri.rawAuthority.isNullOrEmpty() && uri.rawQuery == null && uri.rawFragment == null) { "Select a local ISO file." }
        return requireNotNull(uri.path) { "ISO path missing." }.also {
            require(it.startsWith('/') && '\u0000' !in it) { "Invalid local ISO path." }
        }
    }

    fun displayName(context: Context, uri: Uri): String =
        DocumentFile.fromSingleUri(context, uri)?.name ?: uri.lastPathSegment.orEmpty()

    fun canReadIso(context: Context): Boolean = runCatching {
        val raw = Runtime.prefs.getString(ISO, null) ?: return false
        context.contentResolver.openFileDescriptor(Uri.parse(raw), "r")?.use { true } ?: false
    }.getOrDefault(false)

    fun validateSelectedIsoForBoot(context: Context, uri: Uri) {
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot read the selected ISO.")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { NextIso9660.validateAuthoredBootMedia(it.channel) }
    }

    fun hasStoragePermission(): Boolean = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    fun dataAccessible(context: Context): Boolean {
        val path = Runtime.systemDirPosix() ?: return false
        if (Build.VERSION.SDK_INT >= 30 && !hasStoragePermission()) return false
        return writableDirectory(path)
    }

    fun writableDirectory(path: String): Boolean = runCatching {
        val dir = File(path)
        if (!dir.isDirectory) return false
        File.createTempFile(".next-access-", ".tmp", dir).let { probe ->
            try { probe.outputStream().use { it.write(1) }; true } finally { probe.delete() }
        }
    }.getOrDefault(false)

    fun resolveDataTree(uri: Uri): String {
        require(uri.authority == "com.android.externalstorage.documents") {
            "Choose a folder in internal storage or on an SD card. Cloud folders cannot hold emulator data."
        }
        val path = Runtime.resolveTreeUriToPosix(uri.toString()) ?: error("Cannot resolve this storage folder.")
        val canonical = File(path).canonicalFile
        require(canonical.path.startsWith("/storage/") && !path.split('/').contains("..")) { "Unsupported storage folder." }
        require(writableDirectory(canonical.path)) { "Android did not grant native write access to this folder. Grant file access or choose another folder." }
        return canonical.path
    }

    /** Probe before storing the pointer. Serial identifies the base title, not the mod version. */
    fun inspectIso(context: Context, uri: Uri): String {
        val name = displayName(context, uri)
        require(name.endsWith(".iso", ignoreCase = true)) { "Select an already patched NCAA NEXT ISO (.iso)." }
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot read this ISO.")
        val serial = NativeApp.getGameSerialFromFd(fd.detachFd())?.substringAfterLast(':')
        require(serial == SERIAL) { "This image is not NCAA Football 06 / NCAA NEXT (SLUS-21214)." }
        validateSelectedIsoForBoot(context, uri)
        return name
    }

    fun selectIso(context: Context, uri: Uri, name: String) {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Runtime.prefs.edit().putString(ISO, uri.toString()).putString(ISO_NAME, name).apply()
    }

    /** Small, bounded BIOS copy; content-addressed to avoid replacement or duplicate copies. */
    fun importBios(context: Context, uri: Uri): String {
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot read the BIOS file.")
        val target = NextBiosStore.store(input, Runtime.internalBiosDir(context)) { file ->
            val fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            NativeApp.getBiosInfoFromFd(fd.detachFd()) != null
        }
        Runtime.bios.value = target.absolutePath
        Runtime.prefs.edit().putString("bios", target.absolutePath).apply()
        return displayName(context, uri)
    }

    /** Called only after the folder/adoption confirmation. Does not move or replace files. */
    fun adoptDataRoot(path: String) {
        check(!NextTextureTasks.busy) { "Finish or cancel texture installation before changing its data folder." }
        check(!Runtime.nativeReady.value || Runtime.eState.value == com.armsx2.EmuState.STOPPED) { "Close the running game before changing its data folder." }
        require(writableDirectory(path)) { "The selected data folder is no longer writable." }
        val changed = path != Runtime.systemDirPosix()
        val existingSettings = File(path, "armsx2-settings.json").isFile || File(path, "PCSX2-Android.ini").isFile
        val edit = Runtime.prefs.edit().putString("systemDir", path)
        if (changed && existingSettings) {
            // The user explicitly accepted adoption of this folder's settings.
            Runtime.prefs.all.keys.filter { it == "config.global" || it.startsWith("config.game.") }
                .forEach(edit::remove)
            edit.remove("config.migrated.folderReconcile")
        }
        edit.commit()
        Runtime.systemDir.value = path
    }

    fun gameInfo(): GameInfo {
        val uri = Uri.parse(Runtime.prefs.getString(ISO, null) ?: error("Select a patched NEXT ISO first."))
        return GameInfo(uri = uri, title = "NCAA NEXT 27", serial = SERIAL, extension = "ISO")
    }

    fun ready(context: Context): Boolean = !NextTextureTasks.blocksLaunch() && canReadIso(context) && dataAccessible(context) &&
        Runtime.bios.value?.let { File(it).isFile && File(it).canRead() } == true
}
