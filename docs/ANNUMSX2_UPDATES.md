# ANNUMSX2 app updates

Android app updates and release notes use ANNIX-AMMU/ANNUMSX2 exclusively.
There is no fallback to ARMSX2/ARMSX2. The existing Check on launch preference
remains opt-in, and the system installer still asks the user to install updates.
The Play flavor continues to omit the APK downloader/installer.

Publish Android APKs directly as release assets on this fork. A ZIP containing
an APK, an Actions artifact, a DEB or an IPA is not an installable Android update.
The updater searches the most recent 100 releases for a compatible newer APK;
non-Android releases do not hide Android updates. CPU/SDK tier selection remains
in effect. APK download URLs must belong to this fork's release assets.

Stable/beta builds follow numeric version tags (for example v2.6.2 or
v2.6.2beta1); beta suffix numbers compare naturally. Nightly builds follow
nightly-YYYYMMDD, annumsx2-nightly-YYYYMMDD, or the rolling nightly tag using its
UTC publication day. A beta prerelease is not automatically a nightly.

For an in-place update, preserve the installed application's application ID and
signing certificate, and increase versionCode as well as versionName. The current
Android default versionName is 2.6.1; a v0.1.2beta5 release is older and will not be
offered as an update. This patch does not change installed IDs, signing keys,
version numbers, or force a downgrade. It reaches devices after a new app build
containing the patch is installed.

Old ARMSX2 news caches are not reused. About and project links now open the fork.
Independent driver, skin and game-patch providers and upstream license credits
are retained.

## Windows, macOS and Linux

The Qt frontend now reads this fork's GitHub Releases JSON directly. Settings >
Interface retains the startup-check toggle and stable/nightly selection. Skipped
release identities use an ANNUMSX2-specific key, including publication time so
skipping one rolling nightly does not skip every future nightly.

| Platform/build | Matching release asset | Install path |
|---|---|---|
| Windows Qt | Windows + matching architecture + .zip | Existing portable updater, after user confirms |
| macOS Qt | macOS + matching architecture/universal + .tar.xz or .tar.gz | Existing bundle replacement, after user confirms |
| Linux AppImage | Matching architecture + .AppImage | Existing AppImage replacement, after user confirms |
| Linux package/DEB | Linux + matching architecture + .deb, or DEB .zip; AppImage fallback | Open download; install through the package manager |
| iOS/iPadOS | Newer release with .ipa | Download and sign/install |
| Mac Catalyst | Newer release with Catalyst .zip | Download and install through the appropriate signing process |

Asset names must identify the operating system and CPU where applicable (arm64 /
aarch64 or x64 / x86_64 / amd64). Debug symbols, libretro and handheld archives
are never chosen as desktop app replacements. SDL/handheld and libretro builds
remain managed by their package/frontend distribution; they do not have the Qt
app's self-updater. No updater overwrites an installed libretro core.

Nightly checks require a known build day and a newer release day. Stable checks
require numeric versions; unknown development versions do not trigger an
unverifiable downgrade. A compatible package must actually be published on this
fork. The check searches the latest 100 releases without an upstream fallback.

## iOS/iPadOS and Catalyst

About includes Check for ANNUMSX2 Updates, release notes, and a direct matching
package download. Requests run when the user presses Check; failures are shown
and leave the retry button available. ios-vX.Y.Z and vX.Y.Z release tags compare
against the installed bundle version. Nightly builds follow the nightly package
identity and compare against ANNUMSX2BuildDay, configured in UTC by CMake.
Bundle identifiers, deployment targets and signing identities are unchanged.
There is no silent replacement of signed Apple apps.

## Validation

`AppReleaseSourceTest` covers Android release selection (10 JVM tests).
`tests/updater/desktop_release_test.cpp` exercises the actual Qt policy with 25
assertions, including every desktop package path, CPU mismatches, draft and
channel filtering, prereleases and upstream asset rejection.
`tests/updater/ios_release_test.swift` exercises the actual Foundation policy
with 20 assertions, including iOS/Catalyst package separation and rolling
nightlies. The ANNUMSX2 Update Policy Checks workflow compiles/runs the desktop
and Swift fixtures; normal platform builds validate UI integration.

Platform installers and device-level upgrades still require integration testing
with correctly versioned and signed release packages. Publishing this source
change does not update devices that are running an older app build.
