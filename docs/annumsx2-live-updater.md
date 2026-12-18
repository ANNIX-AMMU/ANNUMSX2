# ANNUMSX2 live updater release checklist

- The release must be **published**, not only built by GitHub Actions or saved as a draft.
- Use the appropriate channel. A stable Android install checks stable releases; an Android nightly checks nightlies. The Play flavor does not sideload GitHub APKs.
- For a stable Android upgrade, publish a higher version and versionCode, using the existing package ID and a compatible signing identity. Keep the legacy SDK 26 APK and the separately named SDK 30, 33, and 35 variants when shipping those variants.
- Desktop and iOS/Catalyst need assets for their own platform and package type. An Android-only release will not update those builds. A downloadable IPA is not proof of signing or installability. The desktop updater does not install DEB packages in place.
- Stage assets on a draft before publication, especially for immutable releases. After publication, check that the fork's public releases feed contains the intended tag, channel, and assets.
- Test from a previously installed build: use the manual update check and then the opt-in startup check, verify the selected asset, accept the OS installer where applicable, relaunch, and confirm the installed version and existing user data. Test at least one legacy Android at the lowest supported SDK and one newer tier on compatible hardware. Repeat a check from the new version; it must not offer itself.
- If a published immutable release has a wrong package or build, use a new higher version rather than trying to replace the existing asset. Do not weaken platform signature or downgrade checks.

Passing policy tests or Build All is not by itself a signed upgrade test. A release and a compatible installed build are required for that final gate.
