package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.*

internal object CeFirstProblemBuilder {
    fun build(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        option: BondSolverOption,
        prepared: PreparedCandidates
    ): CeFirstProblem? {
        val release = BondReleaseRules.resolve(option.releaseReference, quest)
        val relevantTraits = CandidatePreparer.collectRelevantTraits(
            dataset = dataset,
            quest = quest,
            formation = FormationSetup(prepared.positions.map { it.input }),
            option = option,
            servants = prepared.positions.flatMap { pos -> pos.servants.mapNotNull { it.first?.let(dataset.servants::get) } }.distinctBy { it.id },
            ownedPool = prepared.ownedCePool,
            supportPool = prepared.supportCePool
        )
        val traitsAt = prepared.positions.map { position ->
            position.servants.mapNotNull { (id, limit) ->
                val servant = id?.let(dataset.servants::get) ?: return@mapNotNull null
                CandidatePreparer.projectTraits(
                    BondReleaseRules.traits(dataset, servant, limit ?: 4, quest.logicEventId, release),
                    relevantTraits
                )
            }
        }
        val profileByTraits = linkedMapOf<List<Int>, Int>()
        val profiles = mutableListOf<CeReceiverProfile>()
        fun profile(traits: List<Int>): Int = profileByTraits.getOrPut(traits) {
            profiles += CeReceiverProfile(traits)
            profiles.lastIndex
        }
        traitsAt.flatten().forEach(::profile)

        val optionsByPosition = prepared.positions.map { position ->
            val bonus = option.svtBonus.getOrNull(position.position) ?: SlotCustomBonus()
            position.servants.mapNotNull { (id, limit) ->
                val servant = id?.let(dataset.servants::get) ?: return@mapNotNull null
                val count = limit ?: 4
                val traits = CandidatePreparer.projectTraits(
                    BondReleaseRules.traits(dataset, servant, count, quest.logicEventId, release),
                    relevantTraits
                )
                val passive = if (!position.input.isSupport && option.enableEvent && !quest.isCustom) {
                    BondReleaseRules.resolveBondEventSkills(servant, quest).flatMap { it.bondEffects }
                        .filter { effect ->
                            effect.scope == BondEffectScope.SELF &&
                                BondEffectExtractor.wearerMatches(effect, traits) &&
                                BondEffectExtractor.targetMatches(effect, traits) }
                } else emptyList()
                val campaignRate = if (quest.isCustom) 0 else
                    BondEventInspector.campaignBonusesFor(dataset, quest, option, servant.id).sumOf { it.second }
                CeFirstServant(
                    servant.id, count, BondNumericKernel.servantCost(servant, count), profile(traits),
                    bonus.addRate + campaignRate + passive.sumOf { it.rate },
                    bonus.addValue + passive.sumOf { it.value },
                    position.fixedServant && bonus.isBondReachLimit,
                    servant.id in position.freeGrandEligibleIds
                )
            }
        }
        val fixedIdentities = prepared.positions.filterNot { it.input.isSupport }.flatMap { position ->
            listOfNotNull(position.input.equip1?.id,
                if (quest.isUseGrandBoard && position.input.grandSvt) position.input.equip3?.id else null)
        }.filter { id -> dataset.craftEssences[id]?.let(BondCeIdentityMatcher::isUnique) == true }
            .map(BondCeIdentityMatcher::identityOf).toSet()
        val ceClasses = CeFirstOwnCeBuilder.build(dataset, quest, prepared, profiles, fixedIdentities) ?: return null

        val fixedRates = IntArray(profiles.size)
        val fixedValues = IntArray(profiles.size)
        val candidateSelfRates = optionsByPosition.map { IntArray(it.size) }
        val candidateSelfValues = optionsByPosition.map { IntArray(it.size) }
        var bond15 = 0
        prepared.positions.forEachIndexed { index, position ->
            if (position.input.isSupport) return@forEachIndexed
            val candidates = optionsByPosition[index]
            if (position.fixedServant && candidates.isEmpty()) {
                return null
            }
            val bonus = option.svtBonus.getOrNull(position.position) ?: SlotCustomBonus()
            if (position.fixedServant && bonus.isBond15) bond15++
            if (position.input.equip1 != null) {
                if (addFixedCe(dataset, quest, position.input.equip1, position.fixedServant,
                    profiles, candidates, fixedRates, fixedValues,
                    candidateSelfRates[index], candidateSelfValues[index]) == null) {
                    return null
                }
            }
            if (quest.isUseGrandBoard && position.input.grandSvt && position.input.equip3 != null) {
                if (addFixedCe(dataset, quest, position.input.equip3, position.fixedServant,
                    profiles, candidates, fixedRates, fixedValues,
                    candidateSelfRates[index], candidateSelfValues[index]) == null) {
                    return null
                }
            }
        }
        if (bond15 > 0) fixedRates.indices.forEach { fixedRates[it] += bond15 * 250 }

        val positions = prepared.positions.mapIndexed { index, position ->
            val input = position.input
            val fixedOwner = !input.isSupport && position.fixedServant
            val fixed = optionsByPosition[index].mapIndexed { candidateIndex, candidate ->
                if (!fixedOwner) candidate else candidate.copy(
                    selfRate = candidate.selfRate + candidateSelfRates[index][candidateIndex],
                    selfValue = candidate.selfValue + candidateSelfValues[index][candidateIndex]
                )
            }
            val supportChoices = if (!input.isSupport) emptyList() else buildSupportChoices(
                dataset, quest, prepared, profiles, input
            )
            if (input.isSupport && supportChoices.isEmpty()) {
                return null
            }
            val grandActive = quest.isUseGrandBoard && input.grandSvt
            CeFirstPosition(
                position.position, input, position.fixedServant,
                !input.isSupport && input.equip1 == null,
                !input.isSupport && grandActive && input.equip3 == null,
                autoGrand = false,
                variableServant = !position.fixedServant || optionsByPosition[index].size > 1,
                fixedCe1Cost = input.equip1?.let { dataset.craftEssences[it.id]?.cost ?: 0 } ?: 0,
                servants = fixed,
                supportChoices = supportChoices,
                pinnedGrand = !input.isSupport && grandActive
            )
        }
        val layouts = grandLayouts(quest, prepared, positions)
        val ascensionRepricedCost = prepared.positions.indices.sumOf { index ->
            val position = prepared.positions[index]
            if (position.fixedServant && optionsByPosition[index].size > 1) {
                val servantId = position.input.servantId ?: return@sumOf 0
                dataset.servants[servantId]?.let { BondNumericKernel.servantCost(it, position.input.limitCount) } ?: 0
            } else 0
        }
        val fixedCost = prepared.fixedCost - ascensionRepricedCost
        val cost = maxOf(0, prepared.maxCost)
        val supportCombinations = positions.filter { it.support }.fold(1L) { acc, pos ->
            CombinationCounter.product(acc, pos.supportChoices.size.toLong().coerceAtLeast(1L))
                ?: (CeFirstSolver.materializeThreshold.toLong() + 1L)
        }
        val ownEstimate = layouts.sumOf { layout -> CeFirstCombinationCounter.count(ceClasses, positions, layout, cost - fixedCost) }
        val estimate = CombinationCounter.product(ownEstimate, supportCombinations)
            ?: (CeFirstSolver.materializeThreshold.toLong() + 1L)
        return CeFirstProblem(
            positions, ceClasses, fixedIdentities, profiles, fixedRates, fixedValues, quest.bond, dataset.maxFriendShipUpRatio,
            IntArray(positions.size) { index ->
                if (!option.frontlineBonus) 0 else (if (positions[index].position < 3 && !positions[index].support) 200 else 0) +
                    prepared.positions.count { it.input.isSupport && it.position < 3 } * 40
            }, option.teapotTimes, cost, fixedCost,
            prepared.fixedGrandCount, prepared.maxGrand, layouts, estimate, ownEstimate, supportCombinations
        )
    }

