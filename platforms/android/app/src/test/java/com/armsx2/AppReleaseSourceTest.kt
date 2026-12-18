package com.armsx2

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppReleaseSourceTest {
    private val ownApk = "${AppReleaseSource.PROJECT_URL}/releases/download/v2.7.0/ANNUMSX2-sdk26.apk"
    private fun release(tag: String, apk: String? = ownApk, draft: Boolean = false, pre: Boolean = false) =
        JSONObject().put("tag_name", tag).put("draft", draft).put("prerelease", pre)
            .put("published_at", "2026-11-30T11:00:00Z").apply { if (apk != null) put("apk", apk) }
    private fun offer(vararg releases: JSONObject, nightly: Boolean = false, version: String = "2.6.1", day: Int = 20261129) =
        AppReleaseSource.findUpdate(JSONArray(releases.toList()), nightly, version, day) { it.optString("apk").ifEmpty { null } }

    @Test fun onlyForkAssetUrlsAreAccepted() {
        assertTrue(AppReleaseSource.isOwnAsset(ownApk))
        for (url in listOf(
            "https://github.com/ARMSX2/ARMSX2/releases/download/v2.7.0/a.apk",
            "https://github.com.evil.test/ANNIX-AMMU/ANNUMSX2/releases/download/v/a.apk",
            "http://github.com/ANNIX-AMMU/ANNUMSX2/releases/download/v/a.apk",
            "https://user@github.com/ANNIX-AMMU/ANNUMSX2/releases/download/v/a.apk",
            "https://github.com:443/ANNIX-AMMU/ANNUMSX2/releases/download/v/a.apk",
        )) assertFalse(url, AppReleaseSource.isOwnAsset(url))
    }
    @Test fun nonAndroidReleaseDoesNotHideAndroidUpdate() {
        assertEquals("v2.7.0", offer(release("Deb_release1", null), release("ios-v3.0", null), release("v2.7.0"))?.tag)
    }
    @Test fun newerReleaseWithoutApkDoesNotHideOlderCompatibleRelease() {
        assertEquals("v2.7.0", offer(release("v2.9.0", null), release("v2.7.0"))?.tag)
    }
    @Test fun draftsAndUpstreamAssetsAreSkipped() {
        assertNull(offer(release("v2.7.0", draft = true)))
        assertNull(offer(release("v2.7.0", "https://github.com/ARMSX2/ARMSX2/releases/download/v/a.apk")))
    }
    @Test fun stableNeverOffersNightly() {
        assertNull(offer(release("nightly-20261130", pre = true)))
        assertNull(offer(release("nightly", pre = true)))
    }
    @Test fun nightlyNeverOffersStableOrBeta() {
        assertNull(offer(release("v9.0"), release("v9.1beta1", pre = true), nightly = true))
    }
    @Test fun datedAndRollingNightliesUseBuildDay() {
        assertNotNull(offer(release("nightly-20261130", pre = true), nightly = true))
        assertNotNull(offer(release("nightly", pre = true), nightly = true))
        assertNull(offer(release("nightly", pre = true), nightly = true, day = 20261130))
        assertNull(offer(release("nightly-20261128", pre = true), nightly = true))
    }
    @Test fun betaTagsCompareNaturallyWithoutDowngrades() {
        assertTrue(AppReleaseSource.isNewer("v0.1.2beta10", "0.1.2beta9"))
        assertTrue(AppReleaseSource.isNewer("v0.1.2", "0.1.2beta10"))
        assertFalse(AppReleaseSource.isNewer("v0.1.2beta5", "2.6.1"))
        assertFalse(AppReleaseSource.isNewer("v2.6.1beta5", "2.6.1"))
        assertFalse(AppReleaseSource.isNewer("v2.6.1", "2.6.1"))
        assertFalse(AppReleaseSource.isNewer("Deb_release1", "2.6.1"))
    }
    @Test fun betaPrereleaseIsAvailableOnlyToAnOlderVersion() {
        assertNotNull(offer(release("v0.1.2beta5", pre = true), version = "0.1.2beta4"))
        assertNull(offer(release("v0.1.2beta5", pre = true), version = "2.6.1"))
    }
    @Test fun newestCompatibleVersionWinsRegardlessOfFeedOrder() {
        val old = release("v2.7.0")
        val newest = release("ANNUMSX2-Release-2.10.0")
        val noApk = release("v3.0.0", null)
        assertEquals("ANNUMSX2-Release-2.10.0", offer(old, noApk, newest)?.tag)
        assertEquals("ANNUMSX2-Release-2.10.0", offer(newest, old, noApk)?.tag)
    }

    @Test fun nightlyUsesHighestValidDateNotFeedOrder() {
        val old = release("nightly-20261130", pre = true)
        val newest = release("annumsx2-nightly-20261201", pre = true)
        val impossible = release("nightly-20261299", pre = true)
        val badSuffix = release("nightly-20261230-test", pre = true)
        assertEquals("annumsx2-nightly-20261201", offer(old, impossible, badSuffix, newest, nightly = true)?.tag)
    }

    @Test fun unpublishedOrMalformedPublicationCannotWin() {
        val nullDate = release("v3.0.0").put("published_at", JSONObject.NULL)
        val missing = release("v3.1.0").apply { remove("published_at") }
        val malformed = release("nightly-20261224").put("published_at", "bad-date")
        assertEquals("v2.7.0", offer(nullDate, missing, release("v2.7.0"))?.tag)
        assertNull(offer(malformed, nightly = true))
    }

    @Test fun exactVersionPatternsPreserveLegacyVersions() {
        assertTrue(AppReleaseSource.isNewer("v2.6.2", "2.6.1.1"))
        assertTrue(AppReleaseSource.isNewer("v2.6.2", "2.6.1+abc123"))
        assertTrue(AppReleaseSource.isNewer("2.6.2-rc1", "2.6.2beta10"))
        assertFalse(AppReleaseSource.isNewer("2.6.2-beta1", "2.6.2"))
        assertFalse(AppReleaseSource.isNewer("v99-gibberish", "2.6.1"))
    }

    private fun asset(name: String, state: String = "uploaded", size: Long = 1024) =
        JSONObject().put("name", name).put("state", state).put("size", size)
            .put("browser_download_url", "${AppReleaseSource.PROJECT_URL}/releases/download/v2.7.0/$name")

    @Test fun deviceUsesHighestExactSupportedTier() {
        val source = JSONObject().put("assets", JSONArray()
            .put("malformed").put(asset("ARMSX2-2.7.0.apk"))
            .put(asset("ANNUMSX2-a15-sdk350.apk")).put(asset("ANNUMSX2-sdk26.apk"))
            .put(asset("ANNUMSX2-sdk30.apk")).put(asset("ANNUMSX2-sdk35.apk"))
            .put(asset("ANNUMSX2-sdk33.apk")))
        assertTrue(AppReleaseSource.selectApk(source, 36, false)!!.endsWith("-sdk26.apk"))
        assertTrue(AppReleaseSource.selectApk(source, 34, true)!!.endsWith("-sdk33.apk"))
        assertTrue(AppReleaseSource.selectApk(source, 35, true)!!.endsWith("-sdk35.apk"))
        assertNull(AppReleaseSource.selectApk(source, 25, true))
    }

    @Test fun badOrNonInstallableAssetsDoNotHideLegacyApk() {
        val bad = asset("ANNUMSX2-sdk35.apk").put("browser_download_url", ownApk)
        val source = JSONObject().put("assets", JSONArray()
            .put(asset("ANNUMSX2-sdk35-debug.apk")).put(asset("ANNUMSX2-sdk35-unsigned.apk"))
            .put(asset("ANNUMSX2-sdk35-play.apk")).put(asset("not-ready-sdk35.apk", "new"))
            .put(asset("empty-sdk35.apk", size = 0)).put(bad)
            .put(asset("ARMSX2-2.7.0.apk")))
        assertTrue(AppReleaseSource.selectApk(source, 36, true)!!.endsWith("ARMSX2-2.7.0.apk"))
    }

    @Test fun emptyFeedHasNoOffer() { assertNull(offer()) }
}
