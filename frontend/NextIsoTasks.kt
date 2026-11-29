// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.armsx2.runtime.MainActivityRuntime as Runtime
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

object NextIsoTasks {
    const val ORIGINAL = "next.create.original"
    const val INSTALLER = "next.create.installer"
    const val OUTPUT = "next.create.output"
    const val LAST_OUTPUT = "next.create.lastOutput"
    const val RELEASE = "next.create.release"
    const val RELEASE_CHOICE = "next.create.releaseChoice"
    data class Review(val request: String, val files: Int, val needed: Long, val recipe: NextIsoRecipe)
    val review = MutableStateFlow<Review?>(null)
    fun request(): String = JSONObject().put("original", Runtime.prefs.getString(ORIGINAL, ""))
        .put("installer", Runtime.prefs.getString(INSTALLER, "")).put("output", Runtime.prefs.getString(OUTPUT, ""))
        .put("release", Runtime.prefs.getString(RELEASE, "")).toString()
    fun recipe(context: Context) = NextIsoRecipe.read(context.assets.open("next-iso-v17.1.tsv").use { it.readBytes() })
    private fun <T> withIso(context: Context, uri: Uri, block: (java.nio.channels.FileChannel) -> T): T {
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Original ISO is unavailable.")
        return ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
            val size = runCatching { input.channel.size() }.getOrElse { error("This provider is not seekable. Select a local ISO in shared storage or on an SD card.") }
            require(size > 0) { "Select a local, seekable ISO. Cloud streams are not supported." }
            block(input.channel)
        }
    }
    fun execute(context: Context, action: String, request: String, cancelled: () -> Boolean,
                progress: (NextIsoBuilder.Progress) -> Unit): String {
        val selections = JSONObject(request)
        val root = File(selections.getString("output")).canonicalFile
        require(root.path.startsWith("/storage/") && NextInstallation.hasStoragePermission() && NextInstallation.writableDirectory(root.path)) { "Select an accessible shared-storage output folder." }
        if (action == "iso-discard") {
            progress(NextIsoBuilder.Progress("Discarding interrupted ISO build"))
            NextIsoBuilder.discardInterrupted(root); review.value = null
            return "Interrupted build staging discarded. Original images and completed ISOs were kept."
        }
        val original = Uri.parse(selections.getString("original"))
        val installer = Uri.parse(selections.getString("installer"))
        val release = NextGameRelease.read(selections.getString("release"))
        return withIso(context, original) { source ->
            if (action == "iso-check") {
                review.value = null
                progress(NextIsoBuilder.Progress("Checking original ISO and storage"))
                val baseline = recipe(context)
                val image = NextIsoBuilder(baseline).inspect(source, cancelled)
                val recipe = context.contentResolver.openInputStream(installer)?.use { input ->
                    NextIsoRecipe.fromInstaller(baseline.original, release.tag, release.bytes, release.sha256, input,
                        { progress(NextIsoBuilder.Progress("Verifying ${release.tag} installer", it, release.bytes)) }, cancelled)
                } ?: error("Installer ZIP is unavailable.")
                review.value = Review(request, image.files.size, recipe.needed, recipe)
                "Original boot files and ${release.tag} installer validated. Review storage and create a separate NEXT 27 ${release.tag} image."
            } else {
                require(action == "iso-build" && review.value?.request == request) { "Check these selections before creating the ISO." }
                val output = NextIsoBuilder(review.value!!.recipe).build(source, { context.contentResolver.openInputStream(installer) ?: error("Installer ZIP is unavailable.") }, root, progress, cancelled)
                Runtime.prefs.edit().putString(LAST_OUTPUT, output.canonicalPath).commit()
                review.value = null
                "Created and verified NEXT 27 ${release.tag} ISO.\n${output.path}\nOriginal ISO unchanged. Select Use created ISO to launch it."
            }
        }
    }
}
