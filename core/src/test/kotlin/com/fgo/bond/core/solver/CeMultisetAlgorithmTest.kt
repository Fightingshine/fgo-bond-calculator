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
}
