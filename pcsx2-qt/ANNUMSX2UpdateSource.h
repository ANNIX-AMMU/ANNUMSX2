// SPDX-License-Identifier: GPL-3.0+
#pragma once

#include <QtCore/QDateTime>
#include <QtCore/QJsonArray>
#include <QtCore/QJsonObject>
#include <QtCore/QRegularExpression>
#include <QtCore/QUrl>
#include <optional>

namespace ANNUMSX2Updates
{
inline constexpr char ReleasesURL[] = "https://api.github.com/repos/ANNIX-AMMU/ANNUMSX2/releases?per_page=100";
inline constexpr char ProjectURL[] = "https://github.com/ANNIX-AMMU/ANNUMSX2/releases";

enum class Platform { Windows, MacOS, LinuxAppImage, LinuxPackage };
struct Offer
{
    QString tag;
    QString notes;
    QString url;
    QDateTime published;
    qint64 size = 0;
    bool installInPlace = false;
};

inline bool IsOwnAsset(const QString& value)
{
    const QUrl url(value);
    return url.isValid() && url.scheme() == QStringLiteral("https") &&
        url.host().compare(QStringLiteral("github.com"), Qt::CaseInsensitive) == 0 &&
        url.userInfo().isEmpty() && url.port() == -1 &&
        url.path().startsWith(QStringLiteral("/ANNIX-AMMU/ANNUMSX2/releases/download/"));
}

inline bool IsNewer(QString remote, QString local)
{
    // A git-describe distance does not turn a post-release checkout into a beta.
    local.remove(QRegularExpression(QStringLiteral("-[0-9]+-g[0-9a-f]+$")));
    const QRegularExpression version(QStringLiteral("^v?([0-9]+(?:\\.[0-9]+)*)(.*)$"), QRegularExpression::CaseInsensitiveOption);
    const auto a = version.match(remote.section('+', 0, 0));
    const auto b = version.match(local.section('+', 0, 0));
    if (!a.hasMatch() || !b.hasMatch()) return false;
    const auto ac = a.captured(1).split('.');
    const auto bc = b.captured(1).split('.');
    for (int i = 0; i < qMax(ac.size(), bc.size()); i++)
    {
        const auto av = i < ac.size() ? ac[i].toULongLong() : 0;
        const auto bv = i < bc.size() ? bc[i].toULongLong() : 0;
        if (av != bv) return av > bv;
    }
    auto suffix = [](QString value) {
        value.remove(QRegularExpression(QStringLiteral("^[-.]+")));
        return value.toLower();
    };
    const QString as = suffix(a.captured(2)), bs = suffix(b.captured(2));
    if (as.isEmpty() != bs.isEmpty()) return as.isEmpty();
    const QRegularExpression token(QStringLiteral("[a-z]+|[0-9]+"));
    auto ai = token.globalMatch(as), bi = token.globalMatch(bs);
    while (ai.hasNext() && bi.hasNext())
    {
        const QString x = ai.next().captured(), y = bi.next().captured();
        bool xn, yn;
        const auto xv = x.toULongLong(&xn), yv = y.toULongLong(&yn);
        const int cmp = xn && yn ? (xv > yv ? 1 : xv < yv ? -1 : 0) : x.compare(y);
        if (cmp) return cmp > 0;
    }
    return ai.hasNext() && !bi.hasNext();
}

inline std::optional<Offer> Find(const QJsonArray& releases, Platform platform, bool arm64,
    bool nightly, const QString& installedVersion, const QDate& buildDay)
{
    std::optional<Offer> newest;
    QDate newestDay;
    for (const auto& value : releases)
    {
        const auto release = value.toObject();
        if (release.value(QStringLiteral("draft")).toBool()) continue;
        const QString tag = release.value(QStringLiteral("tag_name")).toString();
        const bool isNightly = tag.compare(QStringLiteral("nightly"), Qt::CaseInsensitive) == 0 ||
            tag.startsWith(QStringLiteral("nightly-"), Qt::CaseInsensitive) ||
            tag.startsWith(QStringLiteral("annumsx2-nightly-"), Qt::CaseInsensitive);
        if (isNightly != nightly) continue;
        const QDateTime published = QDateTime::fromString(release.value(QStringLiteral("published_at")).toString(), Qt::ISODate);
        if (!published.isValid()) continue;
        QDate day;
        if (nightly)
        {
            const auto dateMatch = QRegularExpression(QStringLiteral("nightly-([0-9]{8})"), QRegularExpression::CaseInsensitiveOption).match(tag);
            day = dateMatch.hasMatch() ? QDate::fromString(dateMatch.captured(1), QStringLiteral("yyyyMMdd")) : published.toUTC().date();
            if (!buildDay.isValid() || !day.isValid() || day <= buildDay) continue;
        }
        else if (!IsNewer(tag, installedVersion)) continue;

        std::optional<Offer> best;
        int bestScore = 0;
        for (const auto& assetValue : release.value(QStringLiteral("assets")).toArray())
        {
            const auto asset = assetValue.toObject();
            const QString state = asset.value(QStringLiteral("state")).toString();
            const qint64 size = asset.value(QStringLiteral("size")).toInteger();
            if ((!state.isEmpty() && state != QStringLiteral("uploaded")) || size <= 0) continue;
            const QString name = asset.value(QStringLiteral("name")).toString().toLower();
            const QString url = asset.value(QStringLiteral("browser_download_url")).toString();
            if (!IsOwnAsset(url) || name.contains(QStringLiteral("symbols")) || name.contains(QStringLiteral("libretro")) || name.contains(QStringLiteral("handheld"))) continue;
            const bool isArm = name.contains(QStringLiteral("arm64")) || name.contains(QStringLiteral("aarch64"));
            const bool isX64 = name.contains(QStringLiteral("x64")) || name.contains(QStringLiteral("x86_64")) || name.contains(QStringLiteral("amd64"));
            const bool universal = name.contains(QStringLiteral("universal"));
            if (!universal && (arm64 ? (!isArm || isX64) : (!isX64 || isArm))) continue;
            int score = 0;
            bool install = false;
            switch (platform)
            {
                case Platform::Windows:
                    if (name.contains(QStringLiteral("windows")) && name.endsWith(QStringLiteral(".zip"))) { score = 1; install = true; }
                    break;
                case Platform::MacOS:
                    if ((name.contains(QStringLiteral("macos")) || name.contains(QStringLiteral("mac-os"))) &&
                        (name.endsWith(QStringLiteral(".tar.xz")) || name.endsWith(QStringLiteral(".tar.gz")))) { score = 1; install = true; }
                    break;
                case Platform::LinuxAppImage:
                    if (name.endsWith(QStringLiteral(".appimage"))) { score = 1; install = true; }
                    break;
                case Platform::LinuxPackage:
                    if (name.contains(QStringLiteral("linux")) && name.endsWith(QStringLiteral(".deb"))) score = 3;
                    else if (name.contains(QStringLiteral("linux")) && name.contains(QStringLiteral("deb")) && name.endsWith(QStringLiteral(".zip"))) score = 2;
                    else if (name.endsWith(QStringLiteral(".appimage"))) score = 1;
                    break;
            }
            if (score > bestScore)
            {
                bestScore = score;
                best = Offer{tag, release.value(QStringLiteral("body")).toString(), url, published,
                    size, install};
            }
        }
        if (!best) continue;
        // GitHub orders releases by creation, which is not necessarily version or publish order.
        const bool replace = !newest || (nightly
            ? (day > newestDay || (day == newestDay && published > newest->published))
            : (IsNewer(tag, newest->tag) ||
                (!IsNewer(newest->tag, tag) && published > newest->published)));
        if (replace)
        {
            newest = best;
            newestDay = day;
        }
    }
    return newest;
}
}
