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

iOS About includes an ANNUMSX2 releases/notes link. iOS updates still require a
new IPA and compatible signing; there is no silent in-place iOS updater.
The desktop automatic updater remains disabled; its upstream-specific JSON
protocol has not been repurposed as a GitHub release client by this change.
