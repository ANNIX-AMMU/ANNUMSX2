package com.armsx2

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** App releases belong to this fork. Driver, patch and skin sources are independent. */
object AppReleaseSource {
    const val REPOSITORY = "ANNIX-AMMU/ANNUMSX2"
    const val PROJECT_URL = "https://github.com/$REPOSITORY"
    const val RELEASES_URL = "https://api.github.com/repos/$REPOSITORY/releases?per_page=100"
    const val USER_AGENT = "ANNUMSX2-Updater"

    // Validate the release asset URL before downloading; never accept an upstream APK.
    fun isOwnAsset(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme == "https" && uri.host.equals("github.com", ignoreCase = true) &&
            uri.userInfo == null && uri.port == -1 &&
            uri.rawPath.startsWith("/$REPOSITORY/releases/download/")
    }.getOrDefault(false)

    data class Offer(val tag: String, val notes: String, val apkUrl: String)

    fun findUpdate(
        releases: JSONArray,
        nightly: Boolean,
        installedVersion: String,
        installedDay: Int,
        apkForDevice: (JSONObject) -> String?,
    ): Offer? {
        for (index in 0 until releases.length()) {
            val release = releases.optJSONObject(index) ?: continue
            if (release.optBoolean("draft", false)) continue
            val tag = release.optString("tag_name")
            val nightlyTag = tag.equals("nightly", ignoreCase = true) ||
                tag.startsWith("nightly-", ignoreCase = true) ||
                tag.startsWith("annumsx2-nightly-", ignoreCase = true)
            if (nightly != nightlyTag) continue
            // Beta releases can be marked prerelease; only the nightly tag selects nightly.
            val newer = if (nightly) nightlyDay(tag, release) > installedDay
                else isNewer(tag, installedVersion)
            if (!newer) continue
            val url = apkForDevice(release) ?: continue
            if (!isOwnAsset(url)) continue
            return Offer(tag, release.optString("body", ""), url)
        }
        return null
    }

    private fun nightlyDay(tag: String, release: JSONObject): Int {
        Regex("nightly-(\\d{8})", RegexOption.IGNORE_CASE).find(tag)
            ?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        if (!tag.equals("nightly", ignoreCase = true)) return 0
        return runCatching {
            DateTimeFormatter.BASIC_ISO_DATE.format(
                Instant.parse(release.getString("published_at")).atOffset(ZoneOffset.UTC).toLocalDate()
            ).toInt()
        }.getOrDefault(0)
    }

    // Numeric cores first, then natural prerelease tokens (beta10 > beta9; final > beta).
    internal fun isNewer(remoteTag: String, installed: String): Boolean {
        val pattern = Regex("^v?(\\d+(?:\\.\\d+)*)(.*)$", RegexOption.IGNORE_CASE)
        fun version(value: String): Pair<List<Int>, String>? {
            val match = pattern.matchEntire(value.trim().substringBefore('+')) ?: return null
            val core = match.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }
            return core to match.groupValues[2].trimStart('-', '.').lowercase()
        }
        val (remote, remoteSuffix) = version(remoteTag) ?: return false
        val (local, localSuffix) = version(installed) ?: return false
        for (k in 0 until maxOf(remote.size, local.size)) {
            val a = remote.getOrElse(k) { 0 }; val b = local.getOrElse(k) { 0 }
            if (a != b) return a > b
        }
        if (remoteSuffix.isEmpty() != localSuffix.isEmpty()) return remoteSuffix.isEmpty()
        val tokens = Regex("[a-z]+|[0-9]+")
        val a = tokens.findAll(remoteSuffix).map { it.value }.toList()
        val b = tokens.findAll(localSuffix).map { it.value }.toList()
        for (k in 0 until minOf(a.size, b.size)) {
            val x = a[k].toIntOrNull(); val y = b[k].toIntOrNull()
            val comparison = if (x != null && y != null) x.compareTo(y) else a[k].compareTo(b[k])
            if (comparison != 0) return comparison > 0
        }
        return a.size > b.size
    }
}
