package com.fgo.bond.core.rules

import com.fgo.bond.core.model.*

object BondCeIdentity {
    val portraits: Set<Int> = (9400970..9401060 step 10).toSet()
    val fsn: Set<Int> = (9308100..9308160 step 10).toSet()
    val culmination: Set<Int> = (9311310..9311510 step 10).toSet()
    val uniqueIds: Set<Int> = setOf(9403520, 9401970)

    private fun family(id: Int): Set<Int>? = when (id) {
        in portraits -> portraits
        in fsn -> fsn
        else -> null
    }

    /** 合并展示用的同效果系列（含 10 张英灵肖像 +50、7 张英灵逢魔 FSN+10%、21 张英灵极点 +2%）。 */
    fun displaySeriesOf(id: Int): Set<Int>? = when (id) {
        in portraits -> portraits
        in fsn -> fsn
        in culmination -> culmination
        else -> null
    }

    fun of(id: Int): Int = family(id)?.first() ?: id
    fun excluded(id: Int, exclusions: Set<Int>): Boolean = id in exclusions || family(id)?.any { it in exclusions } == true
    fun matchesSelection(id: Int, selection: Set<Int>): Boolean =
        id in selection || displaySeriesOf(id)?.any { it in selection } == true
    fun requiresUniqueOwnedIdentity(ce: CraftEssenceData): Boolean =
        ce.hasTraitBondEffect || ce.id in uniqueIds || family(ce.id) != null
}

object BondFlatFiveRule {
    const val kMinFreeCeBondRate = 50

    fun isFlatFiveEffects(effects: List<BondEffectData>): Boolean =
        effects.isNotEmpty() &&
            effects.all {
                it.scope == BondEffectScope.TEAM &&
                    it.wearerActIndiv.isEmpty() &&
                    it.wearerRequiredIndiv == 0 &&
                    it.targetOrAll.isEmpty() &&
                    it.targetPartial.isEmpty()
            } &&
            effects.sumOf { it.rate } == kMinFreeCeBondRate &&
            effects.sumOf { it.value } == 0

    fun isFlatFiveCe(
        ce: CraftEssenceData,
        limitBreak: Boolean,
        quest: QuestPhaseData,
        isSupport: Boolean
    ): Boolean = isFlatFiveEffects(BondEffectExtractor.extractAll(ce, limitBreak, quest, isSupport))
}

class BondGrandRules private constructor(val positions: Set<Int>) {
    val maxOwned: Int get() = positions.size
    fun ownedLimit(requested: Int?): Int = (requested ?: maxOwned).coerceIn(0, maxOwned)

    companion object {
        private val positions = (1..6).toSet()
        private fun valid(values: List<Int>) = values.size == 6 && values.toSet() == positions

        fun forQuest(quest: QuestPhaseData?): BondGrandRules? {
            if (quest == null || quest.isCustom || !quest.isUseGrandBoard || quest.phase != 1 || quest.id !in 4000801..4000848) return null
            if (!valid(quest.grandBoardInitPos)) return null
            if (quest.restrictions.any {
                    it.type == "activeGrandBoard" && (it.rangeType != RestrictionRangeType.EQUAL || !valid(it.targetVals))
                }) return null
            return BondGrandRules((0..5).toSet())
        }
    }
}

class BondValidationException(val error: ValidationError) : IllegalStateException(error.toString())

object BondReleaseRules {
    const val kHasCostumeTraitId = 2780
    const val kMashSvtId = 800100
    const val kNeverClosedTimestamp = 1800000000L
    val svtIdToCollectionRemapByRegion = mapOf(90086001 to mapOf(Region.CN to 102022, Region.TW to 302023))

    fun collectionNo(id: Int, original: Int, region: Region): Int =
        svtIdToCollectionRemapByRegion[id]?.get(region) ?: original

    fun hasClosingDate(quest: QuestPhaseData?): Boolean = quest != null && quest.closedAt in 1 until kNeverClosedTimestamp

    fun resolve(reference: ReleaseReference, quest: QuestPhaseData?): ReleaseReference =
        if (reference == ReleaseReference.QUEST_CLOSED_AT && !hasClosingDate(quest)) ReleaseReference.JP else reference

    fun releasedEntityIds(dataset: CompactBondDataset, region: Region): Set<Int>? {
        if (region == Region.JP) return null
        return dataset.entityRelease[region]?.takeIf { it.isNotEmpty() }
            ?: throw BondValidationException(ValidationError.ReleaseTableUnavailable(region))
    }

    fun releasedCostumeIds(dataset: CompactBondDataset, region: Region): Set<Int>? =
        if (region == Region.JP) null else dataset.costumeRelease[region]?.takeIf { it.isNotEmpty() }

    private fun costume(svt: ServantData, limit: Int): CostumeData? =
        svt.costumes[limit] ?: svt.costumes.values.firstOrNull { it.id == limit || it.battleCharaId == limit }

