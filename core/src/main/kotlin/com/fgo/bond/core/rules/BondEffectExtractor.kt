package com.fgo.bond.core.rules

import com.fgo.bond.core.model.*

object BondEffectExtractor {
    internal fun <T> activatedSkills(skills: List<T>, mlb: Boolean, reference: (T) -> SkillSvtRef): List<T> =
        skills.groupBy { reference(it).num }.values.flatMap { group ->
            val sorted = group.sortedBy { reference(it).priority }
            sorted.filter { reference(it).condLimitCount == if (mlb) 4 else 0 }.ifEmpty { sorted }
        }

    fun getOverwriteTvalsList(direct: List<List<Int>>, script: List<List<Int>>): List<List<Int>> =
        direct.filter { it.isNotEmpty() }.ifEmpty { script.filter { it.isNotEmpty() } }

    fun extractAll(ce: CraftEssenceData, mlb: Boolean, quest: QuestPhaseData, support: Boolean): List<BondEffectData> =
        (if (mlb) ce.mlbBondEffects else ce.normalBondEffects).mapNotNull { effect ->
            val values = if (support) effect.support ?: effect.normalValues() else effect.normalValues()
            if (support && values.applySupportSvt == 0) return@mapNotNull null
            if (values.eventId != 0 && values.eventId != quest.logicEventId) return@mapNotNull null
            if (!IndividualityMatcher.checkSignedIndivPartialMatch(quest.questIndividuality, effect.questTraits)) return@mapNotNull null
            if (values.rate == 0 && values.value == 0) return@mapNotNull null
            effect.copy(rate = values.rate, value = values.value, wearerRequiredIndiv = values.individuality,
                eventId = values.eventId, scope = if (ce.id == 9401060) BondEffectScope.TEAM else effect.scope)
        }

    private fun BondEffectData.normalValues() = BondEffectValues(rate, value, wearerRequiredIndiv, eventId, applySupportSvt)

    fun wearerMatches(effect: BondEffectData, traits: List<Int>): Boolean =
        IndividualityMatcher.checkSignedIndivPartialMatch(traits, effect.wearerActIndiv) &&
            (effect.wearerRequiredIndiv == 0 || IndividualityMatcher.checkSignedIndivPartialMatch(traits, listOf(effect.wearerRequiredIndiv)))

    fun targetMatches(effect: BondEffectData, traits: List<Int>): Boolean =
        if (effect.targetOrAll.isNotEmpty()) effect.targetOrAll.any { IndividualityMatcher.checkSignedIndivAllMatch(traits, it) }
        else IndividualityMatcher.checkSignedIndivPartialMatch(traits, effect.targetPartial)
}
