package com.armsx2.next

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NextGameReleaseTest {
    private fun release(name: String = "1-NEXT27-V17.2-ISO-INSTALLER.zip") = JSONObject()
        .put("tag_name", "v17.2").put("draft", false).put("prerelease", false)
        .put("assets", org.json.JSONArray().put(JSONObject().put("name", name).put("size", 1348205279L)
            .put("digest", "sha256:73e1fc32250a2dea029c93996b249da0ff57c3ade5b99ab07ebc72b0c33f9d24")
            .put("browser_download_url", "https://github.com/ncaanext/ncaa-next-27/releases/download/v17.2/$name")))

    @Test fun usesActualAssetNameIncludingRenamedInstaller() {
        for (name in listOf("1-NEXT26-V17.2-ISO-INSTALLER.zip", "1-NEXT27-V17.2-ISO-INSTALLER.zip")) {
            val parsed = NextGameRelease.fromGitHub(release(name))
            assertTrue(parsed.url.endsWith(name)); assertEquals("v17.2", parsed.tag)
            assertEquals(parsed, NextGameRelease.read(parsed.json()))
        }
    }
    @Test fun missingDigestDoesNotSilentlyUseLegacyRecipe() {
        val json = release(); json.getJSONArray("assets").getJSONObject(0).remove("digest")
        assertThrows(IllegalArgumentException::class.java) { NextGameRelease.fromGitHub(json) }
    }
    @Test fun ignoresUnrelatedAssetsAndRejectsAmbiguousInstallers() {
        val json = release()
        json.getJSONArray("assets").put(JSONObject().put("name", "textures.zip"))
        assertEquals("v17.2", NextGameRelease.fromGitHub(json).tag)
        json.getJSONArray("assets").put(json.getJSONArray("assets").getJSONObject(0))
        assertThrows(IllegalArgumentException::class.java) { NextGameRelease.fromGitHub(json) }
    }
    @Test fun rejectsPrereleaseAndOtherRepositories() {
        assertThrows(IllegalArgumentException::class.java) { NextGameRelease.fromGitHub(release().put("prerelease", true)) }
        val json = release()
        json.getJSONArray("assets").getJSONObject(0).put("browser_download_url", "https://github.com/other/repo/releases/download/v17.2/installer.zip")
        assertThrows(IllegalArgumentException::class.java) { NextGameRelease.fromGitHub(json) }
    }
    @Test fun explicitLegacySelectionKeepsOriginalDownloadAndVerification() {
        assertEquals("v17.1", NextGameRelease.LEGACY.tag)
        assertEquals(NextIsoRecipe.DOWNLOAD_URL, NextGameRelease.LEGACY.url)
        assertEquals(NextIsoRecipe.ARCHIVE_SHA256, NextGameRelease.LEGACY.sha256)
    }
}
