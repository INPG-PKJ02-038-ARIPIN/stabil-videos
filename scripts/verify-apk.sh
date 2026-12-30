#!/usr/bin/env bash
# Refuse debug, permission creep, changed identities and unaligned packages.
set -euo pipefail
export LC_ALL=C
root=$(cd "$(dirname "$0")/.." && pwd)
apk=${1:?Pass an APK}
mode=${2:-signed}
badging=$(aapt2 dump badging "$apk")
grep -q "^package: name='com.lukris.stabil' versionCode='[0-9]" <<< "$badging"
grep -q "^targetSdkVersion:'36'" <<< "$badging"
if grep -Eq '^application-debuggable|^uses-permission|^uses-implied-permission' <<< "$badging"; then
    echo 'Unexpected manifest flags or permissions' >&2
    exit 1
fi
grep -q "^native-code: .*'arm64-v8a'" <<< "$badging"
grep -q "^native-code: .*'armeabi-v7a'" <<< "$badging"
zipalign -c 4 "$apk"
if [[ "$mode" == unsigned ]]; then
    if apksigner verify "$apk" >/dev/null 2>&1; then
        echo 'Expected an unsigned release build' >&2
        exit 1
    fi
elif [[ "$mode" == signed ]]; then
    cert=$(apksigner verify --verbose --print-certs "$apk")
    grep -q "^Number of signers: 1$" <<< "$cert"
    grep -q "^Verified using v2 scheme (APK Signature Scheme v2): true" <<< "$cert"
    grep -q "^Verified using v3 scheme (APK Signature Scheme v3): true" <<< "$cert"
    expected=$(tr -d '[:space:]' <"$root/android/release-cert.sha256")
    [[ ${#expected} == 64 ]]
    grep -Fxq "Signer #1 certificate SHA-256 digest: $expected" <<< "$cert"
    echo "Certificate SHA-256 $expected"
else
    exit 2
fi
grep -E '^(package:|targetSdkVersion:|native-code:)' <<< "$badging"
sha256sum "$apk"
