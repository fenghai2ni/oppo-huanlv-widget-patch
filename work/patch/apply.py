#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
把补丁应用到 apktool 反编译出来的目录（默认 work/orig）。

前置：
    apktool d -f -o work/orig <原版 com.heytap.headset.apk>

用法：
    python3 work/patch/apply.py [--orig work/orig]

做三件事（都是幂等的，重复跑不会出错）：
    1. 把 work/patch/res/ 合并进 <orig>/res/
    2. 在 AndroidManifest.xml 里插入组件声明
    3. 替换 com/oplus/melody/common/util/T.smali 的 b() 方法
"""

import argparse
import io
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))

MARK = "com.hl.buds.MainActivity"

COMPONENTS = '''
        <activity android:name="com.hl.buds.MainActivity" android:exported="true" android:label="@string/hl_app_name" android:taskAffinity="com.hl.buds.widget" android:launchMode="singleTop" android:excludeFromRecents="false" android:theme="@android:style/Theme.Material.Light.NoActionBar">
            <intent-filter>
                <action android:name="android.intent.action.MAIN"/>
                <category android:name="android.intent.category.LAUNCHER"/>
            </intent-filter>
        </activity>
        <receiver android:name="com.hl.buds.ActionReceiver" android:exported="false">
            <intent-filter>
                <action android:name="com.hl.buds.SET_MODE"/>
                <action android:name="com.hl.buds.REFRESH"/>
                <action android:name="com.hl.buds.ROUTE"/>
                <action android:name="com.hl.buds.TICK"/>
                <action android:name="android.bluetooth.device.action.ACL_CONNECTED"/>
                <action android:name="android.bluetooth.device.action.ACL_DISCONNECTED"/>
                <action android:name="android.intent.action.BOOT_COMPLETED"/>
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED"/>
            </intent-filter>
        </receiver>
        <receiver android:name="com.hl.buds.WidgetProvider" android:exported="true">
            <intent-filter>
                <action android:name="android.appwidget.action.APPWIDGET_UPDATE"/>
            </intent-filter>
            <meta-data android:name="android.appwidget.provider" android:resource="@xml/hl_widget_info"/>
        </receiver>
        <service android:name="com.hl.buds.ControlService" android:exported="false" android:foregroundServiceType="connectedDevice"/>
'''

T_SIG = ".method public static b(Landroid/content/Context;)[B"

T_BODY = """.method public static b(Landroid/content/Context;)[B
    .locals 1

    # [HL-PATCH] 固定返回原版签名指纹，保证 E.x 能正确解密 API 凭证
    invoke-static {}, Lcom/hl/buds/OrigSig;->sha256()[B

    move-result-object v0

    return-object v0
.end method"""


def patch_manifest(orig):
    path = os.path.join(orig, "AndroidManifest.xml")
    if not os.path.isfile(path):
        sys.exit("找不到 %s，请先反编译原版 APK" % path)
    with io.open(path, encoding="utf-8") as f:
        s = f.read()
    if MARK in s:
        print("   manifest 已包含组件，跳过")
        return
    idx = s.rfind("    </application>")
    if idx < 0:
        sys.exit("manifest 里找不到 </application>")
    s = s[:idx] + COMPONENTS + s[idx:]
    with io.open(path, "w", encoding="utf-8") as f:
        f.write(s)
    print("   manifest 已插入 4 个组件")


def patch_tsmali(orig):
    path = os.path.join(
        orig, "smali_classes3", "com", "oplus", "melody", "common", "util", "T.smali")
    if not os.path.isfile(path):
        print("   找不到 T.smali，跳过（可能是别的版本，路径不同）")
        return
    with io.open(path, encoding="utf-8") as f:
        s = f.read()
    if "OrigSig" in s:
        print("   T.b 已打过补丁，跳过")
        return
    start = s.find(T_SIG)
    if start < 0:
        print("   找不到 T.b 方法，跳过")
        return
    end = s.find(".end method", start)
    if end < 0:
        sys.exit("T.smali 结构异常：找不到 .end method")
    end += len(".end method")
    s = s[:start] + T_BODY + s[end:]
    with io.open(path, "w", encoding="utf-8") as f:
        f.write(s)
    print("   T.b 已固定为原版签名指纹")


def copy_res(orig):
    src = os.path.join(HERE, "res")
    dst = os.path.join(orig, "res")
    if not os.path.isdir(dst):
        sys.exit("找不到 %s，请先反编译原版 APK" % dst)
    n = 0
    for base, _, files in os.walk(src):
        for name in files:
            sp = os.path.join(base, name)
            rel = os.path.relpath(sp, src)
            dp = os.path.join(dst, rel)
            os.makedirs(os.path.dirname(dp), exist_ok=True)
            shutil.copy2(sp, dp)
            n += 1
    print("   已合并 %d 个资源文件" % n)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--orig", default=os.path.join(ROOT, "work", "orig"),
                    help="apktool 反编译目录，默认 work/orig")
    args = ap.parse_args()
    orig = os.path.abspath(args.orig)
    if not os.path.isdir(orig):
        sys.exit("目录不存在：%s" % orig)

    print("应用补丁到 %s" % orig)
    copy_res(orig)
    patch_manifest(orig)
    patch_tsmali(orig)
    print("完成。接下来： bash work/patch/build.sh")


if __name__ == "__main__":
    main()
