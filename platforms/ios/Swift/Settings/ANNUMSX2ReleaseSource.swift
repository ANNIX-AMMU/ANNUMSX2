// SPDX-License-Identifier: GPL-3.0+
import Foundation

enum ANNUMSX2ReleaseSource {
    static let releasesURL = URL(string: "https://api.github.com/repos/ANNIX-AMMU/ANNUMSX2/releases?per_page=100")!
    static let pageURL = URL(string: "https://github.com/ANNIX-AMMU/ANNUMSX2/releases")!

    struct Asset: Decodable, Sendable {
        let name: String
        let browser_download_url: String
        let state: String?
        let size: Int64?
    }
    struct Release: Decodable, Sendable {
        let tag_name: String
        let draft: Bool
        let body: String?
        let published_at: String?
        let assets: [Asset]
    }
    struct Offer: Sendable {
        let version: String
        let notes: String
        let url: URL
    }

    static func isOwnAsset(_ value: String) -> Bool {
        guard let url = URLComponents(string: value) else { return false }
        return url.scheme == "https" && url.host?.lowercased() == "github.com" &&
            url.user == nil && url.password == nil && url.port == nil &&
            url.percentEncodedPath.hasPrefix("/ANNIX-AMMU/ANNUMSX2/releases/download/")
    }

    static func isNewer(_ remote: String, than local: String) -> Bool {
        func parts(_ value: String) -> ([Int], String)? {
            let text = value.components(separatedBy: "+")[0]
                .replacingOccurrences(of: "^ios-", with: "", options: [.regularExpression, .caseInsensitive])
                .replacingOccurrences(of: "^v", with: "", options: [.regularExpression, .caseInsensitive])
            guard let range = text.range(of: "^[0-9]+(?:\\.[0-9]+)*", options: .regularExpression) else { return nil }
            let core = text[range].split(separator: ".").compactMap { Int($0) }
            let suffix = String(text[range.upperBound...]).trimmingCharacters(in: CharacterSet(charactersIn: "-.")).lowercased()
            return (core, suffix)
        }
        guard let (a, suffixA) = parts(remote), let (b, suffixB) = parts(local) else { return false }
        for index in 0..<max(a.count, b.count) {
            let x = index < a.count ? a[index] : 0
            let y = index < b.count ? b[index] : 0
            if x != y { return x > y }
        }
        if suffixA.isEmpty != suffixB.isEmpty { return suffixA.isEmpty }
        return suffixA.compare(suffixB, options: .numeric) == .orderedDescending
    }

    static func find(in data: Data, version: String, nightly: Bool, installedDay: Int, catalyst: Bool = false) throws -> Offer? {
        let releases = try JSONDecoder().decode([Release].self, from: data)
        let dateParser = ISO8601DateFormatter()
        var newest: (offer: Offer, day: Int, published: Date)?
        for release in releases where !release.draft {
            guard let publishedAt = release.published_at, let published = dateParser.date(from: publishedAt) else { continue }
            var day = 0
            let tag = release.tag_name.lowercased()
            let nightlyTag = tag == "nightly" || tag.hasPrefix("nightly-") || tag.hasPrefix("annumsx2-nightly-")
            guard nightlyTag == nightly else { continue }
            if nightly {
                if let range = tag.range(of: "(?<=nightly-)[0-9]{8}", options: .regularExpression) {
                    day = Int(tag[range]) ?? 0
                } else {
                    day = Int(publishedAt.prefix(10).replacingOccurrences(of: "-", with: "")) ?? 0
                }
                guard installedDay > 0, day > installedDay else { continue }
            } else if !isNewer(release.tag_name, than: version) { continue }
            for asset in release.assets {
                guard (asset.state ?? "uploaded") == "uploaded", (asset.size ?? 1) > 0 else { continue }
                let name = asset.name.lowercased()
                let matches = catalyst ? (name.contains("catalyst") && name.hasSuffix(".zip")) : name.hasSuffix(".ipa")
                guard matches, isOwnAsset(asset.browser_download_url), let url = URL(string: asset.browser_download_url) else { continue }
                let offer = Offer(version: release.tag_name, notes: release.body ?? "", url: url)
                if let current = newest {
                    let wins = nightly
                        ? (day > current.day || (day == current.day && published > current.published))
                        : (isNewer(offer.version, than: current.offer.version) ||
                            (!isNewer(current.offer.version, than: offer.version) && published > current.published))
                    if wins { newest = (offer, day, published) }
                } else {
                    newest = (offer, day, published)
                }
                break
            }
        }
        return newest?.offer
    }
}
