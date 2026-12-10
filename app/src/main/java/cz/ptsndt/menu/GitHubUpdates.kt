package cz.ptsndt.menu

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val REPOSITORY = "carbik007/PTS-Menu"
private const val APK_NAME = "app-release.apk"
private val stableVersion = Regex("[0-9]+\\.[0-9]+\\.[0-9]+")

internal data class GitHubRelease(val version: String, val downloadUrl: String)

internal suspend fun checkForUpdate(installedVersion: String, skippedVersion: String?): GitHubRelease? =
    withContext(Dispatchers.IO) {
        try {
            val connection = URL("https://api.github.com/repos/$REPOSITORY/releases/latest")
                .openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
                val release = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
                parseUpdate(release, installedVersion, skippedVersion)
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        }
    }

internal fun parseUpdate(
    release: JSONObject,
    installedVersion: String,
    skippedVersion: String?
): GitHubRelease? {
    if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
    val tag = release.optString("tag_name")
    val version = tag.removePrefix("v")
    if (version == skippedVersion || !isNewerVersion(version, installedVersion)) return null

    val downloadUrl = "https://github.com/$REPOSITORY/releases/download/$tag/$APK_NAME"
    val assets = release.optJSONArray("assets") ?: return null
    for (index in 0 until assets.length()) {
        val asset = assets.optJSONObject(index) ?: continue
        if (asset.optString("name") == APK_NAME &&
            asset.optString("state") == "uploaded" &&
            asset.optString("browser_download_url") == downloadUrl
        ) {
            return GitHubRelease(version, downloadUrl)
        }
    }
    return null
}

private fun isNewerVersion(candidate: String, installed: String): Boolean {
    if (!stableVersion.matches(candidate) || !stableVersion.matches(installed)) return false
    val candidateParts = candidate.split('.')
    val installedParts = installed.split('.')
    for (index in candidateParts.indices) {
        val candidatePart = candidateParts[index].toIntOrNull() ?: return false
        val installedPart = installedParts[index].toIntOrNull() ?: return false
        if (candidatePart != installedPart) return candidatePart > installedPart
    }
    return false
}
