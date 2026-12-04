package com.fgo.bond.core.rules

import com.fgo.bond.core.model.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BondRulesTest {
    @Test fun `signed partial and all use the source positive and negative quantifiers`() {
        assertTrue(IndividualityMatcher.checkSignedIndivPartialMatch(listOf(1), listOf(1, 2, -3)))
        assertFalse(IndividualityMatcher.checkSignedIndivPartialMatch(listOf(1, 3), listOf(1, 2, -3)))
        assertTrue(IndividualityMatcher.checkSignedIndivAllMatch(listOf(1, 2, 3), listOf(1, 2, -3, -4)))
        assertFalse(IndividualityMatcher.checkSignedIndivAllMatch(listOf(1, 2, 3, 4), listOf(1, 2, -3, -4)))
        assertFalse(IndividualityMatcher.checkSignedIndivAllMatch(listOf(1), listOf(1, 2)))
        assertFalse(IndividualityMatcher.checkSignedIndivPartialMatch(emptyList(), listOf(-3)))
        assertTrue(IndividualityMatcher.checkSignedIndivAllMatch(null, listOf(3)))
        assertTrue(IndividualityMatcher.checkSignedIndivPartialMatch(emptyList(), emptyList()))
    }

    @Test fun `restrictions use literal intersection and allow special targets`() {
        assertTrue(RestrictionChecker.checkSvtIndiv(RestrictionRangeType.EQUAL, listOf(3, 5), listOf(5)))
        assertFalse(RestrictionChecker.checkSvtIndiv(RestrictionRangeType.EQUAL, listOf(-5), listOf(5)))
        assertTrue(RestrictionChecker.checkSvtIndiv(RestrictionRangeType.NOT_EQUAL, listOf(-5), listOf(5)))
        assertFalse(RestrictionChecker.checkSvtIndiv(RestrictionRangeType.NOT_EQUAL, listOf(5), listOf(5)))
        assertTrue(RestrictionChecker.checkSvtIndiv(RestrictionRangeType.NOT_EQUAL, listOf(0), listOf(0)))
        assertTrue(RestrictionChecker.checkSvtIndiv(RestrictionRangeType.EQUAL, emptyList(), emptyList()))
        assertTrue(RestrictionChecker.checkSvtIndiv(RestrictionRangeType.ABOVE, listOf(2), emptyList()))
    }

    @Test fun `CE families are discrete and include the precalculated trait identity`() {
        assertEquals(10, BondCeIdentity.portraits.size)
        assertEquals(7, BondCeIdentity.fsn.size)
        assertEquals(setOf(9403520, 9401970), BondCeIdentity.uniqueIds)
        assertEquals(9400970, BondCeIdentity.of(9401060))
        assertEquals(9400971, BondCeIdentity.of(9400971))
        assertTrue(BondCeIdentity.excluded(9308100, setOf(9308160)))
        assertFalse(BondCeIdentity.excluded(9308100, setOf(9308161)))
        assertTrue(BondCeIdentity.requiresUniqueOwnedIdentity(CraftEssenceData(1, hasTraitBondEffect = true)))
        assertFalse(BondCeIdentity.requiresUniqueOwnedIdentity(CraftEssenceData(1,
            normalBondEffects = listOf(BondEffectData(BondEffectScope.TEAM, targetPartial = listOf(1))))))
    }

    @Test fun `automatic grand board requires six exact positions in every applicable restriction`() {
        val positions = (1..6).toList()
        val rule = QuestRestrictionData("activeGrandBoard", RestrictionRangeType.EQUAL, positions.reversed())
        val quest = QuestPhaseData(4000801, isUseGrandBoard = true, grandBoardInitPos = positions, restrictions = listOf(rule))
        assertEquals((0..5).toSet(), BondGrandRules.forQuest(quest)?.positions)
        assertEquals(0, BondGrandRules.forQuest(quest)?.ownedLimit(0))
        for (invalid in listOf(quest.copy(id = 4000849), quest.copy(phase = 2), quest.copy(isCustom = true),
            quest.copy(isUseGrandBoard = false), quest.copy(grandBoardInitPos = positions + 6),
            quest.copy(grandBoardInitPos = listOf(1, 2, 3, 4, 5, 5)),
            quest.copy(restrictions = listOf(rule, rule.copy(targetVals = positions + 6))),
            quest.copy(restrictions = listOf(rule.copy(rangeType = RestrictionRangeType.NOT_EQUAL))))) {
            assertNull(BondGrandRules.forQuest(invalid))
        }
        assertNotNull(BondGrandRules.forQuest(quest.copy(restrictions = listOf(rule.copy(type = "individuality")))))
    }

    @Test fun `ascension resolution goes through three keys and uses playable costume whitelist`() {
        val servant = ServantData(6, baseTraits = listOf(1), cost = 8,
            ascensionTraits = mapOf(11 to listOf(3), 600 to emptyList(), 700 to listOf(20)),
            ascensionOverwriteCost = mapOf(11 to 0), costumes = mapOf(
                11 to CostumeData(11, 600, 1, overwriteCost = 12, individuality = listOf(5)),
                600 to CostumeData(11, 600, 1, individuality = emptyList()),
                901 to CostumeData(15, 901, 0)
            ), costumeTraitOverrides = mapOf(15 to listOf(9), 701 to listOf(20)), costumeCostOverrides = mapOf(702 to 22))
        assertEquals(listOf(3), BondReleaseRules.getAscendedTraits(servant, 11))
        assertEquals(listOf(5), BondReleaseRules.getAscendedTraits(servant, 600))
        assertEquals(listOf(1), BondReleaseRules.getAscendedTraits(servant, 601))
        assertEquals(0, BondReleaseRules.getAscendedOverwriteCost(servant, 11))
        assertEquals(12, BondReleaseRules.getAscendedOverwriteCost(servant, 600))
        assertEquals(8, BondReleaseRules.getAscendedOverwriteCost(servant, 601))
        assertEquals(listOf(0, 1, 2, 3, 4, 600, 700, 701, 702), BondReleaseRules.ascensionLimits(servant, null))
        assertEquals((0..4).toList(), BondReleaseRules.ascensionLimits(servant, setOf(901)))
        assertEquals(listOf(600), BondReleaseRules.unreleasedCostumeLimits(servant, setOf(901)))
    }

    @Test fun `release handles missing tables explicit empty trait lists and unknown dates`() {
        val servant = ServantData(6, 8, baseTraits = listOf(2780), costumes = mapOf(600 to CostumeData(11, 600)),
            traitAdds = listOf(TraitAddData(0, -1, listOf(2)), TraitAddData(4, 11, listOf(3)), TraitAddData(7, 11, listOf(7))))
        val dataset = CompactBondDataset()
        assertEquals(listOf(2, 3, 2780), BondReleaseRules.traits(dataset, servant, 600, 4, ReleaseReference.CN))
        val explicitEmpty = dataset.copy(svtTraitRelease = mapOf(2780 to mapOf(Region.CN to emptySet())), costumeRelease = mapOf(Region.CN to emptySet()))
        assertEquals(listOf(2, 3), BondReleaseRules.traits(explicitEmpty, servant, 600, 4, ReleaseReference.CN))
        assertEquals(listOf(2, 3, 2780), BondReleaseRules.traits(explicitEmpty, servant, 600, 4, ReleaseReference.QUEST_CLOSED_AT))
        assertNull(BondReleaseRules.releasedCostumeIds(explicitEmpty, Region.CN))
        assertNull(BondReleaseRules.releasedCostumeIds(dataset, Region.CN))
        val failure = assertThrows(BondValidationException::class.java) { BondReleaseRules.releasedEntityIds(dataset, Region.CN) }
        assertEquals(ValidationError.ReleaseTableUnavailable(Region.CN), failure.error)
        assertThrows(BondValidationException::class.java) { BondReleaseRules.releasedEntityIds(dataset.copy(entityRelease = mapOf(Region.CN to emptySet())), Region.CN) }
        assertEquals(setOf(6), BondReleaseRules.releasedEntityIds(dataset.copy(entityRelease = mapOf(Region.CN to setOf(6))), Region.CN))
        assertNull(BondReleaseRules.releasedEntityIds(dataset, Region.JP))
        assertEquals(33, BondReleaseRules.releasedAt(8, mapOf(6 to 33L, 8 to 0L, 9 to 42L)))
        val reference = ReleaseReference.QUEST_CLOSED_AT
        for (quest in listOf(null, QuestPhaseData(1, closedAt = 0), QuestPhaseData(1, closedAt = 1800000000))) {
            assertEquals(ReleaseReference.JP, BondReleaseRules.resolve(reference, quest))
        }
        val real = QuestPhaseData(1, closedAt = 33)
        assertTrue(BondReleaseRules.isReleasedAt(servant, real, reference))
        assertTrue(BondReleaseRules.isReleasedAt(servant.copy(releasedAt = 33), real, reference))
        assertFalse(BondReleaseRules.isReleasedAt(servant.copy(releasedAt = 34), real, reference))
        assertEquals(102022, BondReleaseRules.collectionNo(90086001, 1, Region.CN))
        assertEquals(302023, BondReleaseRules.collectionNo(90086001, 1, Region.TW))
    }

    @Test fun `passives include closed endpoints and allow an empty winner to suppress a bond skill`() {
        val effect = BondEffectData(BondEffectScope.SELF, 20)
        val records = listOf(ExtraPassiveRecord(1, 1, 1, bondEffects = listOf(effect)),
            ExtraPassiveRecord(2, 1, 9, startedAt = 10, endedAt = 4, validEventIds = setOf(74, 75)),
            ExtraPassiveRecord(3, 2, 3, startedAt = 11), ExtraPassiveRecord(4, 2, 2, endedAt = 3),
            ExtraPassiveRecord(970663, 1, 99, bondEffects = listOf(effect)))
        val servant = ServantData(1, extraPassiveRecords = records)
        val quest = QuestPhaseData(1, openedAt = 4, closedAt = 10, logicEventId = 75)
        assertEquals(listOf(records[1]), BondReleaseRules.resolveBondEventSkills(servant, quest))
        assertEquals(listOf(records[0]), BondReleaseRules.resolveBondEventSkills(servant, quest.copy(logicEventId = 76)))
        assertTrue(BondReleaseRules.resolveBondEventSkills(servant, quest.copy(isCustom = true)).isEmpty())
    }

    @Test fun `CE support values override and Darius is team scoped`() {
        val base = BondEffectData(BondEffectScope.SELF, rate = 50, wearerActIndiv = listOf(3), targetOrAll = listOf(listOf(4, 5)),
            questTraits = listOf(7, -8), support = BondEffectValues(rate = 150, individuality = 2, eventId = 9))
        val blocked = base.copy(support = null, applySupportSvt = 0)
        val quest = QuestPhaseData(1, questIndividuality = listOf(7), logicEventId = 9)
        val ce = CraftEssenceData(9401060, mlbBondEffects = listOf(base, blocked))
        val effect = BondEffectExtractor.extractAll(ce, true, quest, true).single()
        assertEquals(150, effect.rate)
        assertEquals(BondEffectScope.TEAM, effect.scope)
        assertTrue(BondEffectExtractor.wearerMatches(effect, listOf(2, 3)))
        assertFalse(BondEffectExtractor.wearerMatches(effect, listOf(3)))
        assertFalse(BondEffectExtractor.targetMatches(effect, listOf(4)))
        assertTrue(BondEffectExtractor.targetMatches(effect, listOf(4, 5)))
        assertTrue(BondEffectExtractor.extractAll(ce, true, quest.copy(questIndividuality = listOf(7, 8)), true).isEmpty())
        assertEquals(2, BondEffectExtractor.extractAll(ce, true, quest, false).size)
        assertEquals(listOf(listOf(3)), BondEffectExtractor.getOverwriteTvalsList(listOf(emptyList()), listOf(emptyList(), listOf(3))))
    }

    @Test fun `campaign respects first phase zero rule fallback endpoints war group filters and independent scoring`() {
        val quest = QuestPhaseData(51, phase = 2, warId = 4, type = "free", afterClear = "repeatLast", openedAt = 4, closedAt = 20)
        val add = CampaignData(1, CampaignCalcType.ADDITION, 60, setOf(42), setOf(4), setOf(10))
        val multiply = CampaignData(2, CampaignCalcType.MULTIPLICATION, 1250)
        val ignored = listOf(CampaignData(3, CampaignCalcType.FIXED_VALUE, 200), CampaignData(4, CampaignCalcType.NONE, 200),
            add.copy(idx = 5, warIds = setOf(5)), add.copy(idx = 6, warGroupIds = setOf(11)),
            add.copy(idx = 7, target = "exp"), CampaignData(8, CampaignCalcType.ADDITION, -100),
            CampaignData(9, CampaignCalcType.MULTIPLICATION, 999))
        val global = EventData(1, startedAt = 12, endedAt = 50, campaignQuests = listOf(CampaignQuestRule(0, 8, true)), campaigns = listOf(add, multiply) + ignored)
        val explicit = global.copy(id = 2, startedAt = 8, campaignQuests = listOf(CampaignQuestRule(51), CampaignQuestRule(51, isExcepted = true)))
        val phaseOnly = global.copy(id = 3, campaignQuests = listOf(CampaignQuestRule(51, 2)))
        val excluded = global.copy(id = 4, campaignQuests = listOf(CampaignQuestRule(51, isExcepted = true), CampaignQuestRule(0)))
        val endpoints = listOf(global.copy(id = 5, startedAt = 20), global.copy(id = 6, endedAt = 4))
        val dataset = CompactBondDataset(wars = mapOf(4 to WarData(4, groups = listOf(WarGroupRule(10, "free", "repeatLast"), WarGroupRule(11, "main", "repeatLast")))),
            events = (listOf(explicit, phaseOnly, global, excluded) + endpoints).associateBy { it.id })
        val option = BondSolverOption(enableEvent = false, campaigns = mapOf(2 to mapOf(1 to false)))
        val updated = BondEventInspector.syncOptionForQuest(dataset, quest, option)
        assertEquals(listOf(1, 2), updated.campaigns.keys.toList())
        assertEquals(setOf(1, 2, 3, 4, 8, 9), updated.campaigns[1]?.keys)
        assertEquals(listOf(1 to 60, 1 to 250, 2 to 250), BondEventInspector.campaignBonusesFor(dataset, quest, updated, 42))
        assertEquals(listOf(1 to 250, 2 to 250), BondEventInspector.campaignBonusesFor(dataset, quest, updated, 41))
        assertTrue(BondEventInspector.inspectEventPanel(dataset, quest.copy(isCustom = true), updated).campaigns.isEmpty())
        assertTrue(BondEventInspector.campaignBonusesFor(dataset, quest.copy(isCustom = true), updated, 42).isEmpty())
        assertTrue(BondEventInspector.syncOptionForQuest(dataset, quest.copy(closedAt = 1800000000), BondSolverOption())
            .campaigns.values.flatMap { it.values }.none { it })
    }
}
