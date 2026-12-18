#!/usr/bin/env bash
set -euo pipefail

apk=$1 package=$2 code=$3 name=$4 minsdk=$5
: "${ANDROID_HOME:?ANDROID_HOME must point to the Android SDK}"
[[ -f "$apk" && -s "$apk" && "$code" =~ ^[1-9][0-9]*$ && "$minsdk" =~ ^[0-9]+$ ]]
bt=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
[[ -x "$bt/aapt2" && -x "$bt/apksigner" && -x "$bt/zipalign" ]]

badging=$("$bt/aapt2" dump badging "$apk")
metadata=$(sed -n "s/^package: name='\([^']*\)' versionCode='\([^']*\)' versionName='\([^']*\)'.*$/\1 \2 \3/p" <<< "$badging")
actual_minsdk=$(sed -n "s/^sdkVersion:'\([^']*\)'$/\1/p" <<< "$badging")
if [[ "$metadata" != "$package $code $name" || "$actual_minsdk" != "$minsdk" ]]; then
  printf '::error::Unexpected updater APK metadata; expected %s %s %s with minimum SDK %s.\n' "$package" "$code" "$name" "$minsdk" >&2
  exit 1
fi
"$bt/zipalign" -c -P 16 4 "$apk"
"$bt/apksigner" verify "$apk"
printf 'Verified %s version %s (%s), min SDK %s, alignment and APK signature.\n' "$package" "$name" "$code" "$minsdk"
