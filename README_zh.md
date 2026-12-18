<div align="center">
  <img src="docs/assets/icon.svg" width="96" height="96" alt="TailDroid logo">

  # TailDroid

  *又一个基于 Root 的全功能 Android Tailscale 客户端。*

  [![CI](https://img.shields.io/github/actions/workflow/status/kmou424/TailDroid/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/kmou424/TailDroid/actions/workflows/ci.yml)
  [![Release](https://img.shields.io/github/v/release/kmou424/TailDroid?style=flat-square)](https://github.com/kmou424/TailDroid/releases)
  [![Android](https://img.shields.io/badge/Android-12%E2%80%9317-3DDC84?style=flat-square&logo=android&logoColor=white)](#环境要求)
  [![License](https://img.shields.io/badge/License-PolyForm--Noncommercial--1.0.0-blue?style=flat-square)](LICENSE)

  [English](README.md) · **简体中文**

  [核心特性](#核心特性) · [环境要求](#环境要求) · [安装方式](#安装方式) · [命令行工具](#命令行工具) · [从源码构建](#从源码构建)
</div>

---

TailDroid 在已 Root 的 Android 设备上直接运行面向移动端适配的 `tailscaled`，不占用系统 `VpnService`，并附带 Rust 控制程序与伴侣应用。

## 核心特性

- **不占 `VpnService` 的 Root 网络** — 通过内核 TUN（`tailscale0`）与 Linux 策略路由（`ip rule`）处理流量，Tailnet 与 MagicDNS 各自支持内核 / 用户态模式，支持按应用 UID 分流，可与 Root TPROXY 代理共存。
- **面向 Android 移动端的 `tailscaled` 适配** — 基于锁定版本的上游 `tailscaled` 源码构建并合入 Android 适配：以事件驱动的 `portlist` 与 RTNL TUN 监听取代 1 Hz 空闲轮询，支持双栈 Wi-Fi / 蜂窝网络切换、464XLAT 候选过滤、遵循 Private DNS 的 Exit Node DoH（经 `dnsproxyd` 转发）、热点共享 DNS 排除，并保留 Wi-Fi 下的 `portmapper`。
- **事件驱动的 Rust 控制层（`taildroid-ctl`）** — 由单个静态编译的 Rust 程序通过 Linux `inotify` 与 `pidfd` 监管 `tailscaled`，负责开机就绪等待、崩溃退避重启与 LocalAPI 配置更新，无需 shell 轮询。
- **双主题伴侣应用** — 支持在运行时切换 **Miuix** 与 **Material 3** 主题，提供节点管理、Exit Node 与子网路由、延迟检测、Taildrop（自动接收与系统分享）、诊断自检、日志查看与快捷设置磁贴。
- **二合一安装包** — 以单个 APK 发布，可在 KernelSU、Magisk 或 APatch 中直接刷入以同时安装 Root 模块与伴侣应用，后续版本支持在应用内更新模块。

## 环境要求

- 已 Root 的 `arm64-v8a`、`x86_64` 或 `armeabi-v7a` 设备，系统版本 **Android 12–17**（SDK 31–37）
- **KernelSU**、**Magisk** 或 **APatch**

> [!NOTE]
> 需要与 `mihomo` 等 Root TPROXY 代理内核共存？请参阅 [Root TPROXY 共存指南](docs/guides/tproxy-coexistence.md)。

## 安装方式

1. 运行 `adb shell getprop ro.product.cpu.abi` 获取主 ABI，前往 [GitHub Releases](https://github.com/kmou424/TailDroid/releases) 下载匹配的 `TailDroid-<version>-<ABI>.apk`。
2. 在 **KernelSU**、**Magisk** 或 **APatch** 中将该 APK 作为模块刷入，同步安装 Root 模块与伴侣应用。
3. 重启一次设备，打开 **TailDroid**，授予 Root 权限并登录你的 Tailnet。

> [!TIP]
> 后续版本更新时，既可以再次直接刷入，也可以作为普通 APK 覆盖安装后，在 **设置 → 守护进程与状态** 中更新内置 Root 模块。

## 命令行工具

`taildroid-ctl` 是用于守护进程控制、配置与诊断的 Root 命令行工具：

```sh
taildroid-ctl status --json          # 查看运行状态、设备能力与当前配置
taildroid-ctl doctor --json          # 环境就绪自检
taildroid-ctl start | stop | restart # 受监管的生命周期控制
taildroid-ctl config get [KEY]       # 读取 runtime.conf
taildroid-ctl config set KEY VALUE   # 校验并应用配置变更
taildroid-ctl split-tunnel sync      # 同步应用 UID 分流策略规则
taildroid-ctl logs daemon --lines 200
```

## 从源码构建

需要准备 **Go 1.27+**、**Rust 1.100+**（`aarch64-unknown-linux-musl`、`x86_64-unknown-linux-musl`、`armv7-unknown-linux-musleabi`、`mold`、`clang`）、**JDK 21**、**Android SDK**（`platforms;android-37.2`、`build-tools;36.1.0`、`ndk;30.0.16248370`）、**Python 3**、**just** 与 **shellcheck**。

```bash
just test            # 运行 Rust、Python 与 Kotlin 单测及 ktlint 检查
just verify debug    # 构建并校验 Debug 二合一 APK
just verify release  # 构建、签名并校验 Release 二合一 APK
```

> [!IMPORTANT]
> Release 构建依赖完整 Git 提交历史（浅克隆需先执行 `git fetch --unshallow`）以及本地 `app/keystore.properties`（`keystore.path`、`keystore.password`、`key.alias`、`key.password`）。架构文档、ADR 与实测报告见 [docs/README.md](docs/README.md)。
