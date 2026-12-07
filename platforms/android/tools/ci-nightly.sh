#!/usr/bin/env bash
# ============================================================================
# ci-nightly.sh — GitHub Actions PGO nightly APK.
# ----------------------------------------------------------------------------
# The CI-portable (Linux, no macOS assumptions) version of
# tools/build-release-apk.sh: one gradle build with PGO=optimize so the nightly
# matches release performance, then rotation signing. The one core reads the
# host page size when it loads, so the APK runs on 4K and 16K page kernels.
#
# Runs from platforms/android (the gradle root); the nightly workflow sets
# working-directory accordingly.
#
# Env:
#   VC, VN                versionCode / versionName            (required)
#   FLAVOR                Github (sideload) | Play (default Github)
#   APK_ID                applicationId (default com.armsx2.nightly). Nightlies use their own id
#                         so they install ALONGSIDE the stable com.armsx2 app instead of replacing
#                         it; the two therefore never share a signing requirement or an updater.
#   APP_LABEL             android:label override (default @string/app_name_nightly)
#   PROF                  merged .profdata  (default pgo/armsx2.profdata; if the
#                         file is absent the build falls back to PGO=none rather
#                         than failing, so a missing profile never breaks CI)
#   OUT                   output apk path
#   ROTATION_*           existing nightly signing keystores, lineage, alias and passwords
# ============================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"   # platforms/android
GRADLE="$ROOT_DIR/gradlew"

VC="${VC:?set VC=<versionCode>}"
VN="${VN:?set VN=<versionName>}"
FLAVOR="${FLAVOR:-Github}"                                    # Github | Play
flavor_lc="$(printf '%s' "$FLAVOR" | tr '[:upper:]' '[:lower:]')"
APK_ID="${APK_ID:-com.armsx2.nightly}"                        # separate package -> side-by-side install
APP_LABEL="${APP_LABEL:-@string/app_name_nightly}"
PROF="${PROF:-$ROOT_DIR/pgo/armsx2.profdata}"
OUT="${OUT:-$ROOT_DIR/app/build/outputs/apk/nightly/ARMSX2-nightly-${VN}-vc${VC}.apk}"

if ! [[ -n "${ROTATION_DEBUG_KS:-}"   && -f "${ROTATION_DEBUG_KS:-/nope}"   \
   && -n "${ROTATION_RELEASE_KS:-}" && -f "${ROTATION_RELEASE_KS:-/nope}" \
   && -n "${ROTATION_LINEAGE:-}"    && -f "${ROTATION_LINEAGE:-/nope}"    \
   && -n "${ROTATION_RELEASE_KEY_ALIAS:-}" && -n "${ROTATION_RELEASE_KS_PASS:-}" ]]; then
	printf '%s\n' 'FATAL: Nightly signing credentials are missing.' >&2
	printf '%s\n' 'Configure the existing NIGHTLY_* keystores, lineage, alias and password in GitHub Actions.' >&2
	exit 1
fi

# --- resolve Android SDK build-tools (Linux CI exports ANDROID_HOME/SDK_ROOT) ---
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[[ -n "$SDK" && -d "$SDK" ]] || { echo "FATAL: ANDROID_HOME/ANDROID_SDK_ROOT not set" >&2; exit 1; }
BT="$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
ZIPALIGN="$BT/zipalign"; APKSIGNER="$BT/apksigner"; AAPT="$BT/aapt2"
# aapt2 is required (not optional): the VERIFY step uses it to assert the APK really carries
# $APK_ID, and a missing tool must fail the build rather than silently skip that check.
for t in "$ZIPALIGN" "$APKSIGNER" "$AAPT"; do
	[[ -x "$t" ]] || { echo "FATAL: missing build-tool $t" >&2; exit 1; }
done

if ! "$APKSIGNER" lineage --in "$ROTATION_LINEAGE" --print-certs >/dev/null 2>&1; then
	echo "FATAL: NIGHTLY_LINEAGE_B64 does not contain a readable signing lineage." >&2
	exit 1
fi

# --- PGO: optimize when the profile exists, else fall back so CI never fails ---
if [[ -f "$PROF" ]]; then
	PGO_ARGS=(-Parmsx2.pgo=optimize -Parmsx2.pgoProfile="$PROF")
	echo "PGO: optimize using $PROF ($(( $(wc -c < "$PROF") / 1024 / 1024 )) MB)"
else
	PGO_ARGS=(-Parmsx2.pgo=none)
	echo "WARNING: PGO profile not found at $PROF — building PGO=none (slower core)." >&2
