<div align="center">
  <img src="app/src/main/res/drawable-nodpi/bandglance.png" width="96" alt="BandGlance icon" />
  <h1>BandGlance（手环速览）</h1>
  <p>在小米澎湃 OS 融合设备中心的手环卡片中，直接查看今日运动与昨晚睡眠数据，点击直达小米运动健康对应详情页。</p>
  <p>
    <img src="https://img.shields.io/badge/Platform-HyperOS%20%2F%20Android%2014%2B-3DDC84?style=flat-square" alt="Android 14+" />
    <img src="https://img.shields.io/badge/LSPosed-libxposed%20API%20102-6C63FF?style=flat-square" alt="libxposed API 102" />
    <img src="https://img.shields.io/badge/License-MIT-blue?style=flat-square" alt="MIT License" />
  </p>
</div>

## 实机效果

<div align="center">
  <img src="docs/preview.png" width="300" alt="BandGlance 实机效果" />
</div>

## 功能特性

- **五项核心数据一屏速览**：在手环弹窗内展示今日 **卡路里**、**步数**、**活动时长**（均含个人目标与三色进度条）、**活动次数** 及 **昨晚睡眠时长**。
- **与「查找手环」统一风格**：每项指标均为独立卡片按钮，自动对齐「查找手环」的高度（`68dp`）、边距、圆角、图标底盘与字号，复用澎湃 OS 4 原生 `MaterialUtils` 深色玻璃材质。
- **点击直达详情页**：每张指标卡片都可单独点击，自动收起控制中心与手环弹窗，并直接跳转到小米运动健康对应页面：
  - 卡路里 → 卡路里详情页
  - 步数 → 步数详情页
  - 活动时长 → 活动时长（中高强度活动）详情页
  - 活动次数 → 活动次数详情页
  - 昨晚睡眠 → 睡眠详情页
- **锁屏隐私保护**：锁屏状态下自动隐藏所有健康数据并还原原生布局，解锁并打开卡片时实时读取当天已同步的本地记录。
- **过滤午睡与跨天清零**：睡眠记录按醒来日期匹配且仅统计 180 分钟以上的主睡眠；跨午夜后自动清空前一日缓存，未同步项显示 `—`。
- **自动热重载**：基于 libxposed API 102（`autoHotReload=true`），覆盖安装调试版 APK 后无需反复重启宿主应用即可生效。

## 环境要求

- Android 14+（`minSdk 34`）
- 支持 **libxposed API 102** 的 LSPosed 框架
- 已安装 **小米运动健康**（`com.mi.health`）与系统内置 **设备互联 / 互联互通服务**（`com.milink.service`）

### 已验证环境

| 项目 | 版本 / 型号 |
|---|---|
| 系统 | 澎湃 OS 4.0.4.0（Android 17）/ 澎湃 OS 3.0（Android 16） |
| 小米运动健康 | `3.62.0` |
| 设备互联（`com.milink.service`） | `18.2.5.0` / `17.2.10.0` |
| 穿戴设备 | 小米手环 10 / 10 NFC 版（竖屏卡片） |

> 其他版本的小米运动健康或互联互通服务因类名、布局或数据库字段可能存在差异，暂未逐一测试。

## 安装与使用

BandGlance 仅作为 LSPosed 模块运行，没有独立界面和桌面图标。

1. 从 [GitHub Releases](https://github.com/InternetBugs/BandGlance/releases/latest) 下载并安装 BandGlance APK，也可以从本仓库自行构建。
2. 在 LSPosed 管理器中启用 **BandGlance**，确认已勾选以下两项作用域：
   - **小米运动健康**（`com.mi.health`）
   - **设备互联**（`com.milink.service`）
3. 首次启用后重启这两个应用，打开一次小米运动健康等待手环数据同步完成。
4. 解锁手机，下拉控制中心进入融合设备中心，点开手环卡片即可查看；点击任意指标卡片可直达对应详情页。

## 工作原理与隐私说明

- **纯本地只读**：模块不申请任何网络权限，也不导出对外组件。所有数据均在 `com.mi.health:device` 进程内以只读方式查询本地健康数据库。
- **按需跨进程传递**：仅当屏幕已解锁且手环卡片处于展示状态时，`com.milink.service:ui` 才通过定向广播向 `com.mi.health` 请求当日摘要，并校验发送方包名与请求 ID。
- **路由适配**：卡路里、步数、活动次数与睡眠直接使用小米运动健康内置路由；活动时长在 `com.mi.health` 主进程内定向跳转到 `MHStrengthFragment`，若主进程未生效则自动回退到活力指标总览页。

## 本地构建与开发

环境需要 JDK 17 与 Android SDK（`compileSdk 36`）。

```bash
# 运行单元测试并构建调试包
./gradlew testDebugUnitTest assembleDebug

# 覆盖安装到已连接设备（LSPosed API 102 下支持自动热重载）
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

主要代码结构：

- `BandGlanceModule.java`：LSPosed 入口，分别负责 `com.mi.health:device`（数据读取）、`com.mi.health`（活动时长路由）与 `com.milink.service:ui`（卡片挂载与高度适配）的 Hook 及热重载清理。
- `BandPanel.java`：管理手环卡片的挂载、锁屏隐藏/恢复、原生玻璃材质复用、点击跳转与控制中心收起。
- `MetricsView.java`：使用宿主 `Context` 纯代码绘制五张独立卡片按钮、自绘矢量图标与三色进度条。
- `FitnessDatabase.java` / `HealthRecords.java`：只读解析小米运动健康本地汇总与睡眠分段数据。

## 参考与致谢

开发调研阶段参考了以下开源项目对小米运动健康数据结构与互联互通服务界面的探索：

- [HyperBrief](https://github.com/EricFL1998/HyperBrief)
- [WearBridge](https://github.com/799953468/WearBrigde)
- [OHealthBridge](https://github.com/18wake/OHealthBridge)

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
