package com.curveguard.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersion: String,
    val tagName: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val releaseNotes: String
)

/**
 * Checks GitHub Releases for newer RetainX APK builds without spamming the API.
 */
class AppUpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var checkedThisSession = false

    @Volatile
    private var cachedUpdate: AppUpdateInfo? = null

    suspend fun checkForUpdate(
        currentVersion: String,
        forceRefresh: Boolean = false
    ): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        if (!forceRefresh && checkedThisSession) {
            return@withContext Result.success(cachedUpdate)
        }
        runCatching {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "RetainX-Android")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("GitHub API HTTP ${response.code}")
                }
                val parsed = parseLatestReleaseJson(body, currentVersion)
                checkedThisSession = true
                cachedUpdate = parsed
                parsed
            }
        }
    }

    internal fun parseLatestReleaseJson(
        rawJson: String,
        currentVersion: String
    ): AppUpdateInfo? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return null
        val tagName = root["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        if (tagName.isEmpty() || !isNewerVersion(currentVersion, tagName)) {
            return null
        }
        val cleanLatest = normalizeVersion(tagName)
        val releaseUrl = root["html_url"]?.jsonPrimitive?.content?.trim().orEmpty()
            .ifBlank { DEFAULT_RELEASES_PAGE }
        val notes = root["body"]?.jsonPrimitive?.content?.trim().orEmpty()
        val apkUrl = root["assets"]?.jsonArray
            ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            ?.firstOrNull { asset ->
                asset["name"]?.jsonPrimitive?.content?.endsWith(".apk", ignoreCase = true) == true
            }
            ?.get("browser_download_url")
            ?.jsonPrimitive
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return AppUpdateInfo(
            latestVersion = cleanLatest,
            tagName = tagName,
            releaseUrl = releaseUrl,
            apkDownloadUrl = apkUrl,
            releaseNotes = notes
        )
    }

    internal fun isNewerVersion(
        currentVersion: String,
        latestTagOrVersion: String
    ): Boolean {
        val curParts = parseVersionParts(currentVersion) ?: return false
        val latParts = parseVersionParts(latestTagOrVersion) ?: return false
        val maxLen = maxOf(curParts.size, latParts.size)
        for (i in 0 until maxLen) {
            val c = curParts.getOrElse(i) { 0 }
            val l = latParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    private fun normalizeVersion(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
            .trim()
    }

    private fun parseVersionParts(raw: String): List<Int>? {
        val normalized = normalizeVersion(raw)
        if (normalized.isEmpty()) return null
        val segments = normalized.split(".")
        if (segments.isEmpty()) return null
        val parsed = segments.map { seg -> seg.toIntOrNull() ?: return null }
        return parsed
    }

    companion object {
        const val REPO_SLUG = "vaidippatel64-rgb/RetainX"
        const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$REPO_SLUG/releases/latest"
        const val DEFAULT_RELEASES_PAGE = "https://github.com/$REPO_SLUG/releases/latest"
    }
}
