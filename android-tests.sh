#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
S="$PWD"
if [[ -n ${SHOTS:-} ]]; then
    mkdir -p "$SHOTS"
    SHOTS=$(realpath -- "$SHOTS")
fi
W=$(mktemp -d)
stage='locate the Android SDK'
cleanup_test_dir() {
    local status=$?
    if (( status != 0 )); then
        printf 'Android tests failed while trying to %s (exit %d).\n' "$stage" "$status" >&2
    fi
    if [[ -n ${SHOTS:-} ]]; then
        shopt -s nullglob
        local screenshots=("$W"/*.png)
        if (( ${#screenshots[@]} )) && ! cp -- "${screenshots[@]}" "$SHOTS/"; then
            status=1
        fi
    fi
    rm -rf -- "$W" || status=1
    exit "$status"
}
trap cleanup_test_dir EXIT
W=$(realpath -- "$W")
BT=$(realpath -m -- "${BUILD_TOOLS:-${ANDROID_HOME:-.}/build-tools/35.0.0}")
JAR=$(realpath -m -- "${ANDROID_JAR:-${ANDROID_HOME:-.}/platforms/android-35/android.jar}")
if [[ ! -x "$BT/aapt2" || ! -f "$JAR" ]]; then
    printf 'Expected aapt2 at %s and the API 35 jar at %s.\n' "$BT/aapt2" "$JAR" >&2
    exit 1
fi
stage='prepare dependencies'
LIB=${ROBO_LIB:-}
if [[ -z $LIB ]]; then
    LIB=$(bash tests/fetch-robolectric.sh)
    # Build a classpath containing only the artifacts verified against this lock.
    mkdir -p "$W/locked"
    while read -r repo path hash jar rest; do
        [[ -n $repo && $repo != \#* ]] || continue
        jar=${jar:-${path##*/}}
        ln -s -- "$LIB/$jar" "$W/locked/$jar"
    done < tests/robolectric-deps.lock
    LIB="$W/locked"
fi
LIB=$(realpath -- "$LIB")
if [[ ! -f "$LIB/android-all-instrumented-15-robolectric-12650502-i7.jar" || ! -f "$LIB/robolectric-4.14.1.jar" ]]; then
    printf 'Robolectric 4.14.1 and its instrumented API 35 jar are required in %s.\n' "$LIB" >&2
    exit 1
fi
cd "$W"
stage='compile Android resources'
mkdir -p check/com/android/tools gen tmp
# Keep the Robolectric properties independent of the checkout path.
ln -s "$S" project
"$BT/aapt2" compile --dir project/res -o res.zip
"$BT/aapt2" link -I "$JAR" -o resources.apk --manifest project/AndroidManifest.xml --java gen -A project/assets res.zip
cat >check/com/android/tools/test_config.properties <<'EOF'
android_resource_apk=resources.apk
android_merged_manifest=project/AndroidManifest.xml
android_custom_package=io.github.nirlvy.pathdeny
android_merged_assets=project/assets
android_merged_resources=project/res
EOF
stage='compile Android tests'
find project/src project/tests/android gen -name '*.java' -print0 > java-inputs
mapfile -d '' -t sources < java-inputs
dependencies=$(printf ':%s' "$LIB"/*.jar)
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$JAR$dependencies" -d check "${sources[@]}"
stage='run Android tests'
test_classes=()
for test_source in project/tests/android/Run*.java; do
    filename=${test_source##*/}
    test_classes+=("io.github.nirlvy.pathdeny.${filename%.java}")
done
java -Xmx1300m -Drobolectric.offline=true -Drobolectric.dependency.dir="$LIB" -Djava.awt.headless=true \
    -Djava.io.tmpdir="$W/tmp" -cp "check:$LIB/*" org.junit.runner.JUnitCore "${test_classes[@]}"
