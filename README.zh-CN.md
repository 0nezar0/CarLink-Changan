<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/carlink-box-mark-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/carlink-box-mark-light.svg">
  <img alt="CarLink Box Lite 标志" src="docs/assets/carlink-box-mark-light.svg" width="130">
</picture>

# CarLink Box Lite

**CarPlay 与 Android Auto 合二为一，适用于 Android 4.4 及更高版本的旧车机。**

[English / العربية](README.md) · **简体中文**

[功能](#功能) · [要求](#要求) · [安装](#安装) · [反馈](#反馈) · [致谢](#致谢)

</div>

本分支是面向旧车机的 **CarLink Box Lite**：在硬件允许的范围内，界面和选项与正式版保持一致，支持 Android 4.4 及更高版本。如果您的车机是 Android 7.1 或更高版本，更适合使用[正式版](https://github.com/0nezar0/carlink-releases/releases)。

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/home-ar.png" alt="主页"></td>
    <td width="50%"><img src="docs/screenshots/settings-ar.png" alt="设置"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/changan-ar.png" alt="长安及类似车型的功能"></td>
    <td><img src="docs/screenshots/android-auto-ar.png" alt="Android Auto 等待界面"></td>
  </tr>
</table>

图片来自应用在电脑上的测试（阿拉伯语界面），并非实车拍摄。

## 功能

- **CarPlay 与 Android Auto 合二为一：** 支持有线和无线，自动识别手机类型。
- **盒子：** 无需 AutoKit 自带应用即可使用 AutoKit 盒子（如 Carlinkit CPC200），也支持 AI Box。
- **无线连接方式：** 同一 Wi-Fi（或有线网络）、车机热点和 Wi-Fi Direct，可自动选择。
- **Android Auto 车机服务器：** 如果手机 Android Auto 开发者设置中已开启“Start head unit server”，且手机与车机在同一网络，也可通过它连接，无需蓝牙。
- **悬浮面板：** 切换手机、调暗屏幕、调整界面大小，并可按百分比自定义。
- **音乐：** 手机重新连接后或语音助手结束后可继续播放（可选），导航播报时自动降低音量。
- **长安及类似车型：** 在支持的系统上隐藏悬浮状态栏；在任何车型上都可从屏幕边缘滑出导航栏。两者都需要无障碍权限。
- **方向盘按键**、日夜模式、设置备份、诊断页面和报告。
- **直接在车机上运行 Android Auto**，无需手机，前提是车机已安装 Android Auto 应用。
- **11 种语言。**

## 要求

- **车机：** Android 4.4 或更高版本，ARM 处理器（32 位或 64 位）。有些车机显示的 Android 版本高于实际版本。
- **手机：** iPhone（CarPlay）或 Android 手机（Android Auto），使用数据线，或使用蓝牙和 Wi-Fi 无线连接。

部分功能取决于车机的 Android 版本和硬件，并非所有旧车机都能使用全部功能。**建议先用数据线连接。**

## 安装

1. 将 APK 复制到车机（不是手机）并安装。如有提示，请允许安装未知来源的应用。
2. 打开 CarLink Box Lite，完成首次设置。
3. 用数据线连接手机；无线连接时，在手机的蓝牙列表中选择 CarLink。

包名为 `com.carlink.app.legacy`，可与正式版同时安装。

## CarPlay 说明

本应用**未经 Apple 或 Google 认证**。现成的 APK 包含从公开固件中提取的实验性 CarPlay 配件身份，不保证 iOS 更新后 CarPlay 仍可使用。本仓库的源代码不包含这些文件；没有这些文件的构建无法通过 CarPlay 认证。

## 反馈

请在 [GitHub Issues](https://github.com/0nezar0/carlink-releases/issues) 报告问题，并注明 Android 版本、车机型号、手机型号和连接方式。附上诊断报告前请先检查其内容。

## 致谢

- [CarLink](https://github.com/F-e-n-y-x/CarLink)，作者 **F-e-n-y-x**：正式版的基础，本版也使用了其中部分代码。
- [DiPlay Legacy](https://github.com/chery-coder/DiPlay-Legacy-Android)，作者 **chery-coder**：在旧版 Android 上运行的引擎。
- **shihabal3amri** 的 [DiPlay](https://github.com/shihabal3amri/DiPlay) 和 [DiAuto](https://github.com/shihabal3amri/DiAuto)，以及 [xcertplay](https://github.com/shilapi/xcertplay) 和 [Open Headunit](https://github.com/michaelreid/OpenHeadunit)。

## 许可证

CarPlay 引擎采用 [GNU GPL-3.0](LICENSE)。Android Auto 接收端以及来自 CarLink 的代码采用 [GNU AGPL-3.0](docs/licenses/DiAuto-AGPL-3.0.txt)。全部声明见 [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md)，分发修改版时请保留这些声明。

CarPlay 是 Apple Inc. 的商标，Android Auto 是 Google LLC 的商标。本项目与这两家公司没有任何关联。
