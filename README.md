# TV APK Remote Installer（电视 APK 远程安装助手）

> 手机扫码上传 APK 到电视并遥控安装，还能把电视上**已安装的应用下载回来**。
> 兼容 Android 4.4 老电视（海信 VIDAA 4.4.2 实测），也适配新版 Android TV / 盒子。
>
> Scan a QR code with your phone to upload APKs to your TV, install them with the
> remote, and download the APKs of apps installed on the TV — works on legacy
> Android 4.4 TVs too.

![License](https://img.shields.io/badge/License-MIT-green) ![Platform](https://img.shields.io/badge/Android-4.4%2B%20TV-orange) ![Build](https://img.shields.io/badge/Gradle-free-blue)

## ✨ 功能

- 📱 手机浏览器**扫码 / 输入网址**上传 APK，带实时进度条（无需装任何手机端 App）
- 🖱️ 手机网页列表直接**「安装到电视」**：点击后电视立即弹出系统安装界面，不用再拿遥控器翻列表
- 🗑️ 手机网页列表直接**删除**电视上已上传的 APK（带确认提示）
- 📺 电视端大字号 UI，遥控器同样可以完成全部操作：**安装 / 打开 / 删除**
- 列表显示解析出的**应用名 + 版本号 + 包名**、大小、时间、安装状态
- 📥 手机端一键**下载电视上已安装应用的 APK**（含系统应用），自动命名 `APP名_包名_版本号.apk`
- 内嵌 HTTP 服务（端口 8899 起自动探测）+ 二维码，无需外网

## 📷 截图

| 电视主界面 | 手机浏览器上传页 |
|---|---|
| ![电视主界面](docs/screenshots/tv-main.png) | ![手机上传页](docs/screenshots/web-upload.png) |

| 遥控器操作菜单 | 系统安装器 |
|---|---|
| ![操作菜单](docs/screenshots/tv-menu.png) | ![系统安装器](docs/screenshots/tv-installer.png) |

| 电视端已安装应用 | 手机端下载已安装应用 |
|---|---|
| ![电视已安装](docs/screenshots/tv-installed.png) | ![手机已安装](docs/screenshots/web-installed.png) |

## 🚀 使用

1. 把 APK 安装到电视（U盘 / `adb install` / 应用商店）
2. 打开应用，电视上显示二维码和 `http://电视IP:8899`
3. 手机连**同一局域网**，扫码进入上传页，选择 APK 上传
4. 在手机网页的"电视上的 APK 文件"列表里点 **「安装到电视」**，电视会立刻弹出系统安装界面，按遥控器确认即可；点 **「删除」** 可删除已上传的 APK（也可在电视端遥控器菜单里操作）
5. 展开网页下方"电视已安装的应用"，点"下载 APK"可以把电视上已有的应用（包括系统应用）下载回手机

> 首次安装 / 安装他人应用前，需要在电视系统设置里开启"允许安装未知来源应用"（Android 8.0+ 上本应用会引导跳转授权页）。
> 受 Android 权限限制，普通应用无法绕过系统安装器静默安装，所以手机点击后电视仍会出现系统安装确认框，按一次确认即可。

## 🔍 为什么"通用 APK"在老电视上装不上？

这个项目源于一个真实问题：**普通方式打出的 APK 在海信等老电视上总是"解析程序包出现问题"**，
而当贝市场推送同一个 APK 却能装。排查（海信 VIDAA 4.4.2 真机 ADB）得到的原因，对其他
电视开发者同样有用：

| 坑 | 说明 | 本项目的做法 |
|---|---|---|
| minSdk 高于 19 | 4.4.2 = API 19，通用模板常把 minSdk 设到 20+，直接"解析包错误" | 兼容版 `minSdkVersion=19` |
| 缺 v1 (JAR) 签名 | 4.4 不认仅 v2 签名的包；新版 Gradle 在 minSdk≥24 时默认不打 v1 | apksigner 显式 `--v1-signing-enabled true --v2-signing-enabled true` |
| native 库 | 老电视多为 32 位（armeabi-v7a） | 纯 Java 实现（NanoHTTPD + ZXing），不依赖任何 .so |
| **AOSP 4.4 安装器只认 `file://`** | `content://` 直接 Unsupported scheme →"解析程序包出现问题" | 7.0 以下用 `file://`，7.0+ 才走 `ContentProvider` |
| **文件权限 0600** | 很多老电视**没有外部存储挂载**（无公共目录可放），私有目录文件安装器读不了 | 存内部目录后 `setReadable(true,false)` 设为 0644 全局可读，目录链补可穿越位（与当贝市场做法一致） |
| targetSdk 降级 | Android 7+ 不允许把 targetSdk≥23 的应用替换为 <23 的版本，安装器笼统报"包已损坏" | 两个构建统一 targetSdk=25 |

## 🛠 自己编译

环境要求（脚本为 Windows Git Bash 编写，Linux/macOS 可自行调整路径转换）：

- Android SDK：`build-tools;35.0.1` + `platforms;android-33`
- JDK 17+（实测 JDK 21，只需 javac/java/keytool/jar）
- Python 3 + Pillow（仅首次生成图标用）

```bash
bash build.sh
```

产出（无 Gradle，直接 aapt2 → javac → d8 → zipalign → apksigner）：

| 产物 | minSdk | 适用 |
|---|---|---|
| `dist/TvApkInstaller_rk3399_v1.5.apk` | 21 | Android 5.0+ 电视/盒子 |
| `dist/TvApkInstaller_hisense_v1.5.apk` | 19 | Android 4.4.x 老电视 |

签名说明：首次构建会自动生成 `keystore/tv.jks`（密码写在 `build.sh` 里，**仅够本地开发使用**，
密钥不进 git）。正式发布请用 keytool 生成自己的密钥并替换。

## ⚠️ 已知问题

- 海信 VIDAA 更新本应用（替换安装）后可能清空私有目录中已上传的 APK，重新上传即可
- 部分电视的文件管理器会抢占 APK 的 `ACTION_VIEW`，本应用已改为直接调用系统安装器规避
- 电视与手机必须在同一局域网；企业/访客 WiFi 的 AP 隔离会导致手机无法访问电视

## 📄 License

[MIT](LICENSE)
