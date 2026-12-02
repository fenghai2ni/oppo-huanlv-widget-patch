# 欢律小组件（com.heytap.headset 17.6.5 补丁版）

[![Compile Check](https://github.com/fenghai2ni/oppo-huanlv-widget-patch/actions/workflows/ci.yml/badge.svg)](https://github.com/fenghai2ni/oppo-huanlv-widget-patch/actions/workflows/ci.yml)
[![Build APK](https://github.com/fenghai2ni/oppo-huanlv-widget-patch/actions/workflows/build.yml/badge.svg)](https://github.com/fenghai2ni/oppo-huanlv-widget-patch/actions/workflows/build.yml)

仓库：<https://github.com/fenghai2ni/oppo-huanlv-widget-patch>

在原版「欢律」APK 内部植入了桌面小组件 + 常驻通知，用于**不打开 App 就能看电量、切降噪模式**，并在**每次连上耳机后自动恢复上次设定的模式**。

成品：`欢律小组件.apk`（27.2 MB，已用 v2/v3 签名）

---

## 一、安装

1. **先卸载手机上的原版欢律**（签名不同，无法覆盖安装）。
   卸载会清空 App 内本地数据：已配对列表、EQ 设置、个性化听感等。
2. 安装 `欢律小组件.apk`。小米会提示"未知来源"，允许即可。
3. 打开一次「欢律小组件」图标（桌面新增的那个），完成三件事：
   - 授予通知权限
   - 启动常驻通知
   - 看一眼模式表 —— 默认已按本机实测下标填好，**换别的机型才需要重新校准**（见第三节）
4. 到系统设置里给这个 App 打开：**自启动**、**后台弹出界面**、**省电策略→无限制**。
   不开自启动的话，"连接后自动恢复模式"可能不触发。

---

## 二、使用

**桌面上会有两个图标，各管各的，互不影响：**

| 图标 | 作用 |
|---|---|
| **欢律** | 原版 App，耳机详情、EQ、固件等全部功能，跟以前一样 |
| **欢律小组件** | 本补丁的设置页：看状态、配置模式表、开关通知 |

两个入口运行在**各自独立的任务栈**里（`MainActivity` 的 `taskAffinity` 是 `com.hl.buds.widget`），
所以点「欢律」永远是原版界面，点「欢律小组件」永远是设置页，不会互相顶掉。
设置页右上角也有「打开欢律」按钮，随时可以跳过去。

### 桌面小组件（4×2）

```
🎧 OPPO Enco Free4                   [切回]
左 78%   右 82%   盒 65%
[深度降噪] [中度降噪] [轻度降噪]
[智能切换] [通透]    [自适应]
```

- 第一行：耳机图标 + 设备名，**右上角只有一个 `切回` 按钮** —— 把音频输出切回这副耳机（多设备抢播放时用，见下节）
- 第二行：三路电量
- 下面 **6 个模式按钮，两行三列**，`weight` 等高铺满，不留空白
- 当前模式蓝底白字
- **没有刷新按钮** —— 状态靠后台 2 秒轮询 + 60 秒闹钟兜底自动更新，不需要手动刷

小组件布局和通知栏是两套独立设计，不一样。

### 通知栏

**折叠态（默认）：**
```
左78
右82   [深度降噪] [中度降噪] [轻度降噪] [智能切换]
盒65
```
左侧电量竖排三行（固定 46dp 宽），右侧 **排在前 4 位**的模式一行。
按钮 36dp 高、最多两行文字，**超过两个字自动断成两行显示**（`深度降噪` → 上行「深度」下行「降噪」）。

> HyperOS 4 起通知卡片变矮，两行信息布局会被裁掉按钮，所以电量改成竖排、按钮改成两行文字。
> 如果系统通知卡片够高、想换回「信息行 + 按钮行」，在设置页「其它 → 通知栏两行显示」打开。

**展开态：**
```
🎧 耳机名              左 78%  右 82%  盒 65%
当前：轻度降噪
[深度降噪][中度降噪][轻度降噪]
[智能切换][通透]    [自适应]
```
显示**排在前 6 位**的模式，当前模式名字直接写出来。

### 切回耳机播放

手机同时连着多个蓝牙音频设备时，新设备连上会自动抢走播放。
小组件标题栏**右上角**有一个 **「切回」** 按钮，点一下尝试把音频切回 OPPO 耳机。
设置页「当前设备」卡片里也有同样功能的「切回耳机播放」按钮，方便测试。

**⚠️ 这个功能受系统限制，不保证可用。** Android 没有给第三方 App 提供切换音频输出的公开接口，
只能反射调用系统隐藏方法 `BluetoothA2dp.setActiveDevice()`，该方法要求系统级权限
`BLUETOOTH_PRIVILEGED`，普通 App 通常会被拒绝。

所以做了三级降级：

1. 反射 `setActiveDevice` —— 成功则提示「已切回耳机播放」
2. 失败则反射 `connect`（重新连一次，多数系统会把最后连上的设备设为活动设备）
3. 都失败则提示「系统不允许切换，请到蓝牙设置里手动选」

点完会弹 Toast 告诉你实际走到了哪一步。

### 状态刷新

三层保障：

1. **前台服务**：连接时每 2 秒轮询，断开后每 5 秒，只有内容真变了才重绘。
2. **闹钟兜底**：`AlarmManager` 每 60 秒唤醒一次，即使服务没跑也能刷小组件。
3. **设置页**：停留时每 1.5 秒重绘一次。

所以在欢律里改了模式，小组件和通知栏 2 秒内跟上；
耳机断开后立刻显示「未连接」、电量变回 `--`，不会留旧数据。

### 自动恢复（锁定模式）

每次耳机连上，把上次点的那个模式重新下发一遍。

原版 App 连上时会自己先切「关闭」，检测到佩戴后又切「通透」——
所以这里不是「发一次就走」，而是**连接后 90 秒内持续盯着**：
发现模式被改掉，等它稳定约 4 秒后纠正回来，最多纠正 6 次，稳定 8 秒收工。

这期间你自己点小组件按钮，会立即取消锁定，不跟你抢。不需要可在设置页关掉。

---

## 三、模式表（7 种模式，可排序可勾选）

实测你这台 OPPO Enco 的完整协议下标：

| 模式 | 下标 | 默认位置 |
|---|---|---|
| 深度降噪 | 4 | 网格 ① |
| 中度降噪 | 5 | 网格 ② |
| 轻度降噪 | 6 | 网格 ③ |
| 智能切换 | 7 | 网格 ④ |
| 通透 | 8 | 网格 ⑤ |
| 自适应 | 11 | 网格 ⑥ |
| 关闭 | 3 | 角标位（当前不显示） |

7 种默认全部启用。**「关闭」被标记为角标位，而小组件右上角只显示「切回」，
所以它既不在网格里、也不会出现在右上角** —— 想用「关闭」，在设置页把它那一行点两下改成 `●`，
它就会顶替第 6 个网格位置。

### 设置页结构

顶部有一条 3dp 蓝色横条，**固定在系统时间栏下方**（targetSdk 36 在 Android 15+ 强制 edge-to-edge，
所以这里手动处理了 `WindowInsets`，页面滚动时内容不会钻进状态栏）。状态栏是浅底深色图标。

从上到下四张卡片：

**① 当前设备** —— 设备名、三路电量、当前模式，右上角「打开欢律」。
下面四行诊断信息，**名称加粗、值常规**：

```
类型      1
模式下标  6
比特值    0000001000000000
上次模式  中度降噪（下标 5）
```

**② 模式切换** —— 7 种模式铺成两行（4 + 3），点一下立即下发，当前模式高亮。

**③ 模式表** —— 每一行：

| 元素 | 作用 |
|---|---|
| `☰` | **按住拖动排序**：拖起时该行浮起跟手，经过的行上下让位，松手才提交顺序。直接决定小组件、通知折叠态/展开态的排列 |
| 名称（带下划线） | 点一下改名，弹窗是页面同款圆角卡片 |
| 下标数字 | 点一下打开校准弹窗 |
| `○` / `●` / `★` | 点一下循环：不显示 → 显示（进网格）→ 设为角标（移出网格）。当前小组件右上角只显示「切回」，角标位不会画模式按钮 |

**④ 其它** —— 三个圆角滑动开关：连接后自动恢复上次模式、常驻通知栏控制、通知栏两行显示。
开是蓝色、关是灰色。

### 校准弹窗

点下标数字打开，标题是「校准「深度降噪」」。弹窗是页面同款白色圆角卡片，
**按钮都画在卡片内部**，不会飘到遮罩上。里面有：

- 当前下标 / 耳机上报下标
- **抓取** —— 把耳机当前上报值填进来（先在欢律里切到目标模式）
- **−** / **+** —— 手动微调
- **试一下** —— 立刻下发，听提示音验证

> 下标显示 `—`（未设置）的模式，点了不会下发任何指令。

---

## 四、技术实现

改动方式：**不重写协议，直接复用 App 内置的 OPPO Melody SDK**。新增代码在 `classes4.dex`，
包名 `com.hl.buds`，与原 App 同进程运行。

| 用途 | 实现 |
|---|---|
| 读电量 / 当前模式 | `DeviceInfoManager.a.a`（公开静态单例）→ `f(mac)` → `DeviceInfo` → `getBatteryInfo()` / `getCurrentNoiseModeInfo()` |
| 切换模式 | 复用 SDK 内部 Intent 契约：`Wa.a.j(ctx, 0x3f6)` + `param_address` + `param_current_noise_mode_info` → `Wa.a.N(ctx, intent)` |
| 连接事件 | 监听 `ACL_CONNECTED`，等 SPP 通道就绪后比对当前模式并下发 |

`0x3f6` 是 `BluetoothService` 的 `param_id`，对应 `setCurrentNoiseReduction`，
最终调用 `HeadsetCoreService.I0(mac, CurrentNoiseModeInfo)`。这条链路走标准蓝牙 SPP，
不依赖任何 OPPO 签名级权限，所以在小米上可用。

下发时 `CurrentNoiseModeInfo` 的 `type` **必须和设备上报的一致**（`getType()`），
所以代码是读设备当前的 type 再回填，而不是写死 1。编码格式为 `[1, type, bitmask…]`。

**没有做的事**：除了下面这一处签名指纹补丁，没有修改原 App 任何既有逻辑。

### 关键补丁：绕过重打包检测（`T.b`）

原版 App 里有个 `RepackagingDetector`（`com.oplus.melody.common.util.T`），
它把**签名证书 DER 的 SHA-256 当作 AES-GCM 密钥**，用来解密硬编码的 appKey / appSecret：

```
T.b(context)                    → SHA-256(当前签名证书)
E.x(密文, T.b(context))          → 解出 API 凭证
```

重签名后指纹变了，解出来全是乱码 → 所有服务端请求鉴权失败 → 拿不到设备白名单
（`WhitelistConfigDTO` → `SupportDeviceConfig`）→ **蓝牙明明连着，App 却扫不到设备、进不了耳机界面**。

补丁把 `T.b` 固定为返回原版证书指纹：

```
49bd5f8f3f687aa3c71e79d570034455d68945c3ec45bb5f186169b8503c8e3e
```

对应原包 831 字节那张证书（`CN=OP, O=OP`）。已用该密钥离线验证，能正确解出全部 5 条密文：

| 明文 | 用途 |
|---|---|
| `&*%earphone-OP7u3423**%$` | 渠道标识 |
| `YyplrVqiOVNdS9TkmnkhgFbQ6uAfyWEQ` | appKey |
| `0d854b42f9bf411e894d7381421bcd1d` | appSecret |
| `c96766a9c30a4fffacf8a6006370ce50` | 备用 key |
| `9f9f2984cc7d41dcba90e216a4f58235` | 备用 key |

补丁落在 `work/orig/smali_classes3/com/oplus/melody/common/util/T.smali`，
原文件备份在 `work/patch/backup/T.smali.orig`。

---

## 五、已知风险

| 项 | 说明 |
|---|---|
| 不能覆盖安装官方版 | 签名不同。以后官方升级需要重新打包 |
| OPPO 账号登录 | 大概率登录不上（`accountsdk` 有自己的签名校验）。不影响降噪/电量/设备识别 |
| 固件 OTA | 可能不可用（同样取决于服务端校验） |
| 点按钮没反应 | 三种可能：①该模式下标未设置（会提示）②耳机未连接 ③进程刚被拉起、SDK 还没初始化（已做 4 秒重试，仍失败就先打开一次 App） |
| 按钮高亮不对 | 下标和实际模式对不上。点下标块打开校准弹窗，用 `−`/`+` 修正或重新「抓取」；搞乱了点「恢复默认模式表」 |
| 电量显示 `--` | 耳机未连接，或该型号上报的电量字段类型不在预期内（代码已做顺序兜底） |
| 通知按钮被裁 | 说明系统卡片比预期更矮。设置页「其它」里关掉「通知栏两行显示」，或告诉我再压高度 |
| 「切回」没效果 | 系统拒绝了 `setActiveDevice`。看 Toast 提示，最后一级会建议去蓝牙设置手动切 |

**如果还是扫不到设备**，按顺序排查：

1. 确认已装的是最新版（`T.b` 补丁版），旧版必然扫不到。
2. 检查 App 的蓝牙权限：设置 → 应用 → 欢律 → 权限 → 「附近的设备」要允许。
3. 杀掉 App 重进，等 10 秒让它重新拉取设备白名单（需要联网）。
4. 若仍不行，用 logcat 抓 `RepackagingDetector` / `Melody` 相关日志发我。

---

## 六、从零复现

仓库里**不含**反编译产物和构建工具链（体积太大，且已被 `.gitignore` 排除）。
原版 APK 已随仓库提供，源码、资源、补丁脚本、签名密钥都在仓库内，可直接复现。

### 1. 原版 APK

仓库根目录已包含 `com.heytap.headset_17.6.5.apk`（26MB），直接用它即可。
换别的版本就替换这个文件，并确认 `work/patch` 里的补丁路径仍然匹配。

### 2. 准备工具链

放到仓库根目录的 `tools/` 下（已被 .gitignore 排除）：

| 文件/目录 | 用途 |
|---|---|
| `jdk-17.0.13+11/` | 编译用 JDK 17 |
| `android-34.jar` | 编译用 android 存根 |
| `apktool_2.11.1.jar` | 反编译 / 回编译 |
| `r8.jar` | 生成 dex |
| `android-14/` | build-tools（zipalign + apksigner） |

### 3. 反编译并打补丁

```bash
java -jar tools/apktool_2.11.1.jar d -f -o work/orig <原版.apk>
python3 work/patch/apply.py
```

`apply.py` 会做三件事（幂等，可重复执行）：

1. 把 `work/patch/res/` 合并进 `work/orig/res/`
2. 在 `AndroidManifest.xml` 里插入 4 个组件声明
3. 替换 `com/oplus/melody/common/util/T.smali` 的 `b()`，固定为原版签名指纹

### 4. 构建

```bash
bash work/patch/build.sh
```

脚本会：编译 Java → d8 生成 dex → apktool 回编译 → 把 dex 塞成 `classes4.dex`
→ zipalign → apksigner 签名。产物输出到仓库根目录。

> 注意：回编译目录默认用 `/d/hlbuild`（**aapt2 不支持中文路径**，不能放在含中文的项目目录里），
> 该路径不可写时会自动退到仓库内的 `.build/`。也可以用环境变量指定：
> `BUILD=/tmp/hlbuild bash work/patch/build.sh`。

### 5. 在线构建（GitHub Actions）

仓库自带 `.github/workflows/build.yml`，可以在云端打包，不用本地装工具链。

**CI 需要原版 APK 作为输入**，三种给法：

| 方式 | 做法 |
|---|---|
| 仓库内文件（当前） | 根目录的 `com.heytap.headset_17.6.5.apk`，直接 Run workflow 即可 |
| Secret 存链接 | Settings → Secrets → `ORIG_APK_URL` 存直链，适合换版本而不想改仓库 |
| 临时给链接 | 触发时在 `orig_url` 填直链，优先级最高 |

优先级：`orig_url` 输入 > `ORIG_APK_URL` Secret > 仓库根目录的 APK 文件。

链接下载到的文件如果校验不通过（不是 zip / 小于 5MB），**会自动回退到仓库里的文件**，
不会因为一个坏链接就中断构建。所以即使配错了 Secret 也能正常出包。

> **必须是直链。** 网盘分享页（蓝奏云、123pan、阿里云盘等）、需要登录的链接、GitHub 的
> Release 网页地址，下载回来都是 HTML 而不是 APK，CI 会报 `zip END header not found`。
>
> 可用的直链举例：
> - GitHub Release 里的附件地址（`https://github.com/<owner>/<repo>/releases/download/<tag>/xxx.apk`）
> - 对象存储的公开地址（OSS / COS / S3，带签名或公开读）
> - 自己的服务器直出文件
>
> 工作流会校验文件头（必须是 `PK`）和大小（> 5MB），不合格会直接报错并打印文件开头内容。

触发方式：Actions → **Build APK** → Run workflow（`tag` 留空会自动用 `v17.6.5-widget.<构建序号>`）。

跑完会做两件事：

1. 把 APK 传到 Artifacts（`huanlv-widget-apk`，保留 90 天）
2. **自动创建 Release** 并把 APK 挂上去（需要 workflow 的 `contents: write` 权限，已配好）

**签名密钥**：仓库里已有 `work/patch/hl.keystore.b64`，构建时自动还原成 keystore 并签名，
所以 CI 出的包和本地包**签名一致，可以直接覆盖升级**。

想换成你自己的密钥，把 base64 存进 Secret `KEYSTORE_B64`（优先级高于仓库文件）：

```bash
base64 -w0 hl.keystore   # 输出粘到 Settings → Secrets → KEYSTORE_B64
```

口令与别名用环境变量覆盖：`KS_PASS`（默认 `hl123456`）、`KEY_ALIAS`（默认 `hl`）。

---

## 七、目录结构

```
.github/workflows/
  ci.yml               # 编译检查：不需要原版 APK，push 时自动跑
  build.yml            # 完整打包 + 自动发 Release，手动触发
work/patch/
  src/com/hl/buds/     # 新增代码
    Melody.java        # SDK 桥接：读电量/模式、下发模式
    Prefs.java         # 模式表、上次模式、各项开关
    Ui.java            # 构建小组件/通知的 RemoteViews
    WidgetProvider.java
    ControlService.java
    ActionReceiver.java
    MainActivity.java  # 设置页
    AudioRoute.java    # 切回耳机播放（反射 A2DP）
    OrigSig.java       # 原版签名指纹
    Res.java           # 资源名查 id
  stub/                # 编译用签名存根（不进 dex）
  res/                 # 布局/图标/颜色
  apply.py             # 自动打补丁
  build.sh             # 一键构建
  hl.keystore.b64      # 签名密钥（base64，构建时自动还原）
work/orig/             # apktool 反编译产物（.gitignore 排除）
tools/                 # 工具链（.gitignore 排除）
RELEASE_NOTES.md       # Release 正文
push_via_api.py        # github.com 不通时用 REST API 推送
```

> ⚠️ **仓库是公开的，签名密钥也在里面。** 这意味着任何人都能签出和你同一个签名的包，
> 从而覆盖安装你的 App。如果在意这一点，自己重新生成一把密钥替换
> `work/patch/hl.keystore.b64`（口令在 `build.sh` 里改），并备份好 —— 换密钥后无法覆盖升级。

---

## 八、推送代码（github.com 连不上时）

如果 `git push` 报 `Failed to connect to github.com:443`，说明 github.com 被网络阻断，
但 `api.github.com` 一般还能访问。这时用 REST API 推送：

```bash
set GITHUB_TOKEN=ghp_xxx
python push_via_api.py
```

token 用 Fine-grained 类型，仓库选 `oppo-huanlv-widget-patch`，
权限勾 **Contents: Read and write**。脚本会逐文件比对 SHA 后更新，
token 只在你的机器和 api.github.com 之间，不经过任何第三方代理。
