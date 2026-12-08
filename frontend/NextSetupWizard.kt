// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.armsx2.runtime.MainActivityRuntime as Runtime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun NextSetupWizard(dataPath: String?, isoName: String?, biosName: String?, ready: Boolean, blocked: Boolean,
                    onFolder: () -> Unit, onIso: () -> Unit, onBios: () -> Unit, onCreated: () -> Unit,
                    onFinished: () -> Unit, onClose: () -> Unit) {
    val prefs = Runtime.prefs
    var step by remember { mutableIntStateOf(prefs.getInt("next.setup.step", 0).coerceIn(0, 5)) }
    var mode by remember { mutableStateOf(prefs.getString("next.setup.mode", "import") ?: "import") }
    var detected by remember { mutableStateOf("") }
    fun go(value: Int) { step = value; prefs.edit().putInt("next.setup.step", value).commit() }
    fun choose(value: String) { mode = value; prefs.edit().putString("next.setup.mode", value).commit(); go(1) }
    LaunchedEffect(dataPath) { detected = withContext(Dispatchers.IO) {
        if (dataPath == null) "" else {
            val root = File(dataPath)
            val found = listOf("memcards", "sstates", "textures").filter { File(root, it).isDirectory }
            if (found.isEmpty()) "No existing save/texture folders detected in the selected folder."
            else "Existing installation folders detected: ${found.joinToString()}. Files are used in place."
        }
    } }
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SETUP · ${step + 1} OF 6", style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(progress = { (step + 1) / 6f }, modifier = Modifier.fillMaxWidth())
        when (step) {
            0 -> {
                Text("How would you like to set up NCAA NEXT?", style = MaterialTheme.typography.titleLarge)
                NextButton(onClick = { choose("import") }, enabled = !blocked) { Text("Import existing NEXT installation") }
                NextButton(onClick = { choose("create") }, enabled = !blocked) { Text("Create from original game") }
                Text("Selections are saved so you can leave and resume. No saves or custom textures are replaced by this wizard.")
            }
            1 -> {
                Text("Choose your installation folder", style = MaterialTheme.typography.titleLarge)
                Text("Select a folder in shared storage or on a supported SD card. For an existing installation, choose the root containing memcards, sstates and textures.")
                Text(dataPath ?: "No folder selected")
                if (detected.isNotBlank()) Text(detected)
                NextButton(onClick = onFolder, enabled = !blocked) { Text("Choose / import data folder") }
            }
            2 -> {
                Text("${if (mode == "create") "Create" else "Select"} your patched game", style = MaterialTheme.typography.titleLarge)
                if (mode == "create") NextIsoSection(blocked, onCreated)
                Text("Selected game: ${isoName ?: "None"}")
                NextButton(onClick = onIso, enabled = !blocked) { Text("Select already patched ISO") }
            }
            3 -> {
                Text("Select your PS2 BIOS", style = MaterialTheme.typography.titleLarge)
                Text(biosName ?: "No BIOS selected")
                Text("Extract BIOS ZIP archives first. Select your own BIOS image; the app validates and keeps a small copy for reliable loading.")
                NextButton(onClick = onBios, enabled = !blocked) { Text("Choose BIOS image") }
            }
            4 -> {
                Text("Optional HD textures", style = MaterialTheme.typography.titleLarge)
                Text("Existing textures can be checked and repaired without replacing custom files. You can skip this step and install textures later.")
                NextTextureSection(dataPath, blocked)
            }
            5 -> {
                Text(if (ready) "Ready to play" else "Some required files are unavailable", style = MaterialTheme.typography.titleLarge)
                Text("Game: ${isoName ?: "Not selected"}\nBIOS: ${biosName ?: "Not selected"}\nData folder: ${dataPath ?: "Not selected"}")
                Text("GPU drivers, controller mapping, touchscreen controls, memory cards and save states remain in the full emulator settings. Performance settings remain under your control.")
                NextButton(onClick = onFinished, enabled = ready && !blocked) { Text("Finish setup & play") }
            }
        }
        if (step > 0) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NextButton(onClick = { go(step - 1) }, enabled = !blocked) { Text("Back") }
            if (step < 5) NextButton(onClick = { go(step + 1) }, enabled = !blocked && when (step) { 1 -> dataPath != null; 2 -> isoName != null; 3 -> biosName != null; else -> true }) {
                Text(if (step == 4) "Continue / skip textures" else "Continue")
            }
        }
        NextButton(onClick = onClose, enabled = !blocked) { Text("Save & return to launcher") }
    } }
}
