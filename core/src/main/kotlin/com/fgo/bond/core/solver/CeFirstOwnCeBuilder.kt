package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.*

internal object CeFirstOwnCeBuilder {
    fun build(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        prepared: PreparedCandidates,
        profiles: List<CeReceiverProfile>,
        fixedIdentities: Set<Int>
    ): List<CeFirstCeClass>? {
        val groups = linkedMapOf<String, MutableList<CandidateCe>>()
        val vectors = mutableMapOf<String, Pair<IntArray, IntArray>>()
        for (variant in prepared.ownedCePool) {
            val effects = variant.ownEffects
            if (effects.any { !CandidatePreparer.isFreeEffect(it) }) return null
            val rates = IntArray(profiles.size)
            val values = IntArray(profiles.size)
            for (effect in effects) for (profile in profiles.indices) {
                if (BondEffectExtractor.targetMatches(effect, profiles[profile].traits)) {
                    rates[profile] += effect.rate
                    values[profile] += effect.value
                }
            }
            val five = CandidatePreparer.isFlatFive(effects)
            if (five) { rates.fill(50); values.fill(0) }
            if (profiles.isNotEmpty() && rates.all { it == 0 } && values.all { it == 0 }) continue
            val unique = BondCeIdentityMatcher.isUnique(variant.ce)
            val trait = variant.ce.hasTraitBondEffect || effects.any {
                it.targetOrAll.isNotEmpty() || it.targetPartial.isNotEmpty()
            }
            val kind = when { trait -> "trait"; five -> "five"; unique -> "limited"; else -> "repeat" }
            val key = listOf(variant.ce.cost, kind, rates.joinToString(","), values.joinToString(",")).joinToString("|")
            groups.getOrPut(key) { mutableListOf() }.add(variant)
            vectors[key] = rates to values
        }
        val result = mutableListOf<CeFirstCeClass>()
        for ((key, members) in groups) {
            val kind = key.split('|')[1]
            val repeatable = kind == "repeat" || kind == "five" && members.any { !BondCeIdentityMatcher.isUnique(it.ce) }
            val minimumCost = members.minOf { it.ce.cost }
            val candidates = members.filter { it.ce.cost == minimumCost }
                .sortedWith(compareBy<CandidateCe>({ it.ce.id }, { !it.limitBreak }))
            val selected = if (repeatable) candidates.take(1) else candidates
            val variants = selected.filter { BondCeIdentityMatcher.identityOf(it.ce.id) !in fixedIdentities }
                .associate { it.ce.id to it.limitBreak }
            if (variants.isEmpty()) continue
            val (rates, values) = vectors.getValue(key)
            result += CeFirstCeClass(result.size, minimumCost, variants,
                variants.keys.associateWith(BondCeIdentityMatcher::identityOf), repeatable,
                kind == "trait", members.first().ownEffects, rates, values)
        }
        return result.sortedWith(
            compareByDescending<CeFirstCeClass> { it.rates.sum() }
                .thenByDescending { it.values.sum() }
                .thenByDescending { it.rates.maxOrNull() ?: 0 }
                .thenByDescending { it.values.maxOrNull() ?: 0 }
                .thenBy { it.cost }
                .thenBy { it.rates.joinToString(",") }
                .thenBy { it.values.joinToString(",") }
        ).mapIndexed { index, ce -> ce.copy(index = index) }
    }
}
