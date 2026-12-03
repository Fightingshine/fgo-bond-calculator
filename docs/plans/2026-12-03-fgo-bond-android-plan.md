# FGO 队伍羁绊计算器（Android 独立版）实施计划

> **协同开发说明**：
> - 后端核心模块 `:core`（Task 2–7）由 **Codex (`gpt-6.2-sol`)** 负责实现并通过全部 JVM 单元测试与对拍验收；
> - 工程脚手架与 Android Compose UI 模块 `:app`（Task 1、8–13）按设计规范接口契约 1:1 复刻 Chaldea 界面并完成 APK 构建与联调验收。

**Goal:** 在 `E:\chat\fgo_bond_app` 构建可在本机干净缓存下直接编译出 APK 的原生 Android 应用，实现国内直连增量同步 Chaldea 国服基础数据、导入个人 `toplogin` 抓包数据、1:1 复刻 Chaldea 队伍羁绊界面，并内置“5% 礼装归并一类 + 低于 5% 自由礼装跳过”的精确求解器。

**Architecture:** 双模块 Gradle 工程：`:core`（纯 Kotlin/JVM，零 Android 依赖，Gson `JsonReader` 流式摄取原始分片 + `kotlinx.serialization` 紧凑存储 + 两代可恢复快照提交 + 完整三路径求解器）与 `:app`（Jetpack Compose Material 3，顶部「编队 / 结果」双 Tab + 抓包导入页 + 数据更新页）。

**Tech Stack（已按本机 JDK 22 + Android SDK 锁定并验证 AAR 元数据无冲突）:**
- Gradle Wrapper `8.9`（腾讯云国内镜像 + 固定 SHA-256），统一使用 `.\gradlew.bat`
- AGP `8.7.2`、Kotlin / Serialization / Compose Compiler `2.1.21`
- `compileSdk = 34`、`targetSdk = 34`、`minSdk = 26`、`buildToolsVersion = "35.0.0"`（命中本机 `platforms/android-34`，无需补装 `android-35`）
- 字节码目标：`JavaVersion.VERSION_17` / `JvmTarget.JVM_17`（运行在本机 JDK 22 上，不触发自动下载 JDK）
- 依赖：`coroutines 1.9.0`、`serialization-json 1.7.3`、`gson 2.11.0`、`okhttp 4.12.0`、`mockwebserver 4.12.0`、`compose-bom 2024.09.03`、`core-ktx 1.13.1`、`activity-compose 1.9.3`、`lifecycle 2.8.7`、`coil-compose 2.7.0`、`junit-jupiter 5.11.3`

**Design Spec:** [2026-12-03-fgo-bond-android-design.md](../specs/2026-12-03-fgo-bond-android-design.md)

---

## 阶段一：可复现工程脚手架与镜像验证（Task 1）

### Task 1: 初始化双模块 Gradle 工程与完整 Wrapper

**Files:**
- Create: `settings.gradle.kts`（阿里云 Google/Public/GradlePlugin 镜像优先，官方源兜底；`include(":core", ":app")`）
- Create: `build.gradle.kts`（锁定 AGP `8.7.2`、Kotlin/Serialization/Compose `2.1.21`）
- Create: `gradle.properties`、`local.properties`（`sdk.dir=E\:\\Android_SDK\\android-sdk-windows`，加入 `.gitignore`）、`.gitignore`
- Create: `gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar`、`gradle/wrapper/gradle-wrapper.properties`（腾讯云 `gradle-8.9-bin.zip` + `distributionSha256Sum`）
- Create: `core/build.gradle.kts`、`app/build.gradle.kts`、`app/src/main/AndroidManifest.xml`

**Verification:**
- 在临时干净 `GRADLE_USER_HOME` 下运行 `.\gradlew.bat --version`、`.\gradlew.bat :core:test :app:checkDebugAarMetadata :app:compileDebugKotlin`，确认完整传递依赖图满足 `minCompileSdk <= 34` 且零报错通过。

---

## 阶段二：`:core` 纯 Kotlin 后端开发（由 Codex `gpt-6.2-sol` 实现）

### Task 2: 完整领域模型、持久化快照、HostConfig 与错误载荷（`core/.../model/`）

