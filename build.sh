#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD"
OUT="${OUT_DIR:-$ROOT/build}"
BT="${BUILD_TOOLS:-${ANDROID_HOME:-.}/build-tools/35.0.0}"
JAR="${ANDROID_JAR:-${ANDROID_HOME:-.}/platforms/android-35/android.jar}"
API="${XPOSED_API:-$OUT/api-82.jar}"
mkdir -p "$OUT"
if ! test -e "$API"; then
  curl -fsSL https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar -o "$API"
fi
echo "f48c635f1c7469fdec0e00ad2ea0b7a6b2f5b55065784a35b7ca3a84615e8e25  $API" | sha256sum -c -
W=$(mktemp -d "$OUT/pd.XXXXXXXX"); trap 'rm -rf "$W"' EXIT
mkdir -p "$W/res" "$W/gen" "$W/classes" "$W/dex"
"$BT/aapt2" compile --dir res -o "$W/res.zip"
"$BT/aapt2" link -I "$JAR" -o "$W/packed.apk" --manifest AndroidManifest.xml --java "$W/gen" -A assets "$W/res.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR" -classpath "$API:$BT/core-lambda-stubs.jar" -d "$W/classes" $(find "$W/gen" src -name '*.java')
"$BT/d8" --min-api 30 --release --lib "$JAR" --classpath "$API" --output "$W/dex" $(find "$W/classes" -name '*.class')
python3 - "$W" <<'PY'
import sys,zipfile
from pathlib import Path
w=Path(sys.argv[1])
with zipfile.ZipFile(w/'packed.apk','a') as z:
    for f in (w/'dex').glob('*.dex'):z.write(f,f.name)
PY
"$BT/zipalign" -f 4 "$W/packed.apk" "$W/aligned.apk"
if [[ ! -f "$OUT/sign.p12" ]]; then
   umask 077
   python3 -c 'import secrets;print(secrets.token_hex(32))' >"$OUT/password"
   keytool -genkeypair -keyalg RSA -keysize 3072 -alias pathdeny -dname 'CN=PathDeny' -validity 10000 -storetype PKCS12 -keystore "$OUT/sign.p12" -storepass:file "$OUT/password" -noprompt
fi
APK="$OUT/PathDeny-0.5.0.apk"
"$BT/apksigner" sign --ks "$OUT/sign.p12" --ks-pass "file:$OUT/password" --v4-signing-enabled false --out "$APK" "$W/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$APK"
"$BT/zipalign" -c 4 "$APK"
sha256sum "$APK"
