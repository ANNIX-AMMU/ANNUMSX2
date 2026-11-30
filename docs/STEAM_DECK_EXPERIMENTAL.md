# ANNUMSX2 Experimental Test — Steam Deck AppImage

Native Linux x86-64 build targeting Steam Deck LCD and OLED. This is an
experimental community build, not a Valve Deck Verified claim. It includes the
experimental VIF mask-address and graphics-clear fixes described in
EXPERIMENTAL_CORE_TEST.md. No game BIOS or copyrighted game files are included.

The pipeline uses an Ubuntu 22.04 baseline, x86-64 packaging tools, multi-ISA
runtime CPU dispatch, and the AMSX2 icon. It checks x86-64 ELF headers, glibc
requirements no newer than 2.35 in bundled binaries/libraries, executable startup
and SHA-256. Steam Deck hardware/gameplay compatibility remains unverified.

## Install

1. In Steam Deck Desktop Mode, download the AppImage and SHA256SUMS from this
   fork's Experimental Test prerelease. Keep it in a writable folder such as
   /home/deck/Applications.
2. Open Konsole in the download folder and run:
   `sha256sum -c SHA256SUMS`
   `chmod +x ANNUMSX2-Experimental-Test-SteamDeck-x86_64-*.AppImage`
3. Launch the AppImage and configure your own legally obtained BIOS and games.
4. In Steam Desktop, add the AppImage as a non-Steam game. Set launch options to
   `-bigpicture -fullscreen` for the controller-oriented fullscreen interface.
5. Return to Gaming Mode and launch that shortcut. Use Steam's standard Gamepad
   layout initially. This is a native Linux executable; do not force Proton.

If FUSE is unavailable, try launching with
`APPIMAGE_EXTRACT_AND_RUN=1 ./ANNUMSX2-Experimental-Test-SteamDeck-x86_64-<commit>.AppImage`.
Experimental core packages use manual prerelease downloads. They are not offered
through the normal stable/nightly updater. App IDs, save paths and signing
settings are unchanged. Back up ordinary memory cards/configuration for testing.

A downloadable build is only published after compilation, packaging and smoke
tests succeed. A running workflow does not mean that a finished AppImage exists.