**Files:**
- Create: `core/src/main/kotlin/com/fgo/bond/core/model/DatasetModels.kt`
  - `HostConfig`、`Region`、`ReleaseReference`、`DataVersion`、`CompactBondDataset`
  - `ServantData`（`id`、原始 `collectionNo`、`isUserSvt`、`baseTraits`、`ascensionTraits`、`ascensionOverwriteCost`、`traitAdds`、`costumes(id, battleCharaId, collectionNo, nameCn)`、`extraPassiveRecords`（含空羁绊高优先级占位）、`releasedAt`、`saveTransformSvtId`）
  - `CraftEssenceData`（含裁剪前计算的 `hasTraitBondEffect` 及普通/满破已激活羁绊效果列表、`isRegionSpecific`）
  - `EntityBrief`、`QuestMetadata`、`QuestPhaseSummary`、`QuestPhaseData`（含 `isCustom`、派生后 `questIndividuality`、`restrictions`、`isUseGrandBoard`、`grandBoardInitPos`、`logicEventId`、`phases`/`phasesNoBattle`）
  - `EventData`、`CampaignData`、`CampaignQuestRule`、`WarGroupRule`
- Create: `core/src/main/kotlin/com/fgo/bond/core/model/FormationAndSolverModels.kt`
  - 完整实现设计规范 §6.1 中的全部 DTO：`QuestInput`、`QuestMetadataLookupResult`、`QuestPhaseLookupResult`、`ValidationError`、`ConflictSlot`、`SlotBondResult`、`ManualFormationSummary`、`EventCampaignToggleItem`、`EventPanelState`、`CandidateCesSummary`、`SolvedCe`、`SolvedSlot`、`SolvedTeam`、`RecipientCeBonus`、`EventSkillBonus`、`RecipientBondDetails`、`AscensionRequirement`、`UserAccountProfile`、`OwnedServantState`、`ServantInstancePreview`、`OwnedCeState`、`TopLoginImportOptions`、`TopLoginPreview`、`AccountCommitResult`、`FormationSetup`、`FormationSlotInput`（保留 `servantId` + `dispServantId`）、`SlotCustomBonus`、`BondSolverOption`、`SolverPhase`、`SolverPathMode`、`BondSolverResult`、`BondSolverUpdate`、`DatasetSyncProgress`
- Test: `core/src/test/kotlin/com/fgo/bond/core/model/ModelSerializationTest.kt`（覆盖 0/1/多助战位往返、`ResolvedQuest`/`CustomBond` 往返及全部错误载荷）。

### Task 3: 规则引擎、特性匹配、活动检查与礼装效果提取（`core/.../rules/`）

**Files:**
- Create: `core/src/main/kotlin/com/fgo/bond/core/rules/IndividualityMatcher.kt`
  - 带负号的 `checkSignedIndivPartialMatch` / `checkSignedIndivAllMatch`；
  - 独立实现 `RestrictionChecker.checkSvtIndiv`（集合交集；空目标、`[0]` 及其他 `RestrictionRangeType` 放行）。
- Create: `core/src/main/kotlin/com/fgo/bond/core/rules/BondRules.kt`
  - `BondCeIdentity`（离散集合 `portraits`/`fsn`、`uniqueIds = {9403520, 9401970}`、`requiresUniqueOwnedIdentity` 读取 `ce.hasTraitBondEffect`）
  - `BondGrandRules.forQuest(quest)`（校验 `!quest.isCustom`、ID `4000801..4000848` phase 1、`grandBoardInitPos.size == 6 && toSet() == {1..6}`、以及每条 `activeGrandBoard` 限制均满足 `EQUAL` 且 `targetVals.size == 6 && toSet() == {1..6}`）
  - `BondReleaseRules`（`kHasCostumeTraitId = 2780`、`kMashSvtId = 800100`、`svtIdToCollectionRemapByRegion` 内置表、`QUEST_CLOSED_AT` 按 JP 解析及无有效关闭时间回退 `JP`、`getAscended` 逐级回退：`ascension[limit] → costume[limit] → 转换后另一灵衣键` 且每级空列表视作未命中、`svt.traits` 兜底、无灵衣白名单时纳入 `individuality2/overwriteCost` 额外合法灵基、`entityRelease` 缺失报错、`costumeRelease` 缺失/空放行、`svtTraitRelease` 缺失放行与显式空白名单拒绝、`releasedAt` 向前查有效日期、`resolveBondEventSkills` 显式跳过 `quest.isCustom` 并保留高优先级非羁绊覆盖与 `script.otherValidEventId`）
- Create: `core/src/main/kotlin/com/fgo/bond/core/rules/BondEffectExtractor.kt`
  - 礼装激活技能按 `num` 分组、`priority` 升序、保留**全部**命中 `condLimitCount == (mlb ? 4 : 0)` 技能、无匹配时回退整组；大流士肖像 `9401060` 修正；`followerVals`/`ApplySupportSvt`、`getOverwriteTvalsList()`。