    private fun addFixedCe(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        choice: SolvedCe,
        fixedServant: Boolean,
        profiles: List<CeReceiverProfile>,
        candidates: List<CeFirstServant>,
        rates: IntArray,
        values: IntArray,
        candidateSelfRates: IntArray,
        candidateSelfValues: IntArray
    ): Boolean? {
        val ce = dataset.craftEssences[choice.id] ?: return true
        val effects = BondEffectExtractor.extractAll(ce, choice.limitBreak, quest, false)
        if (!fixedServant && effects.any { !CandidatePreparer.isFreeEffect(it) }) return null
        for (effect in effects) {
            if (effect.scope == BondEffectScope.SELF) {
                if (!fixedServant) return null
                for (candidateIndex in candidates.indices) {
                    val wearer = profiles[candidates[candidateIndex].profile].traits
                    if (BondEffectExtractor.wearerMatches(effect, wearer) &&
                        BondEffectExtractor.targetMatches(effect, wearer)
                    ) {
                        candidateSelfRates[candidateIndex] += effect.rate
                        candidateSelfValues[candidateIndex] += effect.value
                    }
                }
            } else {
                val wearerActive = if (!fixedServant) {
                    true
                } else {
                    val matches = candidates.map { candidate ->
                        BondEffectExtractor.wearerMatches(effect, profiles[candidate.profile].traits)
                    }.distinct()
                    if (matches.size > 1) return null
                    matches.single()
                }
                if (!wearerActive) continue
                for (target in profiles.indices) {
                    if (BondEffectExtractor.targetMatches(effect, profiles[target].traits)) {
                        rates[target] += effect.rate
                        values[target] += effect.value
                    }
                }
            }
        }
        return true
    }

