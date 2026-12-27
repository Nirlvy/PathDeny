#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD"
OUT="${OUT_DIR:-$ROOT/build}"
BT="${BUILD_TOOLS:-${ANDROID_HOME:-.}/build-tools/35.0.0}"
JAR="${ANDROID_JAR:-${ANDROID_HOME:-.}/platforms/android-35/android.jar}"
API="${XPOSED_API:-$OUT/api-82.jar}"
read -r VERSION CODE < <(python3 - <<'PY'
import xml.etree.ElementTree as ET
manifest = ET.parse('AndroidManifest.xml').getroot()
ns = '{http://schemas.android.com/apk/res/android}'
print(manifest.attrib[ns+'versionName'], int(manifest.attrib[ns+'versionCode']))
PY
)
LINK_FLAGS=()
if (( $# )); then
  if [[ $# != 2 || $1 != --ci || ! ${2:-} =~ ^[1-9][0-9]{0,8}$ ]]; then
    echo "Usage: ./build.sh [--ci RUN_NUMBER]" >&2
    exit 2
  fi
  VERSION="$VERSION-r$2"
  CODE=$((CODE + $2))
  LINK_FLAGS=(--replace-version --version-code "$CODE" --version-name "$VERSION")
fi
mkdir -p "$OUT"
W=$(mktemp -d "$OUT/pd.XXXXXXXX"); trap 'rm -rf "$W"' EXIT
if ! test -e "$API"; then
  curl -fsSL --retry 3 --connect-timeout 15 --max-time 90 https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar -o "$W/api.jar"
  API="$W/api.jar"
fi
echo "f48c635f1c7469fdec0e00ad2ea0b7a6b2f5b55065784a35b7ca3a84615e8e25  $API" | sha256sum -c -
if [[ $API == "$W/api.jar" ]]; then
  API="${XPOSED_API:-$OUT/api-82.jar}"
  mv "$W/api.jar" "$API"
fi
mkdir -p "$W/res" "$W/gen" "$W/classes" "$W/dex"
"$BT/aapt2" compile --dir res -o "$W/res.zip"
"$BT/aapt2" link -I "$JAR" -o "$W/packed.apk" --manifest AndroidManifest.xml "${LINK_FLAGS[@]}" --java "$W/gen" -A assets "$W/res.zip"
find "$W/gen" src -name '*.java' -print0 > "$W/java-inputs"
mapfile -d '' -t sources < "$W/java-inputs"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR" -classpath "$API:$BT/core-lambda-stubs.jar" -d "$W/classes" "${sources[@]}"
find "$W/classes" -name '*.class' -print0 > "$W/dex-inputs"
mapfile -d '' -t classes < "$W/dex-inputs"
"$BT/d8" --min-api 30 --release --lib "$JAR" --classpath "$API" --output "$W/dex" "${classes[@]}"
python3 - "$W" <<'PY'
import sys,zipfile
from pathlib import Path
w=Path(sys.argv[1])
with zipfile.ZipFile(w/'packed.apk','a') as z:
    for f in (w/'dex').glob('*.dex'):z.write(f,f.name)
PY
"$BT/zipalign" -f 4 "$W/packed.apk" "$W/aligned.apk"
if [[ ${1:-} == --ci ]]; then
   # Only the protected release job has access to the signing key.
   "$BT/zipalign" -c 4 "$W/aligned.apk"
   mv "$W/aligned.apk" "$OUT/PathDeny-unsigned.apk"
   echo "Built PathDeny $VERSION (versionCode $CODE)"
   exit 0
fi
if [[ ! -f "$OUT/sign.p12" ]]; then
   umask 077
   python3 -c 'import secrets;print(secrets.token_hex(32))' >"$OUT/password"
   keytool -genkeypair -keyalg RSA -keysize 3072 -alias pathdeny -dname 'CN=PathDeny' -validity 10000 -storetype PKCS12 -keystore "$OUT/sign.p12" -storepass:file "$OUT/password" -noprompt
fi
APK="$OUT/PathDeny-$VERSION.apk"
"$BT/apksigner" sign --ks "$OUT/sign.p12" --ks-pass "file:$OUT/password" --v4-signing-enabled false --out "$APK" "$W/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$APK"
"$BT/zipalign" -c 4 "$APK"
sha256sum "$APK"
