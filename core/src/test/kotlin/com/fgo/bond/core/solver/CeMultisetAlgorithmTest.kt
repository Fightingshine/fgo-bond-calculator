package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CeMultisetAlgorithmTest {
    @Test
    fun `CE first counts unordered class multisets rather than slot Cartesian nodes`() = runBlocking {
        val servants = (1..3).associateWith { id ->
            ServantData(id, collectionNo = id, cost = 1, baseTraits = listOf(id))
        }
        val ce = CraftEssenceData(
            id = 10,
            collectionNo = 10,
            cost = 1,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100))
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(ce.id to ce),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 112)
        )
        val quest = QuestPhaseData(id = 1, bond = 100)
        val formation = FormationSetup(List(2) { FormationSlotInput() })
        val option = BondSolverOption(
            maxCost = 20,
            maxServants = 2,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )

        for (path in listOf(SolverPathMode.FORCE_CE_FIRST, SolverPathMode.FORCE_CE_STREAM)) {
            val final = FormationBondSolver(dataset)
                .solveProgressively(quest, formation, option, null, forcePath = path)
                .last()
            val result = requireNotNull(final.result) { final.errorMessage.orEmpty() }
            assertTrue(result.provenOptimal, "path=$path")
            assertEquals(240, result.best?.totalBond, "path=$path")
            assertEquals(3, result.visitedNodes, "应只评估 0/1/2 张 CE 的三个无序多重集，path=$path")
        }
    }

    @Test
    fun `AUTO falls back when a fixed CE depends on its free wearer`() = runBlocking {
        val servants = (1..2).associateWith { id ->
            ServantData(id, collectionNo = id, cost = 1, baseTraits = listOf(id))
        }
        val restricted = CraftEssenceData(
            id = 20,
            collectionNo = 20,
            cost = 1,
            hasTraitBondEffect = true,
            normalBondEffects = listOf(
                BondEffectData(BondEffectScope.TEAM, rate = 100, wearerActIndiv = listOf(1))
            ),
            mlbBondEffects = listOf(
                BondEffectData(BondEffectScope.TEAM, rate = 100, wearerActIndiv = listOf(1))
            )
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(20 to restricted),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 112)
        )
        val quest = QuestPhaseData(id = 2, bond = 100)
        val formation = FormationSetup(listOf(
            FormationSlotInput(equip1 = SolvedCe(20, true)),
            FormationSlotInput()
        ))
        val option = BondSolverOption(
            maxCost = 20,
            maxServants = 2,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )

        val final = FormationBondSolver(dataset)
            .solveProgressively(quest, formation, option, null, forcePath = SolverPathMode.AUTO)
            .last()
        val result = requireNotNull(final.result) { final.errorMessage.orEmpty() }
        assertTrue(result.provenOptimal)
        assertTrue(!result.isCeFirst)
    }

    @Test
    fun `fixed grand servant with searchFixedAscensions stays on CE_FIRST and treats equip3 as zero cost`() = runBlocking {
        val servants = mapOf(
            1 to ServantData(1, collectionNo = 1, cost = 16, baseTraits = listOf(100), ascensionTraits = mapOf(1 to listOf(100, 200))),
            2 to ServantData(2, collectionNo = 2, cost = 4, baseTraits = listOf(100))
        )
        val ce1 = CraftEssenceData(
            id = 10, collectionNo = 10, cost = 12,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100))
        )
        val ce3 = CraftEssenceData(
            id = 20, collectionNo = 20, cost = 12,
            hasTraitBondEffect = true,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 250, targetOrAll = listOf(listOf(200)))),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 250, targetOrAll = listOf(listOf(200))))
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(ce1.id to ce1, ce3.id to ce3),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 112)
        )
        val quest = QuestPhaseData(id = 94137202, bond = 1000, isUseGrandBoard = true)
        val formation = FormationSetup(listOf(
            FormationSlotInput(servantId = 1, limitCount = 4, equip1 = SolvedCe(10, true), grandSvt = true),
            FormationSlotInput()
        ))
        val option = BondSolverOption(
            maxCost = 32, // 16 (svt1) + 12 (ce1) + 4 (svt2) + 0 (ce3 equip3) = 32; equip3 must NOT be blocked by cost=12!
            maxServants = 2,
            searchFixedAscensions = true,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )

        val final = FormationBondSolver(dataset)
            .solveProgressively(quest, formation, option, null, forcePath = SolverPathMode.AUTO)
            .last()
        val result = requireNotNull(final.result) { final.errorMessage.orEmpty() }
        assertTrue(result.provenOptimal)
        assertTrue(result.isCeFirst, "固定从者开启固定灵基搜索时仍应命中 CE-first 路径")
        assertEquals(32, result.best?.totalCost)
        assertEquals(20, result.best?.slots?.get(0)?.equip3?.id, "冠位第 2 张礼装 equip3 应计 0 COST 并成功装备")
        assertEquals(1, result.best?.slots?.get(0)?.limitCount, "固定灵基搜索应自动切到带特性 200 的灵基 1")
    }

    @Test
    fun `quest individuality restriction filters free servants to matching class only`() = runBlocking {
        // Mimics 冠位钻研战〔Caster〕 VII (94151247): individuality == 104 (Caster only)
        val servants = mapOf(
            1 to ServantData(1, collectionNo = 1, classId = 5, cost = 16, baseTraits = listOf(104, 200)), // Caster
            2 to ServantData(2, collectionNo = 2, classId = 5, cost = 4, baseTraits = listOf(104)),       // Caster
            3 to ServantData(3, collectionNo = 3, classId = 1, cost = 3, baseTraits = listOf(100, 200))   // Saber (higher trait match, MUST be excluded!)
        )
        val ce = CraftEssenceData(
            id = 30, collectionNo = 30, cost = 12,
            hasTraitBondEffect = true,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(200)))),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(200))))
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(ce.id to ce),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 117)
        )
        val quest = QuestPhaseData(
            id = 94151247,
            bond = 4748,
            isUseGrandBoard = true,
            restrictions = listOf(
                QuestRestrictionData("myGrandSvt", RestrictionRangeType.EQUAL, listOf(104)),
                QuestRestrictionData("individuality", RestrictionRangeType.EQUAL, listOf(104))
            )
        )
        val formation = FormationSetup(listOf(
            FormationSlotInput(servantId = 1, limitCount = 4, grandSvt = true),
            FormationSlotInput()
        ))
        val option = BondSolverOption(
            maxCost = 117,
            maxServants = 2,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )

        val final = FormationBondSolver(dataset)
            .solveProgressively(quest, formation, option, null, forcePath = SolverPathMode.AUTO)
            .last()
        val result = requireNotNull(final.result) { final.errorMessage.orEmpty() }
        assertTrue(result.provenOptimal)
        val usedIds = result.best!!.slots.mapNotNull { it.servantId }
        assertTrue(3 !in usedIds, "非 Caster 从者 #3 不得进入冠位戴冠战〔Caster〕候选")
        assertTrue(2 in usedIds, "应选入满足职阶限制 104 的 Caster 从者 #2")
        assertTrue(3 !in result.candidateSvtIds.orEmpty(), "候选从者池中也不得包含非 Caster 从者 #3")
    }

    @Test
    fun `solver collects runner-up score bands in addition to optimal group`() = runBlocking {
        val servants = mapOf(
            1 to ServantData(1, collectionNo = 1, cost = 4, baseTraits = listOf(104)),
            2 to ServantData(2, collectionNo = 2, cost = 4, baseTraits = listOf(104))
        )
        val ce10 = CraftEssenceData(
            id = 9401970, collectionNo = 10, cost = 12,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100))
        )
        val ce5 = CraftEssenceData(
            id = 9400010, collectionNo = 11, cost = 9,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50))
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(ce10.id to ce10, ce5.id to ce5),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 117)
        )
        val quest = QuestPhaseData(id = 100, bond = 1000)
        val formation = FormationSetup(List(2) { FormationSlotInput() })
        val option = BondSolverOption(
            maxCost = 100,
            maxServants = 2,
            maxCandidateTeams = 20,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )
        val final = FormationBondSolver(dataset)
            .solveProgressively(quest, formation, option, null, forcePath = SolverPathMode.AUTO)
            .last()
        val result = requireNotNull(final.result) { final.errorMessage.orEmpty() }
        assertTrue(result.provenOptimal)
        val distinctScores = result.candidates.map { it.totalBond }.distinct()
        assertTrue(distinctScores.size >= 2, "候选结果应包含最优与次优多个分数分段，实际仅 ${distinctScores}")
    }

    @Test
    fun `grand support prunes dominated pairs, filters unreleased CEs, and accounts for support combinations`() = runBlocking {
        val servants = mapOf(
            1 to ServantData(1, collectionNo = 1, classId = 5, cost = 16, baseTraits = listOf(104, 200)),
            2 to ServantData(2, collectionNo = 2, classId = 5, cost = 4, baseTraits = listOf(104, 201)),
            3 to ServantData(3, collectionNo = 3, classId = 5, cost = 4, baseTraits = listOf(104, 202))
        )
        val ces = mapOf(
            // Caster +20% (MLB) / +5% (Normal) - dominates all weaker general CEs for Caster-only quest
            101 to CraftEssenceData(
                id = 101, collectionNo = 101, cost = 12, hasTraitBondEffect = true,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, targetOrAll = listOf(listOf(104)))),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(104))))
            ),
            // Teatime +5% own / +15% support
            9403520 to CraftEssenceData(
                id = 9403520, collectionNo = 9403520, cost = 12,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, support = BondEffectValues(rate = 50))),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, support = BondEffectValues(rate = 150)))
            ),
            // Trait 200 +20%
            102 to CraftEssenceData(
                id = 102, collectionNo = 102, cost = 12, hasTraitBondEffect = true,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, targetOrAll = listOf(listOf(200)))),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(200))))
            ),
            // Non-Caster +20% (zero effect on Caster-only pool!)
            103 to CraftEssenceData(
                id = 103, collectionNo = 103, cost = 12, hasTraitBondEffect = true,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, targetOrAll = listOf(listOf(100)))),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(100))))
            ),
            // Unreleased in CN (+50% super CE that MUST NOT appear under ReleaseReference.CN)
            999 to CraftEssenceData(
                id = 999, collectionNo = 999, cost = 12, hasTraitBondEffect = true,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 500)),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 500))
            )
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = ces,
            entityRelease = mapOf(Region.CN to setOf(1, 2, 3, 101, 102, 103, 9403520)),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 117)
        )
        val quest = QuestPhaseData(
            id = 94151247,
            bond = 4748,
            isUseGrandBoard = true,
            restrictions = listOf(QuestRestrictionData("individuality", RestrictionRangeType.EQUAL, listOf(104)))
        )
        val formation = FormationSetup(listOf(
            FormationSlotInput(servantId = 1, limitCount = 4, grandSvt = true),
            FormationSlotInput(isSupport = true, grandSvt = true),
            FormationSlotInput()
        ))
        val option = BondSolverOption(
            maxCost = 117,
            maxServants = 3,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.CN,
            frontlineBonus = false
        )

        val prepared = CandidatePreparer.prepare(dataset, quest, formation, option, null)
        val problem = requireNotNull(CeFirstProblemBuilder.build(dataset, quest, option, prepared))
        assertTrue(problem.ownCes.none { 999 in it.variants }, "国服未实装礼装 999 不得进入自有候选")
        assertTrue(problem.ownCes.none { 103 in it.variants }, "对当前职阶全 0 加成的礼装 103 应被剔除")
        val supportChoices = problem.positions[1].supportChoices
        // Only (101, 9403520) and (101, 102) are Pareto-undominated!
        assertEquals(2, supportChoices.size, "冠位助战应剪枝对称与受支配礼装对，仅剩 2 个帕累托最优对，实际=${supportChoices.map { it.equip1?.id to it.equip3?.id }}")
        assertEquals(problem.ownEstimatedMultisets * 2L, problem.estimatedMultisets, "理论组合数应计入助战组合倍数")

        val final = FormationBondSolver(dataset)
            .solveProgressively(quest, formation, option, null, forcePath = SolverPathMode.AUTO)
            .last()
        val result = requireNotNull(final.result) { final.errorMessage.orEmpty() }
        assertTrue(result.provenOptimal)
        assertTrue(result.visitedNodes > 0)
        assertEquals(problem.estimatedMultisets.toInt(), result.possibleCombinations)
        val supportSlot = result.best!!.slots[1]
        assertTrue(supportSlot.equip1?.id != 999 && supportSlot.equip3?.id != 999, "国服未实装礼装 999 不得出现在助战")
        assertEquals(setOf(101, 9403520), setOfNotNull(supportSlot.equip1?.id, supportSlot.equip3?.id))
    }

    @Test
    fun `drops CE slots under tight COST to field more servants across all solver paths`() = runBlocking {
        // 5 servants at cost=12 each (total 60), repeatable +10% CE at cost=12 each, maxCost=60:
        // - 4 servants + 1 CE (cost 60): 4 * 1100 = 4400
        // - 5 servants + 0 CEs (cost 60): 5 * 1000 = 5000 (strictly better by giving up ALL CE slots!)
        val servants = (1..5).associateWith { id ->
            ServantData(id, collectionNo = id, cost = 12, baseTraits = listOf(104))
        }
        val ce = CraftEssenceData(
            id = 10, collectionNo = 10, cost = 12,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100))
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(10 to ce),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 60)
        )
        val quest = QuestPhaseData(id = 200, bond = 1000)
        val formation = FormationSetup(List(5) { FormationSlotInput() })
        val option = BondSolverOption(
            maxCost = 60,
            maxServants = 5,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )

        for (path in listOf(SolverPathMode.FORCE_CE_FIRST, SolverPathMode.FORCE_CE_STREAM, SolverPathMode.FORCE_GENERAL)) {
            val res = FormationBondSolver(dataset).solveProgressively(quest, formation, option, null, forcePath = path).last().result!!
            assertTrue(res.provenOptimal, "path=$path")
            assertEquals(5000, res.best?.totalBond, "path=$path 应放弃全部礼装位上满 5 从者")
            assertEquals(60, res.best?.totalCost, "path=$path")
            assertEquals(5, res.best?.slots?.count { it.servantId != null }, "path=$path")
            assertEquals(0, res.best?.slots?.count { it.equip1 != null }, "path=$path")
        }
    }

    @Test
    fun `empty own slot with grandSvt picks best Grand servant and zero-cost equip3 while dropping equip1`() = runBlocking {
        // 3 servants (cost 16, 12, 12 = 40), 2 unique +20% CEs (cost 12 each), maxCost=52:
        // Slot #1 empty + grandSvt=true -> solver must put a servant in #1, assign 1 CE to equip1 (12 cost)
        // and 1 CE to equip3 (0 cost), leaving 2 equip1 slots empty (40 + 12 = 52 <= 52), achieving 3 * 1400 = 4200!
        val servants = mapOf(
            1 to ServantData(1, collectionNo = 1, cost = 16, baseTraits = listOf(104, 200)),
            2 to ServantData(2, collectionNo = 2, cost = 12, baseTraits = listOf(104, 200)),
            3 to ServantData(3, collectionNo = 3, cost = 12, baseTraits = listOf(104, 200))
        )
        val ce1 = CraftEssenceData(
            id = 51, collectionNo = 51, cost = 12, hasTraitBondEffect = true,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(200)))),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(200))))
        )
        val ce2 = CraftEssenceData(
            id = 52, collectionNo = 52, cost = 12, hasTraitBondEffect = true,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(104)))),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetOrAll = listOf(listOf(104))))
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(51 to ce1, 52 to ce2),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 52)
        )
        val quest = QuestPhaseData(id = 94151247, bond = 1000, isUseGrandBoard = true)
        val formation = FormationSetup(listOf(
            FormationSlotInput(grandSvt = true),
            FormationSlotInput(),
            FormationSlotInput()
        ))
        val option = BondSolverOption(
            maxCost = 52,
            maxServants = 3,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )

        val res = FormationBondSolver(dataset).solveProgressively(quest, formation, option, null, forcePath = SolverPathMode.AUTO).last().result!!
        assertTrue(res.provenOptimal)
        assertTrue(res.isCeFirst)
        assertEquals(4200, res.best?.totalBond)
        assertEquals(52, res.best?.totalCost)
        assertTrue(res.best!!.slots[0].enableGrand)
        assertTrue(res.best!!.slots[0].equip3 != null)
        assertEquals(1, res.best!!.slots.count { !it.isSupport && it.equip1 != null })
        assertEquals(2, res.best!!.slots.count { !it.isSupport && it.servantId != null && it.equip1 == null })
    }

    @Test
    fun `includes 5-COST +50 Portrait CE on high-bond quest to fill leftover COST gap`() = runBlocking {
        // 5 servants at cost=12 each (total 60), 12-COST +5% CE, 5-COST +50 Portrait (9400970).
        // Quest bond = 4748 -> +50 is only 1.05% (< 5%), yet maxCost = 65 leaves 5 COST after 5 servants!
        // Solver MUST keep 9400970 (5 COST, +50) and gain +250 total bond over leaving all CE slots empty!
        val servants = (1..5).associateWith { id ->
            ServantData(id, collectionNo = id, cost = 12, baseTraits = listOf(104))
        }
        val fivePct = CraftEssenceData(
            id = 9403990, collectionNo = 1080, cost = 12,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50))
        )
        val portrait = CraftEssenceData(
            id = 9400970, collectionNo = 97, cost = 5,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, value = 50)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, value = 50))
        )
        val dataset = CompactBondDataset(
            servants = servants,
            craftEssences = mapOf(fivePct.id to fivePct, portrait.id to portrait),
            maxFriendShipUpRatio = 5000,
            userLevel = mapOf(1 to 65)
        )
        val quest = QuestPhaseData(id = 94151247, bond = 4748)
        val formation = FormationSetup(List(5) { FormationSlotInput() })
        val option = BondSolverOption(
            maxCost = 65,
            maxServants = 5,
            favoriteSvtOnly = false,
            favoriteSvtEquipOnly = false,
            maxBond = 0,
            releaseReference = ReleaseReference.JP,
            frontlineBonus = false
        )

        for (path in listOf(SolverPathMode.FORCE_CE_FIRST, SolverPathMode.FORCE_CE_STREAM, SolverPathMode.FORCE_GENERAL)) {
            val res = FormationBondSolver(dataset).solveProgressively(quest, formation, option, null, forcePath = path).last().result!!
            assertTrue(res.provenOptimal, "path=$path")
            assertEquals(5 * (4748 + 50), res.best?.totalBond, "path=$path 应使用 5 COST +50 英灵肖像填补剩余 COST")
            assertEquals(65, res.best?.totalCost, "path=$path")
            assertTrue(res.best!!.slots.any { it.equip1?.id == 9400970 }, "path=$path 应装备英灵肖像 9400970")
        }
    }
}
