# FGO 队伍羁绊计算器（Android 独立版）设计规范

- **日期**：2026-12-03（Rev 5 — 完成 Codex `gpt-6.2-sol` Round 1–4 全部阻断项闭环修订）
- **工程目录**：`E:\chat\fgo_bond_app`
- **目标平台**：Android（原生 Kotlin + Jetpack Compose，Material 3，`minSdk = 26`，`targetSdk = 34`，`compileSdk = 34`，`buildToolsVersion = "35.0.0"`）
- **参考权威基线**：`E:\chat\chaldea`（commit `4dd9911c6b1284c9b0c9da9af1698d41a690b0a5` + 工作树中已合入的 `solver.dart` / `design.md` / `identity_ascension_test.dart` 5% 归并与 `<5%` 过滤改动）
- **开发分工**：
  - **后端核心 `:core`（模型、规则、国内数据同步与裁剪编译、抓包解码与账号仓库、手动计算与精确求解器、全部 JVM 单元测试）**：由 **Codex (`gpt-6.2-sol`)** 负责实现。
  - **Android UI 层 `:app`（Jetpack Compose 1:1 复刻 Chaldea 界面）与整机装配**：按本文档接口契约对接 `:core` 并完成 APK 构建验证。

---

## 1. 目标与核心约束

1. **基础数据与 Chaldea 严格同源**：
   - 默认面向**国服（B 服 / CN）**，主静态数据直接拉取 Chaldea 官方国内镜像 `https://data-cn.chaldea.center`，关卡按需完整阶段接口默认走 Chaldea 国内反代 `https://api.atlas.chaldea.center`，头像资源默认走 `https://static.atlas.chaldea.center`。
   - 用户可直接输入从 Chaldea 查到的关卡 ID（如 `94137202`）并选择阶段；区服实装参考默认选 `CN`，可切换 `JP` / `关卡关闭日期`（与 Chaldea 完全同构）。
2. **国内网络直连与离线优雅降级**：
   - 全部核心数据端点默认国内直连，并支持在设置页自定义镜像与自动回退国际源；
   - Gradle 依赖、插件与 Wrapper 全部配置国内镜像源（阿里云 Maven + 腾讯云 Gradle 镜像）；
   - 头像加载失败不阻断流程，回退到本地星级/职阶色块卡片占位；关卡远端拉取失败保留所选关卡引用供重试，并提供显式的「自定义基础羁绊」模式。
3. **支持个人抓包数据导入（`toplogin`）**：
   - 完整对齐 Chaldea `FateTopLogin` 与 `ImportHttpPage` 语义，支持文件导入与剪贴板粘贴，自动提取御主等级、好友码、持有从者、羁绊等级、羁绊上限（含玛修基数 5）、冠位从者、已解锁灵衣与持有礼装。
4. **求解器定制规则与证明域定义**：
   - **自由礼装最低门槛**：`kMinFreeCeBondRate = 50`（5%），跳过低于 5% 的自由礼装（2.5% `9406010`、2% 英灵极点、未满破 1%–4%、高绊关 `bond > 1000` 下的 `+50` 英灵肖像），**手动固定礼装不受此过滤**。
   - **5% 礼装统一归并一类**：自有位全部无条件全体 `+5%` 自由礼装（含自有位 `9403520` 午茶）归并为一个 5% 效果类；助战位无条件全体 `+5%` 同样归并为一类，而 `9403520` 在助战位提供 `+15%`，保留为独立 `+15%` 助战类。
   - **`provenOptimal` 证明域**：明确定义为“在**经本节 `<5%` 过滤与单类 5% 归并后的自由候选空间**内已证明达到最大总羁绊”（详见 §5.2 证明域说明与理论反例边界）。
5. **界面与 Chaldea 1:1 一致**：
   - 主界面完全复刻 Chaldea `FormationBondPage`（[formation_bond.dart](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/formation_bond.dart)）与 `BondSolverResultsTab`（[results.dart](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/solver/results.dart)）的顶部「编队 / 结果」双 Tab、分组卡片顺序、交互弹窗和诊断区；「抓包导入」与「数据更新」作为 TopAppBar 右侧二级入口。

---

## 2. 工程架构与锁定工具链

### 2.1 双模块划分

```text
E:\chat\fgo_bond_app\
├── settings.gradle.kts              # 国内镜像仓库（阿里云 Google/Public/GradlePlugin + 官方兜底）+ include(":core", ":app")
├── build.gradle.kts                 # 根插件版本锁定
├── gradle.properties                # JVM 堆内存、AndroidX、nonTransitiveRClass、配置缓存
├── local.properties                 # sdk.dir=E\:\\Android_SDK\\android-sdk-windows（不入 git）
├── gradlew / gradlew.bat            # 完整提交的 Gradle Wrapper
├── gradle/wrapper/
│   ├── gradle-wrapper.jar
│   └── gradle-wrapper.properties    # 腾讯云 Gradle 8.9 镜像 + distributionSha256Sum 校验
├── core/                            # 【Codex gpt-6.2-sol 负责】纯 Kotlin/JVM 后端（零 Android 依赖）
│   └── src/
│       ├── main/kotlin/com/fgo/bond/core/
│       │   ├── model/               # 完整领域模型、持久化快照、HostConfig 与错误载荷
│       │   ├── rules/               # IndividualityMatcher, RestrictionChecker, BondRules, BondEffectExtractor, BondEventInspector
│       │   ├── data/                # ChaldeaSyncClient, ChaldeaDatasetCompiler(Gson JsonReader), RecoverableDatasetStore, QuestResolver
│       │   ├── sniff/               # TopLoginDecoder, TopLoginAccountExtractor, DefaultAccountRepository
│       │   └── solver/              # BondNumericKernel, ManualBondCalculator, SolverConcreteScorer, CeIdentityMatcher, CombinationCounter, CandidatePreparer, CeFirstSolver, CeStreamSolver, GeneralBranchBoundSolver, GrandFormationSolver, FormationBondSolver
│       └── test/kotlin/com/fgo/bond/core/
└── app/                             # 【Android Compose UI 层】
    └── src/main/kotlin/com/fgo/bond/app/
        ├── MainActivity.kt
        ├── di/AppContainer.kt
        ├── state/                   # FormationOptionStore, MainViewModel
        └── ui/                      # theme, components, pickers, team, results, importdata, sync
```

### 2.2 本机可复现工具链锁定（已核验 AAR 元数据零冲突）

本机实测：`java = 22.0.1`，本地 SDK（`E:\Android_SDK\android-sdk-windows`）已安装 `platforms/android-34`、`platforms/android-36` 与 `build-tools/35.0.0`。以下版本组合已逐一核验兼容矩阵与 AAR `minCompileSdk=34` 门槛：

