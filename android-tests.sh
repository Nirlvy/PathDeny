#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
S="$PWD"; W=$(mktemp -d)
cleanup_test_dir() {
    if [ -n "${SHOTS:-}" ] && compgen -G "$W/*.png" >/dev/null; then
        cp "$W"/*.png "$SHOTS"
    fi
    rm -rf "$W"
}
trap cleanup_test_dir EXIT
BT="${BUILD_TOOLS:-${ANDROID_HOME:-.}/build-tools/35.0.0}"
JAR="${ANDROID_JAR:-${ANDROID_HOME:-.}/platforms/android-35/android.jar}"
LIB="${ROBO_LIB:?Set ROBO_LIB to a directory of Robolectric 4.14.1 + dependencies}"
cd "$W"
mkdir -p check/com/android/tools gen
"$BT/aapt2" compile --dir "$S/res" -o res.zip
"$BT/aapt2" link -I "$JAR" -o resources.apk --manifest "$S/AndroidManifest.xml" --java gen -A "$S/assets" res.zip
printf 'android_resource_apk=%s\nandroid_merged_manifest=%s\nandroid_custom_package=io.github.nirlvy.pathdeny\nandroid_merged_assets=%s\nandroid_merged_resources=%s\n' "$PWD/resources.apk" "$S/AndroidManifest.xml" "$S/assets" "$S/res" >check/com/android/tools/test_config.properties
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$JAR:$(printf '%s:' "$LIB"/*.jar)" -d check $(find "$S/src" "$S/tests/android" gen -name '*.java')
java -Xmx1300m -Drobolectric.offline=true -Drobolectric.dependency.dir="$LIB" -Djava.awt.headless=true -cp "check:$LIB/*" org.junit.runner.JUnitCore io.github.nirlvy.pathdeny.RunHook io.github.nirlvy.pathdeny.RunUi
