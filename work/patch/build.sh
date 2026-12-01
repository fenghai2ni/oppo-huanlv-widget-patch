#!/usr/bin/env bash
# 欢律小组件补丁 —— 一键构建
#
# 用法:
#   bash work/patch/build.sh
#
# 所有路径都可以用环境变量覆盖（CI 会用到）：
#   ORIG       apktool 反编译目录，默认 <repo>/work/orig
#   BUILD      回编译用的临时目录，默认 /d/hlbuild
#              （aapt2 不支持中文路径，所以不能放在含中文的目录里）
#   TOOLS      工具链目录，默认 <repo>/tools
#   OUT_APK    产物路径，默认 <repo>/欢律小组件.apk
#   AJ         android.jar
#   APKTOOL    apktool jar
#   BT         build-tools 目录（含 zipalign / lib/apksigner.jar / lib/d8.jar）
#   R8         d8 或 r8 的 jar
#   KEYSTORE   签名密钥，默认 $BUILD/hl.keystore（不存在会自动生成）
#   KS_PASS / KEY_ALIAS  密钥口令与别名
set -e

PROJ="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$PROJ/../.." && pwd)"

ORIG="${ORIG:-$ROOT/work/orig}"
TOOLS="${TOOLS:-$ROOT/tools}"
OUT_APK="${OUT_APK:-$ROOT/欢律小组件.apk}"

# BUILD 默认放在纯英文路径；不可写时退回仓库内 .build
if [ -z "$BUILD" ]; then
  if mkdir -p /d/hlbuild 2>/dev/null && [ -w /d/hlbuild ]; then
    BUILD=/d/hlbuild
  else
    BUILD="$ROOT/.build"
    mkdir -p "$BUILD"
  fi
fi
mkdir -p "$BUILD/out"

JAVA="${JAVA:-java}"
JAVAC="${JAVAC:-javac}"

APKTOOL="${APKTOOL:-$TOOLS/apktool_2.11.1.jar}"
AJ="${AJ:-$TOOLS/android-34.jar}"
if [ ! -f "$AJ" ] && [ -n "$ANDROID_HOME" ]; then
  AJ="$ANDROID_HOME/platforms/android-34/android.jar"
fi
BT="${BT:-$TOOLS/android-14}"

if [ -z "$R8" ]; then
  if [ -f "$TOOLS/r8.jar" ]; then
    R8="$TOOLS/r8.jar"
  elif [ -f "$BT/lib/d8.jar" ]; then
    R8="$BT/lib/d8.jar"
  fi
fi

ZIPALIGN="${ZIPALIGN:-$BT/zipalign}"
[ -x "$ZIPALIGN" ] || ZIPALIGN="$BT/zipalign.exe"
APKSIGNER="${APKSIGNER:-$BT/lib/apksigner.jar}"

KS_PASS="${KS_PASS:-hl123456}"
KEY_ALIAS="${KEY_ALIAS:-hl}"

# 签名密钥：优先仓库内文件，其次 base64 还原，最后才现场生成
if [ -z "$KEYSTORE" ]; then
  if [ -f "$PROJ/hl.keystore" ]; then
    KEYSTORE="$PROJ/hl.keystore"
  else
    KEYSTORE="$BUILD/hl.keystore"
    if [ ! -f "$KEYSTORE" ] && [ -f "$PROJ/hl.keystore.b64" ]; then
      base64 -d "$PROJ/hl.keystore.b64" > "$KEYSTORE"
      echo "   已从 hl.keystore.b64 还原签名密钥"
    fi
  fi
fi

for f in "$APKTOOL" "$AJ" "$R8" "$APKSIGNER"; do
  [ -f "$f" ] || { echo "缺少依赖: $f" >&2; exit 1; }
done
[ -d "$ORIG" ] || { echo "缺少反编译目录: $ORIG（先跑 apktool d + apply.py）" >&2; exit 1; }

echo "==> 1/7 编译存根"
mkdir -p "$PROJ/build/stub"
"$JAVAC" -source 8 -target 8 -nowarn -encoding UTF-8 -bootclasspath "$AJ" \
      -d "$PROJ/build/stub" $(find "$PROJ/stub" -name "*.java")

echo "==> 2/7 编译实现"
rm -rf "$PROJ/build/src" "$PROJ/build/dex"
mkdir -p "$PROJ/build/src" "$PROJ/build/dex"
"$JAVAC" -source 8 -target 8 -nowarn -encoding UTF-8 -bootclasspath "$AJ" \
      -classpath "$PROJ/build/stub" -d "$PROJ/build/src" \
      $(find "$PROJ/src" -name "*.java")

echo "==> 3/7 d8 生成 dex"
"$JAVA" -cp "$R8" com.android.tools.r8.D8 --min-api 24 --lib "$AJ" \
     --classpath "$PROJ/build/stub" --output "$PROJ/build/dex" \
     $(find "$PROJ/build/src" -name "*.class")

echo "==> 4/7 同步源码树到 $BUILD/orig"
rm -rf "$BUILD/orig"
mkdir -p "$BUILD/orig"
cp -a "$ORIG/." "$BUILD/orig/"

echo "==> 5/7 apktool 回编译"
"$JAVA" -jar "$APKTOOL" b "$BUILD/orig" -o "$BUILD/out/unsigned.apk"

echo "==> 6/7 合并 classes4.dex"
python3 - "$BUILD" "$PROJ" <<'PY'
import sys, os, zipfile
build, proj = sys.argv[1], sys.argv[2]
src = os.path.join(build, 'out', 'unsigned.apk')
dst = os.path.join(build, 'out', 'merged.apk')
dex = os.path.join(proj, 'build', 'dex', 'classes.dex')
zin = zipfile.ZipFile(src, 'r')
zout = zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED)
for item in zin.infolist():
    if item.filename == 'classes4.dex':
        continue
    zout.writestr(item, zin.read(item.filename))
zin.close()
zout.write(dex, 'classes4.dex')
zout.close()
print('   merged ->', dst, os.path.getsize(dst))
PY

echo "==> 7/7 对齐 + 签名"
if [ ! -f "$KEYSTORE" ]; then
  echo "   未找到密钥，生成临时密钥（换机器后无法覆盖升级，正式使用请自行备份）"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
          -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
          -dname "CN=HL Buds, OU=HL, O=HL, L=NA, ST=NA, C=CN"
else
  echo "   使用密钥: $KEYSTORE"
fi

"$ZIPALIGN" -p -f 4 "$BUILD/out/merged.apk" "$BUILD/out/aligned.apk"
"$JAVA" -jar "$APKSIGNER" sign \
     --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" \
     --key-pass "pass:$KS_PASS" --ks-key-alias "$KEY_ALIAS" \
     --min-sdk-version 24 \
     --out "$BUILD/out/heymelody-widget.apk" "$BUILD/out/aligned.apk"
"$JAVA" -jar "$APKSIGNER" verify "$BUILD/out/heymelody-widget.apk"

cp "$BUILD/out/heymelody-widget.apk" "$OUT_APK"
echo "==> 完成: $OUT_APK"
