<div align="center">

<img src="design/icon-rounded.png" width="128" height="128" alt="ScannerX 图标">

# ScannerX

**完全在设备上运行的文档扫描与 PDF 工具箱。**

扫描、裁剪、文字识别、PDF 处理，iOS 与 Android 均为纯原生应用。<br>
没有账号，没有云端，没有广告，没有跟踪。

[![Release](https://img.shields.io/github/v/release/amemiya02/ScannerX?color=17171a&label=release)](https://github.com/amemiya02/ScannerX/releases/latest)
[![Android CI](https://github.com/amemiya02/ScannerX/actions/workflows/android.yml/badge.svg)](https://github.com/amemiya02/ScannerX/actions/workflows/android.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-17171a.svg)](LICENSE)
![iOS 27+](https://img.shields.io/badge/iOS-27%2B-000000?logo=apple&logoColor=white)
![Android 10+](https://img.shields.io/badge/Android-10%2B-34a853?logo=android&logoColor=white)
![Swift 6](https://img.shields.io/badge/Swift-6-f05138?logo=swift&logoColor=white)
![Kotlin 2.5](https://img.shields.io/badge/Kotlin-2.5-7f52ff?logo=kotlin&logoColor=white)

[English](README.md) · **简体中文**

[下载](#下载) · [功能](#功能) · [截图](#截图) · [从源码构建](#从源码构建) · [架构](#架构)

</div>

<p align="center">
  <img src="ios/screenshots/zh/01-library.png" width="24%" alt="iOS 文档库">
  <img src="ios/screenshots/zh/03-page-editor.png" width="24%" alt="iOS 页面编辑">
  <img src="android/screenshots/zh/01-library.png" width="24%" alt="Android 文档库">
  <img src="android/screenshots/zh/04-toolbox.png" width="24%" alt="Android PDF 工具箱">
</p>

## 为什么做 ScannerX

多数扫描应用会上传你的文档，把基础功能锁在订阅后面，界面还是一层跨平台的网页壳。ScannerX 的做法正好相反：

- **从结构上保证隐私。** 扫描、文字识别和所有 PDF 操作都在设备上完成，文档不会被上传。应用唯一的网络请求，是向 GitHub 查询有没有新版本，而且可以关闭。
- **真正的原生应用。** iOS 用 SwiftUI 和系统框架，Android 用 Jetpack Compose 和 Material 3。两端之间没有跨平台中间层，各自的外观和操作都符合所在平台的习惯。
- **功能完整，全部免费。** 扫描、文字识别、可搜索 PDF 导出和十个 PDF 工具全部开放，没有任何付费项。

## 功能

| | |
| --- | --- |
| **扫描** | 系统文档相机自动识别纸张边缘、自动拍摄并矫正透视。也可以导入照片、文件或已有的 PDF，导入的照片同样会自动检测边缘。 |
| **编辑** | 拖动四个角点裁剪，拖动时有放大镜辅助对齐。支持旋转、滤镜（原图、增强、灰度、黑白）、拖拽排序、增删页面。所有编辑都是非破坏性的，随时可以重新调整。 |
| **文字识别** | 设备端识别中文和英文。可以按页面里的文字搜索整个文档库，也可以从任意页面复制文字。 |
| **导出** | 带不可见文字层的可搜索 PDF、JPEG 图片或纯文本，页面尺寸和画质可选。 |
| **PDF 工具箱** | 合并 · 拆分与提取 · 页面整理 · 压缩 · 添加密码 · 解除密码 · 水印 · PDF 转图片 · 图片转 PDF · 提取文字（扫描件自动识别）。 |
| **语言** | 简体中文和英文，跟随系统语言。 |
| **更新** | 应用会在 GitHub Releases 上检查新版本。Android 端在应用内下载、校验并安装；iOS 端跳转到发布页。 |

## 截图

### iOS

<p align="center">
  <img src="ios/screenshots/zh/01-library.png" width="19%" alt="文档库">
  <img src="ios/screenshots/zh/02-document.png" width="19%" alt="文档">
  <img src="ios/screenshots/zh/03-page-editor.png" width="19%" alt="页面编辑">
  <img src="ios/screenshots/zh/04-toolbox.png" width="19%" alt="工具箱">
  <img src="ios/screenshots/zh/06-library-dark.png" width="19%" alt="深色模式下的文档库">
</p>

### Android

<p align="center">
  <img src="android/screenshots/zh/01-library.png" width="19%" alt="文档库">
  <img src="android/screenshots/zh/02-document.png" width="19%" alt="文档">
  <img src="android/screenshots/zh/03-page-editor.png" width="19%" alt="页面编辑">
  <img src="android/screenshots/zh/04-toolbox.png" width="19%" alt="工具箱">
  <img src="android/screenshots/zh/05-library-dark.png" width="19%" alt="深色模式下的文档库">
</p>

## 下载

在 [Releases 页面](https://github.com/amemiya02/ScannerX/releases/latest)下载最新版本。

| 平台 | 文件 | 说明 |
| --- | --- | --- |
| Android 10 及以上 | `ScannerX-<版本号>.apk` | 打开文件即可安装。之后的版本可以在应用内直接更新。 |
| iOS / iPadOS 27 及以上 | `ScannerX-<版本号>-unsigned.ipa` | 未签名。需要用 [AltStore](https://altstore.io)、[Sideloadly](https://sideloadly.io) 等工具以自己的 Apple ID 签名安装，或者[从源码构建](#ios-1)。 |

ScannerX 没有上架 App Store 和 Google Play。

## 从源码构建

```sh
git clone https://github.com/amemiya02/ScannerX.git
cd ScannerX
```

### iOS

需要 Xcode 27 和 [XcodeGen](https://github.com/yonaskolb/XcodeGen)（`brew install xcodegen`）。Xcode 工程由 `ios/project.yml` 生成，不纳入版本库。

```sh
cd ios
xcodegen generate
open ScannerX.xcodeproj          # 真机运行前，在 Signing & Capabilities 里选择自己的开发团队

# 命令行构建与测试
xcodebuild test -project ScannerX.xcodeproj -scheme ScannerX \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build
```

模拟器没有相机，“扫描”在模拟器里会改为从相册选择。

### Android

需要 JDK 21 和 Android SDK（API 36）。用 Android Studio 打开 `android/` 目录，或者使用命令行：

```sh
cd android
./gradlew assembleDebug           # 构建 debug APK
./gradlew testDebugUnitTest       # 单元测试
./gradlew connectedDebugAndroidTest   # 设备端测试，需要真机或模拟器
./gradlew assembleRelease         # release APK（R8 与资源压缩）
```

release 构建使用 `~/.scannerx/keystore.properties` 描述的密钥签名（也可以用环境变量 `SCANNERX_KEYSTORE_PROPERTIES` 指定文件），文件里包含 `storeFile`、`storePassword`、`keyAlias`、`keyPassword` 四项。没有这个文件时 release 构建会直接失败，避免误用错误的密钥签名；如需改用 debug 密钥签名，加上 `-Pscannerx.allowDebugSigning=true`。

> [!NOTE]
> 应用内更新只能覆盖安装签名相同的版本。自己构建的 APK 无法被本仓库发布的版本覆盖更新。

## 架构

```
ScannerX
├── ios/        Swift 6 · SwiftUI · SwiftData        （XcodeGen 工程）
├── android/    Kotlin · Jetpack Compose · Room      （Gradle 工程）
└── design/     应用图标源文件
```

两端的设计和功能一致，但不共享代码，各自直接调用所在平台的框架。

| | iOS | Android |
| --- | --- | --- |
| 语言 | Swift 6，严格并发检查 | Kotlin 2.5，协程 |
| 界面 | SwiftUI（Liquid Glass） | Jetpack Compose，Material 3 |
| 存储 | SwiftData | Room，DataStore |
| 扫描 | VisionKit 文档相机 | ML Kit Document Scanner |
| 边缘检测与文字识别 | Vision | ML Kit Text Recognition（设备端） |
| 图像处理 | Core Image，ImageIO | Android 图形接口，Coil |
| PDF | PDFKit，Core Graphics，Core Text | `PdfRenderer`，`PdfDocument`，PdfBox-Android |

两端共同遵循的设计：

- **非破坏性编辑。** 每一页都同时保存未改动的原图和渲染后的成品图。裁剪、旋转、滤镜只作为参数保存，之后可以随时修改，不会损失画质。没有任何编辑的页面，成品图是原图的逐字节拷贝，避免第二次有损压缩。
- **耗时工作不占用主线程。** 图像处理、文字识别和 PDF 操作都在后台执行。缩略图按显示尺寸解码，进入有内存上限的缓存。
- **可搜索的 PDF。** 识别出的文字以不可见图层的形式与页面图像对齐绘制，导出的 PDF 在任何阅读器里都能搜索和选中文字。
- **压缩不做隐瞒。** “轻度”只重新优化内嵌图片，文字和矢量内容保持不变。更强的级别把页面栅格化为 JPEG，文件最小，但页面会变成图片。如果结果不比原文件小，就保留原文件。

## 隐私

ScannerX 没有统计分析，没有崩溃上报，没有广告 SDK，也没有账号系统。文档、识别出的文字和设置只保存在应用的私有存储里，只有在你导出或分享时才会离开设备。

应用会访问 `api.github.com` 查询新版本，每天最多一次。在 Android 上，当你选择更新时，还会从 GitHub 下载安装包。自动检查可以在设置里关闭。

## 参与贡献

欢迎提交 issue 和 pull request。提交 pull request 之前，请运行所改动平台的测试，并保证面向用户的文字同时有英文和简体中文两个版本。

## 许可证

[MIT](LICENSE)
