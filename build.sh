#!/bin/bash
# TvApkInstaller 手动构建脚本（aapt2 -> javac -> d8 -> zipalign -> apksigner）
# 全部路径统一使用 Windows 混合形式（C:/...）：Git Bash 工具与原生 exe 均可接受，
# 且带分号的 classpath 不会被 MSYS 路径转换破坏。
set -euo pipefail

PROJ="$(cygpath -m "$(cd "$(dirname "$0")" && pwd)")"
SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"
BT="$SDK/build-tools/35.0.1"
PLATFORM="$SDK/platforms/android-33/android.jar"
JBR="C:/Program Files/Android/Android Studio/jbr"
JAVA="$JBR/bin/java.exe"
JAVAC="$JBR/bin/javac.exe"
JARTOOL="$JBR/bin/jar.exe"
KEYTOOL="$JBR/bin/keytool.exe"
DEPS="$PROJ/deps"
CP_DEPS="$DEPS/nanohttpd-2.3.1.jar;$DEPS/zxing-core-3.3.3.jar"
KS="$PROJ/keystore/tv.jks"
# 开发用默认密码：keystore 不存在时会自动生成（勿用于正式发布，请生成自己的密钥）
# 可用环境变量覆盖：KS_PASS="pass:你的密码" bash build.sh
KS_PASS="${KS_PASS:-pass:tv123456}"

mkdir -p "$PROJ/dist" "$PROJ/keystore"

if [ ! -f "$KS" ]; then
  echo "== 生成签名密钥 =="
  "$KEYTOOL" -genkeypair -keystore "$KS" -alias apkinst -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass tv123456 -keypass tv123456 \
    -dname "CN=TV Apk Installer" >/dev/null 2>&1
fi

variant() { # $1=MIN_SDK $2=TGT_SDK $3=NAME
  local MIN=$1 TGT=$2 NAME=$3
  local B="$PROJ/build/$NAME"
  rm -rf "$B"
  mkdir -p "$B/gen" "$B/obj"
  echo "== [$NAME] aapt2 编译资源 =="
  "$BT/aapt2.exe" compile --dir "$PROJ/app/res" -o "$B/res.zip"
  "$BT/aapt2.exe" link -o "$B/base.apk" -I "$PLATFORM" \
    --manifest "$PROJ/app/AndroidManifest.xml" \
    -A "$PROJ/app/assets" \
    --java "$B/gen" \
    --min-sdk-version "$MIN" --target-sdk-version "$TGT" \
    --version-code 5 --version-name 1.4 \
    "$B/res.zip"
  echo "== [$NAME] javac =="
  local SRCS
  SRCS=$(find "$B/gen" "$PROJ/app/src" -name '*.java')
  "$JAVAC" -source 8 -target 8 -encoding UTF-8 -Xlint:-options \
    -bootclasspath "$PLATFORM" -classpath "$CP_DEPS" \
    -d "$B/obj" \
    $SRCS
  "$JARTOOL" cf "$B/app.jar" -C "$B/obj" .
  echo "== [$NAME] d8 dex =="
  "$JAVA" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release \
    --lib "$PLATFORM" --min-api "$MIN" \
    --output "$B" \
    "$B/app.jar" "$DEPS/nanohttpd-2.3.1.jar" "$DEPS/zxing-core-3.3.3.jar"
  python "$PROJ/tools/add_dex.py" "$B/base.apk" "$B/classes.dex"
  "$BT/zipalign.exe" -f 4 "$B/base.apk" "$B/aligned.apk"
  echo "== [$NAME] 签名 =="
  "$JAVA" -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool sign \
    --ks "$KS" --ks-pass "$KS_PASS" --key-pass "$KS_PASS" \
    --ks-key-alias apkinst --min-sdk-version "$MIN" \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled false \
    --out "$PROJ/dist/TvApkInstaller_${NAME}_v1.4.apk" "$B/aligned.apk"
  echo "== [$NAME] 完成: dist/TvApkInstaller_${NAME}_v1.4.apk"
}

variant 21 25 rk3399
variant 19 25 hisense

echo
echo "== 海信版校验 =="
"$BT/aapt2.exe" dump badging "$PROJ/dist/TvApkInstaller_hisense_v1.0.apk" | grep -E "package:|sdkVersion|native-code|uses-permission" || true
"$JAVA" -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool verify --verbose "$PROJ/dist/TvApkInstaller_hisense_v1.0.apk" | head -8
