package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondGrandRules
import kotlinx.coroutines.flow.last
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

    @Test fun bondNotFullOnlyExcludesServantsAtCurrentBondCapWhilePreservingFixedAndBelowCap() = kotlinx.coroutines.runBlocking {
        val data = CompactBondDataset(
            servants = mapOf(
                1 to ServantData(1, collectionNo = 1, cost = 7, baseTraits = listOf(100)), // 10/10 满绊（未喂梦火）
                2 to ServantData(2, collectionNo = 2, cost = 7, baseTraits = listOf(101)), // 14/14 满绊（未喂第5梦火）
                3 to ServantData(3, collectionNo = 3, cost = 7, baseTraits = listOf(102)), // 15/15 满15绊
                4 to ServantData(4, collectionNo = 4, cost = 7, baseTraits = listOf(103)), // 14/15 未满绊（已喂梦火）
                5 to ServantData(5, collectionNo = 5, cost = 7, baseTraits = listOf(104)), // 9/10 未满绊
                6 to ServantData(6, collectionNo = 6, cost = 7, baseTraits = listOf(105)), // 未持有占位 (owned=false, 0/0)
                7 to ServantData(7, collectionNo = 7, cost = 7, baseTraits = listOf(106))  // 固定槽 15/15 满绊从者
            ),
            craftEssences = mapOf(
                20 to CraftEssenceData(
                    20, collectionNo = 20, cost = 12,
                    normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50)),
                    mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50))
                )
            )
        )
        val account = UserAccountProfile(
            friendCode = "123456789",
            ownedServants = mapOf(
                1 to OwnedServantState(1, friendshipRank = 10, maxFriendshipRank = 10, unlockedCostumes = emptySet(), instances = emptyList(), owned = true),
                2 to OwnedServantState(2, friendshipRank = 14, maxFriendshipRank = 14, unlockedCostumes = emptySet(), instances = emptyList(), owned = true),
                3 to OwnedServantState(3, friendshipRank = 15, maxFriendshipRank = 15, unlockedCostumes = emptySet(), instances = emptyList(), owned = true),
                4 to OwnedServantState(4, friendshipRank = 14, maxFriendshipRank = 15, unlockedCostumes = emptySet(), instances = emptyList(), owned = true),
                5 to OwnedServantState(5, friendshipRank = 9, maxFriendshipRank = 10, unlockedCostumes = emptySet(), instances = emptyList(), owned = true),
                6 to OwnedServantState(6, friendshipRank = 0, maxFriendshipRank = 0, unlockedCostumes = emptySet(), instances = emptyList(), owned = false),
                7 to OwnedServantState(7, friendshipRank = 15, maxFriendshipRank = 15, unlockedCostumes = emptySet(), instances = emptyList(), owned = true)
            )
        )
        val quest = QuestPhaseData(99, bond = 1000)
        val formation = FormationSetup(
            listOf(
                FormationSlotInput(servantId = 7), // 手动固定的 15/15 从者
                FormationSlotInput(),              // 自由槽
                FormationSlotInput(isSupport = true),
                FormationSlotInput(),
                FormationSlotInput(),
                FormationSlotInput()
            )
        )

        // 开启 bondNotFullOnly + favoriteSvtOnly：排除 10/10、14/14、15/15；保留 14/15 与 9/10；固定槽 7 不受影响
        val ownedOnlyOpt = option().copy(
            maxServants = 3,
            favoriteSvtOnly = true,
            maxBond = 0,
            bondNotFullOnly = true
        )
        val preparedOwned = CandidatePreparer.prepare(data, quest, formation, ownedOnlyOpt, account)
        val fixedIds = preparedOwned.positions[0].servants.mapNotNull { it.first }.toSet()
        val freeIds = preparedOwned.positions[1].servants.mapNotNull { it.first }.toSet()
        assertEquals(setOf(7), fixedIds)
        assertEquals(setOf(4, 5), freeIds)

        // 关闭 favoriteSvtOnly 但仍开启 bondNotFullOnly：未持有占位记录(owned=false, 0/0)不被误判为满绊
        val allSvtsOpt = ownedOnlyOpt.copy(favoriteSvtOnly = false)
        val preparedAll = CandidatePreparer.prepare(data, quest, formation, allSvtsOpt, account)
        val freeIdsAll = preparedAll.positions[1].servants.mapNotNull { it.first }.toSet()
        assertEquals(setOf(4, 5, 6), freeIdsAll)

        // 端到端求解：确认自由槽结果绝不选中 10/10、14/14、15/15 满绊从者
        val solver = FormationBondSolver(data)
        val result = requireNotNull(solver.solveProgressively(quest, formation, ownedOnlyOpt, account).last().result)
        val best = requireNotNull(result.best)
        assertEquals(7, best.slots[0].servantId)
        assertTrue(best.slots[1].servantId in setOf(4, 5), "自由槽不应选中满绊从者，实际为 ${best.slots[1].servantId}")

        // 全员满绊边界：自由池为空时仍可正常完成求解（自由槽置空）
        val allFullAccount = account.copy(
            ownedServants = account.ownedServants.filterKeys { it in setOf(1, 2, 3, 7) }
        )
        val emptyFreeResult = requireNotNull(solver.solveProgressively(quest, formation, ownedOnlyOpt, allFullAccount).last().result)
        val emptyFreeBest = requireNotNull(emptyFreeResult.best)
        assertEquals(7, emptyFreeBest.slots[0].servantId)
        assertNull(emptyFreeBest.slots[1].servantId)
    }

    @Test fun culminationPortraitsAndFsnSeriesCollapseToSingleRepresentative() = kotlinx.coroutines.runBlocking {
        val ces = buildMap {
            for (id in listOf(9311310, 9311320, 9311330)) {
                put(
                    id,
                    CraftEssenceData(
                        id = id, collectionNo = 2512 + (id - 9311310) / 10, cost = 9,
                        normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 20)),
                        mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 20))
                    )
                )
            }
            for (id in listOf(9308100, 9308110)) {
                put(
                    id,
                    CraftEssenceData(
                        id = id, collectionNo = 1973 + (id - 9308100) / 10, cost = 9, hasTraitBondEffect = true,
                        normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100, targetPartial = listOf(2883))),
                        mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100, targetPartial = listOf(2883)))
                    )
                )
            }
            for (id in listOf(9400970, 9400980)) {
                put(
                    id,
                    CraftEssenceData(
                        id = id, collectionNo = 99 + (id - 9400970) / 10, cost = 5,
                        normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, value = 50)),
                        mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, value = 50))
                    )
                )
            }
        }
        val data = CompactBondDataset(
            servants = mapOf(1 to ServantData(1, collectionNo = 1, cost = 3, baseTraits = listOf(2883))),
            craftEssences = ces
        )
        val account = UserAccountProfile(
            friendCode = "999",
            ownedCes = mapOf(
                2513 to OwnedCeState(2513, owned = true, lv = 1, limitCount = 0), // 9311320
                1974 to OwnedCeState(1974, owned = true, lv = 1, limitCount = 0), // 9308110
                100 to OwnedCeState(100, owned = true, lv = 1, limitCount = 0)    // 9400980
            )
        )
        val quest = QuestPhaseData(10, bond = 1000)
        val formation = FormationSetup(listOf(FormationSlotInput(), FormationSlotInput(), FormationSlotInput(isSupport = true), FormationSlotInput(), FormationSlotInput(), FormationSlotInput()))
        val prepared = CandidatePreparer.prepare(data, quest, formation, option(), account)
        val summaryIds = (prepared.candidateCes.traitRestricted + prepared.candidateCes.limited + prepared.candidateCes.repeatable).toSet()
        // 每个系列均只保留 1 张（优先已持有成员）
        assertEquals(setOf(9311320, 9308110, 9400980), summaryIds)

        // 排除全部英灵极点 ID 后，该系列彻底移除
        val excluded = CandidatePreparer.prepare(
            data, quest, formation, option().copy(excludedCes = setOf(9311310, 9311320, 9311330)), account
        )
        val afterExclude = (excluded.candidateCes.traitRestricted + excluded.candidateCes.limited + excluded.candidateCes.repeatable).toSet()
        assertEquals(setOf(9308110, 9400980), afterExclude)
    }

    @Test fun supportAllowedCesRestrictsSupportPoolOnlyAndHandlesSingleGrandAndLowBondExplicitly() = kotlinx.coroutines.runBlocking {
        val data = CompactBondDataset(
            servants = mapOf(
                1 to ServantData(1, collectionNo = 1, cost = 7, baseTraits = listOf(100)),
                2 to ServantData(2, collectionNo = 2, cost = 7, baseTraits = listOf(100))
            ),
            craftEssences = mapOf(
                9407480 to CraftEssenceData(
                    9407480, collectionNo = 1949, cost = 12, hasTraitBondEffect = true,
                    normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetPartial = listOf(100))),
                    mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 200, targetPartial = listOf(100)))
                ),
                9403520 to CraftEssenceData(
                    9403520, collectionNo = 910, cost = 12,
                    normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 10, support = BondEffectValues(rate = 30))),
                    mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 50, support = BondEffectValues(rate = 150)))
                ),
                9401970 to CraftEssenceData(
                    9401970, collectionNo = 330, cost = 12,
                    normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 20)),
                    mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, rate = 100))
                ),
                9400970 to CraftEssenceData(
                    9400970, collectionNo = 99, cost = 5,
                    normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, value = 50)),
                    mlbBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, value = 50))
                )
            )
        )
        val quest = QuestPhaseData(94151247, phase = 1, bond = 4748, isUseGrandBoard = true)
        val formation = FormationSetup(
            listOf(
                FormationSlotInput(servantId = 1),
                FormationSlotInput(servantId = 2),
                FormationSlotInput(isSupport = true, grandSvt = true),
                FormationSlotInput(),
                FormationSlotInput(),
                FormationSlotInput()
            )
        )
        val solver = FormationBondSolver(data)

        // 1. 限定助战只能选 9403520（午茶）与 9401970（午餐）：不能选更高加成的 9407480（20%），但己方仍可用 9407480
        val twoAllowed = option().copy(
            maxCost = 100,
            maxServants = 3,
            supportAllowedCes = setOf(9403520, 9401970)
        )
        val resTwo = requireNotNull(solver.solveProgressively(quest, formation, twoAllowed, null).last().result)
        val bestTwo = requireNotNull(resTwo.best)
        val supTwo = bestTwo.slots[2]
        assertEquals(setOf(9403520, 9401970), setOfNotNull(supTwo.equip1?.id, supTwo.equip3?.id))
        val ownCeIds = bestTwo.slots.filterNot { it.isSupport }.mapNotNull { it.equip1?.id }.toSet()
        assertTrue(9407480 in ownCeIds, "己方自由礼装不应受助战限定影响，实际为 $ownCeIds")

        // 验证 General 与 CE-First 路径结果一致
        val resTwoGen = requireNotNull(
            solver.solveProgressively(quest, formation, twoAllowed, null, forcePath = SolverPathMode.FORCE_GENERAL).last().result
        )
        assertEquals(bestTwo.totalBond, resTwoGen.best?.totalBond)

        // 2. 冠位助战双槽但仅限定 1 张唯一礼装（9403520 午茶）：正常仅佩戴 1 张且不重复/不崩溃
        val oneAllowed = twoAllowed.copy(supportAllowedCes = setOf(9403520))
        val resOne = requireNotNull(solver.solveProgressively(quest, formation, oneAllowed, null).last().result)
        val supOne = requireNotNull(resOne.best).slots[2]
        assertEquals(listOf(9403520), listOfNotNull(supOne.equip1?.id, supOne.equip3?.id))

        // 3. 显式限定高羁绊本下的 +50 英灵肖像（<5%）：仍被纳入助战候选
        val lowBondAllowed = twoAllowed.copy(supportAllowedCes = setOf(9400970))
        val resLow = requireNotNull(solver.solveProgressively(quest, formation, lowBondAllowed, null).last().result)
        val supLow = requireNotNull(resLow.best).slots[2]
        assertEquals(listOf(9400970), listOfNotNull(supLow.equip1?.id, supLow.equip3?.id))
    }
}