- **Gradle Wrapper**：`8.9`（兼容 JDK 22 与 AGP 8.7.2），腾讯云镜像 `https://mirrors.cloud.tencent.com/gradle/gradle-8.9-bin.zip` 并固定官方 `distributionSha256Sum`。统一使用 `.\gradlew.bat`。
- **Android Gradle Plugin**：`8.7.2`
- **Kotlin / kotlinx-serialization / Compose Compiler 插件**：`2.1.21`（三者同版本）
- **JDK 与字节码目标**：在当前本机 JDK 22 上运行 Gradle，不触发 `jvmToolchain` 自动下载；统一设置 `JavaVersion.VERSION_17` 与 `JvmTarget.JVM_17`。
- **Android SDK 目标**：`compileSdk = 34`、`targetSdk = 34`、`minSdk = 26`、`buildToolsVersion = "35.0.0"`。
- **核心依赖锁定**：
  - `:core`：`kotlinx-coroutines-core:1.9.0`、`kotlinx-serialization-json:1.7.3`、`com.google.code.gson:gson:2.11.0`、`com.squareup.okhttp3:okhttp:4.12.0`、`junit-jupiter:5.11.3`（测试另含 `okhttp3:mockwebserver:4.12.0`）。
  - `:app`：`androidx.compose:compose-bom:2024.09.03`（Compose UI/Runtime/Foundation `1.7.3`、Material 3 `1.3.0`）、`androidx.core:core-ktx:1.13.1`、`androidx.activity:activity-compose:1.9.3`、`androidx.lifecycle:lifecycle-runtime-ktx:2.8.7`、`androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7`、`io.coil-kt:coil-compose:2.7.0`。
- **Task 1 门禁**：必须显式执行 `.\gradlew.bat :app:checkDebugAarMetadata` 验证全部传递依赖图无 `minCompileSdk > 34` 冲突。

---

## 3. 国内直连游戏数据同步与编译规范（`core/data/`）

### 3.1 端点配置（`HostConfig`）与回退顺序

```kotlin
@Serializable
data class HostConfig(
    val dataPrimary: String = "https://data-cn.chaldea.center",
    val dataFallback: String = "https://data.chaldea.center",
    val atlasApiPrimary: String = "https://api.atlas.chaldea.center",
    val atlasApiFallback: String = "https://api.atlasacademy.io",
    val atlasAssetPrimary: String = "https://static.atlas.chaldea.center",
    val atlasAssetFallback: String = "https://static.atlasacademy.io"
)
```

- **静态分片库**：一次同步事务内冻结 `version.json` 清单；若单分片下载回退到 `dataFallback`，返回字节仍须匹配冻结清单中的 `size`/`hash`（或 `minSize`/`minHash`）。
- **关卡查询固定回退链**：
  - 元数据 `resolveQuestMetadata(questId, hosts)`：`本地内置 wars 索引` → `国内 {atlasApiPrimary}/nice/JP/quest/{id}` → `国际 {atlasApiFallback}/nice/JP/quest/{id}` → `NotFound / NetworkError`；
  - 完整阶段 `resolveQuestPhase(questId, phase, hosts)`：**`本地内置 questPhases` → `本地按需缓存 quest_cache/{id}_{phase}.json` → `国内 {atlasApiPrimary}/nice/JP/quest/{id}/{phase}` → `国际 {atlasApiFallback}/nice/JP/quest/{id}/{phase}` → `SummaryOnly（本地有 questPhaseDetails 摘要时） / NotFound / NetworkError`**。
- **头像与图标**：Coil 磁盘缓存优先 → `atlasAssetPrimary` → `atlasAssetFallback` → 本地星级/职阶色块占位，绝不阻断计算。

### 3.2 关卡三层区分（元数据 / 阶段摘要 / 完整阶段）

