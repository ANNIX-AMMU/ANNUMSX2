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
    @Test fun emptyFeedHasNoOffer() { assertNull(offer()) }
}