- Create: `core/src/main/kotlin/com/fgo/bond/core/rules/BondEventInspector.kt`
  - 实现 `syncOptionForQuest` 与 `inspectEventPanel`：显式跳过 `quest.isCustom`；按完整 Campaign 合同（时间端点排除、`isCampaignQuest(quest.id)` 只认首个 `phase == 0` 条目取 `!isExcepted`，未命中时直接返回 `any { it.questId == 0 }` 不读取兜底条目 `isExcepted`/`phase`、`warIds`/`warGroupIds`、保留旧开关、按 `event.startedAt` 降序、计分按 `targetIds` 与 `ADDITION/MULTIPLICATION`、独立于 `enableEvent`）。
- Test: `core/src/test/kotlin/com/fgo/bond/core/rules/BondRulesTest.kt`（覆盖上述全部边界，含“直接键空列表→另一灵衣键命中”测试、Campaign 只匹配 `phase == 0` 拒绝非零 phase 条目反例，以及 `questId == 0 && isExcepted == true` 全局兜底仍返回 `true` 用例）。

### Task 4: 统一加锁的国内数据流式同步、可恢复提交与关卡查询（`core/.../data/`）

**Files:**
- Create: `core/src/main/kotlin/com/fgo/bond/core/data/ChaldeaSyncClient.kt`
  - 冻结 `version.json` 清单；下载至隔离 `raw_staging/<txId>/`、并发上限 3、边写盘边计算长度与 MD5（full/min 双校验，单分片上限 32 MB，重试 2 次，哈希不匹配带 `?t=` 重试 1 次；备用源分片仍匹配冻结清单）再迁入 `raw_cache/`；协同取消点。
- Create: `core/src/main/kotlin/com/fgo/bond/core/data/ChaldeaDatasetCompiler.kt`
  - **Gson `JsonReader` 流式摄取**（逐字段 `skipValue()`，解压上限 64 MB）：保留 `baseSkills.skillSvts`；严格按基表补全方向（完整含 `type`/`funcType` 条目直接使用，仅缺失时才以基表同名字段覆盖当前记录）；礼装裁剪前计算 `hasTraitBondEffect`；从者保留空羁绊高优先级 `extraPassive` 占位；摄取 `wiki.servants.*`、`entities`、`mappingData`（跳过确认纯文案 `mappingData.1.json`）+ `mappingPatch` 深度合并、`constData`、`wars.*`（含 `flags`、`eventReal` 不读 `extraWarEventMapping`）、`questGroups` 保持原序、`questPhases.*`（含 `phaseIndividuality` + `battleBg.individuality` 负值移除派生）、`questPhaseDetails.*`、`events.*` + `campaigns`（两表同时移除 `71543`/`71558`）。
- Create: `core/src/main/kotlin/com/fgo/bond/core/data/RecoverableDatasetStore.kt`
  - 两代指针发布（`active_dataset.json` + `active_dataset.prev.json` + `generation` + `sha256`、`tmp + fsync + ATOMIC_MOVE/同卷替换`）：进入提交临界段前先检查 `ensureActive()`（取消则留旧代并清暂存）；在 `storeMutex` 内以 `withContext(NonCancellable)` 将「备份 `prev` → 原子替换主指针 → 回读校验新代快照 → 发布 `StateFlow`」作为不可取消的提交段执行；回读校验失败时立即从 `prev` 恢复旧主指针（恢复失败则删除损坏主指针使其失效以触发启动 `prev` 恢复）并维持旧 `StateFlow`；段内/段后取消均绝不产生半提交状态且已提交新代不回滚；始终保留当前与上一代快照文件；启动故障自动回退上一代并清扫 `raw_staging/` 与 `*.tmp`。
- Create: `core/src/main/kotlin/com/fgo/bond/core/data/DefaultDatasetRepository.kt`
  - 单一 `storeMutex` 统一覆盖 `syncFromRemote()` 全事务、`loadLocal()` 恢复清扫与 `clearRawCache()`（同步进行中清缓存返回 `ClearCacheResult.BUSY`）；
  - 实现 `resolveQuestMetadata(questId, hosts)`、`resolveQuestPhase(questId, phase, hosts)`（严格按 `内置 → 缓存 → 国内 → 国际 → SummaryOnly/错误` 回退链）及 `materializeCustomQuest(input)`（校验 `baseBond >= 0`，构造 `isCustom = true`、`type = "free"`、`afterClear = "repeatLast"` 等完整合成关卡字段）。