严格对齐 [quest.dart:432,2087](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/quest.dart#L432) 与 [formation_bond.dart:1032-1095](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/formation_bond.dart#L1032-L1095)：

1. **`QuestMetadata`**（来源：`wars.*.json` 的 `spots[].quests` 或 `/nice/JP/quest/{id}`）：含 `id`, `nameCn`, `warId`, `chapterNameCn`, `type`, `afterClear`, `phases`, `phasesNoBattle`, `openedAt`, `closedAt`, `logicEventId`；用于输入裸 ID 校验与阶段选择（`phasesNoBattle` 禁用不可选）。
2. **`QuestPhaseSummary`**（来源：`questPhaseDetails.*.json`）：含 `questId`, `phase`, `bond`；仅用于完整阶段未就绪时的基础羁绊预览，**不可直接进入求解器**。
3. **`QuestPhaseData`（完整阶段）**：含 `id`, `phase`, `nameCn`, `chapterNameCn`, `warId`, `type`, `afterClear`, `bond`, `openedAt`, `closedAt`, `questIndividuality`, `restrictions`, `isUseGrandBoard`, `grandBoardInitPos`, `logicEventId`, `phases`, `phasesNoBattle`, `isCustom`。
   - **`questIndividuality` 派生规则**：若存在 `phaseIndividuality`，以 `battleBg.individuality` 为底，先加入所有非负值，再按每个负值 `-x` 移除 `x`；否则用顶层 `individuality`。

### 3.3 必需分片清单、流式摄取与技能/身份裁剪顺序

同步器按 `version.json` 的 `fv.key` 筛选以下必需分片（`mappingData` 仅当 `filename == "mappingData.1.json"` 且确认仅含 `skill_detail`/`td_detail` 时跳过，否则兜底摄取全部 `mappingData` 分片）：

1. **`constData`** (`constData.json`)：`constants.maxFriendShipUpRatio`、`userLevel`（`lv -> maxCost`）、`cnReplace`、`subEvents`。
   - `svtIdToCollectionRemapByRegion`（如 `90086001 -> {CN: 102022, TW: 302023}`）作为源码内置映射常量直接移植；`svtAllowedExtraPassives` 与 `sameQuestRemap` 不参与羁绊求解或按 ID 查关重定向。
2. **`baseFunctions`** (`baseFunctions.json`) & **`baseSkills`** (`baseSkills.json`)：
   - `baseFunctions` 保留最小函数索引：`funcId -> (isBondFunc, bondFuncData)`；
   - `baseSkills` 保留最小技能索引：`skillId -> (name, actIndividuality, skillSvts: List<SkillSvtRef(svtId, num, priority, condLimitCount, strengthStatus)>, functions)`——保留 `skillSvts` 供按 `(svtId, num, priority)` 查找关联条件（[skill.dart:246](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/skill.dart#L246)）。
   - **基表补全方向（严格对齐 [skill.dart:263](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/skill.dart#L263)、[func.dart:185](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/func.dart#L185)）**：若当前条目本身已完整（技能条目含 `type`、函数条目含 `funcType`），直接使用当前条目不查基表；**仅当条目缺失 `type` 或 `funcType` 时**，才读取 `baseSkills` / `baseFunctions` 中对应记录，并以**基表中的同名字段覆盖当前记录**（避免与源码方向相反）。
   - **严禁提前丢弃无羁绊技能引用**：
     - **礼装身份标记（裁剪前计算）**：在读取礼装全部原始技能（按上条规则完成基表补全）时，立即计算 `hasTraitBondEffect: Boolean`（只要礼装任意原始技能含 `servantFriendshipUp` 函数且 `functvals` 或 `getOverwriteTvalsList()` 非空即为 `true`），存入 `CraftEssenceData.hasTraitBondEffect`，供 `BondCeIdentity.requiresUniqueOwnedIdentity` 直接读取，**严禁从普通/满破激活后的效果反推身份**（[bond_rules.dart:69-80](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/bond_rules.dart#L69-L80)）。
     - **礼装普通/满破激活技能**（[servant.dart:1110-1125](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/servant.dart#L1110-L1125)）：按 `skill.svt.num` 分组、组内按 `priority` 升序排列；筛选出**全部**满足 `condLimitCount == (mlb ? 4 : 0)` 的技能列表，若该筛选结果非空则替代该组，若为空则回退保留该组全部技能（不把 `priority` 当单胜者筛选）。随后从激活技能中提取 `servantFriendshipUp` 效果（含大流士肖像 `9401060` `self → TEAM` 修正）。
     - **从者 `extraPassive` 活动被动**（[bond_rules.dart:183-197](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/bond_rules.dart#L183-L197)）：跳过 `skillId == 970663`（梦火 15 绊被动）；先保留每个从者全部 `extraPassive` 的 `(skillId, num, priority, startedAt, endedAt, validEventIds /* 含 eventId 与 script.otherValidEventId */, bondEffects)`，即使某高优先级技能 `bondEffects` 为空也**必须保留其 `(num, priority, 时间窗, validEventIds)` 占位记录**，确保按 `num` 取最高 `priority` 胜者时高优先级非羁绊技能仍能正确覆盖低优先级羁绊技能。
3. **`servants`** (`servants.*.json`) + **`wiki.servants`** (`wiki.servants.*.json`) + **`entities`** (`entities.json`)：
   - 从者保留：`id`, `collectionNo`, `name`, `classId`, `type`（含 `isUserSvt` 变身例外判定）, `rarity`, `cost`, `traits`, `traitAdd(eventId, limitCount, traits)`, `ascensionAdd(individuality, individuality2, overwriteCost)`, `profile.costume(id, battleCharaId, costumeCollectionNo, name, overwriteCost, individuality)`, `extraPassive`（按上条规则保留）, `extraAssets.faces`, `script.transformInfo.saveTransform`。
   - `wiki.servants` 裁剪保留 `collectionNo -> releasedAt`（供 `QUEST_CLOSED_AT` 沿 `collectionNo` 向前查找上一有效日期，[wiki_data.dart:77](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/wiki_data.dart#L77)）。
   - `entities` 裁剪为最小字典 `id -> EntityBrief(name, faceUrl)`，供变身实体与头像回退。
4. **`craftEssences`** (`craftEssences.*.json`)：保留全部礼装的 `id`, `collectionNo`, `name`, `rarity`, `cost`, `lvMax`, `faceUrl`, `isRegionSpecific`, `hasTraitBondEffect` 以及普通/满破已激活的羁绊效果列表。
5. **`mappingData`** + **`mappingPatch`**：深度递归合并 `mappingPatch` 覆盖 `mappingData`，仅提取 `svt_names`, `ce_names`, `entity_names`, `event_names`, `war_names`, `quest_names`, `costume_names`, `skill_names`, `trait`, `event_trait`, `entity_release`, `costume_release`, `svt_trait_release`。
6. **`wars`** (`wars.*.json`) + **`questGroups`** (`questGroups.json`) + **`questPhases`** (`questPhases.*.json`) + **`questPhaseDetails`** (`questPhaseDetails.*.json`)：
   - `wars` 保留 `id`, `name`, `longName`, 原始 `eventId`, `flags`（用于 `eventReal`：当 `flags` 含 `mainScenario` 或 `id` 处于主线区间时 `eventReal = null`，**不读取 `extraWarEventMapping`**，[war.dart:177](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/war.dart#L177)）, `groups(id, questType, questAfterClear)` 及 `spots[].quests` 元数据；
   - `questGroups` 按原始顺序保留 `type == eventQuest` 条目构建 `eventQuestGroups`；`logicEventId` 先取 `war.eventReal`，为空时取 `eventQuestGroups` 中首个非零匹配（不要求 `events[eventId]` 存在，[quest.dart:255](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/quest.dart#L255)）。
7. **`events`** (`events.*.json`) + **`campaigns`** (`campaigns.json`)：
   - 按 `_fixGameData` 从两张表同时移除 `71543`、`71558`；
   - 保留 `id`, `name`, `shortName`, `startedAt`, `endedAt`, `campaignQuests(questId, phase, isExcepted)` 与 `campaigns` 中 `target == questFriendship` 的项（`idx`, `calcType`, `value`, `targetIds`, `warIds`, `warGroupIds`），其余庞大子树由 `JsonReader.skipValue()` 直接跳过。

### 3.4 实装参考、灵基回退与 Campaign 完整合同

- **`hasCostume` 特性 ID**：固定为 **`2780`**（[common.dart:938](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/common.dart#L938)）。
- **实装参考解析（`BondReleaseRules`）**：
  - `QUEST_CLOSED_AT`：无有效关闭时间（`quest == null || closedAt <= 0 || closedAt >= kNeverClosedTimestamp (1800000000)`）时回退为 `JP`；有效时对自由从者按 `releasedAt <= quest.closedAt` 过滤（`releasedAt <= 0` 未知日期保留），而礼装实装、灵衣白名单、`hasCostume` 特性均按 **`JP` 规则**解析（[bond_rules.dart:89-158](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/bond_rules.dart#L89-L158)）。
  - `entityRelease.ofRegion(region)`：非 JP 地区自由候选查询时，表缺失或为空抛出 `ValidationError.ReleaseTableUnavailable(region)`；
  - `costumeRelease.ofRegion(region)`：缺失或为空时按“未设灵衣白名单”处理；此时 `ascensionLimits` 除 `0..4` 与所有 `costumeCollectionNo > 0` 灵衣的 `battleCharaId` 外，还必须纳入 `ascensionAdd.individuality2` 与 `ascensionAdd.overwriteCost` 中经 `playableLimit` 校验合法的额外灵基键（[bond_rules.dart:108-125](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/bond_rules.dart#L108-L125)）；非空时仅允许 `0..4` 与白名单内 `battleCharaId`。
  - `svtTraitRelease`：检查 `2780` 时，地区表缺失则放行，显式为空白名单则移除 `2780`。
  - **`getAscended` 逐级回退规则**（[servant.dart:703-745](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/servant.dart#L703-L745)、[bond_rules.dart:138](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/bond_rules.dart#L138)）：查询 `individuality2` 时严格按以下三级顺序查找——① `ascension[limit]` → ② `costume[limit]` → ③ 将 `limit` 转换为另一种灵衣键（`costume.id <-> battleCharaId`）后查 `costume[mappedKey]`；**每一级若返回空列表均视为未命中、继续向下回退**，仅当三级全部未命中时才回退到默认 `svt.traits`（`overwriteCost` 同理按三级查找首个非空值，全部未命中回退 `svt.cost`）；`traitAdd` 中 `limitCount == -1` 匹配全部灵基，其他值按 `battleCharaToLimitCount(limit)` 比较。
- **Campaign 完整匹配、排序与计分合同**（[formation_bond_calc.dart:65-95](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/formation_bond_calc.dart#L65-L95)、[event.dart:320](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/event.dart#L320)、[bond_rules.dart:160-180](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/bond_rules.dart#L160-L180)）：
  - **自定义基础羁绊模式（`quest.isCustom == true`）显式跳过全部 Campaign 发现与计分，同时也跳过全部从者活动被动（含时间窗覆盖 0 的技能）**。
  - 真实关卡发现条件：
    1. `event.startedAt < quest.closedAt && event.endedAt > quest.openedAt`（时间端点相等即排除）；
    2. `event.isCampaignQuest(quest.id)`（**不按 `quest.phase` 匹配**）：先在 `campaignQuests` 中找首个满足 `entry.questId == quest.id && entry.phase == 0` 的条目，若找到直接返回 `!entry.isExcepted`；仅当未找到此类条目时，按源码直接返回 `campaignQuests.any { it.questId == 0 }`（不读取该全局兜底条目的 `isExcepted` 或 `phase`）；
    3. `campaign.target == questFriendship`；
    4. `campaign.warIds.isEmpty || quest.warId in campaign.warIds`；
    5. `campaign.warGroupIds.isEmpty || war.groups.any { it.id in campaign.warGroupIds && it.questAfterClear == quest.afterClear && it.questType == quest.type }`。
  - 默认开关：已有同 `(eventId, idx)` 用户开关优先继承，否则默认为 `quest.closedAt < kNeverClosedTimestamp`；面板与键排序按 `event.startedAt` 降序。
  - 从者计分：当 `campaign.targetIds.isEmpty || svtId in campaign.targetIds` 时生效；`ADDITION` 贡献 `max(0, value)`，`MULTIPLICATION` 贡献 `max(0, value - 1000)`，`FIXED_VALUE / NONE` 贡献 `0`；**`enableEvent`（活动技能开关）仅控制从者 `extraPassive` 活动被动，绝不关闭已启用的 Campaign**。
  - 对比时间端点：从者活动被动为闭区间 `passive.startedAt <= quest.closedAt && passive.endedAt >= quest.openedAt`。

### 3.5 共享状态统一加锁、流式编译与可恢复提交协议

- **全仓储共享状态统一加锁**：`DatasetRepository` 维护单一 `storeMutex: Mutex`，覆盖**所有修改或清扫磁盘状态的操作**，包括 `syncFromRemote()` 全事务、`loadLocal()` 的启动恢复与孤立文件清扫，以及 `clearRawCache()`，彻底杜绝并发清缓存或启动清扫删掉正在进行的 `raw_cache/` 或 `raw_staging/<txId>/`：
  - `syncFromRemote()` 若在 `storeMutex` 上发现已有同步运行中，立即发射 `DatasetSyncProgress.AlreadyRunning` 并结束；
  - `clearRawCache()` 获取 `storeMutex`（或同步进行中立即返回 `ClearCacheResult.BUSY`，不阻塞破坏同步事务）；
  - 同事务内支持对相同 `version.json` 的 `forceFull = true` 同版本重编译（靠唯一 `<txId>` 区分新旧快照文件名）。
- **同步事务流程**：冻结 `version.json` → 创建 `raw_staging/<txId>/` → 并发上限 3 流式写盘并校验大小与 MD5（单分片上限 `32 MB`，重试 2 次，哈希不匹配带 `?t=` 重试 1 次；备用源分片仍匹配冻结清单）→ 迁入 `raw_cache/` → `Gson JsonReader` 流式编译写入 `snapshots/bond_dataset_<timestamp>_<txId>.json.gz.tmp`（解压上限 `64 MB`）→ `fsync` → 移入 `snapshots/bond_dataset_<timestamp>_<txId>.json.gz` → 执行不可取消的两代指针提交临界段。
- **两代指针提交临界段、回读失败恢复与取消语义**：
  - 指针文件 `datasets/active_dataset.json` 包含 `{ "generation": Long, "versionTimestamp": Long, "snapshotFile": String, "sha256": String, "byteLength": Long }`；
  - **进入提交段前检查**：新快照文件落盘并 `fsync` 完成后、进入提交临界段之前，先在 `storeMutex` 内执行 `currentCoroutineContext().ensureActive()`；若此时已取消，立即清理本次 `.tmp` 与 `raw_staging/<txId>/`，不修改 `active_dataset.json` / `active_dataset.prev.json` 与 `StateFlow`，向上抛出 `CancellationException`。
  - **不可取消提交临界段（`storeMutex` 内 `withContext(NonCancellable)`）**：将「备份旧主指针 → 原子替换主指针 → 回读校验 → 发布 `StateFlow`」作为一个不可中途取消的原子提交段顺序执行：
    1. 若当前 `active_dataset.json` 存在且有效，先复制为 `datasets/active_dataset.prev.json` 并 `fsync`；
    2. 将 `generation + 1` 的新指针写入 `datasets/active_dataset.json.tmp` 并 `fsync`；
    3. 优先 `Files.move(tmp, active, ATOMIC_MOVE, REPLACE_EXISTING)` 替换 `datasets/active_dataset.json`；不支持时保留 `active_dataset.prev.json` 与上一代快照不动，再执行同卷 `REPLACE_EXISTING`；
    4. 立即从磁盘回读新 `active_dataset.json` 并校验 JSON 解析、快照反序列化与对应快照 `sha256`；
    5. **回读校验失败恢复**：立即将 `active_dataset.prev.json` 恢复写回 `active_dataset.json`（若恢复写回亦失败，则删除已损坏的新 `active_dataset.json` 使其失效，确保下次重启 `loadLocal()` 确定性回退 `active_dataset.prev.json`），保持内存 `StateFlow` 仍为旧代，并向下游发射 `DatasetSyncProgress.Error`；
    6. **回读校验通过**：立即将新代 `CompactBondDataset` 发布到内存 `StateFlow`，至此提交临界段完成。
  - **段内与段后取消边界**：
    - 若外部在提交临界段**执行期间**触发取消，因受 `NonCancellable` 保护，临界段必完整收尾（要么全部成功并使磁盘与 `StateFlow` 一致切换至新代，要么回读失败回滚至旧代），**严禁产生“主指针已换而回读未过或内存仍为旧代”的半提交状态**；
    - 临界段成功退出后若发生取消，新代快照与内存 `StateFlow` 保持一致生效、**绝不回滚**；历史旧快照裁剪（保留当前 + 上一代共 2 个）与暂存清理在 `NonCancellable` 尾部或下次 `loadLocal()` 锁内延后完成。
  - **重启恢复**：`loadLocal()` 在 `storeMutex` 内优先按 `active_dataset.json` 校验 `sha256` 加载快照；若主指针缺失/损坏/快照校验失败，自动回退按 `active_dataset.prev.json` 加载上一代完整快照，并清扫残留 `raw_staging/` 与 `*.tmp`。

---

## 4. 个人抓包导入规范（`core/sniff/`）

严格对齐 [mst_data.dart:81-185](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/mst_data.dart#L81-L185)、[mst_tables.dart:31-840](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/mst_tables.dart#L31-L840) 与 [import_https_page.dart:46-1110](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/import_data/import_https_page.dart#L46-L1110)：

### 4.1 多格式解包与准入规则（`TopLoginDecoder`）

1. **安全上限**：原始字节上限 `64 MB`，解压上限 `128 MB`（超限抛 `TopLoginParseException.PayloadTooLarge`）。
2. **解压与 Base64 探测**：按 `1F 8B`（gzip）、`78 01/5E/9C/DA`（zlib）、非 `{`/非 `ey`（raw deflate）解压 → UTF-8 `trim()` → 以 `ey` 开头时先仅解码合法 `%XX` 百分号转义（**绝不把 `+` 转空格**），再 Base64 解码 → JSON 解析。
3. **响应准入（澄清 `encryptApi`）**：
   - 校验 `response` 数组中存在 `nid == "login"` 且 `resCode in setOf("00", "0")`；
   - **即使响应对象中带有 `encryptApi` / `usk` 字段，只要整体已被成功解包为合法 JSON 且 `login` 成功，就正常继续导入**（字段存在本身不是拒绝条件，[mst_data.dart:181](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/mst_data.dart#L181)）；
   - 仅当字节/文本无法解析为 JSON 或缺少成功 `login` 时，抛出带中文说明的 `TopLoginParseException`（提示导出已解密的 `toplogin` 响应体）。
4. **缓存三段合并顺序**：严格按 **`deleted → updated → replaced`** 应用 `cache` 字段（`replaced` 整表替换）；所有数值与数组解析兼容国服数字字符串（如 `"100100"`）与字符串化 JSON 数组（如 `costumeIds: "[100130]"`）。

### 4.2 主键、实例选择、冠位与仓库提交守卫（`TopLoginAccountExtractor` & `AccountRepository`）

- **主键**：`userGame` 取首项；`userSvt`/`userSvtStorage` 主键实例 `id`；`userSvtCollection` 主键 `svtId`；`userSvtGrand` 主键 `grandGraphId`，通过 `userSvtId` 关联具体实例。保留 `friendCode: String` 与推断 `region`。
- **退去与锁状态判定**（[import_https_page.dart:787](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/import_data/import_https_page.dart#L787)、[mst_tables.dart:537](https://github.com/chaldea-center/chaldea/blob/main/lib/models/gamedata/mst_tables.dart#L537)）：
  - 退去/销毁实例**始终排除**；
  - 锁标记优先读取 `isLock`（若字段存在且非空），仅当 `isLock` 缺失时回退读 `status` 锁位。
- **组排序与主卡选择顺序（严格对齐 `import_https_page.dart:881-928, 1058-1070`）**：
  - 导入开关：`includeSvt = true`、`includeSvtStorage = true`、`onlyLocked = true`、`allowDuplicated = false`、`includeCraft = true`；
  - 先合并 `userSvt`（`inStorage = false`）与 `userSvtStorage`（`inStorage = true`）按 `svtId` 分组，组内按 `lv desc → (skillLv1+skillLv2+skillLv3) desc → createdAt asc → id desc` 排序；
  - 当 `allowDuplicated == false` 时，**仅检查排序后的原始组首元素**：若该组首因未锁定（`onlyLocked == true`）或所属仓位开关关闭而被过滤，则该从者不入选，**绝不自动提升 2 号机顶替为 1 号主卡**；
  - **冠位绑定**：严格按入选实例的 `userSvtGrand.any { it.userSvtId == selected.id }` 赋值 `grandSvt`；
  - **羁绊上限派生**：`maxFriendshipRank = friendshipExceedCount + (if (svtId == 800100) 5 else 10)`，`isReachBondLimit = friendshipRank >= maxFriendshipRank`；
  - **灵衣解锁**：将图鉴 `costumeIds`（`costume.id`）转换为 `battleCharaId`，并合并 `saveTransformSvtId` 对应变身从者的图鉴灵衣记录。
- **礼装库存与求解资格**：按地区 `collectionNo`（含 `svtIdToCollectionRemapByRegion`）建表，图鉴 `status == 2` 为 `owned = true`；有实物时取实物最大 `lv`/`limitCount`，无实物且 `status == 2` 时回退图鉴值。求解器 `favoriteSvtEquipOnly` 仅按 `owned == true` 门控自有自由候选，不以实物张数/突破二次限制助战或理论满破/可重复容量。
- **仓库层强制提交守卫（在 `AccountRepository.commitImport` 内执行，不仅靠 UI）**：
  - `hasUserGame == false`（缺少 `userGame` 或为空）→ `canCommit = false`，仓库直接返回失败，绝不覆盖旧账号；
  - `userSvt`、`userSvtStorage`、`userSvtCollection` 全部缺失（字段在缓存中均未出现）→ `canCommit = false`，拒绝提交；
  - 合法表存在但为空数组（如新号 0 保管室 / 0 礼装）→ 允许提交；
  - 单骑从者在 `userSvt` 存在但在 `userSvtCollection` 缺对应图鉴记录 → 跳过该骑并记录到 `preview.missingCollectionSvtIds` 警告，其余合法数据可正常提交；
  - 换号（`existing.friendCode != preview.friendCode` 且 `allowAccountSwitch == false`）→ 返回 `AccountCommitResult.RequiresSwitchConfirmation`，需显式确认后才覆写。

---

## 5. 羁绊求解器与手动计算精确规范（`core/solver/`）

### 5.1 共享数值内核、两套评分语义与精确回填（`applyTo`）

- 共享 `BondNumericKernel.computeSlotBond(baseBond, frontlineRate, totalRate, maxFriendShipUpRatio, totalValue, teapotTimes)`：两次 `floor` + `maxFriendShipUpRatio` 封顶 + `+totalValue` + 展示层 `× teapotTimes`。
- **COST**：`equip1` 计礼装 COST；`equip2` 忽略；`equip3` 不计 COST；从者 COST 取 `getAscendedOverwriteCost(limit) ?: svt.cost`。
- **两套评分语义**：
  1. `ManualBondCalculator`：用于「编队」Tab 实时预览，按用户当前编队槽位真实从者特性、全部活动被动（含 `ptFull`）与当前勾选状态计算；
  2. `SolverConcreteScorer`：用于求解器发布前见证核验、候选补全与结果详情——虚拟无特性助战、仅自有从者 `scope == SELF` 活动被动、自由助战礼装按 `_isFreeCeEffect` 过滤、`isBond15`/`isBondReachLimit` 仅作用于固定自有从者。
- **精确回填合同 `SolvedTeam.applyTo`（严格对齐 [solver.dart:238-271](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/solver/solver.dart#L238-L271)）**：
  - 截断清空 `option.maxServants.clamp(1, 6) .. 5` 尾部槽位；
  - 按 `slots` 逐位处理：
    - 若 `slot.isSupport`：清 `deck.servantId = null`、`deck.dispServantId = null`，仅写 `equip1`/`equip3` 后直接进入下一位（**不动该位 `svtBonus`**）；
    - 若 `slot.servantId == null`（空位）：重置该槽为空槽后直接进入下一位（**不动该位 `svtBonus`**）；
    - 若 `!slot.fixedServant`（**实际由求解器补入从者的自由自有槽**）：才清除 `option.svtBonus[pos]` 的 `isBond15 = false, isBondReachLimit = false`，写入解出的 `servantId`、`limitCount`、`grandSvt = slot.enableGrand`；
    - 若 `slot.fixedServant`：保留原固定从者的 `grandSvt` 与 `svtBonus`，仅同步 `limitCount = slot.limitCount ?: target.limitCount`；
    - 最后写入 `equip1`/`equip3`（无解出 `equip3` 时清空该槽残留 `equip3`）。
- **特性匹配 vs 关卡限制**：技能/礼装用带负号的 `IndividualityMatcher`；关卡限制用 `RestrictionChecker.checkSvtIndiv`（集合交集；空目标、`[0]` 或非 `EQUAL/NOT_EQUAL` 放行）。

### 5.2 礼装规则、5% 统一归并证明域与边界矩阵

#### 槽位规则矩阵

| 维度 | 固定自有 | 自由自有 | 固定助战 | 自由助战 |
| --- | --- | --- | --- | --- |
| **从者** | 不受自由筛选；须满足关卡限制（枚举固定灵基用 `dispSvt`，评分用基础 `svt`） | 受 `releaseReference`/`favoriteSvtOnly`/`maxBond`/`bondNotFullOnly`/`excludedSvts` 筛选；全队 ID 互异 | 虚拟无特性佩戴者；不产羁绊、不计 COST | 虚拟无特性佩戴者；不产羁绊、不计 COST |
| **`equip1`** | 真实效果、计 COST、不受 `<5%` 和排除筛选；受限进自有固定池 | 仅全队无佩戴者条件且 `>=50‰`（5% 合并一类）；可空；计 COST | 真实助战效果、不计 COST；受限仅占**该助战位**独立池 | 仅全队无佩戴者条件且 `>=50‰`（5% 合并一类，午茶保 +15%）；可空；不计 COST |
| **`equip3`** | 仅 `quest.isUseGrandBoard && deck.grandSvt && svt != null` 生效；不计 COST；与自有 `equip1` 共池 | 同左生效时可选或空；自动冠位新增 `equip3` 必填非空；不计 COST | 仅 `quest.isUseGrandBoard && deck.grandSvt` 生效；不计 COST；与同助战 `equip1` 共池 | 同左生效时枚举自由助战类或空；避开同助战 `equip1` 受限身份 |
| **残留标记** | 固定位有效 | 未固定从者位残留的 `grandSvt`/`equip3` 非自动冠位时忽略 | 无 | 非 Grand Board 或未勾 `grandSvt` 时 `equip3` 忽略 |

#### 身份、`<5%` 过滤与单类 5% 归并合同

- **受限身份 `BondCeIdentity`**：离散集合 `portraits = {9400970..9401060 (10项)}`、`fsn = {9308100..9308160 (7项)}`、`uniqueIds = {9403520, 9401970}`，以及编译期标记 `ce.hasTraitBondEffect == true` 的全部特性羁绊礼装。家族排除任一成员即排除整家族自由候选；家族代表先按地区可用性过滤再按持有优先选最小 ID。
- **`<5%` 门槛与未满破支配**：`kMinFreeCeBondRate = 50`‰；`_meetsMinFreeCeBondBonus` 与 `_ceEffectsDominate` 逐字对齐 `E:\chat\chaldea\lib\app\modules\bond\solver\solver.dart:2106-2156`。
- **单类 5% 归并**：`_mergeFivePercentClass` 逐字对齐 `solver.dart:2351-2368`。
  - **`provenOptimal` 证明域**：明确定义为**经 `<5%` 门槛与单一 5% 效果类归并后的自由候选空间**中的全局最优。在已验证的当前线上全量数据及常规筛选条件下，全部通用 5% 礼装均为 5★ COST 12；在合成异 COST 纯受限 5% 输入下（如 COST 5/6 两受限礼装、2 槽预算 11、基础羁绊 900），归并前最优为 `1980`、归并后按规格得 `1890`，作为明确契约写入单测。
  - **三字段区分**：`candidateCes`（剪枝前自有展示摘要，纯受限 5% 可列多个同最低 COST ID）、类内 `limitBreaks` 代表 ID、以及剪枝后 `ownedCeClassCount`。
- **支配剪枝**：仅按 `freeOwnedCeSlots` 与未占用的 `fixedRestrictedIds` 计算替换容量。
- **两项产品约定**：
  1. `maxBond`：保留 Chaldea `maxBond > 0 && bond >= maxBond` 排除语义，UI 清晰标为 `羁绊 < N（0 = 不限；排除 ≥ N 绊自由从者）`；
  2. `maxCost == null`：保留 Chaldea 满级御主默认 COST，抓包导入保存时提供「同步将最大 COST 设为当前账号等级上限（默认勾选）」写入显式 `option.maxCost`。

### 5.3 自动冠位、无解/冲突与搜索路径

- **`BondGrandRules.forQuest(quest)`**：严格要求 `quest.isUseGrandBoard && !quest.isCustom && phase == 1 && id in 4000801..4000848 && grandBoardInitPos.size == 6 && grandBoardInitPos.toSet() == {1..6}` 且所有 `activeGrandBoard` 限制均满足 `rangeType == EQUAL && targetVals.size == 6 && targetVals.toSet() == {1..6}`；自动冠位自由从者须同时 `owned && grandSvt`；布局保留到零冠位。
- **三条路径**：`CeFirstSolver`（250,000 / 20,000 物化阈值 + 有界探测 + Top-F + 0/1 背包 DP）、`CeStreamSolver`（512 容量精确分配缓存）、`GeneralBranchBoundSolver` + `GrandFormationSolver` + `CandidateEquipmentCompleter`。
- **终态区分**：非法固定编队在启动前返 `ValidationError`；无可行队返 `best = null, provenOptimal = true`；预算耗尽无见证返 `best = null, provenOptimal = false`。

---

## 6. `:core → :app` 完整公开契约与异步取消规范

### 6.1 核心 DTO

```kotlin
@Serializable
sealed interface QuestInput {
    @Serializable
    data class ResolvedQuest(val questId: Int, val phase: Int) : QuestInput

    /**
     * 自定义基础羁绊模式完整物化合同（Chaldea 无此入口，本 App 显式扩展）：
     * - 校验：baseBond 必须 >= 0，负数在 materializeCustomQuest 中抛出 IllegalArgumentException（UI 层亦拦截负数）；
     * - 合成 QuestPhaseData：id = 0, phase = 1, nameCn = "自定义羁绊", chapterNameCn = "", warId = 0,
     *   type = "free", afterClear = "repeatLast", bond = baseBond, openedAt = 0, closedAt = 0,
     *   questIndividuality = emptyList(), restrictions = emptyList(), logicEventId = 0,
     *   isUseGrandBoard = isUseGrandBoard, grandBoardInitPos = emptyList(),
     *   phases = listOf(1), phasesNoBattle = emptyList(), isCustom = true；
     * - 计分与规则：当 quest.isCustom == true 时，显式跳过全部从者活动被动（即使其时间窗覆盖 0 或无时间限制也不计入）、
     *   显式跳过全部 Campaign 发现与计分、禁用自动冠位布局（BondGrandRules.forQuest 返回 null）；
     *   当 isUseGrandBoard == true 时允许用户在固定自有/助战槽手动勾选冠位并启用 equip3；
     *   ReleaseReference.QUEST_CLOSED_AT 因 closedAt == 0 自动回退为 JP。
     */
    @Serializable
    data class CustomBond(val baseBond: Int, val isUseGrandBoard: Boolean = false) : QuestInput
}

sealed interface QuestMetadataLookupResult {
    data class Found(val metadata: QuestMetadata, val fromRemote: Boolean) : QuestMetadataLookupResult
    data object NotFound : QuestMetadataLookupResult
    data class NetworkError(val message: String) : QuestMetadataLookupResult
}

sealed interface QuestPhaseLookupResult {
    data class Full(val questPhase: QuestPhaseData, val fromRemote: Boolean) : QuestPhaseLookupResult
    data class SummaryOnly(val summary: QuestPhaseSummary, val networkError: String?) : QuestPhaseLookupResult
    data object NotFound : QuestPhaseLookupResult
    data class NetworkError(val message: String) : QuestPhaseLookupResult
}

sealed interface ValidationError {
    data class CeIdentityConflict(val conflicts: List<ConflictSlot>) : ValidationError
    data class GrandLimitExceeded(val fixedOwnedGrands: Int, val limit: Int) : ValidationError
    data class StoryCostumeNotAllowed(val position: Int, val servantId: Int, val limitCount: Int) : ValidationError
    data class ServantRestrictionViolation(
        val position: Int,
        val servantId: Int,
        val restrictions: List<QuestRestrictionData>
    ) : ValidationError
    data class ReleaseTableUnavailable(val region: Region) : ValidationError
}
data class ConflictSlot(val position: Int, val equipSlot: Int, val ceId: Int)

data class SlotBondResult(
    val position: Int,
    val baseBond: Int,
    val equipAddRate: Int,
    val equipAddValue: Int,
    val eventAddRate: Int,
    val eventAddValue: Int,
    val customAddRate: Int,
    val customAddValue: Int,
    val frontlineAddRate: Int,
    val totalAddRate: Int,
    val totalAddValue: Int,
    val teapotTimes: Int,
    val totalBond: Int,
    val isSupport: Boolean,
    val isBondReachLimit: Boolean
)
data class ManualFormationSummary(val slots: List<SlotBondResult>, val totalBond: Int, val totalCost: Int)

data class EventCampaignToggleItem(
    val eventId: Int,
    val eventNameCn: String,
    val startedAt: Long,
    val endedAt: Long,
    val campaignIdx: Int,
    val calcType: CampaignCalcType,
    val value: Int,
    val enabled: Boolean
)
data class EventPanelState(
    val logicEventId: Int,
    val logicEventNameCn: String?,
    val eventSkillIds: List<Int>,
    val campaigns: List<EventCampaignToggleItem>
)

data class CandidateCesSummary(val traitRestricted: List<Int>, val limited: List<Int>, val repeatable: List<Int>)
data class SolvedCe(val id: Int, val limitBreak: Boolean)
data class SolvedSlot(
    val position: Int,
    val servantId: Int?,
    val limitCount: Int?,
    val equip1: SolvedCe?,
    val equip3: SolvedCe?,
    val isSupport: Boolean,
    val fixedServant: Boolean,
    val enableGrand: Boolean,
    val bond: Int,
    val cost: Int,
    val servantCandidates: List<Int>,
    val equip1Candidates: List<Int>,
    val equip3Candidates: List<Int>,
    val servantVariants: Map<Int, Int>,
    val equip1Variants: Map<Int, Boolean>,
    val equip3Variants: Map<Int, Boolean>,
    val fixedEquip1: Boolean,
    val fixedEquip3: Boolean
)
data class SolvedTeam(
    val totalBond: Int,
    val totalCost: Int,
    val slots: List<SolvedSlot>,
    val previewSlots: List<SolvedSlot>
)

data class RecipientCeBonus(
    val wearerPosition: Int,
    val ce: SolvedCe,
    val rate: Int,
    val value: Int,
    val targetTraitGroups: List<List<Int>>
)
data class EventSkillBonus(val skillId: Int, val rate: Int, val value: Int)
data class RecipientBondDetails(
    val craftEssences: List<RecipientCeBonus>,
    val eventSkills: List<EventSkillBonus>,
    val campaigns: List<Pair<Int, Int>>,
    val bond15SourcePositions: List<Int>,
    val frontlineRate: Int,
    val supportFrontlineRate: Int,
    val customRate: Int,
    val customValue: Int,
    val uncappedRate: Int,
    val cappedRate: Int,
    val totalValue: Int,
    val atBondLimit: Boolean
)
data class AscensionRequirement(
    val allowedLimits: List<Int>,
    val allPlayableLimits: List<Int>,
    val unreleasedCostumes: List<Int>
) {
    val restricted: Boolean get() = allowedLimits.isNotEmpty() && allowedLimits.size < allPlayableLimits.size
}

sealed interface AccountCommitResult {
    data class Committed(val profile: UserAccountProfile, val appliedMasterCost: Int?) : AccountCommitResult
    data class RequiresSwitchConfirmation(val existingFriendCode: String, val incomingFriendCode: String) : AccountCommitResult
    data class Rejected(val reason: String) : AccountCommitResult
}

enum class SolverPhase { PREPARING, SEARCHING, PROVEN_COLLECTING_CANDIDATES, COMPLETED, BUDGET_EXHAUSTED, FAILED }
enum class SolverPathMode { AUTO, FORCE_CE_FIRST, FORCE_CE_STREAM, FORCE_GENERAL }
data class BondSolverResult(
    val best: SolvedTeam?,
    val ties: List<SolvedTeam>,
    val candidates: List<SolvedTeam>,
    val tieGroupCounts: List<Int>,
    val provenOptimal: Boolean,
    val allTiesCollected: Boolean,
    val visitedNodes: Int,
    val possibleCombinations: Int?,
    val isCeFirst: Boolean,
    val elapsedMs: Long,
    val maxCost: Int,
    val fixedCost: Int,
    val servantClassCount: Int,
    val ownedCeClassCount: Int,
    val placementInvariantCeClassCount: Int,
    val receiverProfileCount: Int,
    val itemCount: Int,
    val candidateSvtIds: List<Int>?,
    val candidateCes: CandidateCesSummary?
)
data class BondSolverUpdate(
    val phase: SolverPhase,
    val result: BondSolverResult? = null,
    val errorMessage: String? = null
)
```

### 6.2 完整可调用接口

```kotlin
enum class ClearCacheResult { CLEARED, BUSY }

interface DatasetRepository {
    val dataset: StateFlow<CompactBondDataset?>
    suspend fun loadLocal(): CompactBondDataset?
    fun syncFromRemote(hosts: HostConfig = HostConfig(), forceFull: Boolean = false): Flow<DatasetSyncProgress>
    suspend fun resolveQuestMetadata(questId: Int, hosts: HostConfig = HostConfig()): QuestMetadataLookupResult
    suspend fun resolveQuestPhase(questId: Int, phase: Int, hosts: HostConfig = HostConfig()): QuestPhaseLookupResult
    fun materializeCustomQuest(input: QuestInput.CustomBond): QuestPhaseData
    suspend fun clearRawCache(): ClearCacheResult
}

interface AccountRepository {
    val account: StateFlow<UserAccountProfile?>
    suspend fun loadLocal(): UserAccountProfile?
    fun previewTopLogin(
        rawBytes: ByteArray,
        dataset: CompactBondDataset,
        options: TopLoginImportOptions = TopLoginImportOptions()
    ): Result<TopLoginPreview>
    suspend fun commitImport(
        preview: TopLoginPreview,
        dataset: CompactBondDataset,
        allowAccountSwitch: Boolean = false,
        applyMasterCost: Boolean = true
    ): AccountCommitResult
}

object BondEventInspector {
    fun syncOptionForQuest(dataset: CompactBondDataset, quest: QuestPhaseData?, option: BondSolverOption): BondSolverOption
    fun inspectEventPanel(dataset: CompactBondDataset, quest: QuestPhaseData?, option: BondSolverOption): EventPanelState
}

object ManualBondCalculator {
    fun calculate(
        dataset: CompactBondDataset,
        quest: QuestPhaseData?,
        formation: FormationSetup,
        option: BondSolverOption
    ): ManualFormationSummary
}

object SolvedTeamApplier {
    fun applyTo(
        team: SolvedTeam,
        sourceFormation: FormationSetup,
        sourceOption: BondSolverOption,
        dataset: CompactBondDataset
    ): Pair<FormationSetup, BondSolverOption>
}

class FormationBondSolver(private val dataset: CompactBondDataset) {
    fun validateFormation(
        quest: QuestPhaseData,
        formation: FormationSetup,
        option: BondSolverOption,
        account: UserAccountProfile?
    ): ValidationError?

    fun solveProgressively(
        quest: QuestPhaseData,
        formation: FormationSetup,
        option: BondSolverOption,
        account: UserAccountProfile?,
        maxNodes: Int? = null,
        forcePath: SolverPathMode = SolverPathMode.AUTO
    ): Flow<BondSolverUpdate>

    /** 空位或助战位返回 null；支持协程取消检查点 */
    suspend fun recipientDetails(
        quest: QuestPhaseData,
        formation: FormationSetup,
        option: BondSolverOption,
        team: SolvedTeam,
        position: Int
    ): RecipientBondDetails?

    /** 比较替换灵基后的逐槽羁绊与全队 COST；支持协程取消检查点 */
    suspend fun ascensionRequirement(
        quest: QuestPhaseData,
        formation: FormationSetup,
        option: BondSolverOption,
        team: SolvedTeam,
        position: Int
    ): AscensionRequirement
}
```

### 6.3 发射节流与取消语义

- 所有搜索在 `Dispatchers.Default` 上基于不可变输入快照运行；首次见证、更优见证、证明最优和终态立即发射，中间常规进度 `200ms` 节流。
- 取消由 ViewModel 递增 `searchRevision` 并调用 `searchJob.cancel()` 触发；已取消协程不再从 Flow 接收终态，ViewModel 标为 `Cancelled` 并保留最后已收到的 `BondSolverResult` 快照及其中原有的 `provenOptimal` 标志。
- 全部重循环（准备、探测、匹配、DP、冠位布局、`recipientDetails`、`ascensionRequirement`、同步编译）均插入 `currentCoroutineContext().ensureActive()` 检查点。

---

## 7. 界面设计规范（1:1 对齐 Chaldea）

完全复刻 [formation_bond.dart](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/formation_bond.dart) 与 [results.dart](https://github.com/chaldea-center/chaldea/blob/main/lib/app/modules/bond/solver/results.dart)：

- **顶部结构**：`TopAppBar("队伍羁绊")` + 右侧「抓包导入 / 数据更新」图标按钮 + 顶部双 Tab「**编队** | **结果**」。
- **首次助战初始化**：仅在首次初始化且 6 个槽位全空时将第 3 位预设为空助战；序列化往返严格保留 0/1/多助战，绝不自动回填。
- **「编队」Tab**：按序包含 `关卡/羁绊`卡（支持裸 ID → 阶段选择含 `phasesNoBattle` 禁用、失败保留重试、自定义基础羁绊/冠位盘切换 + 时间实装参考下拉）→ `编队` 6 槽卡与清空按钮 → `自定义/羁绊15/羁绊上限` 6 列输入与手动计算预览（含 `Params` 弹窗与总计/COST）→ `羁绊加成设置`（活动手风琴、茶壶 `--/×2/×3`、前排开关）→ `求解（限制与筛选）`（COST、最大从者数 1–6 含尾部清空确认、自动冠位上限 0–6、固定灵基搜索、持有从者、`羁绊 < N`、仅未满绊、持有礼装、排除从者/礼装网格）→ 底部固定 `求解最大羁绊` / `取消` 栏。
- **「结果」Tab**：顶部汇总卡（关卡/基础羁绊含茶壶/最高分/状态行含详情与取消/候选池行含 `礼装 M+` 3 组网格弹窗/5 格脉冲进度条）→ 可折叠 `Search details` → 按分数分段候选队伍卡（6 槽预览 + 6 列 `+增量/总羁绊` + 灵基限制红线 + 点击单槽弹来源与未实装灵衣明细 + `SolvedTeamApplier.applyTo` 回填编队）。
- **抓包导入页 & 数据更新页**：分别对应 §4 与 §3 的完整交互与错误提示。

---

## 8. 测试与量化验收门槛

1. **求解器独立对拍（`:core` JVM 单测）**：
   - 冻结 `E:\chat\chaldea` 工作树补丁 commit 与取样清单哈希；建立不复用任何 Kotlin 候选准备、分组、身份匹配代码的**独立暴力枚举 Oracle**，分别通过 `SolverPathMode` 强制进入 `FORCE_CE_FIRST`、`FORCE_CE_STREAM`、`FORCE_GENERAL` 三条路径，逐槽断言羁绊、COST、礼装版本与具体身份；
   - 覆盖：`bond = 0 / 999 / 1000 / 1001`、全部 5% 合并一类（含自有午茶 + 助战午茶 15%）、异 COST 受限 5% 反例（分别断言未约简 Oracle `1980` 与本规约约简结果 `1890`）、同家族固定占用、助战冠位双槽、负号特性、倍率封顶、同分排序、预算耗尽无见证（`provenOptimal = false`）、首解前后取消、`applyTo` 回填边界（自由补入清绊标、空位/助战/固定从者保持不变）。
2. **数据、网络与导入独立验收**：
   - 抓包夹具：三种缓存操作 `deleted → updated → replaced`、`encryptApi` 可解析放行与密文拒绝、退去排除、`isLock` 优先、关闭多号机时组首未锁不提升 2 号机、2 号机冠位不污染主卡、玛修羁绊上限基数 5、`90086001` 国服重映射、缺单骑图鉴跳过警告、缺 `userGame` 仓库层拒绝提交；
   - 数据夹具：仅摘要关卡、主线 `mainScenario` war、缺活动实体有效 `eventQuest` 关卡组、Campaign `warIds`/`warGroupIds`/`targetIds`/端点相等/只匹配 `phase == 0` 拒绝非零 phase 条目反例/全局兜底 `questId == 0` 且 `isExcepted == true` 仍返回 `true` 用例/独立于 `enableEvent`、基表补全方向反例（完整内联条目不查基表、缺 `type`/`funcType` 时以基表同名字段覆盖）、礼装同组多条匹配 `condLimitCount` 全部保留及无匹配回退整组、裁剪前 `hasTraitBondEffect`、高优先级非羁绊活动技能覆盖、`getAscended` 逐级回退（直接键列表为空、另一灵衣键有特性）、`CustomBond` 物化（含 `type == "free"`、`afterClear == "repeatLast"` 断言）与跳过时窗无关被动/Campaign/自动冠位且保留手动冠位盘、自动冠位 6 位长度校验；
   - 网络与快照事务：清缓存首同步、增量跳过、主源故障回退、镜像清单不一致拒绝、并发同步拒入、同步并发 `clearRawCache()` 返回 `BUSY` 且不损进行中缓存、同版本 `forceFull` 重编译、提交临界段前取消（留旧代 + 清暂存）、提交临界段内取消（必须原子完成“替换 → 回读 → 发布 `StateFlow`”，磁盘与内存同为新代）、提交临界段内回读校验失败（自动从 `prev` 恢复旧主指针或使新主指针失效触发 `prev` 回退，且 `StateFlow` 保持旧代）、提交段后取消（新代保持生效不回滚）、模拟损坏主指针自动回退 `active_dataset.prev.json`。
3. **量化测量、发布门槛与观测指标区分**：
   - **固定压测负载**：冻结一版真实 `data-cn.chaldea.center` 快照，以及固定 5 自有空位 + 1 助战位高绊关（`94137202/1`）与 6 位冠位战各一组代表性编队；
   - **硬性发布门槛（Gate，必须全部通过）**：
     - JVM `-Xmx256m` 下执行真实分片流式编译与固定代表性编队求解，均**零 OOM**；
     - 固定压测负载下触发取消到协程退出延迟 **≤ 200ms**；
     - `.\gradlew.bat :core:test :app:checkDebugAarMetadata :app:assembleDebug` 零错误产出 APK；
   - **低内存设备观测指标（Observation，在 Android API 34 且 RAM ≤ 2GB 的 AVD 模拟器或等效真机上实测记录基线，不设硬性毫秒失败门禁）**：国内首同步原始流量与耗时、紧凑库体积、低内存设备冷启动反序列化耗时、编译及搜索峰值堆内存；
   - **功能清单核查**：纯国内网络首同步、离线冷启动、准备阶段取消、取消后结果保留、灵基红线与未实装灵衣弹窗、回填、旋转/进程重建状态恢复、数据更新后旧结果自动失效。
