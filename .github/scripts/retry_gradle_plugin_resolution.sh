#!/usr/bin/env bash
set -euo pipefail

# Resolve the pinned build plugins before compilation. Maven Central can return
# a transient HTTP 429; only that exact infrastructure response is retried.
log=$(mktemp)
trap 'rm -f -- "$log"' EXIT

max_attempts=10
for ((attempt=1; attempt<=max_attempts; attempt++)); do
    if ./gradlew help --no-daemon --console=plain "$@" >"$log" 2>&1; then
        exit 0
    else
        status=$?
    fi
    cat "$log"
    if ((attempt == max_attempts)) ||
        ! grep -Fq "Could not resolve all artifacts for configuration 'classpath'" "$log" ||
        ! grep -Eq "Could not (GET|HEAD) 'https://repo\\.maven\\.apache\\.org/maven2/[^']+'\\. Received status code 429 from server" "$log"; then
        exit "$status"
    fi
    delay=$((15 * attempt))
    if ((delay > 120)); then delay=120; fi
    echo "Maven Central rate-limited plugin resolution (attempt $attempt/$max_attempts). Retrying in $delay seconds."
    sleep "$delay"
done