- Test: `core/src/test/kotlin/com/fgo/bond/core/data/ChaldeaDatasetCompilerAndSyncTest.kt`
  - MockWebServer 覆盖清缓存首同步、增量复用、主源故障回退、镜像清单哈希不一致拒绝、并发同步拒入、同步并发 `clearRawCache()` 返回 `BUSY` 且不损进行中缓存、同版本 `forceFull` 重编译、提交临界段前取消（留旧代）、提交段内取消（原子完成替换→回读→发布 `StateFlow`，磁盘与内存同为新代）、提交段内回读校验失败（恢复旧主指针或失效新主指针触发 `prev` 回退且维持旧 `StateFlow`）、提交段后取消（新代保生效不回滚）、模拟损坏主指针重启回退 `prev`、基表补全方向反例、仅摘要关卡、主线 war、缺活动实体有效关卡组、礼装同组多条匹配与非羁绊技能覆盖、`questIndividuality` 负值剔除、`CustomBond` 物化完整字段断言（含 `type == "free"`、`afterClear == "repeatLast"`）与负数报错，并记录 `-Xmx256m` 低内存编译峰值堆与零 OOM 验证。

### Task 5: 个人抓包 `toplogin` 解包、实例选择与仓库守卫（`core/.../sniff/`）

**Files:**
- Create: `core/src/main/kotlin/com/fgo/bond/core/sniff/TopLoginDecoder.kt`
  - 魔数探测 `gzip`/`zlib`/`raw deflate`（字节/解压上限）、安全 `%XX` 解码（保留 `+`）+ `ey...` Base64 解码；可解析且成功 `login` 时允许存在 `encryptApi`/`usk` 字段；按 **`deleted → updated → replaced`** 应用缓存；兼容国服数字字符串与字符串化数组。
- Create: `core/src/main/kotlin/com/fgo/bond/core/sniff/TopLoginAccountExtractor.kt`
  - 始终排除退去实例；锁判定优先 `isLock` 回退状态位；组内按 `(lv desc, skillSum desc, createdAt asc, id desc)` 排序；关闭多号机时仅检查排序后的原始组首（未锁或仓位关闭时不自动提升 2 号机）；冠位严格绑定到入选具体实例 `userSvt.id`；羁绊上限 `friendshipExceedCount + (isMash ? 5 : 10)`；灵衣 `costume.id → battleCharaId` + 变身合并；礼装按地区 `collectionNo` 映射并判定 `status == 2`；单骑缺图鉴跳过并记 `missingCollectionSvtIds`。
- Create: `core/src/main/kotlin/com/fgo/bond/core/sniff/DefaultAccountRepository.kt`
  - 在 `commitImport` 内强制执行缺 `userGame` 拒绝、全表缺失拒绝、合法空表允许、换号二次确认与原子写盘 `account_profile.json`。
- Test: `core/src/test/kotlin/com/fgo/bond/core/sniff/TopLoginDecoderAndExtractorTest.kt`（覆盖上述全部边界与脱敏 CN 抓包夹具）。

### Task 6: 数值内核、手动计算、求解器核验与候选准备（`core/.../solver/` Part 1）

**Files:**
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/BondNumericKernel.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/ManualBondCalculator.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/SolverConcreteScorer.kt`（含 `SolvedTeamApplier.applyTo`、`suspend recipientDetails`（空位/助战返回 `null`、`EventSkillBonus(skillId, rate, value)`）与 `suspend ascensionRequirement`）
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/CeIdentityMatcher.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/CombinationCounter.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/CandidatePreparer.kt`
- Test: `core/src/test/kotlin/com/fgo/bond/core/solver/ManualAndPreparationTest.kt`（含 `CustomBond` 下时窗无关活动被动、Campaign 与自动冠位全部禁用且手动冠位 `equip3` 生效的专项测试）。

### Task 7: 三路径精确求解器、冠位布局与独立 Oracle 对拍（`core/.../solver/` Part 2）

