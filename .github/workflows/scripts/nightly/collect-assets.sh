#!/usr/bin/env bash
set -euo pipefail

DATE=$1
SHA=$2
[[ "$DATE" =~ ^[0-9]{8}$ && "$SHA" =~ ^[0-9a-f]{7,40}$ ]]
mkdir out
matches_file=$(mktemp)
trap 'rm -f -- "$matches_file"' EXIT
STEM="ANNUMSX2-nightly-${DATE}-${SHA}"

# grab <artifact-dir glob> <filename glob> <platform suffix>
grab() {
  local src
  local -a matches
  find dl -type f -path "$1" -name "$2" -print0 > "$matches_file"
  mapfile -d '' -t matches < "$matches_file"
  if (( ${#matches[@]} > 1 )); then
    echo "Multiple matching files for $3" >&2
    return 1
  fi
  src=${matches[0]:-}
  if [ -z "$src" ]; then
    echo "  MISSING  ${STEM}-$3   (no $2 under $1)"
    return 0
  fi
  cp "$src" "out/${STEM}-$3"
  echo "  ok       ${STEM}-$3   <-  $src"
}

grab 'dl/*-macos-*/*'  '*.tar.xz'   'macOS-arm64.tar.xz'
grab 'dl/*-linux-arm64-appimage-*/*' '*.AppImage' 'Linux-arm64.AppImage'
grab 'dl/*-libretro-*/*' '*.tar.zst' 'Linux-arm64-libretro-core.tar.zst'
grab 'dl/*-sdl-*/*'    '*.tar.zst'  'Linux-arm64-SDL-handheld.tar.zst'
grab 'dl/*-android-*/*' '*.apk'     'Android-arm64.apk'
grab 'dl/*-ios-*/*'    '*.ipa'      'iOS-arm64.ipa'

# Windows ships a bin/ tree rather than a single file, so zip the artifact.
find dl -mindepth 1 -maxdepth 1 -type d -name 'armsx2-windows-arm64-sha*' -print0 > "$matches_file"
mapfile -d '' -t windows_dirs < "$matches_file"
if (( ${#windows_dirs[@]} != 1 )); then
  echo "Expected one Windows artifact directory" >&2
  exit 1
fi
wdir=${windows_dirs[0]}
out_dir=$PWD/out
(cd "$wdir" && zip -qr "$out_dir/${STEM}-Windows-arm64.zip" .)
[[ -s "out/${STEM}-Linux-arm64.AppImage" && -s "out/${STEM}-Windows-arm64.zip" ]]

echo "Release assets:"; ls -la out
