// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.ui.common.ConfirmOverlay
import com.armsx2.ui.common.NotifyOverlay
import com.armsx2.ui.settings.controllerFocusable
import com.armsx2.GameInfo
import com.armsx2.runtime.MainActivityRuntime as Runtime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun nextColors() = darkColorScheme(
        primary = Color(0xFF7FE3BE), onPrimary = Color(0xFF06251B),
        primaryContainer = Color(0xFF224E40), onPrimaryContainer = Color(0xFFD0F8E7),
        background = Color(0xFF09151B), onBackground = Color(0xFFEAF2F4),
        surface = Color(0xFF13252E), onSurface = Color(0xFFEAF2F4),
        onSurfaceVariant = Color(0xFFBDCED5), surfaceContainerHighest = Color(0xFF203640),
    )

@Composable
fun NextHomeScreen(onOpenMenu: () -> Unit, onOpenGameSettings: (GameInfo) -> Unit) {
    var library by rememberSaveable { mutableStateOf(false) }
    if (library) {
        BackHandler { library = false }
        Column(Modifier.fillMaxSize()) {
            NextButton(onClick = { library = false }) { Text("Back to NCAA NEXT") }
            com.armsx2.ui.home.HomeScreen(onOpenMenu, onOpenGameSettings, Modifier.weight(1f))
        }
    } else {
        NextLauncherScreen(onOpenMenu = onOpenMenu, onOpenLibrary = { library = true },
            onOpenNextSettings = {
                val game = runCatching { NextInstallation.gameInfo() }.getOrElse {
                    GameInfo(uri = Uri.EMPTY, title = "NCAA NEXT 27", serial = NextInstallation.SERIAL, extension = "ISO")
                }
                onOpenGameSettings(game)
            })
    }
}

@Composable
fun NextLauncherScreen(onOpenMenu: (() -> Unit)? = null, onOpenLibrary: (() -> Unit)? = null,
                       onOpenNextSettings: (() -> Unit)? = null) {
    val activity = LocalContext.current as? android.app.Activity
    DisposableEffect(activity) {
        val controller = activity?.let { androidx.core.view.WindowInsetsControllerCompat(it.window, it.window.decorView) }
        val previous = controller?.isAppearanceLightStatusBars
        onDispose { if (previous != null) controller?.isAppearanceLightStatusBars = previous }
    }
    SideEffect {
        activity?.let { androidx.core.view.WindowInsetsControllerCompat(it.window, it.window.decorView).isAppearanceLightStatusBars = false }
    }
    MaterialTheme(colorScheme = nextColors()) {
        NextLauncherContent(onOpenMenu, onOpenLibrary, onOpenNextSettings)
    }
}

