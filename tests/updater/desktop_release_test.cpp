// SPDX-License-Identifier: GPL-3.0+
#include "pcsx2-qt/ANNUMSX2UpdateSource.h"
#include <cassert>
#include <iostream>
using namespace ANNUMSX2Updates;
static QJsonObject Release(QString tag, QString name, bool draft = false, QString url = {})
{
    return QJsonObject{{"tag_name", tag}, {"draft", draft}, {"body", "Patch notes"}, {"published_at", "2026-11-30T11:00:00Z"},
        {"assets", QJsonArray{QJsonObject{{"name", name}, {"size", 1234}, {"browser_download_url", url.isEmpty() ? QStringLiteral("https://github.com/ANNIX-AMMU/ANNUMSX2/releases/download/v3.0/") + name : url}}}}};
}
int main()
{
    const QDate day(2026, 11, 29);
    auto find = [&](QJsonArray feed, Platform platform, bool arm = true, bool nightly = false) {
        return Find(feed, platform, arm, nightly, QStringLiteral("2.6.1"), day);
    };
    assert(IsNewer("v2.7.0", "v2.6.1"));
    assert(IsNewer("v0.1.2beta10", "v0.1.2beta9"));
    assert(!IsNewer("v2.6.1", "v2.6.1-4-gabc123"));
    assert(!IsNewer("v0.1.2beta5", "2.6.1"));
    assert(IsNewer("v2.6.1", "2.6.1beta5"));
    assert(!IsOwnAsset("https://github.com/ARMSX2/ARMSX2/releases/download/v/a.zip"));
    assert(!IsOwnAsset("https://github.com.evil.test/ANNIX-AMMU/ANNUMSX2/releases/download/v/a.zip"));
    assert(find({Release("v3.0", "ANNUMSX2-Windows-arm64.zip")}, Platform::Windows)->installInPlace);
    assert(!find({Release("v3.0", "ANNUMSX2-Windows-x64.zip")}, Platform::Windows));
    assert(find({Release("v3.0", "ANNUMSX2-Windows-x64.zip")}, Platform::Windows, false));
    assert(find({Release("v3.0", "ANNUMSX2-macOS-arm64.tar.xz")}, Platform::MacOS)->installInPlace);
    assert(find({Release("v3.0", "ANNUMSX2-macOS-universal.tar.gz")}, Platform::MacOS));
    assert(find({Release("v3.0", "ANNUMSX2-Linux-arm64.AppImage")}, Platform::LinuxAppImage)->installInPlace);
    assert(!find({Release("v3.0", "ANNUMSX2-Linux-arm64.deb")}, Platform::LinuxAppImage));
    assert(!find({Release("v3.0", "ANNUMSX2-Linux-arm64.deb")}, Platform::LinuxPackage)->installInPlace);
    assert(find({Release("v3.0", "ANNUMSX2-linux-arm64-deb.zip")}, Platform::LinuxPackage));
    assert(!find({Release("v3.0", "ANNUMSX2-Windows-arm64.zip", true)}, Platform::Windows));
    assert(!find({Release("nightly-20261130", "ANNUMSX2-Windows-arm64.zip")}, Platform::Windows));
    assert(find({Release("nightly-20261130", "ANNUMSX2-Windows-arm64.zip")}, Platform::Windows, true, true));
    assert(!find({Release("nightly-20261128", "ANNUMSX2-Windows-arm64.zip")}, Platform::Windows, true, true));
    assert(!find({Release("v3.0", "ANNUMSX2-Windows-arm64.zip")}, Platform::Windows, true, true));
    assert(!find({Release("v3.0", "ANNUMSX2-Windows-arm64-symbols.zip")}, Platform::Windows));
    assert(!find({Release("v3.0", "ANNUMSX2-Windows-arm64.zip", false, "https://github.com/ARMSX2/ARMSX2/releases/download/v/a.zip")}, Platform::Windows));
    assert(find({Release("Deb_release1", "linux-arm64.deb"), Release("v3.0", "ANNUMSX2-Windows-arm64.zip")}, Platform::Windows));
    assert(!find({}, Platform::Windows));
    constexpr auto name = "ANNUMSX2-Windows-arm64.zip";
    assert(find({Release("v3.0", name), Release("v3.10", name), Release("v3.2", name)}, Platform::Windows)->tag == "v3.10");
    assert(find({Release("v4.0", "ANNUMSX2-Windows-x64.zip"), Release("v3.0", name)}, Platform::Windows)->tag == "v3.0");
    auto unpublished = Release("v4.0", name);
    unpublished["published_at"] = QJsonValue::Null;
    assert(find({unpublished, Release("v3.0", name)}, Platform::Windows)->tag == "v3.0");
    auto incomplete = Release("v4.0", name);
    auto asset = incomplete["assets"].toArray().first().toObject();
    asset["state"] = "new";
    incomplete["assets"] = QJsonArray{asset};
    assert(find({incomplete, Release("v3.0", name)}, Platform::Windows)->tag == "v3.0");
    assert(find({Release("nightly-20261130", name), Release("nightly-20261201", name)}, Platform::Windows, true, true)->tag == "nightly-20261201");
    std::cout << "PASS desktop update policy assertions\n";
}
