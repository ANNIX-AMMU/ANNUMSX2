// SettingsAboutView.swift — the app version page
// SPDX-License-Identifier: GPL-3.0+

import SwiftUI

struct SettingsAboutView: View {
    @State private var settings = SettingsStore.shared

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
                Link(destination: URL(string: "https://github.com/ANNIX-AMMU/ANNUMSX2/releases")!) {
                    Label("ANNUMSX2 Updates & Release Notes", systemImage: "arrow.down.circle")
                }
                Text("iOS updates require downloading and signing a new IPA.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .navigationTitle(settings.localized("About"))
    }
}
