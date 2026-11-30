#!/usr/bin/env bash
set -euo pipefail

APP_PATH="${1:-}"
OUT_PATH="${2:-ANNUMSX2-ios.deb}"

if [ -z "$APP_PATH" ] || [ ! -d "$APP_PATH" ]; then
  echo "usage: $0 /path/to/ARMSX2iOS.app [output.deb]" >&2
  exit 2
fi
if ! command -v dpkg-deb >/dev/null 2>&1; then
  echo "error: dpkg-deb is required" >&2
  exit 1
fi

INFO="$APP_PATH/Info.plist"
if [ ! -f "$INFO" ]; then
  echo "error: Info.plist missing from app bundle" >&2
  exit 1
fi

PLISTBUDDY=/usr/libexec/PlistBuddy
BUNDLE_ID="$($PLISTBUDDY -c 'Print :CFBundleIdentifier' "$INFO")"
VERSION="$($PLISTBUDDY -c 'Print :CFBundleShortVersionString' "$INFO")"
BUILD="$($PLISTBUDDY -c 'Print :CFBundleVersion' "$INFO")"
PACKAGE_ID="${ANNUMSX2_DEB_PACKAGE:-com.annumsx2.ios}"
DISPLAY_NAME="${ANNUMSX2_DEB_NAME:-ANNUMSX2}"
ARCH="${ANNUMSX2_DEB_ARCH:-iphoneos-arm64}"
MIN_IOS="${ANNUMSX2_DEB_MIN_IOS:-17.4}"

STAGE="$(mktemp -d)"
trap 'rm -rf "$STAGE"' EXIT

mkdir -p "$STAGE/DEBIAN" "$STAGE/Applications"
cp -R "$APP_PATH" "$STAGE/Applications/ANNUMSX2.app"

cat > "$STAGE/DEBIAN/control" <<EOF
Package: $PACKAGE_ID
Name: $DISPLAY_NAME
Version: $VERSION-$BUILD
Architecture: $ARCH
Description: ANNUMSX2 ARM64 PS2 emulator for iOS/iPadOS.
Maintainer: ANNUMSX2
Section: Applications
Priority: optional
Depends: firmware (>= $MIN_IOS)
EOF

# Debian metadata must be readable and maintainer scripts, if added later, executable.
chmod 0755 "$STAGE/DEBIAN"
chmod 0644 "$STAGE/DEBIAN/control"

dpkg-deb --root-owner-group --build "$STAGE" "$OUT_PATH"
dpkg-deb --info "$OUT_PATH"
echo "Built $OUT_PATH from bundle $BUNDLE_ID"
