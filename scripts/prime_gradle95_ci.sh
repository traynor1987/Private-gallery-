#!/usr/bin/env bash
set -euo pipefail

prime_kotlin_compiler() (
    # Gradle can reuse a local Maven artifact after checking Maven Central's checksum.
    module=org/jetbrains/kotlin/kotlin-compiler-embeddable/2.3.10
    local_repo="$HOME/.m2/repository/$module"
    jar=kotlin-compiler-embeddable-2.3.10.jar
    digest=ac6a182785345380b5db5085dbeea3f5f0e925e2e100e54ab059b5787d4f6e40
    mkdir -p "$local_repo"
    if printf '%s  %s\n' "$digest" "$local_repo/$jar" | sha256sum --check --status 2>/dev/null; then
        exit 0
    fi
    download=$(mktemp "$local_repo/kotlin-download.XXXXXXXX")
    trap 'rm -f -- "$download"' EXIT
    asset='https://api.github.com/repos/JetBrains/kotlin/releases/assets/598692328'
    for uri in "$asset?download=$(date +%s)" \
        "https://maven-central.storage-download.googleapis.com/maven2/$module/$jar" \
        "https://repo.maven.apache.org/maven2/$module/$jar"; do
        if curl --fail --location --silent --show-error --connect-timeout 12 --max-time 120 \
            -H 'Accept: application/octet-stream' -o "$download" "$uri" &&
            printf '%s  %s\n' "$digest" "$download" | sha256sum --check --status; then
            mv "$download" "$local_repo/$jar"
            echo 'Verified pinned Kotlin 2.3.10 compiler JAR'
            exit 0
        fi
    done
    echo 'Could not download the pinned Kotlin 2.3.10 compiler JAR' >&2
    exit 1
)

prime_kotlin_compiler

preflight_build_plugins() (
    # Maven Central occasionally rate-limits the buildscript classpath while
    # every pinned artifact and mandatory Gradle command remain unchanged.
    log=$(mktemp)
    trap 'rm -f -- "$log"' EXIT
    for attempt in 1 2 3 4 5; do
        if ./gradlew help --no-daemon --console=plain > "$log" 2>&1; then
            exit 0
        else
            status=$?
        fi
        cat "$log"
        if ((attempt == 5)) ||
            ! grep -Fq "Could not resolve all artifacts for configuration 'classpath'" "$log" ||
            ! grep -Eq "Could not (GET|HEAD) 'https://(repo\.maven\.apache\.org/maven2|maven-central\.storage-download\.googleapis\.com/maven2)/[^']+'\. Received status code 429 from server" "$log"; then
            exit "$status"
        fi
        echo "Maven Central rate-limited plugin resolution (attempt $attempt). Retrying in $((15 * attempt)) seconds."
        sleep "$((15 * attempt))"
    done
)

# Seed the wrapper cache from the pinned public Gradle release asset. The wrapper
# also verifies the same digest before unpacking the archive.
properties=gradle/wrapper/gradle-wrapper.properties
archive=gradle-9.5.0-bin.zip
digest=553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746
grep -Fxq "distributionSha256Sum=$digest" "$properties"
url=$(sed -n 's/^distributionUrl=//p' "$properties" | tr -d '\\')
[[ "$url" == "https://downloads.gradle.org/distributions/$archive" ]]
key=$(python3 - "$url" <<'PY'
import hashlib,sys
value=int(hashlib.md5(sys.argv[1].encode()).hexdigest(),16)
key=''
while value:
    value,digit=divmod(value,36)
    key='0123456789abcdefghijklmnopqrstuvwxyz'[digit]+key
print(key)
PY
)
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/wrapper/dists/gradle-9.5.0-bin/$key"
mkdir -p "$cache"
if [[ -d "$cache/gradle-9.5.0" && -f "$cache/$archive.ok" ]]; then
    preflight_build_plugins
    exit 0
fi
download=$(mktemp "$cache/gradle-download.XXXXXXXX")
trap 'rm -f -- "$download"' EXIT
asset='https://api.github.com/repos/gradle/gradle-distributions/releases/assets/407375534'
for uri in "$asset?download=$(date +%s)" "$url?download=$(date +%s)" 'https://repo.huaweicloud.com/gradle/gradle-9.5.0-bin.zip'; do
    if curl --fail --location --silent --show-error --connect-timeout 12 --max-time 120 \
        -H 'Accept: application/octet-stream' -o "$download" "$uri" &&
        printf '%s  %s\n' "$digest" "$download" | sha256sum --check --status; then
        mv "$download" "$cache/$archive"
        echo 'Verified pinned Gradle 9.5.0 archive'
        preflight_build_plugins
        exit 0
    fi
done
echo 'Could not download the pinned Gradle 9.5.0 archive' >&2
exit 1