@Composable
private fun NextLauncherContent(onOpenMenu: (() -> Unit)?, onOpenLibrary: (() -> Unit)?, onOpenNextSettings: (() -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var localBusy by remember { mutableStateOf(false) }
    val textureTask by NextTextureTasks.state.collectAsState()
    val busy = localBusy || textureTask.busy
    var error by remember { mutableStateOf<String?>(null) }
    var isoCandidate by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var rootCandidate by remember { mutableStateOf<String?>(null) }
    var showSetupGuide by rememberSaveable { mutableStateOf(false) }
    var showFileUpdates by rememberSaveable { mutableStateOf(false) }
    // Recheck permission and media after returning from Android settings or the picker.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) version++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun task(block: suspend () -> Unit) {
        localBusy = true
        scope.launch {
            try { block() } catch (e: Throwable) { error = e.message ?: "Selection failed. Please try again." }
            finally { localBusy = false; version++ }
        }
    }
    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) task {
            val name = withContext(Dispatchers.IO) { NextInstallation.inspectIso(context, uri) }
            isoCandidate = uri to name
        }
    }
    val biosPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) task { withContext(Dispatchers.IO) { NextInstallation.importBios(context, uri) } }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) task {
            rootCandidate = withContext(Dispatchers.IO) { NextInstallation.resolveDataTree(uri) }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        version++
        if (NextInstallation.hasStoragePermission()) folderPicker.launch(null)
        else error = "File access was not granted. It is required for a shared data folder."
    }
    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) folderPicker.launch(null) else error = "Storage permission was not granted."
    }
    version // subscribe to selection/access changes
    val isoName = Runtime.prefs.getString(NextInstallation.ISO_NAME, null)
    val dataPath = Runtime.systemDirPosix()
    val biosName = Runtime.bios.value?.let { "Selected (${java.io.File(it).name.take(18)}...)" }
    val restartNeeded = Runtime.nativeReady.value && Runtime.currentInitDataRoot() != dataPath
    val ready = remember(version, Runtime.systemDir.value, Runtime.bios.value, textureTask.busy) { NextInstallation.ready(context) }
    fun selectDataFolder() {
        try {
            if (Build.VERSION.SDK_INT >= 30 && !NextInstallation.hasStoragePermission()) permissionLauncher.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
            else if (Build.VERSION.SDK_INT < 30 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) legacyPermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else folderPicker.launch(null)
        } catch (e: Exception) { error = "Cannot open storage settings: ${e.message}" }
    }

    fun launchSelectedGame() {
        task {
            val accessible = withContext(Dispatchers.IO) { NextInstallation.ready(context) }
            check(accessible) { "The ISO, BIOS or data folder is unavailable. Re-select it or restore file access." }
            val info = NextInstallation.gameInfo()
            withContext(Dispatchers.IO) { NextInstallation.validateSelectedIsoForBoot(context, info.uri) }
            // A created ISO records its release. Check GitHub before the first boot so a
            // completed install goes straight into the game when it is current, while a
            // newer release leaves the user in the setup screen to choose an update.
            // Only compare releases for an ISO created by this installer. Imported
            // community images must not inherit a stale release choice from an older build.
            val selectedPath = runCatching { NextInstallation.nativeLaunchPath(info.uri.toString()) }.getOrNull()
            val createdPath = Runtime.prefs.getString(NextIsoTasks.LAST_OUTPUT, null)
            val isCreatedIso = selectedPath != null && createdPath != null &&
                runCatching { java.io.File(selectedPath).canonicalFile == java.io.File(createdPath).canonicalFile }.getOrDefault(false)
            val selectedRelease = if (isCreatedIso) Runtime.prefs.getString(NextIsoTasks.RELEASE, null)
                ?.let { runCatching { NextGameRelease.read(it) }.getOrNull() } else null
            if (selectedRelease != null) {
                val latest = try { withContext(Dispatchers.IO) { NextGameRelease.latest() } } catch (_: Throwable) { null }
                if (latest != null && latest.tag != selectedRelease.tag) {
                    error = "NEXT ${latest.tag} is available. Open Setup & files to review it, or play the current ${selectedRelease.tag} install."
                    showSetupGuide = true
                    return@task
                }
            }
            if (!Runtime.setupComplete.value) Runtime.finishSetup()
            Runtime.launchGame(info.uri.toString(), info)
        }
    }

    Surface(color = Color(0xFF09151B), contentColor = Color(0xFFEAF2F4)) {
        if (showFileUpdates) NextFileUpdatesScreen(dataPath, busy || restartNeeded,
            onCreated = { version++; showFileUpdates = false }, onBack = { showFileUpdates = false })
        else if (showSetupGuide) NextSetupWizard(dataPath, isoName, biosName, ready, busy || restartNeeded,
            onFolder = ::selectDataFolder, onIso = { isoPicker.launch(arrayOf("*/*")) }, onBios = { biosPicker.launch(arrayOf("*/*")) },
            onCreated = { version++ }, onFinished = ::launchSelectedGame, onClose = { showSetupGuide = false })
        else
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("NCAA NEXT 27", fontSize = 34.sp, fontWeight = FontWeight.Black, color = Color(0xFF7FE3BE))
            Text(if (ready && !restartNeeded) "Your installation is ready." else "Finish the few setup items below to start playing.")
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (ready && !restartNeeded) Color(0xFF163D32) else Color(0xFF302C20))) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (ready && !restartNeeded) "READY TO PLAY" else "SETUP STATUS", style = MaterialTheme.typography.labelLarge,
                        color = if (ready && !restartNeeded) Color(0xFFBFF5D9) else Color(0xFFFFE2A6))
                    NextStatusRow("Patched ISO", isoName ?: "Not selected", isoName != null)
                    NextStatusRow("PS2 BIOS", biosName ?: "Not selected", biosName != null)
                    NextStatusRow("Data folder", dataPath ?: "Not selected", dataPath != null && !restartNeeded)
                    if (ready && !restartNeeded) NextButton(onClick = ::launchSelectedGame, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("PLAY NCAA NEXT")
                    }
                }
            }
            NextButton(onClick = { showFileUpdates = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Update files") }
            NextButton(onClick = { showSetupGuide = !showSetupGuide }, modifier = Modifier.fillMaxWidth()) {
                Text(if (ready) "Review setup / change files" else "Start / resume guided setup")
            }
            if (localBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!ready && !busy) Text("Select a readable patched ISO, BIOS and writable data folder to continue.")
            if (restartNeeded) {
                Text("The data folder changed. Restart to use the selected installation.")
                NextButton(onClick = { Runtime.restartApp(context) }) { Text("Restart application") }
            }
            if (Runtime.setupComplete.value && !restartNeeded) {
                if (!showSetupGuide) {
                    NextButton(onClick = { onOpenNextSettings?.invoke() }, enabled = onOpenNextSettings != null && !busy) { Text("Settings") }
                    NextButton(onClick = { onOpenMenu?.invoke() }, enabled = onOpenMenu != null && !busy) { Text("Emulator tools") }
                    NextButton(onClick = { onOpenLibrary?.invoke() }, enabled = onOpenLibrary != null && !busy) { Text("Full game library") }
                }
            } else if (ready && !restartNeeded) {
                NextButton(onClick = ::launchSelectedGame, enabled = !busy) { Text("Finish setup & play") }
            }
            Text("NCAA NEXT 27 ${com.armsx2.BuildConfig.VERSION_NAME} • Extended 0.2.7 engine\nSettings, GPU drivers, controller mapping, touch controls, memory cards and save states remain available.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    isoCandidate?.let { (uri, name) ->
        ConfirmOverlay(
            title = "Use patched NEXT 27 ISO?",
            message = "$name\n\nThis is the NCAA Football 06 base title. The serial cannot verify the mod version. Confirm that you have already patched this ISO for NEXT 27.",
            confirmLabel = "Use patched ISO", idPrefix = "next-iso",
            onConfirm = {
                isoCandidate = null
                task { withContext(Dispatchers.IO) { NextInstallation.selectIso(context, uri, name) } }
            }, onDismiss = { isoCandidate = null },
        )
    }
    rootCandidate?.let { path ->
        ConfirmOverlay(
            title = "Use this installation in place?",
            message = "$path\n\nExisting saves and textures stay in this folder. If it contains emulator settings, those will replace this app's current emulator settings. Starting the emulator will save settings and gameplay here. Private GPU driver files from another app must be imported again.",
            confirmLabel = "Use installation", idPrefix = "next-folder",
            onConfirm = {
                rootCandidate = null
                task { withContext(Dispatchers.IO) { NextInstallation.adoptDataRoot(path) } }
            }, onDismiss = { rootCandidate = null },
        )
    }
    error?.let { message ->
        NotifyOverlay(title = "Selection needs attention", message = message,
            onDismiss = { error = null }, idPrefix = "next-error")
    }
}

@Composable
private fun NextFileUpdatesScreen(dataPath: String?, blocked: Boolean, onCreated: () -> Unit, onBack: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val task by NextTextureTasks.state.collectAsState()
    fun back() { if (!task.busy) { if (page == 0) onBack() else page = 0 } }
    BackHandler { back() }
    key(page) { Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("NCAA NEXT 27 · UPDATE FILES", style = MaterialTheme.typography.titleLarge, color = Color(0xFF9FCBFF))
        NextButton(onClick = { back() }, enabled = !task.busy) { Text(if (page == 0) "Back to launcher" else "Back to update files") }
        when (page) {
            0 -> {
                Text("Choose what you want to update.")
                if (dataPath == null) Text("Select your data folder in guided setup before updating game files or textures.")
                NextButton(onClick = { page = 1 }, enabled = !blocked && dataPath != null) { Text("Create / update game ISO") }
                NextButton(onClick = { page = 2 }, enabled = !blocked && dataPath != null) { Text("Update / repair textures") }
                NextButton(onClick = { page = 3 }, enabled = !task.busy) { Text("Check versions & app updates") }
                if (blocked && !task.busy) Text("Finish the storage change or restart from the launcher before updating files.")
            }
            1 -> {
                Text("Create an updated ISO", style = MaterialTheme.typography.titleMedium)
                Text("Use your original NCAA Football 06 USA ISO and the chosen release's installer ZIP to build a separate updated game. Select Use created ISO when it finishes.")
                NextIsoSection(blocked, onCreated)
            }
            2 -> NextTextureSection(dataPath, blocked)
            3 -> NextUpdatesSection(blocked)
        }
        if (task.busy) Text("An operation is running. Navigation is available when it finishes.", color = Color(0xFFFFE2A6))
    } }
}

@Composable
private fun NextStatusRow(label: String, value: String, complete: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurface)
        Text(if (complete) "✓ $value" else "• $value", color = if (complete) Color(0xFFBFF5D9) else Color(0xFFFFE2A6),
            fontWeight = if (complete) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
internal fun NextButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val id = remember { "next." + java.util.UUID.randomUUID().toString() }
    Button(onClick = onClick, enabled = enabled,
        modifier = modifier.controllerFocusable(if (enabled) id else null, onConfirm = if (enabled) onClick else null),
        content = content)
}
