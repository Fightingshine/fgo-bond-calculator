package com.fgo.bond.core.solver

import com.fgo.bond.core.data.ChaldeaDatasetCompiler
import com.fgo.bond.core.data.shardKeys
import com.fgo.bond.core.data.wireJson
import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondGrandRules
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.decodeFromString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.Timeout
import java.io.File
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RealDatasetSolverLoadTest {
    private lateinit var dataset: CompactBondDataset
    private lateinit var account: UserAccountProfile
    private lateinit var highBondQuest: QuestPhaseData
    private lateinit var grandQuest: QuestPhaseData
    private var grandQuestFromSnapshot = false

    @BeforeAll
    fun compileFrozenDataset() = runBlocking {
        val frozenPath = System.getenv("FGO_BOND_FROZEN_DATASET")
        assumeTrue(!frozenPath.isNullOrBlank(), "设置 FGO_BOND_FROZEN_DATASET 后启用真实分片压测")

        val frozenDir = File(requireNotNull(frozenPath))
        assumeTrue(frozenDir.isDirectory, "冻结分片目录不存在：$frozenDir")
        val versionFile = File(frozenDir, "version.json")
        assumeTrue(versionFile.isFile, "冻结目录缺少 version.json：$versionFile")

        val version = wireJson.decodeFromString<DataVersion>(versionFile.readText())
        val manifests = version.files.values.filter { it.key in shardKeys }
        assertTrue(
            manifests.map { it.key }.toSet().containsAll(shardKeys),
            "冻结清单缺少编译所需分片"
        )
        val rawFiles = manifests.associate { entry ->
            val file = File(frozenDir, entry.filename)
            assertTrue(file.isFile, "冻结目录缺少分片：${entry.filename}")
            entry.filename to file
        }

        val compilePools = heapPools()
        compilePools.forEach { it.resetPeakUsage() }
        val compileStartedAt = System.nanoTime()
        dataset = ChaldeaDatasetCompiler().compile(version, rawFiles)
        val compileMs = (System.nanoTime() - compileStartedAt) / 1_000_000L
        val compilePeakBytes = compilePools.sumOf { it.peakUsage.used }
        println(
            "REAL_DATASET_COMPILE timestamp=${version.timestamp} shards=${rawFiles.size} " +
                "elapsedMs=$compileMs maxMemoryBytes=${Runtime.getRuntime().maxMemory()} " +
                "heapPoolPeakSumBytes=$compilePeakBytes servants=${dataset.servants.size} " +
                "questPhases=${dataset.questPhases.size}"
        )
        assertTrue(dataset.servants.size > 400, "快照从者规模异常：${dataset.servants.size}")
        assertTrue(dataset.entityRelease[Region.CN].orEmpty().isNotEmpty(), "快照缺少国服从者实装表")

        highBondQuest = requireNotNull(dataset.questPhases.values.firstOrNull {
            it.id == 94137202 && it.phase == 1
        }) { "快照中不存在真实关卡 94137202/1" }
        val snapshotGrand = dataset.questPhases.values.asSequence()
            .filter { it.id in 4000801..4000848 && it.phase == 1 }
            .sortedBy { it.id }
            .firstOrNull { BondGrandRules.forQuest(it) != null }
        grandQuestFromSnapshot = snapshotGrand != null
        grandQuest = snapshotGrand ?: QuestPhaseData(
            id = 4000801,
            phase = 1,
            nameCn = "六位置冠位等价压测关卡",
            type = "free",
            afterClear = "repeatLast",
            bond = highBondQuest.bond,
            openedAt = highBondQuest.openedAt,
            closedAt = highBondQuest.closedAt,
            isUseGrandBoard = true,
            grandBoardInitPos = (1..6).toList(),
            restrictions = listOf(
                QuestRestrictionData("activeGrandBoard", RestrictionRangeType.EQUAL, (1..6).toList())
            )
        )
        if (!grandQuestFromSnapshot) {
            println("REAL_DATASET_GRAND metadataSource=canonical-equivalent quest=4000801/1 dataSource=frozen-CN-snapshot")
        }

        account = buildSyntheticMaxOwnershipAccount(dataset)
    }

    @Test
    @Timeout(value = 15, unit = TimeUnit.MINUTES)
    fun `real 94137202 phase 1 completes without node budget and remains cancellable`() = runBlocking {
        val formation = fiveOwnedSlotsAndSupport()
        val option = solverOption(highBondQuest)
        val result = runCompleteSolve("94137202/1", highBondQuest, formation, option)
        assertTrue(result.provenOptimal, "94137202/1 必须完成无节点预算的最优性证明")
        assertNotNull(result.best, "94137202/1 应存在可行编队")

        assertCancellationLatency("94137202/1", highBondQuest, formation, option)
    }

    @Test
    fun `real grand allocation accepts the maximum owned grand layout`() = runBlocking {
        val formation = sixGrandPositionsWithSupport()
        val option = solverOption(grandQuest).copy(maxGrandServants = 6)
        val prepared = CandidatePreparer.prepare(dataset, grandQuest, formation, option, account)
        val problem = requireNotNull(CeFirstProblemBuilder.build(dataset, grandQuest, option, prepared))
        val layout = problem.grandLayouts.maxBy { it.size }
        val repeatedClass = problem.ownCes.indexOfFirst { it.repeatable }
        val equip3 = List(layout.size) { repeatedClass }
        val matched = requireNotNull(CeFirstMatcher.match(problem, equip3))
        val manual = CeFirstSelection(emptyList(), equip3, matched, listOf(0), layout, 0)
        val allocation = CeFirstKnapsackDp.allocate(dataset, grandQuest, option, prepared, problem, manual)
        assertNotNull(allocation, "最大自有冠位布局应能产生有效分配")
        assertEquals(layout.size, allocation!!.slots.count { it.enableGrand && it.equip3 != null })
    }

    private suspend fun runCompleteSolve(
        label: String,
        quest: QuestPhaseData,
        formation: FormationSetup,
        option: BondSolverOption
    ): BondSolverResult {
        val heapPools = heapPools()
        heapPools.forEach { it.resetPeakUsage() }
        val startedAt = System.nanoTime()
        var terminal: BondSolverUpdate? = null
        FormationBondSolver(dataset)
            .solveProgressively(
                quest = quest,
                formation = formation,
                option = option,
                account = account,
                maxNodes = null,
                forcePath = SolverPathMode.AUTO
            )
            .collect { terminal = it }
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        assertNotNull(terminal, "$label 没有产生求解状态")
        val finalUpdate = requireNotNull(terminal)
        assertEquals(SolverPhase.COMPLETED, finalUpdate.phase, "$label 未正常完成：${finalUpdate.errorMessage}")
        val result = requireNotNull(finalUpdate.result) { "$label 终态缺少结果" }
        val peakBytes = heapPools.sumOf { it.peakUsage.used }
        val poolPeaks = heapPools.joinToString(",") { "${it.name}:${it.peakUsage.used}" }
        println(
            "REAL_DATASET_SOLVE label=$label elapsedMs=$elapsedMs " +
                "maxMemoryBytes=${Runtime.getRuntime().maxMemory()} " +
                "heapPoolPeakSumBytes=$peakBytes heapPoolPeaks=[$poolPeaks] " +
                "provenOptimal=${result.provenOptimal} visitedNodes=${result.visitedNodes} " +
                "totalBond=${result.best?.totalBond}"
        )
        return result
    }

    private suspend fun assertCancellationLatency(
        label: String,
        quest: QuestPhaseData,
        formation: FormationSetup,
        option: BondSolverOption
    ) {
        val searching = CompletableDeferred<Unit>()
        val terminalSeen = AtomicBoolean(false)
        val job = CoroutineScope(Dispatchers.Default).launch(start = CoroutineStart.UNDISPATCHED) {
            FormationBondSolver(dataset)
                .solveProgressively(
                    quest = quest,
                    formation = formation,
                    option = option,
                    account = account,
                    maxNodes = null,
                    forcePath = SolverPathMode.AUTO
                )
                .collect { update ->
                    if (update.phase == SolverPhase.SEARCHING) searching.complete(Unit)
                    if (update.phase in setOf(SolverPhase.COMPLETED, SolverPhase.BUDGET_EXHAUSTED, SolverPhase.FAILED)) {
                        terminalSeen.set(true)
                    }
                }
        }
        try {
            withTimeout(TimeUnit.MINUTES.toMillis(2)) { searching.await() }
            delay(20)
            assertTrue(job.isActive && !terminalSeen.get(), "$label 在取消前已结束，无法测量运行中取消")
            val cancelStartedAt = System.nanoTime()
            job.cancelAndJoin()
            val cancellationMs = (System.nanoTime() - cancelStartedAt) / 1_000_000.0
            println("REAL_DATASET_CANCEL label=$label cancellationMs=$cancellationMs")
            assertTrue(cancellationMs <= 200.0, "$label 取消延迟 ${cancellationMs}ms 超过 200ms")
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun buildSyntheticMaxOwnershipAccount(data: CompactBondDataset): UserAccountProfile {
        val servants = data.servants.values.asSequence()
            .filter { it.collectionNo > 0 && it.isUserSvt }
            .associate { servant ->
                servant.id to OwnedServantState(
                    svtId = servant.id,
                    friendshipRank = 0,
                    maxFriendshipRank = 15,
                    unlockedCostumes = emptySet(),
                    instances = listOf(
                        ServantInstancePreview(
                            id = servant.id.toLong(),
                            svtId = servant.id,
                            lv = 120,
                            skillLv1 = 10,
                            skillLv2 = 10,
                            skillLv3 = 10,
                            createdAt = 0,
                            limitCount = 4,
                            isLock = true,
                            inStorage = false,
                            grandSvt = true
                        )
                    )
                )
            }
        val craftEssences = data.craftEssences.values.asSequence()
            .filter { it.collectionNo > 0 }
            .associate { ce ->
                ce.collectionNo to OwnedCeState(
                    collectionNo = ce.collectionNo,
                    owned = true,
                    lv = ce.lvMax,
                    limitCount = 4
                )
            }
        return UserAccountProfile(
            friendCode = "real-dataset-load-test",
            region = Region.CN,
            masterLevel = data.userLevel.keys.maxOrNull() ?: 0,
            ownedServants = servants,
            ownedCes = craftEssences
        )
    }

    private fun fiveOwnedSlotsAndSupport() = FormationSetup(
        List(6) { position -> FormationSlotInput(isSupport = position == 2) }
    )

    private fun sixGrandPositionsWithSupport() = FormationSetup(
        List(6) { position ->
            FormationSlotInput(isSupport = position == 2, grandSvt = true)
        }
    )

    private fun solverOption(quest: QuestPhaseData) = BondSolverOption(
        quest = QuestInput.ResolvedQuest(quest.id, quest.phase),
        enableEvent = true,
        frontlineBonus = true,
        teapotTimes = 1,
        maxCost = null,
        favoriteSvtOnly = true,
        favoriteSvtEquipOnly = false,
        releaseReference = ReleaseReference.CN,
        maxBond = 15,
        maxCandidateTeams = 100,
        maxServants = 6,
        maxGrandServants = 6
    )

    private fun heapPools() = ManagementFactory.getMemoryPoolMXBeans()
        .filter { it.type == MemoryType.HEAP }
}
