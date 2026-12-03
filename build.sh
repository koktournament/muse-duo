#!/bin/bash
# Muse Duo build script (Gradleなし手動チェーン)
#
# 必要なもの: JDK 21, Android SDK (platforms;android-34, build-tools;35.0.0)
# 環境変数:
#   ANDROID_HOME   Android SDK の場所 (必須)
#   JAVA_HOME      JDK の場所 (任意。未指定なら PATH 上の java を使う)
#   KEYSTORE       署名鍵のパス     (デフォルト: release.keystore)
#   KEYSTORE_PASS  鍵ストアのパスワード (必須。ここには書かないこと)
#   KEY_ALIAS      鍵のエイリアス   (デフォルト: muse-senbura)
#   KEY_PASS       鍵のパスワード   (デフォルト: KEYSTORE_PASS と同じ)
#   OUTPUT_APK     出力APK名        (デフォルト: MuseSenbura.apk)
#
# 署名鍵が無い場合は自分で作る:
#   keytool -genkeypair -keystore release.keystore -alias muse-senbura \
#     -keyalg RSA -keysize 2048 -validity 10000
set -euo pipefail
cd "$(dirname "$0")"

: "${ANDROID_HOME:?ANDROID_HOME を設定してください}"
KEYSTORE="${KEYSTORE:-release.keystore}"
KEYSTORE_PASS="${KEYSTORE_PASS:-}"
KEY_ALIAS="${KEY_ALIAS:-muse-senbura}"
KEY_PASS="${KEY_PASS:-$KEYSTORE_PASS}"
OUTPUT_APK="${OUTPUT_APK:-MuseSenbura.apk}"

if [ -n "${JAVA_HOME:-}" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi
BT="$ANDROID_HOME/build-tools/35.0.0"
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
export PATH="$BT:$PATH"

if [ ! -f "$KEYSTORE" ]; then
  echo "署名鍵 $KEYSTORE がありません。keytool で作ってください（手順はこのファイルの先頭）。" >&2
  exit 1
fi
if [ -z "$KEYSTORE_PASS" ]; then
  echo "KEYSTORE_PASS を環境変数で渡してください。" >&2
  exit 1
fi

rm -rf build && mkdir -p build/gen build/classes build/dex
echo "[0] generate launcher icon"
python3 tools/make_icon.py
echo "[1] aapt2 compile"
aapt2 compile --dir res -o build/compiled.zip
echo "[2] aapt2 link"
aapt2 link -o build/unsigned.apk -I "$AJAR" --manifest AndroidManifest.xml build/compiled.zip --java build/gen --auto-add-overlay
echo "[3] javac"
find src build/gen -name "*.java" > build/sources.txt
javac -source 8 -target 8 -cp "$AJAR" -d build/classes @build/sources.txt
echo "[4] d8"
jar cf build/classes.jar -C build/classes .
"$BT/d8" --lib "$AJAR" --min-api 28 --output build/dex build/classes.jar
echo "[5] package dex"
cp build/unsigned.apk build/withdex.apk
python3 - << 'PY'
import zipfile
with zipfile.ZipFile("build/withdex.apk", "a", zipfile.ZIP_DEFLATED) as z:
    z.write("build/dex/classes.dex", "classes.dex")
PY
echo "[6] zipalign"
"$BT/zipalign" -f -p 4 build/withdex.apk build/aligned.apk
echo "[7] sign"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KEYSTORE_PASS" \
  --ks-key-alias "$KEY_ALIAS" --key-pass "pass:$KEY_PASS" \
  --out "$OUTPUT_APK" build/aligned.apk
"$BT/apksigner" verify --print-certs "$OUTPUT_APK" | head -5
ls -lh "$OUTPUT_APK"
echo "BUILD OK"