    fun battleCharaToLimitCount(svt: ServantData, limit: Int): Int =
        svt.costumes.values.firstOrNull { it.battleCharaId == limit }?.id ?: limit

    fun playableLimit(svt: ServantData, limit: Int): Int? {
        val costume = if (limit >= 10) costume(svt, limit) else null
        return if (costume == null) limit else costume.battleCharaId.takeIf { costume.collectionNo > 0 }
    }

    fun ascensionLimits(svt: ServantData, releasedCostumes: Set<Int>?): List<Int> = buildSet {
        addAll(0..4)
        for (costume in svt.costumes.values) {
            if (costume.collectionNo > 0 && (releasedCostumes == null || costume.battleCharaId in releasedCostumes)) {
                add(costume.battleCharaId)
            }
        }
        if (releasedCostumes == null) {
            val extraLimits = svt.ascensionTraits.keys + svt.ascensionOverwriteCost.keys +
                svt.costumeTraitOverrides.keys + svt.costumeCostOverrides.keys
            addAll(extraLimits.mapNotNull { playableLimit(svt, it) })
        }
    }.sorted()

    fun unreleasedCostumeLimits(svt: ServantData, releasedCostumes: Set<Int>?, fixedLimit: Int? = null): List<Int> {
        if (releasedCostumes == null) return emptyList()
        return svt.costumes.values.filter { it.collectionNo > 0 && it.battleCharaId !in releasedCostumes }
            .map { it.battleCharaId }.filter { it != fixedLimit }.distinct().sorted()
    }

    private fun otherCostumeKey(svt: ServantData, limit: Int): Int? {
        val costume = costume(svt, limit) ?: return null
        return if (limit == costume.id) costume.battleCharaId else costume.id
    }

    fun getAscendedTraits(svt: ServantData, limit: Int): List<Int> =
        svt.ascensionTraits[limit]?.takeIf { it.isNotEmpty() }
            ?: costumeTraits(svt, limit)
            ?: otherCostumeKey(svt, limit)?.let { costumeTraits(svt, it) }
            ?: svt.baseTraits

    fun getAscendedOverwriteCost(svt: ServantData, limit: Int): Int =
        svt.ascensionOverwriteCost[limit] ?: costumeCost(svt, limit)
            ?: otherCostumeKey(svt, limit)?.let { costumeCost(svt, it) } ?: svt.cost

    private fun costumeTraits(svt: ServantData, limit: Int): List<Int>? =
        svt.costumeTraitOverrides[limit]?.takeIf { it.isNotEmpty() }
            ?: svt.costumes[limit]?.individuality?.takeIf { it.isNotEmpty() }

    private fun costumeCost(svt: ServantData, limit: Int): Int? =
        svt.costumeCostOverrides[limit] ?: svt.costumes[limit]?.overwriteCost

    fun traits(dataset: CompactBondDataset, svt: ServantData, limit: Int, eventId: Int, reference: ReleaseReference): List<Int> {
        val traits = getAscendedTraits(svt, limit).toMutableSet()
        val costumeLimit = battleCharaToLimitCount(svt, limit)
        for (add in svt.traitAdds) {
            if ((add.eventId == 0 || add.eventId == eventId) && (add.limitCount == -1 || add.limitCount == costumeLimit)) {
                traits.addAll(add.traits)
            }
        }
        val whitelist = dataset.svtTraitRelease[kHasCostumeTraitId]?.get(reference.region)
        if (reference.region != Region.JP && whitelist != null && svt.collectionNo !in whitelist) {
            traits.remove(kHasCostumeTraitId)
        }
        return traits.sorted()
    }

    fun releasedAt(collectionNo: Int, releaseDates: Map<Int, Long>): Long =
        releaseDates.asSequence().filter { (key, value) -> key <= collectionNo && value > 0 }
            .maxByOrNull { it.key }?.value ?: 0

    fun isReleasedAt(svt: ServantData, quest: QuestPhaseData?, reference: ReleaseReference): Boolean =
        resolve(reference, quest) != ReleaseReference.QUEST_CLOSED_AT || svt.releasedAt <= 0 || svt.releasedAt <= quest!!.closedAt

    fun resolveBondEventSkills(svt: ServantData, quest: QuestPhaseData, logicEventId: Int = quest.logicEventId): List<ExtraPassiveRecord> {
        if (quest.isCustom) return emptyList()
        val winners = linkedMapOf<Int, ExtraPassiveRecord>()
        for (record in svt.extraPassiveRecords) {
            if (record.skillId == 970663 || record.startedAt > quest.closedAt || record.endedAt < quest.openedAt) continue
            if (record.validEventIds.isNotEmpty() && logicEventId !in record.validEventIds) continue
            if (record.priority >= (winners[record.num]?.priority ?: Int.MIN_VALUE)) winners[record.num] = record
        }
        return winners.values.toList()
    }
}
