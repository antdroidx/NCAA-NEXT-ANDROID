// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.armsx2.runtime.MainActivityRuntime as Runtime
import com.armsx2.ui.common.ConfirmOverlay
import com.armsx2.ui.common.NotifyOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun NextIsoSection(blocked: Boolean, onCreatedSelected: () -> Unit) {
    val context = LocalContext.current
    val task by NextTextureTasks.state.collectAsState()
    val review by NextIsoTasks.review.collectAsState()
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val prefs = Runtime.prefs
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf(prefs.getString(NextIsoTasks.RELEASE, null)?.let { runCatching { NextGameRelease.read(it) }.getOrNull() }) }
    var releaseChoice by remember { mutableStateOf(prefs.getString(NextIsoTasks.RELEASE_CHOICE, "latest") ?: "latest") }
    var loadingRelease by remember { mutableStateOf(false) }
    var releaseError by remember { mutableStateOf<String?>(null) }
    var older by remember { mutableStateOf<List<NextGameRelease>?>(null) }
    var choosingVersion by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var showVersions by remember { mutableStateOf(false) }
    fun chooseRelease(value: NextGameRelease, choice: String) {
        val edit = prefs.edit().putString(NextIsoTasks.RELEASE, value.json()).putString(NextIsoTasks.RELEASE_CHOICE, choice)
        if (release?.tag != value.tag) edit.remove(NextIsoTasks.INSTALLER)
        edit.commit()
        release = value; releaseChoice = choice; NextIsoTasks.review.value = null
        NextTextureTasks.state.value = NextTextureTasks.State(); revision++
    }
    fun refreshLatest(choice: String = "latest") {
        if (loadingRelease) return
        loadingRelease = true; releaseError = null
        scope.launch {
            try { chooseRelease(withContext(Dispatchers.IO) { NextGameRelease.selected(choice) }, choice) }
            catch (e: Exception) { releaseError = "Could not check latest release: ${e.message}" }
            finally { loadingRelease = false }
        }
    }
    LaunchedEffect(Unit) { if (!task.busy && (releaseChoice == "latest" || release == null)) refreshLatest(releaseChoice) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun select(key: String, uri: Uri) {
        try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            prefs.edit().putString(key, uri.toString()).commit(); NextIsoTasks.review.value = null; revision++
        } catch (e: Exception) { error = e.message }
    }
    val originalPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) select(NextIsoTasks.ORIGINAL, it) }
    val installerPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) select(NextIsoTasks.INSTALLER, it) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) try {
            val path = NextInstallation.resolveDataTree(uri)
            prefs.edit().putString(NextIsoTasks.OUTPUT, path).commit(); NextIsoTasks.review.value = null; revision++
        } catch (e: Exception) { error = e.message }
    }
    revision
    val original = prefs.getString(NextIsoTasks.ORIGINAL, null)
    val installer = prefs.getString(NextIsoTasks.INSTALLER, null)
    val output = prefs.getString(NextIsoTasks.OUTPUT, null)
    val last = prefs.getString(NextIsoTasks.LAST_OUTPUT, null)
    val request = NextIsoTasks.request()
    val checked = review?.takeIf { it.request == request }
    LaunchedEffect(output, task.busy) { pending = withContext(Dispatchers.IO) { output?.let { runCatching { NextIsoBuilder.pending(File(it)).isNotEmpty() }.getOrDefault(true) } ?: false } }
    fun start(action: String) { try {
        if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        NextTextureTasks.start(context, action, request)
    } catch (e: Exception) { error = e.message } }
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("CREATE YOUR GAME · ${listOf("1. Original game", "2. Installer ZIP", "3. Output & check")[page]}", style = MaterialTheme.typography.labelLarge, color = Color(0xFF9FCBFF))
        if (task.busy && task.kind == "iso") {
            Text("CURRENT OPERATION · IN PROGRESS", color = Color(0xFFFFE2A6))
            Text(task.progress.phase)
            if (task.progress.total > 0) {
                LinearProgressIndicator(progress = { (task.progress.done.toFloat() / task.progress.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("${gibIso(task.progress.done)} / ${gibIso(task.progress.total)} GiB")
            } else LinearProgressIndicator(Modifier.fillMaxWidth())
            if (task.progress.detail.isNotBlank()) Text(task.progress.detail)
            if (task.cancellable) NextButton(onClick = { NextTextureTasks.cancel(context) }) { Text("Cancel ISO creation") }
        } else {
            if (last != null && File(last).isFile) Text("✓ ISO creation complete. Select Use created ISO below to continue setup.", color = Color(0xFFBFF5D9))
            if (page == 1) {
            Text("Game version: ${release?.tag ?: "Checking latest release…"}${if (releaseChoice == "latest") " · latest by default" else " · manually selected"}")
            if (loadingRelease) LinearProgressIndicator(Modifier.fillMaxWidth())
            releaseError?.let { Text(it); if (release != null) Text("Last selected version: ${release!!.tag}. Retry to check for a newer release.") }
            TextButton(onClick = { showVersions = !showVersions }) { Text("Version options") }
            if (showVersions) {
            NextButton(onClick = { refreshLatest() }, enabled = !blocked && !task.busy && !loadingRelease) { Text("Use latest release / refresh") }
            NextButton(onClick = {
                choosingVersion = !choosingVersion
                if (choosingVersion && older == null) scope.launch {
                    try { older = withContext(Dispatchers.IO) { NextGameRelease.older() } }
                    catch (e: Exception) { older = listOf(NextGameRelease.LEGACY); releaseError = "Could not list releases: ${e.message}. Bundled v17.1 is available offline." }
                }
            }, enabled = !blocked && !task.busy && !loadingRelease) { Text("Choose older version manually") }
            if (choosingVersion) {
                if (older == null) Text("Loading releases…")
                older?.forEach { value ->
                    NextButton(onClick = { chooseRelease(value, value.tag); choosingVersion = false }, enabled = !blocked && !task.busy && !loadingRelease) { Text("Use ${value.tag}") }
                }
            }
            }
            Text("Download the installer, then return here and select the downloaded ZIP.")
            }
            if (page == 0) {
            Text("Select your original NCAA Football 06 USA ISO. A separate patched game will be created.")
            Text("Original ISO: ${original?.let { Uri.parse(it).lastPathSegment?.substringAfterLast('/') } ?: "Not selected"}")
            NextButton(onClick = { originalPicker.launch(arrayOf("*/*")) }, enabled = !blocked && !task.busy) { Text("Select original game ISO") }
            }
            if (page == 1) {
            Text("Patch / installer ZIP: ${if (installer == null) "Not selected" else "Selected"}")
            NextButton(onClick = { installerPicker.launch(arrayOf("*/*")) }, enabled = !blocked && !task.busy && !loadingRelease && release != null) { Text("Select ${release?.tag ?: "latest"} patch or installer ZIP") }
            NextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release!!.url))) }.onFailure { error = "No download app is available." } }, enabled = !blocked && !task.busy && !loadingRelease && release != null) { Text("Download ${release?.tag ?: "latest"} ISO installer") }
            }
            if (page == 2) {
            Text("Output folder: ${output ?: "Not selected"}")
            NextButton(onClick = { folderPicker.launch(null) }, enabled = !blocked && !task.busy && NextInstallation.hasStoragePermission()) { Text("Choose ISO output folder") }
            if (!NextInstallation.hasStoragePermission()) Text("Grant file access using the data-folder selection first.")
            if (pending) NextButton(onClick = { discard = true }, enabled = !blocked && !task.busy) { Text("Discard interrupted build staging") }
            else {
                NextButton(onClick = { start("iso-check") }, enabled = !blocked && !task.busy && !loadingRelease && release != null && original != null && installer != null && output != null) { Text("Check ISO creation requirements") }
                checked?.let {
                    Text("✓ Check complete. Ready to create your game.", color = Color(0xFFBFF5D9))
                    Text("Original: ${it.files} files. Required free space: ${gibIso(it.needed)} GiB including temporary mod files and safety margin. Free: ${gibIso(File(output!!).usableSpace)} GiB.")
                    Text("The installer is verified before staging. The output is checked against every expected file hash before it becomes selectable.")
                    NextButton(onClick = { confirm = true }, enabled = !blocked && !task.busy && !loadingRelease && File(output!!).usableSpace >= it.needed) { Text("Create separate patched ISO") }
                }
            }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page > 0) TextButton(onClick = { page-- }, enabled = !blocked) { Text("Previous game step") }
                if (page < 2) NextButton(onClick = { page++ }, enabled = !blocked && !loadingRelease && if (page == 0) original != null else installer != null) { Text("Next game step") }
            }
            if (last != null) {
                Text("Last verified output: $last")
                NextButton(onClick = {
                    try {
                        val file = File(last); require(file.isFile && file.canRead()) { "Created ISO is unavailable." }
                        java.io.FileInputStream(file).use { NextIso9660.validateAuthoredBootMedia(it.channel) }
                        prefs.edit().putString(NextInstallation.ISO, Uri.fromFile(file).toString()).putString(NextInstallation.ISO_NAME, file.name).commit()
                        onCreatedSelected()
                    } catch (e: Exception) { error = e.message }
                }, enabled = !blocked && !task.busy) { Text("Use created ISO") }
            }
        }
        if (task.kind == "iso" && task.message.isNotBlank()) Text(task.message, style = MaterialTheme.typography.bodySmall)
    } }
    if (confirm) ConfirmOverlay(title = "Create a separate patched ISO?", message = "A new build folder will be created in $output. Your original ISO, existing games, saves and settings remain untouched. Temporary mod files need additional space and are removed after verification.",
        confirmLabel = "Create ISO", idPrefix = "next-create-iso", onConfirm = { confirm = false; start("iso-build") }, onDismiss = { confirm = false })
    if (discard) ConfirmOverlay(title = "Discard interrupted ISO staging?", message = "Only unfinished files owned by this app in $output will be removed. Original and completed ISOs are kept.",
        confirmLabel = "Discard staging", idPrefix = "next-discard-iso", onConfirm = { discard = false; start("iso-discard") }, onDismiss = { discard = false })
    error?.let { NotifyOverlay(title = "ISO creation", message = it, idPrefix = "next-iso-build-error", onDismiss = { error = null }) }
}
private fun gibIso(bytes: Long) = String.format(java.util.Locale.ROOT, "%.1f", bytes / (1024.0 * 1024 * 1024))
