package com.yiqiu.subjectivequiz.model

import org.junit.Assert.*
import org.junit.Test

class AppUpdateTest {
    @Test
    fun versionComparisonHandlesStandardAndPrefixFormats() {
        assertTrue(AppVersionComparator.isNewer("2.11.0", "2.10.1"))
        assertTrue(AppVersionComparator.isNewer("v2.11.0", "2.10.1"))
        assertTrue(AppVersionComparator.isNewer("V3.0.0", "v2.99.99"))
        assertTrue(AppVersionComparator.isNewer("2.10.10", "2.10.2"))
        assertTrue(AppVersionComparator.isNewer("2.11.0", "2.11.0-beta.1"))

        assertFalse(AppVersionComparator.isNewer("2.11.0", "2.11.0"))
        assertFalse(AppVersionComparator.isNewer("v2.11.0", "2.11.0"))
        assertFalse(AppVersionComparator.isNewer("2.10.1", "2.11.0"))
        assertFalse(AppVersionComparator.isNewer("2.11.0-rc.1", "2.11.0"))
        assertFalse(AppVersionComparator.isNewer("", "2.11.0"))
        assertFalse(AppVersionComparator.isNewer("invalid", "2.11.0"))
    }

    @Test
    fun githubReleaseParserSelectsArm64ApkAndSkipsDraftOrPrerelease() {
        val json = """
            {
              "tag_name": "v2.11.0",
              "name": "v2.11.0",
              "body": "### 修复与新功能\n- 修复知识点关联保存消失",
              "html_url": "https://github.com/lbcs932077/subjective_quiz/releases/tag/v2.11.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "subjective-quiz-v2.11.0-universal.apk",
                  "browser_download_url": "https://github.com/lbcs932077/subjective_quiz/releases/download/v2.11.0/universal.apk",
                  "size": 25000000
                },
                {
                  "name": "subjective-quiz-v2.11.0-arm64.apk",
                  "browser_download_url": "https://github.com/lbcs932077/subjective_quiz/releases/download/v2.11.0/subjective-quiz-v2.11.0-arm64.apk",
                  "size": 14800000
                }
              ]
            }
        """.trimIndent()
        val info = GitHubReleaseParser.parseLatest(json)
        assertNotNull(info)
        assertEquals("2.11.0", info!!.versionName)
        assertEquals("v2.11.0", info.tagName)
        assertEquals("subjective-quiz-v2.11.0-arm64.apk", info.apkName)
        assertEquals(14800000L, info.apkSizeBytes)
        assertTrue(info.notes.contains("修复知识点关联保存消失"))

        val draftJson = json.replace("\"draft\": false", "\"draft\": true")
        assertNull(GitHubReleaseParser.parseLatest(draftJson))

        val preJson = json.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(GitHubReleaseParser.parseLatest(preJson))
    }

    @Test
    fun updatePreferencesRoundTrip() {
        assertTrue(UpdatePreferences.decode(null).autoCheckEnabled)
        assertTrue(UpdatePreferences.decode("broken").autoCheckEnabled)
        assertFalse(UpdatePreferences.decode(UpdatePreferences(false).toJson().toString()).autoCheckEnabled)
        assertTrue(UpdatePreferences.decode(UpdatePreferences(true).toJson().toString()).autoCheckEnabled)
    }

    @Test
    fun fileSizeFormattingWorks() {
        assertEquals("", GitHubReleaseParser.formatSize(0))
        assertEquals("512 B", GitHubReleaseParser.formatSize(512))
        assertEquals("1.5 KB", GitHubReleaseParser.formatSize(1536))
        assertEquals("14.50 MB", GitHubReleaseParser.formatSize((14.5 * 1024 * 1024).toLong()))
    }
}
