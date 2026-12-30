#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
input=${1:?Unsigned APK required}
out=${2:?Output directory required}
: "${STABIL_KEYSTORE_FILE:?Provide the private PKCS12 path outside the checkout}"
: "${STABIL_PASSWORD_FILE:?Provide the password file path outside the checkout}"
"$root/scripts/verify-apk.sh" "$input" unsigned
mkdir -p "$out"
apk="$out/StabilVideo.apk"
apksigner sign --ks "$STABIL_KEYSTORE_FILE" --ks-type PKCS12 --ks-key-alias stabil-video \
  --ks-pass "file:$STABIL_PASSWORD_FILE" --key-pass "file:$STABIL_PASSWORD_FILE" \
  --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --out "$apk" "$input"
"$root/scripts/verify-apk.sh" "$apk"
(cd "$out" && sha256sum StabilVideo.apk > SHA256SUMS.txt)