    private fun buildSupportChoices(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        prepared: PreparedCandidates,
        profiles: List<CeReceiverProfile>,
        input: FormationSlotInput
    ): List<CeFirstSupportChoice> {
        val grand = quest.isUseGrandBoard && input.grandSvt
        val activePool = prepared.supportCePool
            .sortedWith(compareBy<CandidateCe>({ it.ce.id }, { !it.limitBreak }))
            .filter { candidate ->
                if (profiles.isEmpty()) return@filter true
                candidate.supportEffects.any { effect ->
                    effect.scope == BondEffectScope.TEAM &&
                        (effect.rate != 0 || effect.value != 0) &&
                        profiles.any { profile -> BondEffectExtractor.targetMatches(effect, profile.traits) }
                }
            }
        val pairs = mutableListOf<Pair<Pair<SolvedCe?, Boolean>, Pair<SolvedCe?, Boolean>>>()
        if (grand && input.equip1 == null && input.equip3 == null) {
            val freeChoices = activePool.map { SolvedCe(it.ce.id, it.limitBreak) to false } + listOf(null to false)
            for (i in freeChoices.indices) {
                for (j in i until freeChoices.size) {
                    pairs += freeChoices[i] to freeChoices[j]
                }
            }
        } else {
            val first = if (input.equip1 != null) listOf(input.equip1 to true) else
                activePool.map { SolvedCe(it.ce.id, it.limitBreak) to false } + listOf(null to false)
            val third = if (!grand) listOf(null to false) else if (input.equip3 != null) listOf(input.equip3 to true) else
                activePool.map { SolvedCe(it.ce.id, it.limitBreak) to false } + listOf(null to false)
            for (f in first) for (t in third) {
                pairs += f to t
            }
        }
        val raw = mutableListOf<CeFirstSupportChoice>()
        for ((firstPair, thirdPair) in pairs) {
            val (firstCe, firstFixed) = firstPair
            val (thirdCe, thirdFixed) = thirdPair
            val identities = listOfNotNull(firstCe?.id, thirdCe?.id).filter { id ->
                dataset.craftEssences[id]?.let(BondCeIdentityMatcher::isUnique) == true
            }.map(BondCeIdentityMatcher::identityOf)
            if (identities.size != identities.distinct().size) continue
            val rates = IntArray(profiles.size)
            val values = IntArray(profiles.size)
            var compatible = true
            for ((choice, fixed) in listOfNotNull(firstCe?.let { it to firstFixed }, thirdCe?.let { it to thirdFixed })) {
                val ce = dataset.craftEssences[choice.id] ?: continue
                val effects = BondEffectExtractor.extractAll(ce, choice.limitBreak, quest, true)
                if (!fixed && effects.any { !SolverConcreteScorer.isFreeCeEffect(it) }) {
                    compatible = false
                    break
                }
                for (effect in effects) for (profile in profiles.indices) {
                    if (BondEffectExtractor.targetMatches(effect, profiles[profile].traits)) {
                        if (effect.scope == BondEffectScope.TEAM) {
                            rates[profile] += effect.rate
                            values[profile] += effect.value
                        }
                    }
                }
            }
            if (!compatible) continue
            raw += CeFirstSupportChoice(
                firstCe, thirdCe,
                firstCe?.let { mapOf(it.id to it.limitBreak) }.orEmpty(),
                thirdCe?.let { mapOf(it.id to it.limitBreak) }.orEmpty(),
                rates, values
            )
        }
        // Deterministic canonical order before deduplicating identical effect vectors.
        val canonical = raw
            .sortedWith(
                compareBy<CeFirstSupportChoice> { it.equip1 == null }
                    .thenBy { it.equip3 == null }
                    .thenBy { it.equip1?.id ?: Int.MAX_VALUE }
                    .thenBy { it.equip1?.limitBreak == false }
                    .thenBy { it.equip3?.id ?: Int.MAX_VALUE }
                    .thenBy { it.equip3?.limitBreak == false }
            )
            .distinctBy { it.rates.toList() to it.values.toList() }

        // Prune strictly Pareto-dominated support choices (0 COST, never optimal over a dominating pair).
        val competitive = if (canonical.size <= 1) canonical else {
            val rateCap = dataset.maxFriendShipUpRatio
            canonical.filterIndexed { i, candidate ->
                canonical.indices.none { j ->
                    i != j && supportChoiceDominates(canonical[j], candidate, rateCap)
                }
            }
        }
        return competitive.sortedWith(
            compareByDescending<CeFirstSupportChoice> { it.rates.sum() }
                .thenByDescending { it.values.sum() }
                .thenByDescending { it.rates.maxOrNull() ?: 0 }
                .thenByDescending { it.values.maxOrNull() ?: 0 }
                .thenBy { it.equip1 == null }
                .thenBy { it.equip3 == null }
                .thenBy { it.equip1?.id ?: Int.MAX_VALUE }
                .thenBy { it.equip3?.id ?: Int.MAX_VALUE }
        )
    }

    private fun supportChoiceDominates(
        stronger: CeFirstSupportChoice,
        weaker: CeFirstSupportChoice,
        rateCap: Int
    ): Boolean {
        var strict = false
        for (r in stronger.rates.indices) {
            if (stronger.rates[r] < weaker.rates[r] || stronger.values[r] < weaker.values[r]) return false
            val rateBetter = stronger.rates[r] > weaker.rates[r] && weaker.rates[r] < rateCap
            val valueBetter = stronger.values[r] > weaker.values[r]
            if (rateBetter || valueBetter) strict = true
        }
        return strict
    }

    private fun grandLayouts(quest: QuestPhaseData, prepared: PreparedCandidates, positions: List<CeFirstPosition>): List<Set<Int>> {
        if (BondGrandRules.forQuest(quest) == null) return listOf(emptySet())
        val free = positions.filter { !it.support && !it.fixedServant && !it.input.grandSvt && it.servants.any(CeFirstServant::grandEligible) }.map { it.position }
        return GrandFormationSolver.layouts(quest, (prepared.maxGrand - prepared.fixedGrandCount).coerceAtLeast(0), free)
            .sortedByDescending { it.size }
    }

}
