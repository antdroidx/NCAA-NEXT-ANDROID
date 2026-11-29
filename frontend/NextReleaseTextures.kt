// SPDX-License-Identifier: GPL-3.0-or-later
package com.armsx2.next

import org.json.JSONObject

/** Resolve release tags to immutable commits. Every downloaded file is checked against its Git blob ID. */
object NextReleaseTextures {
    fun load(tag: String, bundled: () -> NextTextureManifest, cancelled: () -> Boolean,
             fetch: (String) -> String = { NextGameRelease.get(it, 32 * 1024 * 1024) }): NextTextureManifest {
        require(tag.matches(Regex("v17\\.[0-9]+(?:\\.[0-9]+)?")))
        if (tag == "v17.1") return bundled() // Explicit offline legacy selection; its inventory ships in the APK.
        val revision = JSONObject(fetch("commits/$tag")).getString("sha")
        require(revision.matches(Regex("[0-9a-f]{40}")))
        if (revision == NextTextureManifest.REVISION) return bundled()
        var requests = 0
        fun tree(sha: String, recursive: Boolean = false): JSONObject {
            NextIso9660.cancel(cancelled)
            require(++requests <= 55) { "Texture inventory needs too many GitHub requests. Retry later." }
            require(sha.matches(Regex("[0-9a-f]{40}")))
            return JSONObject(fetch("git/trees/$sha${if (recursive) "?recursive=1" else ""}"))
        }
        fun rows(json: JSONObject): List<JSONObject> {
            val array = json.getJSONArray("tree")
            return (0 until array.length()).map { array.getJSONObject(it) }
        }
        var sha = revision
        for (part in NextTextureManifest.DESTINATION.split('/')) {
            val level = tree(sha)
            require(!level.optBoolean("truncated")) { "Incomplete GitHub directory listing." }
            sha = rows(level).single { it.getString("path") == part && it.getString("type") == "tree" }.getString("sha")
        }
        val entries = mutableListOf<NextTextureEntry>()
        fun add(row: JSONObject, prefix: String) {
            val path = prefix + row.getString("path")
            if (NextTextureManifest.validPath(path)) {
                require(row.getString("mode") in setOf("100644", "100755")) { "Unsupported texture file type." }
                require(entries.size < 200_000)
                entries += NextTextureEntry(path, row.getLong("size"), row.getString("sha"))
            }
        }
        fun collect(id: String, prefix: String, depth: Int) {
            require(depth <= 16) { "Texture directory nesting exceeds supported depth." }
            val recursive = tree(id, true)
            if (!recursive.optBoolean("truncated")) {
                rows(recursive).filter { it.getString("type") == "blob" }.forEach { add(it, prefix) }
            } else {
                val directory = tree(id)
                require(!directory.optBoolean("truncated")) { "Incomplete GitHub directory listing." }
                for (row in rows(directory)) when (row.getString("type")) {
                    "blob" -> add(row, prefix)
                    "tree" -> {
                        val name = row.getString("path")
                        require(name.isNotEmpty() && '/' !in name && name != "." && name != "..")
                        if (!name.startsWith('.') && !name.equals("user-customs", true)) collect(row.getString("sha"), "$prefix$name/", depth + 1)
                    }
                    else -> error("Unsupported texture repository entry.")
                }
            }
        }
        collect(sha, "", 0)
        return NextTextureManifest(revision, entries.sortedBy { it.path })
    }
}
