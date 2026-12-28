<div align="center">

# PsCanvas Classic

[![declauded](https://raw.githubusercontent.com/delip/declauded/main/declauded.svg)](https://github.com/delip/declauded)

**面向 ColorOS 平板 PsCanvas 的经典二、三分屏、全景交互与布局记忆增强模块**

[查看 Release](https://github.com/duoxini/pscanvasfix/releases) · [问题反馈](https://github.com/duoxini/pscanvasfix/issues)

</div>

![PsCanvas Classic 模块管理页](assets/readme/manager-v1.5.png)

## v1.6.3 更新

- 二分屏通过菜单替换应用时，保留当前分屏比例。
- 修复管理页误报“需要重新打开多窗口”，返回管理页时刷新模块状态。
- 飞牛 OS App 主界面在窄分屏下跟随用户的屏幕方向设置，需在 LSPosed 中额外勾选飞牛（`com.trim.app`）。

## 功能

- 恢复经典三分屏宽画布，并同步画布槽位、任务启动边界与实际窗口边界；
- 支持二、三分屏多指捏合进入全景、外扩退出与全景单击保护；
- 支持拖动二、三分屏分隔条调整相邻窗口大小；
- 保存分屏组合时记忆窗口布局，已添加到桌面的二分屏组合在拖动分隔条松手后自动更新比例；
- 修复飞牛 OS App 的二分屏比例记忆失效，支持「使用技巧」「翻译」等符合条件的兼容全屏应用调节窗口大小；
- 通过目标组件结构与能力检测适配，不以固定版本号或 APK 哈希作为启用门槛；
- 提供 Material 3 管理页，用于查看模块状态、兼容性与基础诊断信息。

## 使用要求

| 项目 | 要求 |
|---|---|
| 设备 | ColorOS 平板，且系统包含 PsCanvas 多窗口组件 |
| Android | Android 13 或更高版本（APK 最低要求） |
| 框架 | 支持现代 libxposed API 的 LSPosed 环境 |
| 目标组件 / 作用域 | `com.oplus.pscanvas` |

二分屏调整、保存与快捷方式恢复，以及 v1.6.2 修复的飞牛 OS App 退出视频播放后比例重置问题，均已在 OPD2413 的 ColorOS 17（`17.0.0.103(CN01)`）和原厂多窗口组件 `260826`（`versionDate`）上完成横屏实测。其他组件构建仍会自动检测，请以管理页显示的运行与验证状态为准。

## 安装

1. 从 [Releases](https://github.com/duoxini/pscanvasfix/releases) 下载 APK；
2. 安装或覆盖安装 `PsCanvas Classic`；
3. 在 LSPosed 中启用模块，作用域选择 `com.oplus.pscanvas`。使用飞牛窄分屏方向修复时，同时勾选飞牛（`com.trim.app`）；
4. 模块启用后，打开系统分屏即可生效。

> GitHub 自动生成的 `Source code.zip` 与 `Source code.tar.gz` 是源码归档，不是安装包。

## 问题反馈

如果系统更新后功能异常，请通过 [Issue](https://github.com/duoxini/pscanvasfix/issues/new/choose) 提供设备型号、ColorOS 与 Android 版本、LSPosed 与模块版本、复现步骤、相关日志及截图。目标组件版本信息可从模块管理页的“基础信息”中复制。

## 许可证

本项目中由 duoxini 持有版权或有权授权的代码、文档和素材采用 [MIT + No Capture（MITNC-1.1）](LICENSE)，属于源码可见许可，排除条款按行为适用。条款见[上游 v1.1 原文](https://github.com/the-shop/mitnc/blob/v1.1/LICENSE)。已发布版本继续适用其发布时的许可。

第三方组件继续适用各自的许可，详见 [第三方声明](THIRD_PARTY_NOTICES.md)。
