package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondGrandRules
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ManualAndPreparationTest {
    private fun option() = BondSolverOption(maxCost = 100, maxServants = 3, favoriteSvtOnly = false, favoriteSvtEquipOnly = false, maxBond = 0, releaseReference = ReleaseReference.JP)

    private fun solvedSlot(position: Int, servantId: Int? = null, limitCount: Int = 4,
                           equip1: SolvedCe? = null, equip3: SolvedCe? = null,
                           isSupport: Boolean = false, fixedServant: Boolean = servantId != null && !isSupport,
                           enableGrand: Boolean = false, bond: Int = 0, cost: Int = 0,
                           fixedEquip1: Boolean = equip1 != null, fixedEquip3: Boolean = equip3 != null) =
        SolvedSlot(position, servantId, limitCount, equip1, equip3, isSupport, fixedServant, enableGrand,
            bond, cost, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), fixedEquip1, fixedEquip3)

    private fun solvedTeam(vararg slots: SolvedSlot) =
        SolvedTeam(slots.sumOf { it.bond }, slots.sumOf { it.cost }, slots.toList(), slots.toList())
    @Test fun numericKernelUsesExactFloorsCapAndDisplayMultiplier() {
        assertEquals(4524, BondNumericKernel.computeSlotBond(1001, 200, 333, 250, 7, 3))
        assertEquals(5400, BondNumericKernel.computeSlotBond(1000, 200, 9000, 500, 0, 3))
        assertEquals(0, BondNumericKernel.computeSlotBond(0, 200, 500, 500, 0, 1))
    }

    @Test fun combinationCounterIsExactAndSaturatesWithoutOverflow() {
        assertEquals(1L, CombinationCounter.binomial(0, 0))
        assertEquals(120L, CombinationCounter.binomial(10, 3))
        assertEquals(220L, CombinationCounter.multiset(10, 3))
        assertEquals(Long.MAX_VALUE, CombinationCounter.binomial(Int.MAX_VALUE, Int.MAX_VALUE / 2))
    }

    @Test fun identityFamiliesAreDiscreteAndRepresentativePrefersOwnedMember() {
        val family = BondCeIdentityMatcher.identityOf(9401060)
        assertEquals(BondCeIdentityMatcher.identityOf(9400970), family)
        assertNotEquals(family, BondCeIdentityMatcher.identityOf(9400971))
        val ces = (0..9).map { offset ->
            CraftEssenceData(9400970 + 10 * offset, collectionNo = offset + 1, cost = 12)
        }
        val account = UserAccountProfile("6001", ownedCes = mapOf(8 to OwnedCeState(8, true, 80, 4)))
        assertEquals(9401040, BondCeIdentityMatcher.representative(ces, Region.JP, account, emptySet())?.id)
    }

    @Test fun manualCalculationMatchesNumericKernelAndOnlyTeapotChangesDisplay() {
        val svt = ServantData(1, collectionNo = 1, cost = 3, baseTraits = listOf(1))
        val dataset = CompactBondDataset(servants = mapOf(1 to svt), maxFriendShipUpRatio = 500,
            craftEssences = mapOf(10 to CraftEssenceData(10, collectionNo = 1, cost = 2,
                normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100)),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100)))))
        val quest = QuestPhaseData(9, bond = 1001)
        val team = FormationSetup(listOf(FormationSlotInput(servantId = 1, equip1 = SolvedCe(10, true)),
            FormationSlotInput(isSupport = true), FormationSlotInput(), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        val option = BondSolverOption(frontlineBonus = true, teapotTimes = 3)
        val summary = ManualBondCalculator.calculate(dataset, quest, team, option)
        assertEquals(5, summary.totalCost)
        assertEquals(3, summary.slots.first().teapotTimes)
        assertEquals(BondNumericKernel.computeSlotBond(1001, 240, 100, 500, 0, 3), summary.slots.first().totalBond)
    }

    @Test fun validationReturnsAllFiveTypedFailures() = kotlinx.coroutines.runBlocking {
        val familyDataset = CompactBondDataset(craftEssences = mapOf(
            9400970 to CraftEssenceData(9400970, collectionNo = 1, hasTraitBondEffect = true),
            9401060 to CraftEssenceData(9401060, collectionNo = 2, hasTraitBondEffect = true)))
        val familyFormation = FormationSetup(listOf(FormationSlotInput(equip1 = SolvedCe(9400970, true)),
            FormationSlotInput(equip1 = SolvedCe(9401060, true)), FormationSlotInput(), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        assertInstanceOf(ValidationError.CeIdentityConflict::class.java,
            CandidatePreparer.validateFormation(familyDataset, QuestPhaseData(1), familyFormation, option(), null))

        val grandQuest = QuestPhaseData(4000801, phase = 1, isUseGrandBoard = true, grandBoardInitPos = (1..6).toList())
        val grandFormation = FormationSetup(listOf(FormationSlotInput(servantId = 1, grandSvt = true),
            FormationSlotInput(servantId = 2, grandSvt = true), FormationSlotInput(), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        assertEquals(ValidationError.GrandLimitExceeded(2, 1), CandidatePreparer.validateFormation(
            CompactBondDataset(servants = mapOf(1 to ServantData(1), 2 to ServantData(2))), grandQuest,
            grandFormation, option().copy(maxGrandServants = 1), null))

        val costumeSvt = ServantData(1, collectionNo = 1, costumes = mapOf(600 to CostumeData(10, 600, 1)))
        val fixedCostume = FormationSetup(listOf(FormationSlotInput(servantId = 1, limitCount = 600),
            FormationSlotInput(), FormationSlotInput(), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        val cn = option().copy(searchFixedAscensions = false, releaseReference = ReleaseReference.CN)
        val cnData = CompactBondDataset(servants = mapOf(1 to costumeSvt), entityRelease = mapOf(Region.CN to setOf(1)), costumeRelease = mapOf(Region.CN to setOf(999)))
        assertEquals(ValidationError.StoryCostumeNotAllowed(0, 1, 600), CandidatePreparer.validateFormation(
            cnData, QuestPhaseData(1), fixedCostume, cn, null))

        val restrictedQuest = QuestPhaseData(1, restrictions = listOf(QuestRestrictionData("individuality", RestrictionRangeType.EQUAL, listOf(99))))
        assertEquals(ValidationError.ServantRestrictionViolation(0, 1, restrictedQuest.restrictions), CandidatePreparer.validateFormation(
            CompactBondDataset(servants = mapOf(1 to ServantData(1, baseTraits = listOf(1)))), restrictedQuest,
            fixedCostume.copy(slots = fixedCostume.slots.mapIndexed { i, slot -> if (i == 0) slot.copy(limitCount = 0) else slot }),
            option().copy(searchFixedAscensions = false), null))

        assertEquals(ValidationError.ReleaseTableUnavailable(Region.CN), CandidatePreparer.validateFormation(
            CompactBondDataset(), QuestPhaseData(1), FormationSetup(), cn, null))
    }

    @Test fun freeCeThresholdFiltersSubFivePercentWhileManualFixedCeRemainsUnfiltered() = kotlinx.coroutines.runBlocking {
        val low = CraftEssenceData(10, collectionNo = 10, normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 25)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 25)))
        val tea = CraftEssenceData(11, collectionNo = 11, normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)))
        val data = CompactBondDataset(servants = mapOf(1 to ServantData(1, collectionNo = 1, cost = 1)),
            craftEssences = mapOf(10 to low, 11 to tea))
        val quest = QuestPhaseData(2, bond = 1000)
        val input = FormationSetup(listOf(FormationSlotInput(), FormationSlotInput(), FormationSlotInput(isSupport = true),
            FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        val prepared = CandidatePreparer.prepare(data, quest, input, option(), null)
        val freeIds = CandidatePreparer.optionsFor(data, quest, option(), prepared, prepared.positions.first()).mapNotNull { it.equip1?.id }.toSet()
        assertTrue(11 in freeIds)
        assertFalse(10 in freeIds)
        val fixed = input.copy(slots = input.slots.mapIndexed { index, slot -> if (index == 0) slot.copy(servantId = 1, equip1 = SolvedCe(10, true)) else slot })
        val manual = ManualBondCalculator.calculate(data, quest, fixed, option())
        assertTrue(manual.slots.first().equipAddRate >= 25)
    }

    @Test fun manualAndSolverScopesDifferForPartyPassiveAndCustomQuestKeepsManualGrandEquip() {
        val passive = ExtraPassiveRecord(9, 1, 1, startedAt = 0, endedAt = 100,
            bondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100)))
        val servants = mapOf(1 to ServantData(1, collectionNo = 1, cost = 1, extraPassiveRecords = listOf(passive)),
            2 to ServantData(2, collectionNo = 2, cost = 1))
        val reward = CraftEssenceData(20, collectionNo = 20, normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200)),
            mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200)))
        val data = CompactBondDataset(servants = servants, craftEssences = mapOf(20 to reward))
        val quest = QuestPhaseData(3, bond = 100, openedAt = 1, closedAt = 10)
        val input = FormationSetup(listOf(FormationSlotInput(servantId = 1), FormationSlotInput(servantId = 2),
            FormationSlotInput(isSupport = true), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        val manual = ManualBondCalculator.calculate(data, quest, input, option())
        val solved = input.slots.take(3).mapIndexed { index, slot ->
            SolvedSlot(index, slot.servantId, slot.limitCount, null, null, slot.isSupport, !slot.isSupport && slot.servantId != null,
                false, 0, 0, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), true, true)
        }
        val concrete = SolverConcreteScorer.score(data, quest, option(), solved)
        assertTrue(manual.totalBond > concrete.slotBonds.sum())

        val custom = QuestPhaseData(0, phase = 1, bond = 100, isCustom = true, isUseGrandBoard = true)
        val customInput = input.copy(slots = input.slots.mapIndexed { index, slot -> if (index == 0) slot.copy(grandSvt = true, equip3 = SolvedCe(20, true)) else slot })
        val customSummary = ManualBondCalculator.calculate(data, custom, customInput, option())
        assertEquals(BondNumericKernel.computeSlotBond(100, 240, 200, data.maxFriendShipUpRatio, 0, 1), customSummary.slots[0].totalBond)
        assertNull(BondGrandRules.forQuest(custom))
    }

    @Test fun recipientDetailsReturnsNullForMissingEmptyAndSupportPositions() = kotlinx.coroutines.runBlocking {
        val team = solvedTeam(solvedSlot(0), solvedSlot(2, isSupport = true))
        val solver = FormationBondSolver(CompactBondDataset())
        val quest = QuestPhaseData(1)

        assertNull(solver.recipientDetails(quest, FormationSetup(), option(), team, 0))
        assertNull(solver.recipientDetails(quest, FormationSetup(), option(), team, 2))
        assertNull(solver.recipientDetails(quest, FormationSetup(), option(), team, 5))
    }

    @Test fun recipientDetailsReportsEveryBonusSourceAndCapsOnlyTheRate() = kotlinx.coroutines.runBlocking {
        val passive = ExtraPassiveRecord(300, 1, 1, bondEffects = listOf(
            BondEffectData(BondEffectScope.SELF, rate = 200, value = 11, targetPartial = listOf(1))))
        val effect = BondEffectData(BondEffectScope.TEAM, rate = 100, value = 5,
            targetOrAll = listOf(listOf(1), listOf(2)))
        val event = EventData(40, nameCn = "羁绊活动", startedAt = 20, endedAt = 190,
            campaignQuests = listOf(CampaignQuestRule(77)),
            campaigns = listOf(CampaignData(4, CampaignCalcType.ADDITION, 70, targetIds = setOf(1))))
        val data = CompactBondDataset(
            servants = mapOf(
                1 to ServantData(1, collectionNo = 1, baseTraits = listOf(1), extraPassiveRecords = listOf(passive)),
                2 to ServantData(2, collectionNo = 2, baseTraits = listOf(2)),
                3 to ServantData(3, collectionNo = 3, baseTraits = listOf(3))
            ),
            craftEssences = mapOf(20 to CraftEssenceData(20, collectionNo = 20,
                normalBondEffects = listOf(effect), mlbBondEffects = listOf(effect))),
            events = mapOf(40 to event),
            maxFriendShipUpRatio = 500
        )
        val quest = QuestPhaseData(77, type = "free", afterClear = "repeatLast", bond = 1000,
            openedAt = 10, closedAt = 200)
        val team = solvedTeam(
            solvedSlot(0, servantId = 1),
            solvedSlot(1, servantId = 2, equip1 = SolvedCe(20, limitBreak = true)),
            solvedSlot(2, isSupport = true),
            solvedSlot(3, servantId = 3)
        )
        val bonuses = List(6) { SlotCustomBonus() }.toMutableList().apply {
            this[0] = SlotCustomBonus(addValue = 13, addRate = 400, isBondReachLimit = true)
            this[3] = SlotCustomBonus(isBond15 = true)
        }
        val options = option().copy(frontlineBonus = true, svtBonus = bonuses,
            campaigns = mapOf(40 to mapOf(4 to true)))
        val details = FormationBondSolver(data).recipientDetails(quest, FormationSetup(), options, team, 0)!!

        assertEquals(listOf(RecipientCeBonus(1, SolvedCe(20, true), 100, 5, listOf(listOf(1), listOf(2)))), details.craftEssences)
        assertEquals(listOf(EventSkillBonus(300, 200, 11)), details.eventSkills)
        assertEquals(listOf(40 to 70), details.campaigns)
        assertEquals(listOf(3), details.bond15SourcePositions)
        assertEquals(200, details.frontlineRate)
        assertEquals(40, details.supportFrontlineRate)
        assertEquals(400, details.customRate)
        assertEquals(13, details.customValue)
        assertEquals(1020, details.uncappedRate)
        assertEquals(500, details.cappedRate)
        assertEquals(29, details.totalValue)
        assertTrue(details.atBondLimit)

        val noEventSkills = FormationBondSolver(data).recipientDetails(
            quest, FormationSetup(), options.copy(enableEvent = false), team, 0)!!
        assertTrue(noEventSkills.eventSkills.isEmpty())
        assertEquals(listOf(40 to 70), noEventSkills.campaigns)
        assertEquals(820, noEventSkills.uncappedRate)

        val nonFixedSlots = team.slots.map { if (it.position == 0) it.copy(fixedServant = false) else it }
        val nonFixedTeam = team.copy(slots = nonFixedSlots, previewSlots = nonFixedSlots)
        val nonFixed = FormationBondSolver(data).recipientDetails(quest, FormationSetup(), options, nonFixedTeam, 0)!!
        assertFalse(nonFixed.atBondLimit)
    }

    @Test fun ascensionRequirementFiltersCostAndTraitChangesAndListsUnreleasedCostumes() = kotlinx.coroutines.runBlocking {
        fun data(costumeCost: Int, includeTraitSensitiveCe: Boolean): CompactBondDataset {
            val servant = ServantData(1, collectionNo = 1, cost = 3, baseTraits = listOf(1), costumes = mapOf(
                600 to CostumeData(600, 60, collectionNo = 100, overwriteCost = costumeCost, individuality = listOf(2)),
                700 to CostumeData(700, 70, collectionNo = 101, overwriteCost = 3, individuality = listOf(3))
            ))
            val ces = if (!includeTraitSensitiveCe) emptyMap() else mapOf(90 to CraftEssenceData(90,
                collectionNo = 90, normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM,
                    rate = 100, targetPartial = listOf(1))),
                mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100, targetPartial = listOf(1)))))
            return CompactBondDataset(servants = mapOf(1 to servant), craftEssences = ces,
                costumeRelease = mapOf(Region.CN to setOf(60)))
        }

        val quest = QuestPhaseData(88, bond = 1000)
        val options = option().copy(releaseReference = ReleaseReference.CN, frontlineBonus = false)
        val costSolver = FormationBondSolver(data(costumeCost = 9, includeTraitSensitiveCe = false))
        val costTeam = solvedTeam(solvedSlot(0, servantId = 1, limitCount = 0))
        val costRequirement = costSolver.ascensionRequirement(quest, FormationSetup(), options, costTeam, 0)
        assertEquals((0..4).toList() + 60, costRequirement.allPlayableLimits)
        assertEquals((0..4).toList(), costRequirement.allowedLimits)
        assertTrue(costRequirement.restricted)
        assertEquals(listOf(70), costRequirement.unreleasedCostumes)

        val traitSolver = FormationBondSolver(data(costumeCost = 3, includeTraitSensitiveCe = true))
        val traitTeam = solvedTeam(solvedSlot(0, servantId = 1, limitCount = 0, equip1 = SolvedCe(90, true)))
        val traitRequirement = traitSolver.ascensionRequirement(quest, FormationSetup(), options, traitTeam, 0)
        assertEquals((0..4).toList() + 60, traitRequirement.allPlayableLimits)
        assertEquals((0..4).toList(), traitRequirement.allowedLimits)
        assertTrue(traitRequirement.restricted)
        assertEquals(listOf(70), traitRequirement.unreleasedCostumes)
    }
}

