// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.armsx2.EmuState
import com.armsx2.TextureCatalog
import com.armsx2.runtime.MainActivityRuntime as Runtime
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow

object NextTextureTasks {
    data class State(val busy: Boolean = false, val cancellable: Boolean = false,
        val progress: NextTextureInstaller.Progress = NextTextureInstaller.Progress(""),
        val plan: NextTextureInstaller.Plan? = null, val source: String? = null, val message: String = "", val kind: String = "textures",
        val release: String = "")
    val state = MutableStateFlow(State())
    val busy get() = state.value.busy

    fun blocksLaunch(): Boolean = busy || Runtime.systemDirPosix()?.let { NextTextureInstaller.hasPending(File(it)) } == true

    fun start(context: Context, action: String, source: String? = null, replace: Boolean = false, retainBackups: Boolean = true) {
        if (busy) return
        check(NextInstallation.dataAccessible(context)) { "Select a writable data folder first." }
        check(Runtime.textureInstallAllowed()) {
            "Close the game before installing textures."
        }
        val root = Runtime.systemDirPosix() ?: error("Select a data folder first.")
        val current = state.value
        state.value = current.copy(busy = true, cancellable = true, message = "", kind = if (action.startsWith("iso-")) "iso" else "textures", progress = NextTextureInstaller.Progress("Preparing"))
        try {
            ContextCompat.startForegroundService(context, Intent(context, NextTextureInstallService::class.java)
                .setAction(action).putExtra("root", root).putExtra("source", source).putExtra("replace", replace).putExtra("retainBackups", retainBackups))
        } catch (error: Exception) { state.value = current.copy(message = error.message.orEmpty()); throw error }
    }

    fun cancel(context: Context) {
        context.startService(Intent(context, NextTextureInstallService::class.java).setAction("cancel"))
    }
}

