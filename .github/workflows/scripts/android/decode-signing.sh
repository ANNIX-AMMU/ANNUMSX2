#!/usr/bin/env bash
set -euo pipefail
umask 077

decode() {
    local secret="$1" encoded="$2" destination="$RUNNER_TEMP/$3"
    if ! printf '%s' "$encoded" | tr -d '[:space:]' | base64 --decode > "$destination" ||
        [ ! -s "$destination" ]; then
        rm -f "$destination"
        echo "::error::$secret must contain the base64-encoded signing file"
        exit 1
    fi
}

: "${ROTATION_RELEASE_KS_PASS:?Set NIGHTLY_RELEASE_KS_PASS in GitHub Actions}"
: "${ROTATION_RELEASE_KEY_ALIAS:?Set NIGHTLY_RELEASE_KEY_ALIAS in GitHub Actions}"
decode NIGHTLY_DEBUG_KS_B64 "${ROTATION_DEBUG_KS_B64:-}" debug.jks
decode NIGHTLY_RELEASE_KS_B64 "${ROTATION_RELEASE_KS_B64:-}" release.jks
decode NIGHTLY_LINEAGE_B64 "${ROTATION_LINEAGE_B64:-}" lineage.bin
