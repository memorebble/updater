#!/usr/bin/env bash
# sign.sh UNSIGNED SIGNED VERSION: signs the app and checks the result.
# SIGNING_KEY is the key file in base64, SIGNING_PASSWORD its password.
set -euo pipefail

# Android only updates the app if this stays the same
CERTIFICATE=0c1ead41c62d212c945623979d5532dc610e41a43a6d28084eb59ae25c4960f6

if [ -z "${SIGNING_KEY:-}" ] || [ -z "${SIGNING_PASSWORD:-}" ]; then
    echo "::error::Add the secrets SIGNING_KEY and SIGNING_PASSWORD to the repository"
    exit 1
fi

tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
base64 -d <<< "$SIGNING_KEY" > "$work/key.p12"

"$tools/zipalign" -f -p 4 "$1" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$work/key.p12" --ks-key-alias memorebble \
    --ks-pass env:SIGNING_PASSWORD --v4-signing-enabled false --out "$2" "$work/aligned.apk"

certificates=$("$tools/apksigner" verify --print-certs "$2")
if ! grep -q "SHA-256 digest: $CERTIFICATE" <<< "$certificates"; then
    echo "::error::This is not the key that the app is signed with"
    exit 1
fi
badging=$("$tools/aapt2" dump badging "$2")
if ! grep -q "^package: name='io.github.memorebble.updater' .*versionName='$3'" <<< "$badging"; then
    echo "::error::This is not version $3 of the app"
    exit 1
fi
echo "$2 is signed"
