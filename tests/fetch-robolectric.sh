#!/usr/bin/env bash
set -euo pipefail

lock="$(dirname -- "$0")/robolectric-deps.lock"
cache_root=${ROBO_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/pathdeny/robolectric}
lock_hash=$(sha256sum < "$lock")
lib="$cache_root/${lock_hash%% *}"
mkdir -p -- "$lib"
lib=$(realpath -- "$lib")
work=$(mktemp -d "$lib/.download.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT

matches_sha256() {
    local actual
    [[ -f $1 ]] || return 1
    actual=$(sha256sum < "$1")
    [[ ${actual%% *} == "$2" ]]
}

while read -r repository path sha256 jar jar_sha256; do
    case "$repository" in
        ''|'#'*) continue ;;
        central) mirrors=(https://maven-central.storage-download.googleapis.com/maven2
                          https://repo.maven.apache.org/maven2 https://repo1.maven.org/maven2) ;;
        google) mirrors=(https://dl.google.com/dl/android/maven2) ;;
        *) printf 'Unknown Robolectric dependency repository: %s\n' "$repository" >&2; exit 1 ;;
    esac
    artifact=${path##*/}
    jar=${jar:-$artifact}
    jar_sha256=${jar_sha256:-$sha256}
    if matches_sha256 "$lib/$jar" "$jar_sha256"; then
        continue
    fi
    printf 'Downloading %s\n' "$artifact" >&2
    downloaded=false
    for base in "${mirrors[@]}"; do
        if curl -fsSL --proto '=https' --retry 2 --retry-max-time 45 --connect-timeout 15 --max-time 120 \
            "$base/$path" -o "$work/$artifact"; then
            downloaded=true
            break
        fi
    done
    if [[ $downloaded != true ]]; then
        printf 'Could not download %s\n' "$artifact" >&2
        exit 1
    fi
    if ! matches_sha256 "$work/$artifact" "$sha256"; then
        printf 'SHA-256 mismatch for %s\n' "$artifact" >&2
        exit 1
    fi
    if [[ $artifact == *.aar ]]; then
        unzip -p "$work/$artifact" classes.jar > "$work/$jar"
        if ! matches_sha256 "$work/$jar" "$jar_sha256"; then
            printf 'SHA-256 mismatch for classes.jar in %s\n' "$artifact" >&2
            exit 1
        fi
    fi
    mv -f -- "$work/$jar" "$lib/$jar"
done < "$lock"

printf '%s\n' "$lib"