fi

WORK="$ROOT_DIR/app/build/nightly"; rm -rf "$WORK"
mkdir -p "$WORK" "$(dirname "$OUT")"
BUILT="$ROOT_DIR/app/build/outputs/apk/${flavor_lc}/release/app-${flavor_lc}-release.apk"
CORE="lib/arm64-v8a/libemucore.so"

fsize() { stat -c%s "$1" 2>/dev/null || stat -f%z "$1"; }   # Linux || macOS

echo "=== flavor=$FLAVOR, id=$APK_ID ==="
rm -f "$BUILT"
"$GRADLE" -p "$ROOT_DIR" ":app:assemble${FLAVOR}Release" \
	"${PGO_ARGS[@]}" \
	-Parmsx2.versionCode="$VC" \
	-Parmsx2.versionName="$VN" \
	-Parmsx2.applicationId="$APK_ID" \
	-Parmsx2.channel=nightly \
	-Parmsx2.appLabel="$APP_LABEL" \
	--stacktrace
[[ -f "$BUILT" ]] || { echo "FATAL: gradle produced no APK ($BUILT)" >&2; exit 1; }
unzip -p "$BUILT" "$CORE" > "$WORK/libemucore.so" \
	|| { echo "FATAL: $CORE missing from $BUILT" >&2; exit 1; }
sz="$(fsize "$WORK/libemucore.so")"
echo "  libemucore.so = $(( sz / 1024 / 1024 )) MB"
[[ "$sz" -gt 10000000 ]] || { echo "FATAL: libemucore.so too small ($sz bytes)" >&2; exit 1; }

# --- drop gradle's signature; the lineage signing below replaces it ---
UNS="$WORK/unsigned.apk"; ALN="$WORK/aligned.apk"
cp -f "$BUILT" "$UNS"
zip -qd "$UNS" "META-INF/*" >/dev/null 2>&1 || true
"$ZIPALIGN" -f -P 16 4 "$UNS" "$ALN"

# Sign with the existing nightly lineage so installed nightlies can update in place.
rm -f "$OUT"
echo "Signing with the release rotation lineage (debug<=API32 -> release>=API33)."
export ROTATION_DEBUG_PASS="${ROTATION_DEBUG_PASS:-android}"
export ROTATION_RELEASE_KEY_PASS="${ROTATION_RELEASE_KEY_PASS:-$ROTATION_RELEASE_KS_PASS}"
if ! "$APKSIGNER" sign \
	--ks "$ROTATION_DEBUG_KS" --ks-key-alias "${ROTATION_DEBUG_ALIAS:-androiddebugkey}" \
	--ks-pass env:ROTATION_DEBUG_PASS --key-pass env:ROTATION_DEBUG_PASS \
	--next-signer \
	--ks "$ROTATION_RELEASE_KS" --ks-key-alias "$ROTATION_RELEASE_KEY_ALIAS" \
	--ks-pass env:ROTATION_RELEASE_KS_PASS --key-pass env:ROTATION_RELEASE_KEY_PASS \
	--lineage "$ROTATION_LINEAGE" \
	--in "$ALN" --out "$OUT" >/dev/null 2>&1; then
	echo "FATAL: Nightly APK signing failed. Check that the existing signers match the lineage." >&2
	exit 1
fi

echo; echo "================= VERIFY ================="
echo "-- core present --"
unzip -l "$OUT" "$CORE" || { echo "FATAL: core missing" >&2; exit 1; }
echo "-- 16k alignment --"; "$ZIPALIGN" -c -P 16 4 "$OUT" && echo "  align OK"
echo "-- signature --"; "$APKSIGNER" verify "$OUT" && echo "  sig OK"
# The whole point of APK_ID is a side-by-side install; if the -P property ever fails to reach AGP
# the APK silently comes out as com.armsx2 again and would update over the stable app instead.
# Fail closed rather than publish that. (aapt2 is required at the top of the script, so this
# cannot be skipped by a missing tool.)
badging="$("$AAPT" dump badging "$OUT" 2>/dev/null)"
echo "$badging" | grep -E "package: name|versionCode|versionName" | head -2
echo "$badging" | grep -q "package: name='${APK_ID}'" \
	|| { echo "FATAL: APK package is not ${APK_ID} — applicationId property did not take" >&2; exit 1; }
echo; echo "OUTPUT: $OUT"
echo "NIGHTLY-DONE"
