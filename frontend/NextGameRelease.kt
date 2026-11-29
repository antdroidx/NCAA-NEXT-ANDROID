// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import com.armsx2.TextureCatalog
import org.json.JSONArray
import org.json.JSONObject

/** The selected release is snapshotted into each ISO request; latest never moves mid-build. */
data class NextGameRelease(val tag: String, val url: String, val bytes: Long, val sha256: String) {
    init {
        require(tag.matches(Regex("v17\\.[0-9]+(?:\\.[0-9]+)?"))) { "Unsupported NEXT game series: $tag" }
        val uri = java.net.URI(url)
        require(uri.scheme == "https" && uri.host == "github.com" && uri.rawQuery == null && uri.rawFragment == null &&
            uri.path.startsWith("/ncaanext/ncaa-next-27/releases/download/$tag/") &&
            uri.path.substringAfterLast('/').matches(Regex("[A-Za-z0-9._-]+\\.zip"))) { "Invalid official installer URL." }
        require(bytes in 1..(2L * 1024 * 1024 * 1024) && sha256.matches(Regex("[0-9a-f]{64}"))) { "Installer verification metadata unavailable." }
    }
    fun json(): String = JSONObject().put("tag", tag).put("url", url).put("bytes", bytes).put("sha256", sha256).toString()

    companion object {
        val LEGACY get() = NextGameRelease("v17.1", NextIsoRecipe.DOWNLOAD_URL, NextIsoRecipe.ARCHIVE_BYTES, NextIsoRecipe.ARCHIVE_SHA256)
        fun read(value: String): NextGameRelease = JSONObject(value).let {
            NextGameRelease(it.getString("tag"), it.getString("url"), it.getLong("bytes"), it.getString("sha256"))
        }
        fun fromGitHub(json: JSONObject): NextGameRelease {
            require(!json.optBoolean("draft") && !json.optBoolean("prerelease")) { "Choose a stable published release." }
            val tag = json.getString("tag_name")
            val assets = json.getJSONArray("assets")
            val installers = (0 until assets.length()).map { assets.getJSONObject(it) }.filter {
                it.getString("name").matches(Regex("(?i).*ISO-INSTALLER\\.zip"))
            }
            require(installers.size == 1) { "$tag has no single supported ISO installer asset." }
            val asset = installers.single()
            val digest = asset.optString("digest").removePrefix("sha256:")
            return NextGameRelease(tag, asset.getString("browser_download_url"), asset.getLong("size"),
                if (digest.isEmpty() && tag == "v17.1" && asset.getLong("size") == NextIsoRecipe.ARCHIVE_BYTES) LEGACY.sha256 else digest)
        }
        fun get(path: String, limit: Int = 4 * 1024 * 1024): String {
            val conn = TextureCatalog.RedirectingHttps.open("https://api.github.com/repos/ncaanext/ncaa-next-27/$path",
                15_000, 15_000, "NCAA_NEXT_RELEASES") {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "NCAA-NEXT-Android")
            } ?: error("Could not connect to GitHub. Retry or select an older release.")
            try {
                check(conn.responseCode == 200) { "GitHub returned HTTP ${conn.responseCode}. Retry later or select an older release." }
                return conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                    while (true) { val n = input.read(buffer); if (n < 0) break
                        require(out.size() + n <= limit) { "GitHub metadata is too large." }; out.write(buffer, 0, n) }
                    out.toString("UTF-8")
                }
            } finally { conn.disconnect() }
        }
        fun latest() = fromGitHub(JSONObject(get("releases/latest")))
        fun selected(choice: String): NextGameRelease = if (choice == "latest") latest() else {
            require(choice.matches(Regex("v17\\.[0-9]+(?:\\.[0-9]+)?")))
            if (choice == "v17.1") LEGACY else fromGitHub(JSONObject(get("releases/tags/$choice")))
        }
        fun older(): List<NextGameRelease> {
            val json = JSONArray(get("releases?per_page=100"))
            return (0 until json.length()).mapNotNull { runCatching { fromGitHub(json.getJSONObject(it)) }.getOrNull() }
                .plus(LEGACY).distinctBy { it.tag }
        }
    }
}
