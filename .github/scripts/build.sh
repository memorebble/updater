#!/usr/bin/env bash
# build.sh: tests and builds the app. Tries again only when a library couldn't be downloaded.
set -uo pipefail

log=$(mktemp)
trap 'rm -f "$log"' EXIT
for wait in 60 120 240 480 0; do
    ./gradlew --console=plain testDebugUnitTest lintDebug assembleRelease 2>&1 | tee "$log" && exit 0
    grep -qE "Could not (GET|HEAD|download|resolve)|was not found in any of the following sources" "$log" || exit 1
    [ "$wait" = 0 ] && break
    echo "::warning::A library couldn't be downloaded, trying again in $wait seconds"
    sleep "$wait"
done
exit 1
