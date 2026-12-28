package com.curveguard.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    private val checker = AppUpdateChecker()

    @Test
    fun isNewerVersion_handlesSemverAndPrefixesProperly() {
        assertTrue(checker.isNewerVersion("1.1.0", "v1.2.0"))
        assertTrue(checker.isNewerVersion("1.2.0", "1.10.0"))
        assertTrue(checker.isNewerVersion("1.1.0", "V1.1.1-beta"))
        assertFalse(checker.isNewerVersion("1.2.0", "v1.2.0"))
        assertFalse(checker.isNewerVersion("1.2.0", "1.1.9"))
        assertFalse(checker.isNewerVersion("1.2.0", "invalid-tag"))
    }

    @Test
    fun parseLatestReleaseJson_returnsUpdateWithApkAssetWhenNewer() {
        val raw = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/vaidippatel64-rgb/RetainX/releases/tag/v1.2.0",
              "body": "Exam Readiness, Flashcards, and Update Checker",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt"
                },
                {
                  "name": "RetainX-v1.2.0-shareable.apk",
                  "browser_download_url": "https://github.com/vaidippatel64-rgb/RetainX/releases/download/v1.2.0/RetainX-v1.2.0-shareable.apk"
                }
              ]
            }
        """.trimIndent()

        val info = checker.parseLatestReleaseJson(raw, currentVersion = "1.1.0")
        assertNotNull(info)
        assertEquals("1.2.0", info!!.latestVersion)
        assertEquals("v1.2.0", info.tagName)
        assertEquals(
            "https://github.com/vaidippatel64-rgb/RetainX/releases/download/v1.2.0/RetainX-v1.2.0-shareable.apk",
            info.apkDownloadUrl
        )
    }

    @Test
    fun parseLatestReleaseJson_returnsNullWhenSameOrOlder() {
        val raw = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/vaidippatel64-rgb/RetainX/releases/tag/v1.2.0",
              "body": "Current release",
              "assets": []
            }
        """.trimIndent()

        assertNull(checker.parseLatestReleaseJson(raw, currentVersion = "1.2.0"))
        assertNull(checker.parseLatestReleaseJson(raw, currentVersion = "1.3.0"))
    }
}
