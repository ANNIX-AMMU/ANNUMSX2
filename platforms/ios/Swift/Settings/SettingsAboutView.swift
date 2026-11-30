// SettingsAboutView.swift — the app version page
// SPDX-License-Identifier: GPL-3.0+

import SwiftUI

struct SettingsAboutView: View {
    @State private var settings = SettingsStore.shared
    @State private var updateOffer: ANNUMSX2ReleaseSource.Offer?
    @State private var updateStatus = ""
    @State private var checkingUpdate = false

    var body: some View {
        Form {
            Section(settings.localized("App")) {
                HStack {
                    Text(settings.localized("Version"))
                    Spacer()
                    Text(SettingsStaticInfo.buildVersion)
                        .foregroundStyle(.secondary)
                        .font(.caption)
                }
            }
            Section("ANNUMSX2") {
                Button {
                    Task { await checkForUpdates() }
                } label: {
                    Label(checkingUpdate ? "Checking…" : "Check for ANNUMSX2 Updates", systemImage: "arrow.clockwise")
                }
                .disabled(checkingUpdate)
                if !updateStatus.isEmpty {
                    Text(updateStatus).foregroundStyle(.secondary)
                }
                if let offer = updateOffer {
                    Link("Download \(offer.version)", destination: offer.url)
                    if !offer.notes.isEmpty { Text(offer.notes).font(.caption) }
                }
                Link("All ANNUMSX2 Releases", destination: ANNUMSX2ReleaseSource.pageURL)
                Text("Updates require downloading and signing the package for your device.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .navigationTitle(settings.localized("About"))
    }

    @MainActor
    private func checkForUpdates() async {
        checkingUpdate = true
        updateOffer = nil
        updateStatus = ""
        defer { checkingUpdate = false }
        do {
            var request = URLRequest(url: ANNUMSX2ReleaseSource.releasesURL)
            request.timeoutInterval = 20
            request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
            request.setValue("ANNUMSX2-Updater", forHTTPHeaderField: "User-Agent")
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
                updateStatus = "Could not fetch ANNUMSX2 releases. Try again later."
                return
            }
            let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
            let nightly = (Bundle.main.bundleIdentifier ?? "").hasSuffix(".nightly")
            let buildDay = Int(Bundle.main.object(forInfoDictionaryKey: "ANNUMSX2BuildDay") as? String ?? "") ?? 0
#if targetEnvironment(macCatalyst)
            let catalyst = true
#else
            let catalyst = false
#endif
            updateOffer = try ANNUMSX2ReleaseSource.find(in: data, version: version, nightly: nightly, installedDay: buildDay, catalyst: catalyst)
            updateStatus = updateOffer == nil ? "No newer compatible ANNUMSX2 release is published." : "ANNUMSX2 update available."
        } catch {
            updateStatus = "Update check failed. Check your connection and try again."
        }
    }

}
