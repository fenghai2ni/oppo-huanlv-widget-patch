#!/usr/bin/env bash
# 欢律小组件补丁 —— 一键构建
# 用法: bash build.sh
set -e

# ---- 路径配置 ----
PROJ="$(cd "$(dirname "$0")" && pwd)"                 # work/patch
ROOT="$(cd "$PROJ/../.." && pwd)"                     # 项目根目录
TOOLS="$ROOT/tools"
BUILD="/d/hlbuild"                                    # 纯英文路径，aapt2 不支持中文路径
JDK="$TOOLS/jdk-17.0.13+11"
AJ="$TOOLS/android-34.jar"
APKTOOL="$TOOLS/apktool_2.11.1.jar"
BT="$TOOLS/android-14"
R8="$TOOLS/r8.jar"

export PATH="$JDK/bin:$PATH"

echo "==> 1/7 编译存根"
mkdir -p "$PROJ/build/stub"
javac -source 8 -target 8 -nowarn -encoding UTF-8 -bootclasspath "$AJ" \
      -d "$PROJ/build/stub" $(find "$PROJ/stub" -name "*.java")

echo "==> 2/7 编译实现"
rm -rf "$PROJ/build/src" "$PROJ/build/dex"
mkdir -p "$PROJ/build/src" "$PROJ/build/dex"
javac -source 8 -target 8 -nowarn -encoding UTF-8 -bootclasspath "$AJ" \
      -classpath "$PROJ/build/stub" -d "$PROJ/build/src" \
      $(find "$PROJ/src" -name "*.java")

echo "==> 3/7 d8 生成 dex"
java -cp "$R8" com.android.tools.r8.D8 --min-api 24 --lib "$AJ" \
     --classpath "$PROJ/build/stub" --output "$PROJ/build/dex" \
     $(find "$PROJ/build/src" -name "*.class")

echo "==> 4/7 同步源码树到 $BUILD/orig"
mkdir -p "$BUILD/out"
cp -a "$ROOT/work/orig/." "$BUILD/orig/"

echo "==> 5/7 apktool 回编译"
java -jar "$APKTOOL" b "$BUILD/orig" -o "$BUILD/out/unsigned.apk"

echo "==> 6/7 合并 classes4.dex"
python - "$BUILD" "$PROJ" <<'PY'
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
"$BT/zipalign.exe" -p -f 4 "$BUILD/out/merged.apk" "$BUILD/out/aligned.apk"
java -jar "$BT/lib/apksigner.jar" sign \
     --ks "$BUILD/hl.keystore" --ks-pass pass:hl123456 \
     --key-pass pass:hl123456 --ks-key-alias hl \
     --min-sdk-version 24 \
     --out "$BUILD/out/heymelody-widget.apk" "$BUILD/out/aligned.apk"
java -jar "$BT/lib/apksigner.jar" verify "$BUILD/out/heymelody-widget.apk"

cp "$BUILD/out/heymelody-widget.apk" "$ROOT/欢律小组件.apk"
echo "==> 完成: $ROOT/欢律小组件.apk"
