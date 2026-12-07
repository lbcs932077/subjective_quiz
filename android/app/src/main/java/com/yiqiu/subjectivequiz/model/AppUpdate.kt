package com.yiqiu.subjectivequiz.model

import org.json.JSONObject

data class UpdatePreferences(
    val autoCheckEnabled: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().put("autoCheckEnabled", autoCheckEnabled)

    companion object {
        fun decode(raw: String?): UpdatePreferences = runCatching {
            if (raw.isNullOrBlank()) return@runCatching UpdatePreferences()
            val obj = JSONObject(raw)
            UpdatePreferences(autoCheckEnabled = obj.optBoolean("autoCheckEnabled", true))
        }.getOrDefault(UpdatePreferences())
    }
}

data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

object AppVersionComparator {
    private data class ParsedVersion(val numbers: List<Int>, val preRelease: String?)

    private fun parse(raw: String): ParsedVersion? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isBlank()) return null
        val dashIndex = cleaned.indexOf('-')
        val core = if (dashIndex >= 0) cleaned.substring(0, dashIndex) else cleaned
        val pre = if (dashIndex >= 0) cleaned.substring(dashIndex + 1).ifBlank { null } else null
        val parts = core.split('.')
        if (parts.isEmpty() || parts.any { it.isBlank() || it.toIntOrNull() == null }) return null
        return ParsedVersion(parts.map { it.toInt() }, pre)
    }

    fun normalize(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

    /** Returns true iff [remoteVersion] is strictly newer than [currentVersion]. */
    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parse(remoteVersion) ?: return false
        val current = parse(currentVersion) ?: return false
        val maxLen = maxOf(remote.numbers.size, current.numbers.size)
        for (i in 0 until maxLen) {
            val r = remote.numbers.getOrElse(i) { 0 }
            val c = current.numbers.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return when {
            remote.preRelease == null && current.preRelease != null -> true
            remote.preRelease != null && current.preRelease == null -> false
            remote.preRelease != null && current.preRelease != null -> remote.preRelease > current.preRelease
            else -> false
        }
    }
}

object GitHubReleaseParser {
    fun parseLatest(rawJson: String): ReleaseInfo? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) return null
        val tagName = root.optString("tag_name").trim()
        val versionName = AppVersionComparator.normalize(tagName)
        if (versionName.isBlank()) return null
        val title = root.optString("name").trim().ifBlank { tagName }
        val notes = root.optString("body").trim()
        val htmlUrl = root.optString("html_url").trim()
        val assets = root.optJSONArray("assets")
        var chosenName: String? = null
        var chosenUrl: String? = null
        var chosenSize = 0L
        if (assets != null) {
            val apkCandidates = mutableListOf<Triple<String, String, Long>>()
            for (i in 0 until assets.length()) {
                val item = assets.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                val url = item.optString("browser_download_url").trim()
                val size = item.optLong("size", 0L).coerceAtLeast(0L)
                if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                    apkCandidates += Triple(name, url, size)
                }
            }
            val best = apkCandidates.firstOrNull { it.first.contains("arm64", ignoreCase = true) }
                ?: apkCandidates.firstOrNull()
            if (best != null) {
                chosenName = best.first
                chosenUrl = best.second
                chosenSize = best.third
            }
        }
        return ReleaseInfo(
            versionName = versionName,
            tagName = tagName,
            title = title,
            notes = notes,
            apkName = chosenName,
            apkDownloadUrl = chosenUrl,
            apkSizeBytes = chosenSize,
            htmlUrl = htmlUrl
        )
    }

    fun formatSize(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
    }
}
