package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.first
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import kotlin.system.measureTimeMillis

class BondSolverOracleTest {
    private fun dataset(servants: Int = 3, tea: Boolean = false): CompactBondDataset {
        val svts = (1..servants).associateWith { id -> ServantData(id, collectionNo = id, cost = 3 + id, baseTraits = listOf(id)) }
        val ces = if (!tea) emptyMap() else mapOf(
            1 to CraftEssenceData(1, collectionNo = 1, cost = 12,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50))),
            9403520 to CraftEssenceData(9403520, collectionNo = 9403520, cost = 12,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, support = BondEffectValues(rate = 150))),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, support = BondEffectValues(rate = 150))))
        )
        return CompactBondDataset(servants = svts, craftEssences = ces, maxFriendShipUpRatio = 5000, userLevel = mapOf(1 to 112))
    }
    private fun formation() = FormationSetup(listOf(FormationSlotInput(), FormationSlotInput(), FormationSlotInput(isSupport = true), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
    private fun option(maxCost: Int = 100) = BondSolverOption(maxCost = maxCost, maxServants = 3, favoriteSvtOnly = false, favoriteSvtEquipOnly = false, maxBond = 0, teapotTimes = 1, releaseReference = ReleaseReference.JP)
    private suspend fun result(data: CompactBondDataset, quest: QuestPhaseData, formation: FormationSetup,
                               options: BondSolverOption, maxNodes: Int? = null, path: SolverPathMode): BondSolverResult {
        val updates = FormationBondSolver(data).solveProgressively(quest, formation, options, null, maxNodes, path).toList()
        return updates.last().result ?: fail("求解失败：" + updates.map { it.phase.toString() + ":" + it.errorMessage }.joinToString())
    }

    private data class OracleResult(val ids: List<Int?>, val bonds: List<Int>, val totalBond: Int, val cost: Int)

    private data class OracleIdentityLayout(
        val ownedCeIds: List<Int?>,
        val supportCeIdsByPosition: List<List<Int>>
    )

    private val oraclePortraitIds = listOf(
        9400970, 9400980, 9400990, 9401000, 9401010, 9401020,
        9401030, 9401040, 9401050, 9401060
    )
    private val oracleFsnIds = listOf(9308100, 9308110, 9308120, 9308130, 9308140, 9308150, 9308160)

    private fun oracleUniqueIdentity(id: Int): Int? = when {
        id in oraclePortraitIds -> oraclePortraitIds.first()
        id in oracleFsnIds -> oracleFsnIds.first()
        id == 9403520 || id == 9401970 || id == 11 || id == 12 -> id
        else -> null
    }

    private fun oracleHasIdentityCollision(ids: List<Int>): Boolean {
        val identities = ids.mapNotNull(::oracleUniqueIdentity)
        return identities.size != identities.distinct().size
    }

    private fun enumerateIdentityLayouts(
        ownedChoices: List<List<Int?>>,
        supportChoicesByPosition: List<List<List<Int>>>
    ): List<OracleIdentityLayout> {
        val layouts = mutableListOf<OracleIdentityLayout>()
        val owned = mutableListOf<Int?>()
        val supports = mutableListOf<List<Int>>()

        fun enumerateSupports(position: Int) {
            if (position == supportChoicesByPosition.size) {
                layouts += OracleIdentityLayout(owned.toList(), supports.toList())
                return
            }
            for (equipment in supportChoicesByPosition[position]) {
                if (oracleHasIdentityCollision(equipment)) continue
                supports += equipment
                enumerateSupports(position + 1)
                supports.removeAt(supports.lastIndex)
            }
        }

        fun enumerateOwned(position: Int) {
            if (position == ownedChoices.size) {
                enumerateSupports(0)
                return
            }
            for (ceId in ownedChoices[position]) {
                val selected = owned.filterNotNull() + listOfNotNull(ceId)
                if (oracleHasIdentityCollision(selected)) continue
                owned += ceId
                enumerateOwned(position + 1)
                owned.removeAt(owned.lastIndex)
            }
        }

        enumerateOwned(0)
        return layouts
    }

    private fun identityTestCe(id: Int) = CraftEssenceData(
        id = id,
        collectionNo = id,
        cost = 1,
        hasTraitBondEffect = true,
        normalBondEffects = listOf(BondEffectData(
            BondEffectScope.TEAM,
            rate = 100,
            support = BondEffectValues(rate = 100)
        )),
        mlbBondEffects = listOf(BondEffectData(
            BondEffectScope.TEAM,
            rate = 100,
            support = BondEffectValues(rate = 100)
        ))
    )

    private fun independentOracle(data: CompactBondDataset, quest: QuestPhaseData, formation: FormationSetup,
                                  options: BondSolverOption): OracleResult? {
        val positions = formation.slots.take(options.maxServants.coerceIn(1, 6))
        val selected = MutableList<Int?>(positions.size) { null }
        var best: OracleResult? = null
        fun evaluate() {
            val ids = selected.toList()
            val owned = ids.filterIndexed { index, id -> id != null && !positions[index].isSupport }
            if (owned.size != owned.toSet().size) return
            var cost = 0
            for (i in positions.indices) {
                val id = ids[i]
                if (positions[i].isSupport || id == null) continue
                cost += data.servants.getValue(id).cost
            }
            if (cost > (options.maxCost ?: Int.MAX_VALUE)) return
            val frontSupportCount = positions.indices.count { positions[it].isSupport && it < 3 }
            val bonds = positions.indices.map { i ->
                if (positions[i].isSupport || ids[i] == null) 0 else {
                    val rate = (if (options.frontlineBonus && i < 3) 200 else 0) + (if (options.frontlineBonus) frontSupportCount * 40 else 0)
                    kotlin.math.floor(quest.bond * (1.0 + rate / 1000.0)).toInt()
                }
            }
            val candidate = OracleResult(ids, bonds, bonds.sum(), cost)
            if (best == null || candidate.totalBond > best!!.totalBond) best = candidate
        }
        fun walk(position: Int) {
            if (position == positions.size) { evaluate(); return }
            val input = positions[position]
            if (input.isSupport) { selected[position] = null; walk(position + 1); return }
            val ids = input.servantId?.let(::listOf) ?: data.servants.keys.sorted()
            for (id in ids) { selected[position] = id; walk(position + 1) }
            if (input.servantId == null) { selected[position] = null; walk(position + 1) }
        }
        walk(0)
        return best
    }

    @Test fun independentOracleMatchesAllThreePathsAtBondBoundaries() = runBlocking {
        for (bond in listOf(0, 999, 1000, 1001)) {
            val data = dataset()
            val quest = QuestPhaseData(100 + bond, bond = bond)
            val oracle = independentOracle(data, quest, formation(), option())!!
            val expected = oracle.totalBond
            for (path in listOf(SolverPathMode.FORCE_CE_FIRST, SolverPathMode.FORCE_CE_STREAM, SolverPathMode.FORCE_GENERAL)) {
                val result = result(data, quest, formation(), option(), path = path)
                assertEquals(expected, result.best?.totalBond, "path=" + path + " bond=" + bond)
                assertTrue(result.provenOptimal)
                assertEquals(path != SolverPathMode.FORCE_GENERAL, result.isCeFirst)
                val best = result.best!!
                val ids = best.slots.take(3).filter { !it.isSupport }.mapNotNull { it.servantId }
                assertEquals(ids.size, ids.distinct().size)
                assertTrue(ids.all { it in data.servants })
                val recalculated = independentOracle(data, quest, FormationSetup(best.slots.take(3).map {
                    FormationSlotInput(servantId = it.servantId, isSupport = it.isSupport)
                }), option())!!
                assertEquals(expected, recalculated.totalBond)
                val concreteCost = best.slots.take(3).sumOf { slot ->
                    if (slot.isSupport || slot.servantId == null) 0 else data.servants.getValue(slot.servantId).cost
                }
                assertEquals(best.totalCost, concreteCost)
                assertEquals(best.slots.take(3).map { it.bond }, recalculated.bonds)
            }
        }
    }

    @Test fun fivePercentClassAndTeaSupportVariantRemainAvailable() = runBlocking {
        val data = dataset(tea = true)
        val quest = QuestPhaseData(2, bond = 1000)
        val result = result(data, quest, formation(), option(), path = SolverPathMode.FORCE_CE_FIRST)
        assertTrue(result.provenOptimal)
        assertNotNull(result.best)
        assertTrue(result.candidateCes?.repeatable?.contains(1) == true)
        assertTrue(result.best!!.slots[2].equip1?.id == 9403520 || result.best!!.slots[2].equip1?.id == 1)
    }

    @Test fun rawRestrictedFivePercentOracleIs1980WhileMergedProofDomainIs1890() = runBlocking {
        val ids = listOf(9403520, 9401970)
        val data = CompactBondDataset(servants = mapOf(1 to ServantData(1, collectionNo = 1, cost = 0),
            2 to ServantData(2, collectionNo = 2, cost = 0)), craftEssences = mapOf(
            ids[0] to CraftEssenceData(ids[0], collectionNo = ids[0], cost = 5,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50))),
            ids[1] to CraftEssenceData(ids[1], collectionNo = ids[1], cost = 6,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)))))
        val quest = QuestPhaseData(5, bond = 900)
        val rawOracleScores = mutableListOf<Int>()
        for (left in listOf<Int?>(null, ids[0], ids[1])) for (right in listOf<Int?>(null, ids[0], ids[1])) {
            if (left != null && right != null && left == right) continue
            val cost = (left?.let { data.craftEssences.getValue(it).cost } ?: 0) + (right?.let { data.craftEssences.getValue(it).cost } ?: 0)
            if (cost > 11) continue
            val partyRate = (if (left == null) 0 else 50) + (if (right == null) 0 else 50)
            val rawValue = kotlin.math.floor(900 * (1.0 + partyRate.coerceAtMost(5000) / 1000.0)).toInt()
            rawOracleScores += rawValue * 2
        }
        assertEquals(1980, rawOracleScores.max())
        val input = FormationSetup(List(6) { FormationSlotInput() })
        val restrictedOption = option(11).copy(maxServants = 2, frontlineBonus = false)
        for (path in listOf(SolverPathMode.FORCE_CE_FIRST, SolverPathMode.FORCE_CE_STREAM, SolverPathMode.FORCE_GENERAL)) {
            val result = result(data, quest, input, restrictedOption, path = path)
            assertTrue(result.provenOptimal)
            assertEquals(1890, result.best?.totalBond, "path=" + path)
        }
    }

    @Test fun infeasibleAndBudgetExhaustedAreDistinct() = runBlocking {
        val data = dataset()
        val quest = QuestPhaseData(3, bond = 1000)
        val noSolution = result(data, quest, formation(), option(0), path = SolverPathMode.FORCE_GENERAL)
        assertNull(noSolution.best)
        assertTrue(noSolution.provenOptimal)
        val budget = result(data, quest, formation(), option(), maxNodes = 1, path = SolverPathMode.FORCE_GENERAL)
        assertNull(budget.best)
        assertFalse(budget.provenOptimal)
    }

    @Test fun applierPreservesFixedSupportAndTailContracts() {
        val source = FormationSetup(listOf(
            FormationSlotInput(servantId = 1, dispServantId = 101, limitCount = 2, equip1 = SolvedCe(1, false), equip3 = SolvedCe(1, true), grandSvt = true),
            FormationSlotInput(servantId = 2, dispServantId = 102, limitCount = 3),
            FormationSlotInput(isSupport = true, equip1 = SolvedCe(1, false)),
            FormationSlotInput(servantId = 3), FormationSlotInput(), FormationSlotInput(servantId = 4)))
        val opts = option().copy(maxServants = 3, svtBonus = List(6) { SlotCustomBonus(isBond15 = true, isBondReachLimit = true) })
        val nullSlot = SolvedSlot(3, null, null, null, null, false, false, false, 0, 0, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), false, false)
        val team = SolvedTeam(10, 0, listOf(
            SolvedSlot(0, 1, 4, null, null, false, true, true, 1, 0, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), true, true),
            SolvedSlot(1, 3, 1, SolvedCe(1, true), null, false, false, false, 2, 0, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), false, false),
            SolvedSlot(2, null, null, SolvedCe(1, false), SolvedCe(1, true), true, false, true, 0, 0, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), false, false), nullSlot), emptyList())
        val (applied, appliedOption) = SolvedTeamApplier.applyTo(team, source, opts, dataset())
        assertEquals(4, applied.slots[0].limitCount)
        assertTrue(applied.slots[0].grandSvt)
        assertEquals(3, applied.slots[1].servantId)
        assertTrue(applied.slots[2].isSupport)
        assertNull(applied.slots[3].servantId)
        assertFalse(appliedOption.svtBonus[1].isBond15)
        assertFalse(appliedOption.svtBonus[1].isBondReachLimit)
        assertTrue(appliedOption.svtBonus[0].isBond15)
    }

    @Test fun cancellationLatencyIsUnderTwoHundredMilliseconds() = runBlocking {
        val data = dataset(servants = 60)
        val job = launch { FormationBondSolver(data).solveProgressively(QuestPhaseData(4, bond = 1000), formation(), option(), null, forcePath = SolverPathMode.FORCE_GENERAL).collect {} }
        delay(10)
        val elapsed = measureTimeMillis { job.cancelAndJoin() }
        println("取消响应耗时=" + elapsed + "ms")
        assertTrue(elapsed <= 200, "cancel elapsed=" + elapsed + "ms")
    }

    @Test fun representativeCandidatePressureStaysBoundedByNodeBudget() = runBlocking {
        val data = dataset(servants = 80)
        val quest = QuestPhaseData(4000801, phase = 1, bond = 1001, isUseGrandBoard = true, grandBoardInitPos = (1..6).toList())
        val pools = ManagementFactory.getMemoryPoolMXBeans().filter { it.type == MemoryType.HEAP }
        pools.forEach { it.resetPeakUsage() }
        val startedAt = System.nanoTime()
        val result = result(data, quest, formation(), option(), maxNodes = 200, path = SolverPathMode.FORCE_CE_STREAM)
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        val peak = pools.sumOf { it.peakUsage.used }
        println("SYNTHETIC_EQUIVALENT_PRESSURE servants=80 visited=${result.visitedNodes} " +
            "elapsedMs=$elapsedMs heapCapBytes=${Runtime.getRuntime().maxMemory()} peakHeapPoolSumBytes=$peak")
        assertTrue(result.provenOptimal)
        assertTrue(result.visitedNodes <= 200)
        assertTrue(peak < Runtime.getRuntime().maxMemory(), "合成等效压力堆峰值达到 JVM 堆上限")
    }
    @Test fun boundaryMatrixCoversFixedFamilyNegativeTraitCapTieOrderGrandLayoutsAndCancelBeforeAfterFirstWitness() = runBlocking {
        val familyData = CompactBondDataset(craftEssences = mapOf(
            9400970 to CraftEssenceData(9400970, collectionNo = 1, hasTraitBondEffect = true),
            9401060 to CraftEssenceData(9401060, collectionNo = 2, hasTraitBondEffect = true)))
        val familyFormation = FormationSetup(listOf(FormationSlotInput(equip1 = SolvedCe(9400970, true)),
            FormationSlotInput(equip1 = SolvedCe(9401060, true)), FormationSlotInput(), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        assertInstanceOf(ValidationError.CeIdentityConflict::class.java,
            FormationBondSolver(familyData).validateFormation(QuestPhaseData(7), familyFormation, option(), null))

        val negativeCe = CraftEssenceData(99, collectionNo = 99,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100, targetPartial = listOf(-9))),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100, targetPartial = listOf(-9))))
        val negativeData = CompactBondDataset(servants = mapOf(1 to ServantData(1, collectionNo = 1, baseTraits = listOf(9)),
            2 to ServantData(2, collectionNo = 2, baseTraits = listOf(8))), craftEssences = mapOf(99 to negativeCe))
        val negativeQuest = QuestPhaseData(8, bond = 100)
        val negativeFormation = FormationSetup(listOf(FormationSlotInput(servantId = 1, equip1 = SolvedCe(99, true)),
            FormationSlotInput(servantId = 2), FormationSlotInput(isSupport = true), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        val negativeSummary = ManualBondCalculator.calculate(negativeData, negativeQuest, negativeFormation, option())
        assertEquals(0, negativeSummary.slots[0].equipAddRate)
        assertEquals(150, BondNumericKernel.computeSlotBond(100, 0, 9000, 500, 0, 1))

        val tieData = dataset(servants = 2)
        val tie = result(tieData, QuestPhaseData(9, bond = 100), FormationSetup(List(6) { FormationSlotInput() }), option().copy(maxServants = 2), path = SolverPathMode.FORCE_GENERAL)
        assertTrue(tie.ties.zipWithNext().all { signature(it.first) <= signature(it.second) })

        val grandQuest = QuestPhaseData(4000801, phase = 1, isUseGrandBoard = true, grandBoardInitPos = (1..6).toList())
        assertTrue(GrandFormationSolver.layouts(grandQuest, 2, listOf(0, 1, 2)).contains(emptySet()))
        assertTrue(GrandFormationSolver.layouts(grandQuest, 2, listOf(0, 1, 2)).contains(setOf(0, 1)))

        val pressure = dataset(servants = 80)
        val before = launch { FormationBondSolver(pressure).solveProgressively(QuestPhaseData(10, bond = 1000), formation(), option(), null, forcePath = SolverPathMode.FORCE_GENERAL).collect {} }
        val beforeMs = measureTimeMillis { before.cancelAndJoin() }
        val witness = CompletableDeferred<Unit>()
        val afterJob = launch { FormationBondSolver(pressure).solveProgressively(QuestPhaseData(11, bond = 1000), formation(), option(), null,
            forcePath = SolverPathMode.FORCE_GENERAL).collect { if (it.result?.best != null) witness.complete(Unit) } }
        withTimeout(5000) { witness.await() }
        val afterMs = measureTimeMillis { afterJob.cancelAndJoin() }
        println("首解前取消=" + beforeMs + "ms 首解后取消=" + afterMs + "ms")
        assertTrue(beforeMs <= 200)
        assertTrue(afterMs <= 200)
    }

    @Test fun grandSupportEquipmentsUseSeparateIdentityPoolAndRejectMutualFamilyDuplicates() = runBlocking {
        val portrait = oraclePortraitIds.first()
        val portraitSibling = oraclePortraitIds.last()
        val uniqueCe = 9403520
        val data = CompactBondDataset(
            servants = mapOf(1 to ServantData(1, collectionNo = 1, cost = 3, baseTraits = listOf(1))),
            craftEssences = listOf(portrait, portraitSibling, uniqueCe).associateWith(::identityTestCe),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 112)
        )
        val quest = QuestPhaseData(
            id = 4000801,
            phase = 1,
            bond = 100,
            isUseGrandBoard = true,
            grandBoardInitPos = (1..6).toList()
        )
        val options = option().copy(maxServants = 2, favoriteSvtOnly = false, favoriteSvtEquipOnly = false)
        val legalFormation = FormationSetup(listOf(
            FormationSlotInput(servantId = 1, equip1 = SolvedCe(portrait, false)),
            FormationSlotInput(
                isSupport = true,
                grandSvt = true,
                equip1 = SolvedCe(portrait, false),
                equip3 = SolvedCe(uniqueCe, false)
            )
        ))

        val legalOracle = enumerateIdentityLayouts(
            ownedChoices = listOf(listOf(portrait)),
            supportChoicesByPosition = listOf(listOf(listOf(portrait, uniqueCe)))
        )
        assertEquals(1, legalOracle.size, "Oracle 应允许相同家族身份分别出现在自有与助战身份池")
        assertNull(FormationBondSolver(data).validateFormation(quest, legalFormation, options, null))

        for (path in listOf(
            SolverPathMode.FORCE_CE_FIRST,
            SolverPathMode.FORCE_CE_STREAM,
            SolverPathMode.FORCE_GENERAL
        )) {
            val solved = result(data, quest, legalFormation, options, path = path).best
            assertNotNull(solved, "path=$path")
            assertEquals(legalOracle.single().ownedCeIds.single(), solved!!.slots[0].equip1?.id, "path=$path 自有槽身份")
            assertEquals(portrait, solved.slots[1].equip1?.id, "path=$path 助战 equip1 身份")
            assertEquals(uniqueCe, solved.slots[1].equip3?.id, "path=$path 助战 equip3 身份")
            assertTrue(solved.slots[1].isSupport)
            assertTrue(solved.slots[1].enableGrand)
        }

        val searchData = data.copy(craftEssences = listOf(portrait, uniqueCe).associateWith { id ->
            CraftEssenceData(
                id = id,
                collectionNo = id,
                cost = 1,
                hasTraitBondEffect = true,
                normalBondEffects = listOf(BondEffectData(
                    BondEffectScope.TEAM,
                    rate = 60,
                    support = BondEffectValues(rate = 60)
                )),
                mlbBondEffects = listOf(BondEffectData(
                    BondEffectScope.TEAM,
                    rate = 100,
                    support = BondEffectValues(rate = 100)
                ))
            )
        })
        val searchQuest = quest.copy(bond = 100)
        val searchFormation = FormationSetup(listOf(
            FormationSlotInput(servantId = 1, limitCount = 4, equip1 = SolvedCe(portrait, true)),
            FormationSlotInput(isSupport = true, grandSvt = true)
        ))
        val searchOptions = options.copy(frontlineBonus = false)

        data class BruteTeam(
            val supportEquip1: SolvedCe?,
            val supportEquip3: SolvedCe?,
            val slotBonds: List<Int>,
            val totalBond: Int,
            val totalCost: Int,
            val stableKey: String
        )

        val supportChoices = listOf<SolvedCe?>(null) + listOf(portrait, uniqueCe).flatMap { id ->
            listOf(SolvedCe(id, false), SolvedCe(id, true))
        }
        val bruteTeams = mutableListOf<BruteTeam>()
        for (equip1 in supportChoices) for (equip3 in supportChoices) {
            val selected = listOfNotNull(equip1?.id, equip3?.id)
            val identities = selected.mapNotNull(::oracleUniqueIdentity)
            if (identities.size != identities.distinct().size) continue

            val supportRate = listOfNotNull(equip1, equip3).fold(0) { total, choice ->
                total + if (choice.limitBreak) 100 else 60
            }
            val ownedRate = 100
            val ownedBond = kotlin.math.floor(searchQuest.bond * (1.0 + (ownedRate + supportRate) / 1000.0)).toInt()
            val totalCost = searchData.servants.getValue(1).cost + searchData.craftEssences.getValue(portrait).cost
            val stableKey = "0:1:4:$portrait:true:null:null|1:null:null:${equip1?.id}:${equip1?.limitBreak}:${equip3?.id}:${equip3?.limitBreak}"
            bruteTeams += BruteTeam(equip1, equip3, listOf(ownedBond, 0), ownedBond, totalCost, stableKey)
        }
        val bruteBest = bruteTeams.minWith(
            compareByDescending<BruteTeam> { it.totalBond }
                .thenByDescending { it.totalCost }
                .thenBy { it.stableKey }
        )
        assertEquals(130, bruteBest.totalBond)
        assertEquals(SolvedCe(portrait, true), bruteBest.supportEquip1)
        assertEquals(SolvedCe(uniqueCe, true), bruteBest.supportEquip3)

        for (path in listOf(
            SolverPathMode.FORCE_CE_FIRST,
            SolverPathMode.FORCE_CE_STREAM,
            SolverPathMode.FORCE_GENERAL
        )) {
            val solved = result(searchData, searchQuest, searchFormation, searchOptions, path = path)
            assertTrue(solved.provenOptimal, "path=$path")
            val best = solved.best ?: fail("path=$path 未返回冠位助战见证")
            val actual = best.slots.take(2)
            assertEquals(bruteBest.slotBonds, actual.map { it.bond }, "path=$path 逐槽羁绊")
            assertEquals(bruteBest.totalBond, best.totalBond, "path=$path 总羁绊")
            assertEquals(bruteBest.totalCost, best.totalCost, "path=$path COST")
            assertEquals(portrait, actual[0].equip1?.id, "path=$path 自有身份池固定礼装")
            assertEquals(bruteBest.supportEquip1, actual[1].equip1, "path=$path 助战 equip1")
            assertEquals(bruteBest.supportEquip3, actual[1].equip3, "path=$path 助战 equip3")
            assertNotNull(actual[1].equip1, "path=$path 助战 equip1 必须填充")
            assertNotNull(actual[1].equip3, "path=$path 助战 equip3 必须填充")
            assertTrue(actual[1].enableGrand, "path=$path 助战冠位状态")
        }

        val illegalFormation = legalFormation.copy(slots = legalFormation.slots.mapIndexed { index, slot ->
            if (index == 1) slot.copy(equip3 = SolvedCe(portraitSibling, false)) else slot
        })
        val illegalOracle = enumerateIdentityLayouts(
            ownedChoices = listOf(listOf(portrait)),
            supportChoicesByPosition = listOf(listOf(listOf(portrait, portraitSibling)))
        )
        assertTrue(illegalOracle.isEmpty(), "Oracle 应拒绝同一助战冠位位 equip1/equip3 的家族重复")
        val validation = FormationBondSolver(data).validateFormation(quest, illegalFormation, options, null)
        assertInstanceOf(ValidationError.CeIdentityConflict::class.java, validation)
        val conflict = validation as ValidationError.CeIdentityConflict
        assertEquals(
            setOf(ConflictSlot(1, 1, portrait), ConflictSlot(1, 3, portraitSibling)),
            conflict.conflicts.toSet()
        )
    }

    @Test fun portraitsAndFsnFixedConflictsCoverEveryActualFamilyPairWithSparseDatasets() {
        val families = listOf(oraclePortraitIds, oracleFsnIds)
        for (family in families) {
            for (firstIndex in family.indices) {
                for (secondIndex in firstIndex + 1 until family.size) {
                    val first = family[firstIndex]
                    val second = family[secondIndex]
                    val data = CompactBondDataset(craftEssences = mapOf(
                        first to identityTestCe(first),
                        second to identityTestCe(second)
                    ))
                    val oracle = enumerateIdentityLayouts(
                        ownedChoices = listOf(listOf(first), listOf(second)),
                        supportChoicesByPosition = emptyList()
                    )
                    assertTrue(oracle.isEmpty(), "独立 Oracle 未识别同家族冲突：$first / $second")
                    val separatePools = enumerateIdentityLayouts(
                        ownedChoices = listOf(listOf(first)),
                        supportChoicesByPosition = listOf(listOf(listOf(second)))
                    )
                    assertEquals(1, separatePools.size, "owned 与 support 身份池不能互相冲突：$first / $second")

                    val formation = FormationSetup(listOf(
                        FormationSlotInput(equip1 = SolvedCe(first, true)),
                        FormationSlotInput(equip1 = SolvedCe(second, true))
                    ))
                    val validation = FormationBondSolver(data).validateFormation(
                        QuestPhaseData(77), formation, option().copy(maxServants = 2), null
                    )
                    assertInstanceOf(
                        ValidationError.CeIdentityConflict::class.java,
                        validation,
                        "固定家族身份冲突未被拒绝：$first / $second"
                    )
                    val conflict = validation as ValidationError.CeIdentityConflict
                    assertEquals(
                        setOf(ConflictSlot(0, 1, first), ConflictSlot(1, 1, second)),
                        conflict.conflicts.toSet(),
                        "家族冲突槽位不匹配：$first / $second"
                    )
                }
            }
        }
    }

    @Test fun bruteForceOracleMatchesSignedTraitsCapAndStableTiesOnAllPaths() = runBlocking {
        val restrictedCe = CraftEssenceData(
            id = 99,
            collectionNo = 99,
            cost = 1,
            hasTraitBondEffect = true,
            normalBondEffects = listOf(BondEffectData(
                BondEffectScope.TEAM,
                rate = 800,
                targetPartial = listOf(-9)
            )),
            mlbBondEffects = listOf(BondEffectData(
                BondEffectScope.TEAM,
                rate = 1200,
                targetPartial = listOf(-9)
            ))
        )
        val restrictedData = CompactBondDataset(
            servants = mapOf(
                1 to ServantData(1, collectionNo = 1, cost = 3, baseTraits = listOf(9)),
                2 to ServantData(2, collectionNo = 2, cost = 3, baseTraits = listOf(8))
            ),
            craftEssences = mapOf(99 to restrictedCe),
            maxFriendShipUpRatio = 500,
            userLevel = mapOf(1 to 112)
        )
        val quest = QuestPhaseData(900, bond = 100)
        val input = FormationSetup(listOf(FormationSlotInput()))
        val options = option().copy(
            maxServants = 1,
            frontlineBonus = false,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false
        )

        data class BruteChoice(val servantId: Int, val limit: Int, val ce: SolvedCe?, val bond: Int, val cost: Int)
        val bruteChoices = mutableListOf<BruteChoice>()
        for (servant in restrictedData.servants.values.sortedBy { it.id }) {
            for (limit in 0..4) for (ceChoice in listOf<SolvedCe?>(null, SolvedCe(99, false), SolvedCe(99, true))) {
                val excludedByNegativeTrait = 9 in servant.baseTraits
                val ceRate = if (ceChoice == null || excludedByNegativeTrait) 0 else if (ceChoice.limitBreak) 1200 else 800
                val cappedRate = minOf(ceRate, restrictedData.maxFriendShipUpRatio)
                val bond = kotlin.math.floor(quest.bond * (1.0 + cappedRate / 1000.0)).toInt()
                val cost = servant.cost + (ceChoice?.let { restrictedCe.cost } ?: 0)
                bruteChoices += BruteChoice(servant.id, limit, ceChoice, bond, cost)
            }
        }
        val bruteBest = bruteChoices.minWith(
            compareByDescending<BruteChoice> { it.bond }
                .thenByDescending { it.cost }
                .thenBy { it.servantId }
                .thenBy { it.limit }
                .thenBy { it.ce?.id ?: -1 }
                .thenBy { it.ce?.limitBreak ?: false }
        )
        assertEquals(2, bruteBest.servantId, "负号特性应排除 trait 9 从者")
        assertEquals(SolvedCe(99, false), bruteBest.ce, "封顶后 normal/MLB 同分时按具体版本稳定顺序")
        assertEquals(150, bruteBest.bond, "羁绊倍率应封顶到 500")

        for (path in listOf(
            SolverPathMode.FORCE_CE_FIRST,
            SolverPathMode.FORCE_CE_STREAM,
            SolverPathMode.FORCE_GENERAL
        )) {
            val solved = result(restrictedData, quest, input, options, path = path)
            val best = solved.best ?: fail("path=$path 未返回负号特性 Oracle 见证")
            val actual = best.slots.first()
            assertEquals(bruteBest.servantId, actual.servantId, "path=$path 从者身份")
            assertEquals(bruteBest.limit, actual.limitCount, "path=$path 灵基")
            assertEquals(bruteBest.ce, actual.equip1, "path=$path 礼装身份与版本")
            assertEquals(bruteBest.bond, actual.bond, "path=$path 封顶后羁绊")
            assertEquals(bruteBest.cost, best.totalCost, "path=$path COST")
        }

        val tieData = CompactBondDataset(
            servants = mapOf(
                1 to ServantData(1, collectionNo = 1, cost = 1, baseTraits = listOf(1)),
                2 to ServantData(2, collectionNo = 2, cost = 1, baseTraits = listOf(2))
            ),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 112)
        )
        val tieOptions = options.copy(maxCost = 10)
        data class TieChoice(val servantId: Int, val limit: Int, val bond: Int, val cost: Int)
        val tieOracle = (1..2).flatMap { servantId ->
            (0..4).map { limit -> TieChoice(servantId, limit, 100, 1) }
        }.minWith(
            compareByDescending<TieChoice> { it.bond }
                .thenByDescending { it.cost }
                .thenBy { it.servantId }
                .thenBy { it.limit }
        )
        assertEquals(TieChoice(1, 0, 100, 1), tieOracle)
        for (path in listOf(
            SolverPathMode.FORCE_CE_FIRST,
            SolverPathMode.FORCE_CE_STREAM,
            SolverPathMode.FORCE_GENERAL
        )) {
            val solved = result(tieData, quest, input, tieOptions, path = path)
            val best = solved.best ?: fail("path=$path 未返回同分 Oracle 见证")
            assertEquals(tieOracle.servantId, best.slots.first().servantId, "path=$path 稳定从者排序")
            assertEquals(tieOracle.limit, best.slots.first().limitCount, "path=$path 稳定灵基排序")
            assertEquals(tieOracle.bond, best.slots.first().bond, "path=$path 同分羁绊")
            assertEquals(tieOracle.cost, best.totalCost, "path=$path 同分 COST")
            assertTrue(solved.ties.zipWithNext().all { signature(it.first) <= signature(it.second) }, "path=$path tie 列表稳定排序")
        }
    }

    @Test fun equalScoreOracleKeepsStableConcreteServantAndCeIdentityAtEachSlot() = runBlocking {
        val servants = mapOf(
            1 to ServantData(1, collectionNo = 1, cost = 1, baseTraits = listOf(1)),
            2 to ServantData(2, collectionNo = 2, cost = 1, baseTraits = listOf(2))
        )
        val ces = mapOf(
            11 to identityTestCe(11),
            12 to identityTestCe(12)
        )
        val data = CompactBondDataset(
            servants = servants,
            craftEssences = ces,
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 112)
        )
        val quest = QuestPhaseData(9, bond = 100)
        val options = option().copy(maxServants = 2, maxCost = 100, frontlineBonus = false)
        val formation = FormationSetup(List(2) { FormationSlotInput() })

        data class TieOracleTeam(
            val servantIds: List<Int>,
            val limits: List<Int>,
            val ceIds: List<Int?>,
            val limitBreaks: List<Boolean>,
            val totalBond: Int,
            val totalCost: Int
        )

        val oracleTeams = mutableListOf<TieOracleTeam>()
        for (servantIds in listOf(listOf(1, 2), listOf(2, 1))) {
            for (limits in (0..4).flatMap { first -> (0..4).map { second -> listOf(first, second) } }) {
                val ceAssignments = listOf(
                    listOf<Int?>(null, null), listOf(11, null), listOf(12, null),
                    listOf(null, 11), listOf(null, 12), listOf(11, 12),
                    listOf(12, 11), listOf(11, 11), listOf(12, 12)
                )
                for (ceIds in ceAssignments) {
                    if (ceIds.filterNotNull().let { it.size != it.distinct().size }) continue
                    // For this fixture normal and MLB variants are byte-for-byte
                    // effect-equivalent, so the independently specified CE
                    // dominance rule removes normal before concrete assignment.
                    val lbVariants = ceIds.map { id -> if (id == null) listOf(false) else listOf(true) }
                    for (firstLb in lbVariants[0]) for (secondLb in lbVariants[1]) {
                        val rates = ceIds.count { it != null } * 100
                        val perSlotBond = kotlin.math.floor(100 * (1.0 + rates / 1000.0)).toInt()
                        val totalCost = servantIds.sumOf { servants.getValue(it).cost } +
                            ceIds.filterNotNull().sumOf { ces.getValue(it).cost }
                        oracleTeams += TieOracleTeam(
                            servantIds,
                            limits,
                            ceIds,
                            listOf(firstLb, secondLb),
                            perSlotBond * 2,
                            totalCost
                        )
                    }
                }
            }
        }
        val oracleBest = oracleTeams.minWith(
            compareByDescending<TieOracleTeam> { it.totalBond }
                .thenByDescending { it.totalCost }
                .thenBy { it.servantIds[0] }
                .thenBy { it.limits[0] }
                .thenBy { it.ceIds[0] ?: -1 }
                .thenBy { it.limitBreaks[0] }
                .thenBy { it.servantIds[1] }
                .thenBy { it.limits[1] }
                .thenBy { it.ceIds[1] ?: -1 }
                .thenBy { it.limitBreaks[1] }
        )
        assertEquals(240, oracleBest.totalBond)
        assertEquals(4, oracleBest.totalCost)

        fun actualIdentityRows(team: SolvedTeam): List<List<Any?>> = team.slots.take(2).map { slot ->
            listOf(slot.servantId, slot.limitCount, slot.equip1?.id, slot.equip1?.limitBreak)
        }
        val expectedRows = oracleBest.servantIds.indices.map { index ->
            listOf(oracleBest.servantIds[index], oracleBest.limits[index], oracleBest.ceIds[index], oracleBest.limitBreaks[index])
        }

        var stableRows: List<List<Any?>>? = null
        for (path in listOf(
            SolverPathMode.FORCE_CE_FIRST,
            SolverPathMode.FORCE_CE_STREAM,
            SolverPathMode.FORCE_GENERAL
        )) {
            repeat(2) {
                val solved = result(data, quest, formation, options, path = path)
                val best = solved.best ?: fail("path=$path 未返回最优见证")
                assertEquals(oracleBest.totalBond, best.totalBond, "path=$path")
                assertEquals(oracleBest.totalCost, best.totalCost, "path=$path")
                val rows = actualIdentityRows(best)
                assertEquals(expectedRows, rows, "path=$path 的逐槽具体身份")
                if (stableRows == null) stableRows = rows else assertEquals(stableRows, rows, "path=$path 重复运行的逐槽身份")
            }
        }
    }
}






