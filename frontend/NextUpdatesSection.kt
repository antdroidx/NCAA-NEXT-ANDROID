// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.armsx2.TextureCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Availability checks are independent; none install content or alter settings. */
@Composable
fun NextUpdatesSection(blocked: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    NextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide updates & device" else "Updates & device") }
    if (expanded) Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("INDEPENDENT UPDATES", style = MaterialTheme.typography.labelLarge)
        Text("App: ${com.armsx2.BuildConfig.VERSION_NAME}\nGame installer: latest release by default; older versions selectable\nTextures: v17.1 · ${NextTextureManifest.REVISION.take(8)}\nEngine: ARMSX2 Extended RC4")
        Text("Updates never install silently. When you finish setup, an ISO created here is checked against the latest stable release before the first launch; if a newer release exists, you can review it here first.")
        NextButton(onClick = {
            checking = true
            scope.launch {
                try { results = withContext(Dispatchers.IO) { NextUpdateAvailability.check() } }
                finally { checking = false }
            }
        }, enabled = !blocked && !checking) { Text(if (checking) "Checking updates…" else "Check update availability") }
        results.forEach { (channel, result) -> Text("$channel: $result") }
        for ((label, url) in listOf("Application releases" to "https://github.com/antdroidx/NCAA-NEXT-ANDROID/releases",
            "Game releases" to "https://github.com/ncaanext/ncaa-next-27/releases", "Texture repository" to "https://github.com/ncaanext/ncaa-next-27")) {
            NextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }, enabled = !blocked) { Text(label) }
        }
        Text("DEVICE & PERFORMANCE", style = MaterialTheme.typography.labelLarge)
        Text("${Build.MANUFACTURER} ${Build.MODEL}\n${if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE}\nAndroid ${Build.VERSION.RELEASE}")
        Text("Manual emulator settings are active. No measured performance profile is available for this device yet. Choose GPU drivers and performance options in Emulator settings & controls.")
    } }
}

object NextUpdateAvailability {
    private fun get(path: String): Pair<Int, JSONObject?> {
        val conn = TextureCatalog.RedirectingHttps.open("https://api.github.com/repos/$path", 15_000, 15_000, "NCAA_NEXT_UPDATES") {
            requestMethod = "GET"; setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "NCAA-NEXT-Android/${com.armsx2.BuildConfig.VERSION_NAME}")
        } ?: error("Connection unavailable")
        try {
            val status = conn.responseCode
            if (status != 200) return status to null
            val bytes = conn.inputStream.use { input ->
                val result = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) { val n = input.read(buffer); if (n < 0) break; require(result.size() + n <= 1024 * 1024); result.write(buffer, 0, n) }
                result.toByteArray()
            }
            return status to JSONObject(bytes.toString(Charsets.UTF_8))
        } finally { conn.disconnect() }
    }
    fun check(): List<Pair<String, String>> = listOf(
        "Application" to { val (status, json) = get("antdroidx/NCAA-NEXT-ANDROID/releases/latest")
            when (status) { 200 -> "Latest published release: ${json!!.getString("tag_name")}. Review before installing."; 404 -> "No published application release. Development APKs are separate."; else -> "GitHub returned HTTP $status. Retry later." } },
        "Game" to { val (status, json) = get("ncaanext/ncaa-next-27/releases/latest")
            if (status == 200) "Latest published release: ${json!!.getString("tag_name")}. The ISO installer defaults to the latest stable v17 release; choose older versions manually in setup." else "GitHub returned HTTP $status. Retry later." },
        "Textures" to { val (status, json) = get("ncaanext/ncaa-next-27/commits/main")
            if (status == 200) { val sha = json!!.getString("sha"); if (sha == NextTextureManifest.REVISION) "Bundled texture revision matches repository main."
                else "Repository revision ${sha.take(8)} differs from the bundled inventory. Texture installation resolves the selected release tag, not the development branch." }
            else "GitHub returned HTTP $status. Retry later." }
    ).map { (name, fetch) -> name to runCatching { fetch() }.getOrElse { "Check failed: ${it.message ?: "unavailable"}. Retry later." } }
}
