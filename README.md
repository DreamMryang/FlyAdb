**中文** | [English](README_EN.md)

# FlyAdb

FlyAdb 是一款运行在 Android 端的多模块 **ADB / Fastboot** 综合管理工具，支持 **Wi-Fi 无线调试**与 **USB OTG 直连**，将设备连接、应用管理、文件互传、交互终端、Scrcpy 实时投屏及 Fastboot 刷机等常用能力集成于同一应用内。

> [!TIP]
> 无需自行编译，可直接前往 [Releases](https://github.com/DreamMryang/FlyAdb/releases) 下载最新版本 APK 安装体验。

---

## 主要功能

- **设备连接与发现**
  - 支持 Wi-Fi ADB 无线连接与 Android 11+ 无线调试配对码配对。
  - 支持 mDNS 实时发现、局域网网段并发扫描以及 USB OTG 直连（ADB / Fastboot）。
  - 支持最近连接设备记录与快速重连。
- **设备信息与电源控制**
  - 查看已连接设备的基本信息，支持常规重启、Recovery、Bootloader / Fastboot 等多种重启模式。
- **应用管理与分发**
  - **远端应用管理**：浏览、搜索与分类目标设备已安装应用，支持启动、强行停止、冻结/启用、导出 APK 及卸载。
  - **本机应用提取安装**：浏览本机已安装的用户应用，一键提取 APK 并安装到目标设备；也支持直接选择本机 APK 文件安装。
  - **在线下载推送**：支持通过 HTTP/HTTPS 链接下载资源，自动安装 APK 或推送至设备指定路径。
- **文件管理与日志**
  - **双栏文件管理器**：本机与远端设备双栏目录浏览，支持多选互传、新建目录、重命名、查看详情与删除。
  - **日志与诊断**：支持远端 `logcat` 系统日志实时查看（按行数与日志级别过滤）及应用内错误诊断日志查看与复制。
- **交互终端、投屏与遥控**
  - **双模式终端**：支持 ADB Shell 与 Fastboot 交互命令终端，提供历史命令记录与 Fastboot 快捷控制。
  - **Scrcpy 实时投屏**：集成 Scrcpy 音视频实时投屏，支持触控坐标映射、悬浮导航键、文本输入及流畅/均衡/高清画质调节。
  - **遥控器与截图**：提供方向盘、电源、音量及多媒体按键注入面板，支持远端设备一键截图预览与保存。
- **Fastboot 刷机工具**
  - 基于 USB OTG 提供 Fastboot 镜像刷写、启动、A/B 槽位切换等功能，并支持超大镜像的 Sparse 稀疏自动分片。

---

## 界面预览

| 设备连接 | 无线配对 | 局域网发现 | 工作台 | 设置 |
| :---: | :---: | :---: | :---: | :---: |
| <img src="screenshot/Screenshot_20261130_110233.png" width="180" alt="设备连接" /> | <img src="screenshot/Screenshot_20261130_110320.png" width="180" alt="无线配对" /> | <img src="screenshot/Screenshot_20261130_110328.png" width="180" alt="局域网发现" /> | <img src="screenshot/Screenshot_20261130_110347.png" width="180" alt="工作台" /> | <img src="screenshot/Screenshot_20261130_110355.png" width="180" alt="设置" /> |

---

## 项目架构

项目采用 Gradle 多模块架构：

- `:app`：应用入口、Jetpack Compose (Material 3) 界面与各业务模块交互层。
- `:core`：Wi-Fi/USB ADB 与 USB Fastboot 会话管理、mDNS/局域网扫描、下载管理、持久化与多语言基础设施。
- `:scrcpy`：Scrcpy 服务端部署、控制协议序列化与 `MediaCodec` 音视频解码渲染。
- `:fastboot`：Fastboot 线协议实现与 `libsparse` 稀疏镜像解析分片引擎。

---

## 构建说明

- **运行要求**：Android 7.0（API 24）及以上。
- **构建环境**：JDK 21、Android Gradle Plugin 9.1.1、Android SDK 37。
- **本地构建**：使用 Android Studio 打开项目，或在项目根目录执行：

```bash
./gradlew assembleDebug
```

---

## 特别感谢

FlyAdb 的诞生离不开开源社区的无私分享。本项目在已有优秀开源项目的基础上迭代与演进，在此向以下开源项目的作者与所有贡献者致以诚挚的感谢——正是你们的探索与高质量实现，为本项目的诞生提供了坚实的技术参考与灵感来源：

- **[sky22333/skyadb](https://github.com/sky22333/skyadb)**：感谢 SkyAdb 在移动端 ADB 工具设计与实现上的宝贵参考。
- **[termux/termux-app](https://github.com/termux/termux-app)**：感谢 Termux 团队在 Android 终端环境与底层交互实践上的长期深耕与开源贡献。
- **[DP-Hridayan/aShellYou](https://github.com/DP-Hridayan/aShellYou)**：感谢 aShellYou 在现代 Android Material 设计与 ADB/Shell 交互体验上的优秀探索。

---

## 开源协议与第三方组件

本项目基于 **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)** 协议开源。

项目中集成或衍生了以下第三方开源组件（均与 GPL-3.0 兼容，并保留其原有许可证声明）：

- **`:fastboot` 模块**：衍生自 [fastboot-kt](https://github.com/rhythmcache/fastboot-kt)（Apache-2.0），保留其原有许可证与来源声明（详见 `fastboot/LICENSE` 与 `fastboot/UPSTREAM.txt`）。
- **`:scrcpy` 内置服务端**：内置预编译 `scrcpy-server-v5.0.1`，来自 [Genymobile/scrcpy](https://github.com/Genymobile/scrcpy)（Apache-2.0）。
