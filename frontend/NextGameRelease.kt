// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import com.armsx2.TextureCatalog
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection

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
        private const val RELEASE_REPO = "ncaanext/ncaa-next-27"
        private const val WEB_LIMIT = 8 * 1024 * 1024
        private val TAG_PATTERN = Regex("/releases/tag/(v17\\.[0-9]+(?:\\.[0-9]+)?)")
        val LEGACY get() = NextGameRelease("v17.1", NextIsoRecipe.DOWNLOAD_URL, NextIsoRecipe.ARCHIVE_BYTES, NextIsoRecipe.ARCHIVE_SHA256)
        /** Verified release metadata used only when GitHub is rate-limited or temporarily offline. */
        private val KNOWN_RELEASES by lazy {
            listOf(
                NextGameRelease("v17.2", "https://github.com/$RELEASE_REPO/releases/download/v17.2/1-NEXT27-V17.2-ISO-INSTALLER.zip", 1348205279L,
                    "73e1fc32250a2dea029c93996b249da0ff57c3ade5b99ab07ebc72b0c33f9d24"),
                NextGameRelease("v17.3", "https://github.com/$RELEASE_REPO/releases/download/v17.3/1-NEXT27-V17.3-ISO-INSTALLER.zip", 1348323507L,
                    "c28e9369509358b6cdc7114ae663c4bfccdd6ab718277db0077383753acbb6f5"),
            )
        }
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
            val conn = TextureCatalog.RedirectingHttps.open("https://api.github.com/repos/$RELEASE_REPO/$path",
                15_000, 15_000, "NCAA_NEXT_RELEASES") {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "NCAA-NEXT-Android")
            } ?: error("Could not connect to GitHub. Retry or select an older release.")
            try {
                check(conn.responseCode == 200) {
                    if (conn.responseCode == HttpURLConnection.HTTP_FORBIDDEN)
                        "GitHub API rate limit reached. The public release page will be used instead."
                    else "GitHub returned HTTP ${conn.responseCode}. Retry later or select an older release."
                }
                return conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                    while (true) { val n = input.read(buffer); if (n < 0) break
                        require(out.size() + n <= limit) { "GitHub metadata is too large." }; out.write(buffer, 0, n) }
                    out.toString("UTF-8")
                }
            } finally { conn.disconnect() }
        }
        /**
         * GitHub's unauthenticated REST API is limited to 60 requests per hour per shared IP.
         * The public release page is not subject to that API quota and exposes the same installer
         * digest. Use it when the API returns 403 so a busy household/network does not lose the
         * latest installer choice.
         */
        private fun webText(url: String): Pair<String, String> {
            val conn = TextureCatalog.RedirectingHttps.open(url, 15_000, 20_000, "NCAA_NEXT_RELEASES") {
                requestMethod = "GET"
                setRequestProperty("Accept", "text/html,application/xhtml+xml")
                setRequestProperty("User-Agent", "NCAA-NEXT-Android")
            } ?: error("Could not connect to the public GitHub release page.")
            try {
                check(conn.responseCode == HttpURLConnection.HTTP_OK) { "GitHub release page returned HTTP ${conn.responseCode}." }
                val body = conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= WEB_LIMIT) { "GitHub release page is too large." }
                        out.write(buffer, 0, n)
                    }
                    out.toString("UTF-8")
                }
                return body to conn.url.toString()
            } finally { conn.disconnect() }
        }

        private fun webRelease(tag: String): NextGameRelease {
            val (html, _) = webText("https://github.com/$RELEASE_REPO/releases/expanded_assets/$tag")
            val escapedTag = Regex.escape(tag)
            val assetMatch = Regex(
                "href=\"/" + Regex.escape(RELEASE_REPO) + "/releases/download/" + escapedTag + "/([^\"]*ISO-INSTALLER\\.zip)\"",
                RegexOption.IGNORE_CASE,
            ).find(html) ?: error("$tag has no supported ISO installer asset.")
            val fileName = assetMatch.groupValues[1]
            val rowStart = html.lastIndexOf("<li", assetMatch.range.first).coerceAtLeast(0)
            val rowEnd = html.indexOf("</li>", assetMatch.range.last).let { if (it < 0) html.length else it }
            val row = html.substring(rowStart, rowEnd)
            val digest = Regex("sha256:([0-9a-f]{64})", RegexOption.IGNORE_CASE).find(row)?.groupValues?.get(1)?.lowercase()
                ?: error("$tag installer digest is unavailable.")
            val url = "https://github.com/$RELEASE_REPO/releases/download/$tag/$fileName"
            val bytes = headSize(url)
            return NextGameRelease(tag, url, bytes, digest)
        }

        private fun headSize(url: String): Long {
            val conn = TextureCatalog.RedirectingHttps.open(url, 15_000, 20_000, "NCAA_NEXT_RELEASES") {
                requestMethod = "HEAD"
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "NCAA-NEXT-Android")
            } ?: error("Could not inspect the installer download.")
            try {
                check(conn.responseCode in 200..299) { "Installer metadata returned HTTP ${conn.responseCode}." }
                val bytes = conn.contentLengthLong
                require(bytes > 0) { "Installer size is unavailable." }
                return bytes
            } finally { conn.disconnect() }
        }

        private fun latestFromWeb(): NextGameRelease {
            val (_, finalUrl) = webText("https://github.com/$RELEASE_REPO/releases/latest")
            val tag = TAG_PATTERN.find(finalUrl)?.groupValues?.get(1)
                ?: error("Could not determine the latest NEXT release tag.")
            return webRelease(tag)
        }

        private fun releaseSortKey(tag: String): Int = tag.removePrefix("v17.").split('.').fold(0) { value, part -> value * 1000 + part.toInt() }

        fun latest() = runCatching { fromGitHub(JSONObject(get("releases/latest"))) }
            .getOrElse { runCatching { latestFromWeb() }.getOrElse { KNOWN_RELEASES.maxBy { releaseSortKey(it.tag) } } }
        fun selected(choice: String): NextGameRelease = if (choice == "latest") latest() else {
            require(choice.matches(Regex("v17\\.[0-9]+(?:\\.[0-9]+)?")))
            if (choice == "v17.1") LEGACY else runCatching {
                fromGitHub(JSONObject(get("releases/tags/$choice")))
            }.getOrElse { runCatching { webRelease(choice) }.getOrElse {
                KNOWN_RELEASES.firstOrNull { it.tag == choice } ?: error("No verified metadata is available for $choice.")
            } }
        }
        fun older(): List<NextGameRelease> {
            return runCatching {
                val json = JSONArray(get("releases?per_page=100"))
                (0 until json.length()).mapNotNull { runCatching { fromGitHub(json.getJSONObject(it)) }.getOrNull() }
                    .plus(LEGACY).distinctBy { it.tag }
            }.getOrElse { (listOf(latest(), LEGACY) + KNOWN_RELEASES).distinctBy { it.tag } }
        }
    }
}
