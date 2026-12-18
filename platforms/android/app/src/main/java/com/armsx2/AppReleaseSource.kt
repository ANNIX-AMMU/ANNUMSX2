package com.armsx2

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.LocalDate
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
        val prefix = "/$REPOSITORY/releases/download/"
        val path = uri.path ?: return@runCatching false
        val segments = path.removePrefix(prefix).split('/')
        uri.scheme == "https" && uri.host.equals("github.com", ignoreCase = true) &&
            uri.userInfo == null && uri.port == -1 && uri.query == null && uri.fragment == null &&
            path.startsWith(prefix) && segments.size == 2 &&
            segments.all { it.isNotBlank() && it != "." && it != ".." && '\\' !in it && it.none(Char::isISOControl) } &&
            segments.last().endsWith(".apk", ignoreCase = true)
    }.getOrDefault(false)

    data class Offer(val tag: String, val notes: String, val apkUrl: String)

    fun findUpdate(
        releases: JSONArray,
        nightly: Boolean,
        installedVersion: String,
        installedDay: Int,
        apkForDevice: (JSONObject) -> String?,
    ): Offer? {
        val local = if (nightly) null else (parseVersion(installedVersion) ?: return null)
        var best: Offer? = null
        var bestVersion = local
        var bestDay = installedDay
        var bestPublished = Instant.MIN
        for (index in 0 until releases.length()) {
            val release = releases.optJSONObject(index) ?: continue
            if (release.optBoolean("draft", false)) continue
            val tag = release.optString("tag_name").trim()
            val published = runCatching { Instant.parse(release.getString("published_at")) }
                .getOrNull() ?: continue
            if (nightly) {
                val day = nightlyDay(tag, published)
                if (day <= installedDay || day < bestDay || day == bestDay && published <= bestPublished) continue
                val url = apkForDevice(release)?.takeIf(::isOwnAsset) ?: continue
                bestDay = day
                best = Offer(tag, release.optString("body", ""), url)
            } else {
                // Beta/prerelease builds are part of the existing sideload channel. A
                // platform-only/source release still cannot win without a compatible APK.
                val version = parseVersion(tag) ?: continue
                if (local != null && version <= local) continue
                if (bestVersion != null && (version < bestVersion ||
                            version == bestVersion && published <= bestPublished)) continue
                val url = apkForDevice(release)?.takeIf(::isOwnAsset) ?: continue
                bestVersion = version
                best = Offer(tag, release.optString("body", ""), url)
            }
            bestPublished = published
        }
        return best
    }

    private val datedNightly = Regex("^(?:annumsx2-)?nightly-(\\d{8})$", RegexOption.IGNORE_CASE)

    private fun nightlyDay(tag: String, published: Instant): Int {
        val date = datedNightly.matchEntire(tag)?.groupValues?.get(1)
        if (date != null) {
            return runCatching {
                LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE)
                date.toInt()
            }.getOrDefault(0)
        }
        if (!tag.equals("nightly", ignoreCase = true)) return 0
        return runCatching {
            DateTimeFormatter.BASIC_ISO_DATE.format(
                published.atOffset(ZoneOffset.UTC).toLocalDate()
            ).toInt()
        }.getOrDefault(0)
    }

    private val versionPattern = Regex(
        "^(?:annumsx2-release-)?v?(\\d+(?:\\.\\d+)*)(?:[-.]?(alpha|beta|preview|pre|rc)(?:[-.]?(\\d+))?)?$",
        RegexOption.IGNORE_CASE,
    )

    private data class Version(val core: List<Int>, val stage: Int, val stageNumber: Int) : Comparable<Version> {
        override fun compareTo(other: Version): Int {
            for (index in 0 until maxOf(core.size, other.core.size)) {
                val compare = core.getOrElse(index) { 0 }.compareTo(other.core.getOrElse(index) { 0 })
                if (compare != 0) return compare
            }
            val stages = stage.compareTo(other.stage)
            return if (stages != 0) stages else stageNumber.compareTo(other.stageNumber)
        }
    }

    private fun parseVersion(value: String): Version? {
        val match = versionPattern.matchEntire(value.trim().substringBefore('+')) ?: return null
        val core = match.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }
        val stage = when (match.groupValues[2].lowercase()) {
            "alpha" -> 0
            "beta" -> 1
            "preview", "pre" -> 2
            "rc" -> 3
            "" -> 4
            else -> return null
        }
        val number = match.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: return null
        return Version(core, stage, number)
    }

    internal fun isNewer(remoteTag: String, installed: String): Boolean {
        val remote = parseVersion(remoteTag) ?: return false
        val local = parseVersion(installed) ?: return false
        return remote > local
    }

    private val sdkMarker = Regex("(?:^|[-_])sdk(\\d+)(?=[-_.]|$)", RegexOption.IGNORE_CASE)
    private val nonUpdateBuild = Regex("(?:^|[-_.])(debug|unsigned|play)(?=[-_.]|$)", RegexOption.IGNORE_CASE)

    private val supportedSdkTiers = setOf(26, 30, 33, 35)

    internal fun selectApk(release: JSONObject, sdk: Int, cpuSupportsV82: Boolean): String? {
        val assets = release.optJSONArray("assets") ?: return null
        var bestSdk = 0
        var bestHasMarker = false
        var best: String? = null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            val state = asset.optString("state")
            if (state.isNotEmpty() && state != "uploaded") continue
            if (asset.has("size") && asset.optLong("size", 0) <= 0) continue
            if (!name.endsWith(".apk", ignoreCase = true) || nonUpdateBuild.containsMatchIn(name)) continue
            if (!isOwnAsset(url) || URI(url).path.substringAfterLast('/') != name) continue
            val markers = sdkMarker.findAll(name).toList()
            if (markers.size > 1) continue
            val hasMarker = markers.isNotEmpty()
            val minSdk = if (hasMarker) markers.single().groupValues[1].toIntOrNull() ?: continue else 26
            if (minSdk !in supportedSdkTiers || minSdk > sdk || minSdk > 26 && !cpuSupportsV82) continue
            // Prefer an explicitly tiered baseline over an unmarked compatibility fallback.
            if (minSdk > bestSdk || (minSdk == bestSdk && hasMarker && !bestHasMarker)) {
                bestSdk = minSdk
                bestHasMarker = hasMarker
                best = url
            }
        }
        return best
    }
}
