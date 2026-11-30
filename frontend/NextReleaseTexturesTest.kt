package com.armsx2.next

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NextReleaseTexturesTest {
    private val revision = "1".repeat(40)
    private val subtree = "2".repeat(40)
    private val blob = "3".repeat(40)
    private fun tree(vararg rows: JSONObject, truncated: Boolean = false) = JSONObject()
        .put("truncated", truncated).put("tree", JSONArray(rows.toList())).toString()
    private fun dir(path: String) = JSONObject().put("path", path).put("type", "tree").put("sha", subtree)
    private fun image(path: String) = JSONObject().put("path", path).put("type", "blob").put("mode", "100644").put("sha", blob).put("size", 8)
    private fun resolve(recursive: String, extra: Map<String, String> = emptyMap()): NextTextureManifest {
        var directories = 0
        return NextReleaseTextures.load("v17.2", { error("Must not use bundled inventory for a changed revision") }, { false }) { path ->
            when {
                path == "commits/v17.2" -> JSONObject().put("sha", revision).toString()
                path.endsWith("?recursive=1") -> extra[path] ?: recursive
                directories < 3 -> tree(dir(listOf("textures", "SLUS-21214", "replacements")[directories++]))
                else -> extra.getValue(path)
            }
        }
    }
    @Test fun resolvesReleaseCommitAndFiltersProtectedPaths() {
        val manifest = resolve(tree(image("team/A.png"), image("user-customs/B.png"), image(".hidden/C.png"), image("notes.txt")))
        assertEquals(revision, manifest.revision)
        assertEquals(listOf(NextTextureEntry("team/A.png", 8, blob)), manifest.entries)
    }
    @Test fun truncatedRecursiveListingWalksCompleteSubtrees() {
        val child = "4".repeat(40)
        val manifest = resolve(tree(image("partial.png"), truncated = true), mapOf(
            "git/trees/$subtree" to tree(dir("team").put("sha", child)),
            "git/trees/$child?recursive=1" to tree(image("A.png"))))
        assertEquals(listOf("team/A.png"), manifest.entries.map { it.path })
    }
    @Test fun unchangedReleaseReusesVerifiedBundledManifest() {
        val bundled = NextTextureManifest(NextTextureManifest.REVISION, listOf(NextTextureEntry("A.png", 8, blob)))
        assertSame(bundled, NextReleaseTextures.load("v17.2", { bundled }, { false }) { path ->
            assertEquals("commits/v17.2", path); JSONObject().put("sha", NextTextureManifest.REVISION).toString()
        })
    }
}
