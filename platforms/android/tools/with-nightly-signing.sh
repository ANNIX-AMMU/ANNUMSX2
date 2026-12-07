#!/usr/bin/env bash
set -euo pipefail
umask 077

fail() {
  printf 'Nightly signing validation failed for %s: %s\n' "$1" "$2" >&2
  exit 1
}

signing_dir=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/nightly-signing.XXXXXXXX")
trap 'rm -rf -- "$signing_dir"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

decode() {
  local variable=$1 secret=$2 output=$3
  [[ -n "${!variable:-}" ]] || fail "$secret" 'secret is missing'
  # Support wrapped and CRLF base64 while rejecting punctuation and other junk.
  if ! printf '%s' "${!variable}" | tr -d ' \t\r\n' | base64 --decode > "$output" 2>/dev/null ||
     [[ ! -s "$output" ]]; then
    fail "$secret" 'expected nonempty standard base64 of the original binary file'
  fi
}

export ROTATION_DEBUG_KS="$signing_dir/debug.jks"
export ROTATION_RELEASE_KS="$signing_dir/release.jks"
export ROTATION_LINEAGE="$signing_dir/lineage.bin"
decode ROTATION_DEBUG_KS_B64 NIGHTLY_DEBUG_KS_B64 "$ROTATION_DEBUG_KS"
decode ROTATION_RELEASE_KS_B64 NIGHTLY_RELEASE_KS_B64 "$ROTATION_RELEASE_KS"
decode ROTATION_LINEAGE_B64 NIGHTLY_LINEAGE_B64 "$ROTATION_LINEAGE"
unset ROTATION_DEBUG_KS_B64 ROTATION_RELEASE_KS_B64 ROTATION_LINEAGE_B64

[[ -n "${ROTATION_RELEASE_KS_PASS:-}" ]] || fail NIGHTLY_RELEASE_KS_PASS 'secret is missing'
[[ -n "${ROTATION_RELEASE_KEY_ALIAS:-}" ]] || fail NIGHTLY_RELEASE_KEY_ALIAS 'secret is missing'
export ROTATION_DEBUG_PASS="${ROTATION_DEBUG_PASS:-android}"
export ROTATION_RELEASE_KEY_PASS="${ROTATION_RELEASE_KEY_PASS:-$ROTATION_RELEASE_KS_PASS}"

# A certificate request requires the private key and validates its password.
# Discard the request and suppress keytool diagnostics, which can include the alias.
keytool -certreq -keystore "$ROTATION_DEBUG_KS" -alias "${ROTATION_DEBUG_ALIAS:-androiddebugkey}" \
  -storepass:env ROTATION_DEBUG_PASS -keypass:env ROTATION_DEBUG_PASS < /dev/null > /dev/null 2>&1 ||
  fail NIGHTLY_DEBUG_KS_B64 'existing debug private key could not be opened'
keytool -certreq -keystore "$ROTATION_RELEASE_KS" -alias "$ROTATION_RELEASE_KEY_ALIAS" \
  -storepass:env ROTATION_RELEASE_KS_PASS -keypass:env ROTATION_RELEASE_KEY_PASS < /dev/null > /dev/null 2>&1 ||
  fail NIGHTLY_RELEASE_KS_B64 'check the existing release keystore, alias and passwords'

"$@"