**Files:**
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/CeFirstSolver.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/CeStreamSolver.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/GeneralBranchBoundSolver.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/GrandFormationSolver.kt`
- Create: `core/src/main/kotlin/com/fgo/bond/core/solver/FormationBondSolver.kt`（`Flow<BondSolverUpdate>`、200ms 节流 + 关键事件立即发射、协同取消、发布前 `SolverConcreteScorer` 核验）
- Test: `core/src/test/kotlin/com/fgo/bond/core/solver/BondSolverOracleTest.kt`
  - 冻结参考补丁基线，建立不复用任何准备/分组/匹配代码的**独立暴力枚举 Oracle**，强制遍历 `FORCE_CE_FIRST`、`FORCE_CE_STREAM`、`FORCE_GENERAL`；
  - 覆盖：`bond = 0/999/1000/1001`、5% 合并与助战午茶 15%、异 COST 受限 5% 反例（分别断言未约简 Oracle `1980` 与约简结果 `1890`）、同家族固定占用、助战双槽、负特性、倍率封顶、同分排序、预算耗尽无见证（`provenOptimal = false`）、首解前后取消与取消延迟实测、`applyTo` 精确行为校验。

**Backend Gate:** Codex 完成 Task 2–7 后运行 `.\gradlew.bat :core:test`（并在 `-Xmx256m` 下复核编译与代表性求解内存测试），全部 100% 通过后由我逐项 Code Review 再进入阶段三。

---

## 阶段三：`:app` Android Compose UI（1:1 对齐 Chaldea，Task 8–12）

### Task 8: 依赖容器、持久化与 ViewModel（`app/.../di/`, `app/.../state/`）
- `AppContainer.kt`、`FormationOptionStore.kt`、`MainViewModel.kt`、`Theme.kt`（`searchRevision` 隔离、取消保留最后快照与证明标志、改茶壶不清空结果、改输入/更新数据取消搜索并清旧结果、仅首次全空第 3 位预设助战、`HostConfig` 持久化、配置变更/进程重建恢复）。

### Task 9: 通用组件与选择器（`app/.../ui/components/`, `app/.../ui/pickers/`）
- `CardIcons.kt`（Coil 国内源优先 + 国际回退 + 磁盘缓存 + 占位卡片）
- `QuestPickerDialog.kt`、`ServantPickerSheet.kt`、`CraftEssencePickerSheet.kt`、`SlotEditorSheet.kt`（对接 `resolveQuestMetadata` / `resolveQuestPhase` / `materializeCustomQuest`）。

### Task 10: 「编队」Tab 1:1 复刻 Chaldea（`app/.../ui/team/TeamInputTab.kt`）
- 对接 `ManualBondCalculator` 与 `BondEventInspector.inspectEventPanel`，完整实现 5 块卡片 + 底部固定求解/取消栏 + 清晰 `羁绊 < N` 文案 + 尾部清空确认 + `ValidationError` 详情弹窗 + `Params` 参数弹窗。

### Task 11: 「结果」Tab 1:1 复刻 Chaldea（`app/.../ui/results/SolverResultsTab.kt`）
- 顶部汇总卡（含 3 组候选礼装网格弹窗与 5 格脉冲进度条）→ `Search details` 手风琴 → 按分数分组候选队伍卡（6 槽预览 + `+增量/总羁绊` + 灵基限制红线 + 异步调用 `suspend recipientDetails` / `ascensionRequirement` 的单槽明细与未实装灵衣弹窗 + `SolvedTeamApplier.applyTo` 回填编队）。

### Task 12: 抓包导入页、数据更新页与主入口（`app/.../ui/importdata/`, `app/.../ui/sync/`）
- `ImportTopLoginScreen.kt`（文件/剪贴板 + 5 项导入选项 + 同步御主 COST 开关 + 预览与缺项提示 + `commitImport` 换号二次确认）
- `DataSyncScreen.kt`（版本统计 + `HostConfig` 自定义与重置 + 进度条/取消 + 清缓存）
- `MainActivity.kt`（顶部 AppBar「队伍羁绊」+ 抓包/更新入口 + 编队/结果双 Tab + 首次启动引导）。

---

## 阶段四：整机构建与量化验收（Task 13）

### Task 13: 端到端集成验证、APK 构建与量化验收
- **硬性发布门槛（Gate，必须全部通过）**：
  - `.\gradlew.bat :core:test :app:checkDebugAarMetadata :app:assembleDebug` 零错误并产出 `app\build\outputs\apk\debug\app-debug.apk`；
  - JVM `-Xmx256m` 下使用固定真实分片负载与代表性 5 空位/冠位编队，流式编译与求解均**零 OOM**；
  - 固定压测负载下触发取消到协程退出的延迟 **≤ 200ms**；
- **低内存设备观测指标（Observation，在 Android API 34 / RAM ≤ 2GB AVD 模拟器或等效真机上运行固定负载记录基线，不作硬性毫秒失败门禁）**：国内首同步流量与耗时、紧凑库体积、冷启动反序列化耗时、编译及搜索峰值堆内存；
- **功能核查清单**：纯国内网络首同步、离线冷启动、准备阶段取消、取消保留结果、灵基红线与未实装灵衣提示、回填、旋转/进程重建恢复、更新数据后旧结果失效。
