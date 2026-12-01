#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
当 github.com:443 连不上（但 api.github.com 能通）时，用 REST API 把本地改动推上去。

准备 token：
    GitHub → Settings → Developer settings → Personal access tokens
    → Fine-grained tokens → Generate new token
    → Repository access 选 "Only select repositories" → oppo-huanlv-widget-patch
    → Permissions → Repository permissions → Contents: Read and write
    → 生成后复制 ghp_xxx / github_pat_xxx

运行（cmd）：
    set GITHUB_TOKEN=你的token
    python push_via_api.py

运行（PowerShell）：
    $env:GITHUB_TOKEN="你的token"
    python push_via_api.py

运行（Git Bash）：
    GITHUB_TOKEN=你的token python push_via_api.py
"""

import base64
import json
import os
import sys
import urllib.error
import urllib.request

OWNER = "fenghai2ni"
REPO = "oppo-huanlv-widget-patch"
BRANCH = "main"
API = "https://api.github.com/repos/%s/%s" % (OWNER, REPO)

# 相对远程有差异的文件
FILES = [
    ".github/workflows/build.yml",
    "work/patch/build.sh",
    "work/patch/hl.keystore.b64",
    "RELEASE_NOTES.md",
    "README.md",
    "push_via_api.py",
]


def token():
    t = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    if not t:
        sys.exit("请先设置 GITHUB_TOKEN 环境变量（见脚本顶部说明）")
    return t.strip()


def call(method, url, payload=None, tok=None):
    data = None
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Authorization", "Bearer %s" % tok)
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    if data is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            body = resp.read().decode("utf-8")
            return json.loads(body) if body.strip() else {}
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:400]
        raise SystemExit("HTTP %s %s\n%s" % (e.code, url, detail))


def remote_sha(path, tok):
    try:
        d = call("GET", "%s/contents/%s?ref=%s" % (API, path, BRANCH), tok=tok)
        return d.get("sha")
    except SystemExit:
        return None


def main():
    tok = token()

    # 先确认 token 有效、仓库可写
    me = call("GET", "https://api.github.com/user", tok=tok)
    print("token 属于: %s" % me.get("login"))

    missing = [f for f in FILES if not os.path.isfile(f)]
    if missing:
        sys.exit("以下文件不存在，请在本仓库根目录运行：\n  " + "\n  ".join(missing))

    for path in FILES:
        with open(path, "rb") as f:
            raw = f.read()
        sha = remote_sha(path, tok)
        payload = {
            "message": ("更新 " if sha else "新增 ") + path,
            "content": base64.b64encode(raw).decode("ascii"),
            "branch": BRANCH,
        }
        if sha:
            payload["sha"] = sha
        res = call("PUT", "%s/contents/%s" % (API, path), payload, tok)
        commit = (res.get("commit") or {}).get("sha", "")[:8]
        print("  %-34s %s  (%d 字节, commit %s)"
              % (path, "更新" if sha else "新增", len(raw), commit))

    print("\n完成。远程 main 已更新。")


if __name__ == "__main__":
    main()
