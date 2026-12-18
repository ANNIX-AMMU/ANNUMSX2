// SPDX-License-Identifier: GPL-3.0+
import Foundation

@main
struct ReleasePolicyTests {
    static func main() throws {
        let own = "https://github.com/ANNIX-AMMU/ANNUMSX2/releases/download/ios-v2.7.0/ANNUMSX2.ipa"
        func feed(_ tag: String, url: String = "https://github.com/ANNIX-AMMU/ANNUMSX2/releases/download/ios-v2.7.0/ANNUMSX2.ipa", name: String = "ANNUMSX2.ipa", draft: Bool = false) throws -> Data {
            try JSONSerialization.data(withJSONObject: [["tag_name": tag, "draft": draft, "body": "Notes", "published_at": "2026-11-30T11:00:00Z", "assets": [["name": name, "browser_download_url": url]]]])
        }
        func find(_ data: Data, nightly: Bool = false, day: Int = 20261129, catalyst: Bool = false) throws -> ANNUMSX2ReleaseSource.Offer? {
            try ANNUMSX2ReleaseSource.find(in: data, version: "2.6.1", nightly: nightly, installedDay: day, catalyst: catalyst)
        }
        precondition(ANNUMSX2ReleaseSource.isOwnAsset(own))
        precondition(!ANNUMSX2ReleaseSource.isOwnAsset("https://github.com/ARMSX2/ARMSX2/releases/download/v/a.ipa"))
        precondition(!ANNUMSX2ReleaseSource.isOwnAsset("https://github.com.evil.test/ANNIX-AMMU/ANNUMSX2/releases/download/v/a.ipa"))
        precondition(ANNUMSX2ReleaseSource.isNewer("ios-v2.7.0", than: "2.6.1"))
        precondition(ANNUMSX2ReleaseSource.isNewer("ios-v2.6.2beta10", than: "2.6.2beta9"))
        precondition(!ANNUMSX2ReleaseSource.isNewer("ios-v0.1.2beta5", than: "2.6.1"))
        precondition(!ANNUMSX2ReleaseSource.isNewer("ios-v2.6.1beta5", than: "2.6.1"))
        let stable = try find(feed("ios-v2.7.0")); precondition(stable != nil)
        let older = try find(feed("ios-v2.6.0")); precondition(older == nil)
        let draft = try find(feed("ios-v2.7.0", draft: true)); precondition(draft == nil)
        let wrongOS = try find(feed("v2.7.0", name: "ANNUMSX2.apk")); precondition(wrongOS == nil)
        let upstream = try find(feed("ios-v2.7.0", url: "https://github.com/ARMSX2/ARMSX2/releases/download/v/a.ipa")); precondition(upstream == nil)
        let nightlyOnStable = try find(feed("nightly-20261130")); precondition(nightlyOnStable == nil)
        let stableOnNightly = try find(feed("ios-v2.7.0"), nightly: true); precondition(stableOnNightly == nil)
        let nightly = try find(feed("nightly-20261130"), nightly: true); precondition(nightly != nil)
        let rolling = try find(feed("nightly"), nightly: true); precondition(rolling != nil)
        let sameDay = try find(feed("nightly-20261130"), nightly: true, day: 20261130); precondition(sameDay == nil)
        let unknownDay = try find(feed("nightly"), nightly: true, day: 0); precondition(unknownDay == nil)
        let catalyst = try find(feed("v2.7.0", name: "ANNUMSX2-catalyst.zip"), catalyst: true); precondition(catalyst != nil)
        let iosOnCatalyst = try find(feed("ios-v2.7.0"), catalyst: true); precondition(iosOnCatalyst == nil)
        func combine(_ feeds: [Data]) throws -> Data {
            let entries = try feeds.flatMap { try JSONSerialization.jsonObject(with: $0) as? [[String: Any]] ?? [] }
            return try JSONSerialization.data(withJSONObject: entries)
        }
        let mixed = try combine([feed("ios-v2.7.0"), feed("ios-v3.0.0"), feed("ios-v2.9.0")])
        let newest = try find(mixed); precondition(newest?.version == "ios-v3.0.0")
        let nightlies = try combine([feed("nightly-20261130"), feed("nightly-20261202"), feed("nightly-20261201")])
        let newestNightly = try find(nightlies, nightly: true); precondition(newestNightly?.version == "nightly-20261202")
        print("PASS iOS/Catalyst update policy assertions")
    }
}
