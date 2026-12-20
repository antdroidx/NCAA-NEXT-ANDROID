// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.armsx2.ui.common.ConfirmOverlay
import com.armsx2.ui.common.NotifyOverlay
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun NextTextureSection(dataPath: String?, blocked: Boolean) {
    val context = LocalContext.current
    val task by NextTextureTasks.state.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    var replacePrompt by remember { mutableStateOf(false) }
    var withoutBackup by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("Checking texture installation…") }
    var pending by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val prefs = com.armsx2.runtime.MainActivityRuntime.prefs
    var choice by remember { mutableStateOf(prefs.getString(NextIsoTasks.RELEASE_CHOICE, "latest") ?: "latest") }
    var versions by remember { mutableStateOf<List<NextGameRelease>?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    fun choose(value: String) {
        prefs.edit().putString(NextIsoTasks.RELEASE_CHOICE, value).remove(NextIsoTasks.RELEASE).remove(NextIsoTasks.INSTALLER).commit()
        choice = value; choosing = false; NextIsoTasks.review.value = null
        NextTextureTasks.state.value = NextTextureTasks.State()
    }
    val nativeReady = com.armsx2.runtime.MainActivityRuntime.nativeReady.value
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun start(action: String, source: String? = null, replace: Boolean = false, retainBackups: Boolean = true) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context,
                    android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            NextTextureTasks.start(context, action, source, replace, retainBackups)
        } catch (error: Exception) { message = error.message ?: "Could not start texture installation." }
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            start("check", uri.toString())
        } catch (error: Exception) { message = error.message ?: "Source ZIP permission could not be retained." }
    }
    LaunchedEffect(dataPath, task.busy, task.message) {
        val status = withContext(Dispatchers.IO) {
            if (dataPath == null) "Select a data folder above first." to false else runCatching {
                val root = File(dataPath)
                NextTextureInstaller.summary(root) to NextTextureInstaller.hasPending(root)
            }.getOrElse { (it.message ?: "Installation status unavailable.") to true }
        }
        summary = status.first; pending = status.second
    }
    LaunchedEffect(nativeReady, task.busy) {
        enabled = if (nativeReady && !task.busy) withContext(Dispatchers.IO) {
            com.armsx2.config.ConfigStore.resolveForGame(NextInstallation.SERIAL).loadTextureReplacements
        } else null
    }
    val plan = task.plan?.takeIf { it.root.path == dataPath }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("NEXT 27 TEXTURES", style = MaterialTheme.typography.labelLarge)
            Text("Official textures · ${if (choice == "latest") "latest release by default" else choice}")
            Text(summary, style = MaterialTheme.typography.bodySmall)
            if (task.busy && task.kind == "iso") {
                Text("ISO creation is using the installer. Texture actions are available when it finishes.")
            } else if (task.busy) {
                Text("CURRENT OPERATION · IN PROGRESS", color = androidx.compose.ui.graphics.Color(0xFFFFE2A6))
                Text(task.progress.phase)
                if (task.progress.total > 0) {
                    LinearProgressIndicator(progress = { (task.progress.done.toFloat() / task.progress.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text("${task.progress.done} / ${task.progress.total}")
                } else LinearProgressIndicator(Modifier.fillMaxWidth())
                if (task.progress.detail.isNotBlank()) Text(task.progress.detail, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (task.cancellable) NextButton(onClick = { NextTextureTasks.cancel(context) }) { Text("Cancel task") }
            } else if (pending) {
                NextButton(onClick = { start("recover") }, enabled = !blocked && dataPath != null) { Text("Recover interrupted installation") }
            } else {
                if (plan == null) {
                Text("Start by checking the official textures. When the check finishes, this page will show what needs installing.")
                NextButton(onClick = { start("check") }, enabled = !blocked && dataPath != null) { Text("Check official textures") }
                }
                TextButton(onClick = { options = !options }) { Text(if (options) "Hide texture options" else "Version / downloaded ZIP options") }
                if (options) {
                NextButton(onClick = { choose("latest") }, enabled = !blocked && !task.busy) { Text("Use latest release textures") }
                NextButton(onClick = {
                    choosing = !choosing
                    if (choosing && versions == null) scope.launch {
                        try { versions = withContext(Dispatchers.IO) { NextGameRelease.older() } }
                        catch (e: Exception) { versions = listOf(NextGameRelease.LEGACY); message = e.message }
                    }
                }, enabled = !blocked && !task.busy) { Text("Choose older texture version manually") }
                if (choosing) {
                    if (versions == null) Text("Loading releases…")
                    versions?.forEach { version -> NextButton(onClick = { choose(version.tag) }, enabled = !blocked && !task.busy) { Text("Use ${version.tag}") } }
                }
                NextButton(onClick = { start("check") }, enabled = !blocked && dataPath != null) { Text("Check / download official textures") }
                NextButton(onClick = { zipPicker.launch(arrayOf("*/*")) }, enabled = !blocked && dataPath != null) { Text("Use downloaded Source ZIP for selected release") }
                }
                if (plan != null) {
                    Text("✓ Texture check complete", color = androidx.compose.ui.graphics.Color(0xFFBFF5D9))
                    Text("${plan.added} missing • ${plan.conflicts} conflicting • ${plan.identical} already match")
                    Text("Source: ${task.release} · ${if (task.source == null) "Official GitHub" else "Selected Source ZIP"}")
                    Text(if (task.source != null) "Reads and verifies the complete selected ZIP; stages only selected files."
                        else if (plan.added == plan.manifest.entries.size) "New installation: downloads the complete Source ZIP."
                        else "Downloads only ${plan.added} missing files (${gib(plan.selected(false).sumOf { it.entry.bytes })} GiB); matching and conflicting files are not downloaded.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Free: ${gib(plan.root.usableSpace)} GiB. Staging needs ${gib(plan.needed(false))} GiB with existing files kept.", style = MaterialTheme.typography.bodySmall)
                    if (plan.conflicts > 0) Text(plan.changes.filter { it.oldBlob != null }.take(4).joinToString("\n") { it.entry.path },
                        style = MaterialTheme.typography.bodySmall, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    NextButton(onClick = { start("install") }, enabled = !blocked && plan.added > 0 && plan.root.usableSpace >= plan.needed(false)) {
                        Text("Install missing files · keep existing")
                    }
                    if (plan.conflicts > 0) {
                        Text("Including replacements needs ${gib(plan.needed(true))} GiB. Choose whether to keep backups of replaced files.", style = MaterialTheme.typography.bodySmall)
                        NextButton(onClick = { withoutBackup = false; replacePrompt = true }, enabled = !blocked && plan.root.usableSpace >= plan.needed(true)) { Text("Review replacements with backup") }
                        NextButton(onClick = { withoutBackup = true; replacePrompt = true }, enabled = !blocked && plan.root.usableSpace >= plan.needed(true)) { Text("Replace outdated files without backup") }
                    }
                    if (plan.changes.isEmpty()) Text("All official textures match ${task.release}. No download needed.")
                    else if (plan.root.usableSpace < plan.needed(false)) Text("Free more storage before installing. No files have been changed.")
                }
            }
            if (task.kind == "textures" && task.message.isNotBlank()) {
                if (!task.busy) Text("OPERATION FINISHED · Review the result below", color = androidx.compose.ui.graphics.Color(0xFF9FCBFF))
                Text(task.message, style = MaterialTheme.typography.bodySmall)
            }
            if (enabled != null) {
                Text("NCAA NEXT texture loading: ${if (enabled == true) "Enabled" else "Disabled"}")
                if (enabled == false) NextButton(onClick = {
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                val current = com.armsx2.config.ConfigStore.resolveForGame(NextInstallation.SERIAL)
                                com.armsx2.config.ConfigStore.save(com.armsx2.config.SettingsScope.Game, NextInstallation.SERIAL,
                                    current.withJson { put("loadTextureReplacements", true) })
                            }
                            enabled = true
                        } catch (error: Exception) { message = error.message ?: "Could not save the texture-loading choice." }
                    }
                }, enabled = !blocked && !task.busy && !pending) { Text("Enable textures for NCAA NEXT") }
            }
            Text("Existing files are kept by default; user-customs and hidden folders are always protected. Repairs download selected files directly. New installations stream the full ZIP without an archive copy. Keep Load texture replacements enabled in emulator settings to use the pack.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (replacePrompt && plan != null) ConfirmOverlay(
        title = "Replace ${plan.conflicts} conflicting textures?",
        message = "Files at the reviewed official paths may include your own edits. ${if (withoutBackup) "Outdated files will be overwritten. No backups will be kept after a successful update. Temporary rollback files are removed when installation completes." else "They will move into a retained backup before replacement."} user-customs and unrelated files stay untouched.\n\n${if (task.source != null) "Reads the complete selected Source ZIP." else if (plan.selected(true).size == plan.manifest.entries.size) "Downloads the complete Source ZIP because every official file is selected." else "Downloads ${plan.selected(true).size} selected files (${gib(plan.selected(true).sumOf { it.entry.bytes })} GiB)."}\n\n${plan.root.path}",
        confirmLabel = if (withoutBackup) "Replace without backup" else "Back up & replace", idPrefix = "next-textures-replace",
        onConfirm = { replacePrompt = false; start("install", replace = true, retainBackups = !withoutBackup) }, onDismiss = { replacePrompt = false },
    )
    message?.let { text -> NotifyOverlay(title = "Texture installation", message = text, idPrefix = "next-textures-error", onDismiss = { message = null }) }
}

private fun gib(bytes: Long): String = String.format(java.util.Locale.ROOT, "%.1f", bytes / (1024.0 * 1024 * 1024))
