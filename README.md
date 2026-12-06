<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="112" height="112" alt="FGO 队伍羁绊图标" />
</p>

<h1 align="center">FGO 队伍羁绊计算器（Android 独立版）</h1>

<p align="center">
  面向 Fate/Grand Order 国服/日服的原生 Android 队伍羁绊最优编队求解工具，基于 Kotlin + Jetpack Compose 构建。
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%208.0%2B-2C6860?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.1-7F52FF?style=flat-square" alt="Kotlin" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/License-AGPL--3.0-blue?style=flat-square" alt="AGPL-3.0" />
</p>

---

## 核心特性

- **精确羁绊求解引擎（三路径协同 + 证明最优）**
  - 内置 `CE-First`、`CE-Stream` 与 `General Branch-and-Bound` 三路径求解器，支持成本感知上界剪枝、满破/冠位助战帕累托支配剪枝与完整独立复算校验。
  - 完整支持 **冠位戴冠战（Grand Battle）** 职阶限制、冠位从者双羁绊礼装槽（`equip1 + equip3`）及自动冠位分配。
  - 自动考虑 **省 COST 留空礼装换高星从者** 与 **低 COST 礼装补位**（如 `5 COST +50` 英灵肖像、`9 COST +2%` 英灵极点）。
- **面向实战的编队筛选与展示**
  - **全分段结果展示 & 自由位去重**：按羁绊分段完整展示候选队伍（不止最优一段），除手动固定位外不限制自由从者与自由礼装的摆放位置，无条件 `+5%` 礼装统一归并显示。
  - **排除已满羁绊从者**：一键排除账号中已达当前羁绊上限（含未喂梦火 `10/10–14/14` 及 `15/15`）的从者，支持弹窗核对完整满绊名单，同时保留已喂梦火未满上限（如 `14/15`）与手动固定槽位。
  - **助战礼装候选限定**：支持限定助战自由位仅从指定礼装中选择，贴合实际好友助战池。
  - **羁绊礼装清爽归类**：自动过滤非当前活动的往期活动限定礼装，并将同效果纪念系列（21 张 `英灵极点 +2%`、7 张 `英灵逢魔 FSN+10%`、10 张 `英灵肖像 +50`）合并展示与一键排除/限定。
- **开箱即用的数据与账号导入**
  - 默认内置国内镜像源（`data-cn.chaldea.center` / `api.atlas.chaldea.center` / `static.atlas.chaldea.center`），同步基础从者、礼装、关卡与活动数据。
  - 支持直接导入国服/日服 `toplogin` 抓包文件（纯文本 JSON / Base64 / URL 编码 / 原始请求体），纯本地离线解析，不上传任何账号信息。

## 快速上手

1. 前往 [Releases](https://github.com/Fightingshine/fgo-bond-calculator/releases) 下载最新 APK 并安装（要求 Android 8.0 / API 26 及以上）。
2. 打开 App，点击右上角 **数据更新** 同步基础游戏数据。
3. 点击右上角 **抓包导入** 导入 `toplogin` 抓包文件，自动识别持有从者、羁绊等级/梦火上限、冠位从者、持有礼装与御主 COST。
4. 在 **队伍** 页选择关卡（或自定义基础羁绊），按需固定主手/助战、开启 **排除满绊** 或设置 **助战礼装** 候选，点击 **求解最大羁绊** 即可查看全分段最优方案。

## 项目结构

```text
fgo-bond-calculator/
├── core/   # 纯 Kotlin JVM 核心模块：数据编译与同步、抓包解码、FGO 羁绊规则、三路径求解器与单元测试
├── app/    # Android Compose 应用模块：编队页、结果页、从者/礼装/关卡选择器、抓包导入与数据更新界面
└── docs/   # 架构设计规范与实施计划文档
```

## 本地构建与测试

环境要求：JDK 17、Android SDK（API 34，Build Tools 35.0.0）。

```bash
# 运行核心规则与求解器单元测试
./gradlew :core:test

# 构建调试版 APK（产物位于 app/build/outputs/apk/debug/app-debug.apk）
./gradlew :app:assembleDebug
```

Windows PowerShell 下请将 `./gradlew` 替换为 `.\gradlew.bat`。

> 本工程 Gradle 仓库已默认优先配置阿里云国内镜像源并保留官方源回退，可直接稳定构建。

## 致谢与声明

- 本项目的游戏数据结构、羁绊加成规则及界面交互深度参考了优秀开源项目 [Chaldea](https://github.com/chaldea-center/chaldea) 与 [Atlas Academy](https://atlasacademy.io/)，特此致谢。
- 本项目为非官方开源工具，仅用于编队羁绊数值计算。Fate/Grand Order 相关游戏数据与图像素材版权归 TYPE-MOON / FGO PROJECT 所有。

## 开源协议

本项目采用 [GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE) 协议开源。