/** The operation belongs to a foreground service, not a screen's coroutine scope. */
class NextTextureInstallService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    @Volatile private var connection: HttpURLConnection? = null
    private var lastNotification = 0L
    private var lastStateUpdate = 0L
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "cancel") {
            if (NextTextureTasks.state.value.cancellable) {
                cancelled.set(true); connection?.disconnect()
                NextTextureTasks.state.value = NextTextureTasks.state.value.copy(cancellable = false, message = "Cancelling…")
            }
            if (!running.get()) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent == null) { stopSelf(startId); return START_NOT_STICKY }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("next-textures", "Texture installation", NotificationManager.IMPORTANCE_LOW))
        val notification = notification("Preparing texture installation")
        if (Build.VERSION.SDK_INT >= 29) startForeground(2702, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(2702, notification)
        if (!running.compareAndSet(false, true)) return START_NOT_STICKY
        cancelled.set(false)
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:texture-install")
            .apply { acquire(6L * 60 * 60 * 1000) }
        executor.execute {
            try { execute(intent) }
            catch (error: Exception) {
                val pending = intent.getStringExtra("root")?.let { NextTextureInstaller.hasPending(File(it)) } == true
                val kind = if (intent.action?.startsWith("iso-") == true) "iso" else "textures"
                NextTextureTasks.state.value = NextTextureTasks.State(busy = true, kind = kind, message = if (cancelled.get()) {
                    if (kind == "iso") "ISO creation cancelled. Original images were kept. Check the output folder for interrupted staging."
                    else if (pending) "Interrupted installation found. Recover it before playing." else "Cancelled. Existing textures were preserved."
                } else error.message ?: "Texture installation failed.")
            } finally {
                connection?.disconnect(); connection = null
                wakeLock?.let { if (it.isHeld) it.release() }; wakeLock = null
                android.os.Handler(mainLooper).post {
                    running.set(false)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    // Cancellation is another start command with a newer startId.
                    // busy remains true through this main-thread teardown, so a new
                    // task cannot race this stop; stop the whole completed service.
                    stopSelf()
                    NextTextureTasks.state.value = NextTextureTasks.state.value.copy(busy = false, cancellable = false)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun execute(intent: Intent) {
        val root = File(intent.getStringExtra("root") ?: error("Data folder missing.")).canonicalFile
        check(root.path == Runtime.systemDirPosix()?.let { File(it).canonicalPath } && NextInstallation.dataAccessible(this)) {
            "The selected data folder changed or is unavailable."
        }
        check(Runtime.textureInstallAllowed()) { "Close the game before installing or recovering textures." }
        if (intent.action?.startsWith("iso-") == true) {
            val message = NextIsoTasks.execute(this, intent.action!!, intent.getStringExtra("source") ?: error("ISO selections missing."), cancelled::get) {
                update(NextTextureInstaller.Progress(it.phase, it.done, it.total, it.detail))
            }
            NextTextureTasks.state.value = NextTextureTasks.State(busy = true, kind = "iso", message = message)
            return
        }
        val installer = NextTextureInstaller()
        if (intent.action == "recover") {
            update(NextTextureInstaller.Progress("Recovering interrupted installation"))
            installer.recover(root, ::update)
            NextTextureTasks.state.value = NextTextureTasks.State(busy = true, message = "Recovery complete. Interrupted changes resolved and temporary files removed.")
            return
        }
        if (intent.action == "check") {
            val choice = Runtime.prefs.getString(NextIsoTasks.RELEASE_CHOICE, "latest") ?: "latest"
            update(NextTextureInstaller.Progress("Checking ${if (choice == "latest") "latest release" else choice} textures"))
            val release = NextGameRelease.selected(choice)
            val manifest = NextReleaseTextures.load(release.tag, { loadManifest(this) }, cancelled::get)
            val plan = installer.plan(root, manifest, ::update, cancelled::get)
            NextTextureTasks.state.value = NextTextureTasks.State(busy = true, plan = plan, source = intent.getStringExtra("source"), message = "Review the installation below.", release = release.tag)
            return
        }
        check(intent.action == "install")
        val previous = NextTextureTasks.state.value
        val plan = previous.plan ?: error("Check the installation again before downloading.")
        check(plan.root.canonicalPath == root.path) { "The data folder changed. Check the installation again." }
        val source = previous.source
        val replace = intent.getBooleanExtra("replace", false)
        val retainBackups = intent.getBooleanExtra("retainBackups", true)
        val result = if (source == null && plan.selected(replace).size < plan.manifest.entries.size) {
            installer.installFiles(plan, replace, { entry ->
                check(!cancelled.get()) { "Cancelled" }
                val conn = openGitHub(NextTextureManifest.fileUrl(plan.manifest.revision, entry))
                val input = try { conn.inputStream } catch (error: Exception) { conn.disconnect(); throw error }
                object : java.io.FilterInputStream(input) {
                    override fun close() { try { super.close() } finally { conn.disconnect(); if (connection === conn) connection = null } }
                }
            }, ::update, cancelled::get, retainBackups)
        } else installer.install(plan, replace, {
            if (source == null) {
                update(NextTextureInstaller.Progress("Downloading full Source ZIP for new installation"))
                val conn = openGitHub("https://codeload.github.com/ncaanext/ncaa-next-27/zip/${plan.manifest.revision}")
                conn.inputStream
            } else {
                update(NextTextureInstaller.Progress("Reading / verifying Source ZIP", 0, plan.manifest.entries.size.toLong()))
                contentResolver.openInputStream(Uri.parse(source)) ?: throw IOException("The selected Source ZIP is no longer readable. Select it again.")
            }
        }, ::update, cancelled::get, retainBackups)
        // The native index is derived data; only exact generated index names are invalidated.
        val cache = NextTextureInstaller.safe(root, "cache")
        var stale = false
        if (cache.isDirectory) cache.listFiles().orEmpty().filter { it.name.matches(Regex("texture-index-v1-[0-9a-f]{16}\\.idx")) }
            .forEach { if (!it.delete()) stale = true }
        NextTextureTasks.state.value = NextTextureTasks.State(busy = true, message =
            "Textures installed: ${result.added} added, ${result.replaced} replaced, ${result.preserved} local files kept.\n" +
            (if (result.replaced > 0) { if (result.backupKept) "Backups retained at ${result.backup.path}/backup." else "Outdated textures replaced. No backups kept." } else "Existing textures were preserved.") + if (stale) "\nRefresh the texture index in emulator settings before playing." else "\nRestart the game to use the new textures.")
    }

    private fun openGitHub(url: String): HttpURLConnection {
        val conn = TextureCatalog.RedirectingHttps.open(url, 20_000, 30_000, "NCAA_NEXT_TEXTURES") {
            requestMethod = "GET"
            setRequestProperty("User-Agent", "NCAA-NEXT-Android/${com.armsx2.BuildConfig.VERSION_NAME}")
            setRequestProperty("Accept-Encoding", "identity")
        } ?: throw IOException("Could not connect to GitHub. Check your connection and retry.")
        connection = conn
        try {
            check(!cancelled.get()) { "Cancelled" }
            check(conn.responseCode == HttpURLConnection.HTTP_OK) { "GitHub returned HTTP ${conn.responseCode}. Retry later; no archive fallback was started." }
            return conn
        } catch (error: Exception) { conn.disconnect(); throw error }
    }

    private fun update(progress: NextTextureInstaller.Progress) {
        val now = android.os.SystemClock.elapsedRealtime()
        val previous = NextTextureTasks.state.value.progress
        if (progress.phase == previous.phase && progress.detail == previous.detail && progress.done < progress.total && now - lastStateUpdate < 100) return
        lastStateUpdate = now
        val cancellable = progress.phase !in setOf("Installing textures", "Recovering interrupted installation", "Finalizing ISO", "Discarding interrupted ISO build") && !cancelled.get()
        NextTextureTasks.state.value = NextTextureTasks.state.value.copy(busy = true, cancellable = cancellable, progress = progress)
        if (now - lastNotification >= 1000) {
            getSystemService(NotificationManager::class.java).notify(2702, notification(progress.phase))
            lastNotification = now
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, com.armsx2.BootSplashActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = NotificationCompat.Builder(this, "next-textures").setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (NextTextureTasks.state.value.kind == "iso") "NCAA NEXT ISO creation" else "NCAA NEXT textures").setContentText(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
        if (NextTextureTasks.state.value.cancellable) {
            val cancel = PendingIntent.getService(this, 1, Intent(this, NextTextureInstallService::class.java).setAction("cancel"), PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(0, "Cancel", cancel)
        }
        return builder.build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelled.set(true); connection?.disconnect()
        NextTextureTasks.state.value = NextTextureTasks.state.value.copy(cancellable = false,
            message = "Android stopped the background task. Reopen the app and recover any interrupted installation.")
        stopSelf() // Android 15+ requires prompt stop; the on-disk journal survives process termination.
    }

    override fun onDestroy() {
        cancelled.set(true); connection?.disconnect(); executor.shutdown()
        super.onDestroy()
    }

    companion object {
        @Volatile private var cachedManifest: NextTextureManifest? = null
        @Synchronized fun loadManifest(context: Context): NextTextureManifest {
            cachedManifest?.let { return it }
            val bytes = context.assets.open("next-textures-v17.1.tsv").use { it.readBytes() }
            require(NextTextureManifest.hex(MessageDigest.getInstance("SHA-256").digest(bytes)) == NextTextureManifest.MANIFEST_SHA256) { "Texture manifest integrity check failed." }
            return NextTextureManifest.read(NextTextureManifest.REVISION, bytes.toString(Charsets.UTF_8).reader()).also { cachedManifest = it }
        }
    }
}
