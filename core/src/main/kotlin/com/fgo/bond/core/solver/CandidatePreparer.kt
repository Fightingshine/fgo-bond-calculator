package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class CandidateCe(val ce: CraftEssenceData, val limitBreak: Boolean, val ownEffects: List<BondEffectData>, val supportEffects: List<BondEffectData>, val owned: Boolean)
internal data class PreparedCandidates(
    val positions: List<PreparedPosition>, val ceOptions: List<CandidateCe>, val candidateCes: CandidateCesSummary,
    val fixedCost: Int, val maxCost: Int, val possibleCombinations: Long?, val fixedGrandCount: Int, val maxGrand: Int,
    val ownedCePool: List<CandidateCe>, val supportCePool: List<CandidateCe>
)
internal data class PreparedPosition(val position: Int, val input: FormationSlotInput, val fixedServant: Boolean,
                                     val servants: List<Pair<Int?, Int?>>, val freeGrandEligibleIds: Set<Int>)

internal object CandidatePreparer {
    const val kMinFreeCeBondRate = 50

    fun validateFormation(dataset: CompactBondDataset, quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption, account: UserAccountProfile?): ValidationError? {
        val conflicts = BondCeIdentityMatcher.fixedConflicts(dataset, quest, formation, option.maxServants)
        if (conflicts.isNotEmpty()) return ValidationError.CeIdentityConflict(conflicts)
        val grand = BondGrandRules.forQuest(quest)
        val fixedGrands = formation.slots.take(option.maxServants.coerceIn(1, 6)).count { !it.isSupport && it.grandSvt }
        val limit = grand?.ownedLimit(option.maxGrandServants)
        if (limit != null && fixedGrands > limit) return ValidationError.GrandLimitExceeded(fixedGrands, limit)
        val releaseReference = BondReleaseRules.resolve(option.releaseReference, quest)
        val hasFreeServant = formation.slots.take(option.maxServants.coerceIn(1, 6)).any { !it.isSupport && it.servantId == null }
        if (hasFreeServant && releaseReference.region != Region.JP) {
            try { BondReleaseRules.releasedEntityIds(dataset, releaseReference.region) }
            catch (failure: BondValidationException) { return failure.error }
        }
        for ((position, slot) in formation.slots.take(option.maxServants.coerceIn(1, 6)).withIndex()) {
            if (slot.isSupport || slot.servantId == null) continue
            val servant = dataset.servants[slot.servantId] ?: continue
            val reference = releaseReference
            val released = BondReleaseRules.releasedCostumeIds(dataset, reference.region)
            val playable = BondReleaseRules.ascensionLimits(servant, released)
            if (!option.searchFixedAscensions && slot.limitCount !in playable) return ValidationError.StoryCostumeNotAllowed(position, servant.id, slot.limitCount)
            val restrictions = quest.restrictions.filter { it.type == "individuality" }
            val limits = if (option.searchFixedAscensions) playable else listOf(slot.limitCount)
            if (limits.none { limit ->
                    val traits = BondReleaseRules.traits(dataset, servant, limit, quest.logicEventId, reference)
                    restrictions.all { RestrictionChecker.checkSvtIndiv(it.rangeType, it.targetVals, traits) }
                }) return ValidationError.ServantRestrictionViolation(position, servant.id, restrictions)
        }
        return null
    }

    suspend fun prepare(dataset: CompactBondDataset, quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption, account: UserAccountProfile?): PreparedCandidates {
        currentCoroutineContext().ensureActive()
        currentCoroutineContext().ensureActive()
        validateFormation(dataset, quest, formation, option, account)?.let { throw CandidateValidationException(it) }
        val max = option.maxCost ?: dataset.userLevel.values.maxOrNull() ?: Int.MAX_VALUE
        val fixedCost = BondNumericKernel.formationCost(dataset, formation.slots.take(option.maxServants.coerceIn(1, 6)))
        val release = BondReleaseRules.resolve(option.releaseReference, quest)
        val releasedEntities = if (release.region == Region.JP) null else BondReleaseRules.releasedEntityIds(dataset, release.region)
        val servants = dataset.servants.values.asSequence()
            .filter { it.collectionNo > 0 && it.isUserSvt }
            .filter { it.id !in option.excludedSvts }
            .filter { releasedEntities == null || it.id in releasedEntities }
            .filter { release != ReleaseReference.QUEST_CLOSED_AT || it.releasedAt <= 0 || it.releasedAt <= quest.closedAt }
            .filter { !option.favoriteSvtOnly || account?.ownedServants?.get(it.id)?.owned == true }
            .filter {
                val owned = account?.ownedServants?.get(it.id)?.takeIf { o -> o.owned }
                option.maxBond <= 0 || owned?.friendshipRank?.let { bond -> bond < option.maxBond } != false
            }
            .filter {
                !option.bondNotFullOnly ||
                    account?.ownedServants?.get(it.id)?.takeIf { o -> o.owned }?.isReachBondLimit != true
            }
            .toList()
        val ces = mutableListOf<CandidateCe>()
        val explicitSupportAllow = option.supportAllowedCes.isNotEmpty()
        val skippedFamilyIds = HashSet<Int>()
        for (family in listOf(BondCeIdentity.portraits, BondCeIdentity.fsn, BondCeIdentity.culmination)) {
            val eligible = mutableListOf<Int>()
            val ownedIds = mutableListOf<Int>()
            val supportPickedIds = mutableListOf<Int>()
            for (id in family) {
                val ce = dataset.craftEssences[id] ?: continue
                val ownOk = !BondCeIdentityMatcher.excluded(id, option.excludedCes) &&
                    (releasedEntities == null || id in releasedEntities)
                val supportOk = explicitSupportAllow && BondCeIdentity.matchesSelection(id, option.supportAllowedCes)
                if (!ownOk && !supportOk) continue
                eligible += id
                if (ownOk && account?.ownedCes?.get(BondReleaseRules.collectionNo(ce.id, ce.collectionNo, account.region))?.owned == true) {
                    ownedIds += id
                }
                if (supportOk && id in option.supportAllowedCes) {
                    supportPickedIds += id
                }
            }
            eligible.sort()
            ownedIds.sort()
            supportPickedIds.sort()
            val representative = (ownedIds.ifEmpty { supportPickedIds }.ifEmpty { eligible }).firstOrNull()
            for (id in family) if (id != representative) skippedFamilyIds += id
        }
        val traitRestricted = sortedSetOf<Int>()
        val limited = sortedSetOf<Int>()
        val repeatable = sortedSetOf<Int>()
        val ownedFivePercent = mutableListOf<CandidateCe>()
        for (ce in dataset.craftEssences.values.sortedBy { it.id }) {
            currentCoroutineContext().ensureActive()
            if (ce.collectionNo <= 0 || ce.id in skippedFamilyIds) continue
            val excludedOwn = BondCeIdentityMatcher.excluded(ce.id, option.excludedCes)
            val released = releasedEntities == null || ce.id in releasedEntities
            val supportAllowed = if (explicitSupportAllow) {
                BondCeIdentity.matchesSelection(ce.id, option.supportAllowedCes)
            } else {
                !excludedOwn && released
            }
            val owned = account?.ownedCes?.get(BondReleaseRules.collectionNo(ce.id, ce.collectionNo, account.region))?.owned == true
            val canOwn = !excludedOwn && released && (!option.favoriteSvtEquipOnly || owned)
            if (!canOwn && !supportAllowed) continue
            val mlbRawOwn = if (canOwn) BondEffectExtractor.extractAll(ce, true, quest, false) else emptyList()
            val mlbOwn = if (mlbRawOwn.isNotEmpty() && mlbRawOwn.all(::isFreeEffect) && meetsMinimumOwn(ce, mlbRawOwn, quest.bond)) {
                mlbRawOwn
            } else emptyList()
            val mlbRawSupport = if (supportAllowed) {
                BondEffectExtractor.extractAll(ce, true, quest, true).filter(::isFreeEffect)
            } else emptyList()
            val mlbSupport = if (meetsMinimumSupport(mlbRawSupport, quest.bond, explicitSupportAllow)) mlbRawSupport else emptyList()

            val normalRawOwn = if (canOwn) BondEffectExtractor.extractAll(ce, false, quest, false) else emptyList()
            val normalOwnCandidate = if (normalRawOwn.isNotEmpty() && normalRawOwn.all(::isFreeEffect) && meetsMinimumOwn(ce, normalRawOwn, quest.bond)) {
                normalRawOwn
            } else emptyList()
            val normalRawSupport = if (supportAllowed) {
                BondEffectExtractor.extractAll(ce, false, quest, true).filter(::isFreeEffect)
            } else emptyList()
            val normalSupportCandidate = if (meetsMinimumSupport(normalRawSupport, quest.bond, explicitSupportAllow)) normalRawSupport else emptyList()

            val normalOwn = if (ceEffectsDominate(mlbOwn, normalOwnCandidate, dataset.maxFriendShipUpRatio)) {
                emptyList()
            } else normalOwnCandidate
            val normalSupport = if (ceEffectsDominate(mlbSupport, normalSupportCandidate, dataset.maxFriendShipUpRatio)) {
                emptyList()
            } else normalSupportCandidate

            val variants = listOfNotNull(
                if (normalOwn.isNotEmpty() || normalSupport.isNotEmpty()) CandidateCe(ce, false, normalOwn, normalSupport, owned) else null,
                if (mlbOwn.isNotEmpty() || mlbSupport.isNotEmpty()) CandidateCe(ce, true, mlbOwn, mlbSupport, owned) else null
            )
            for (candidate in variants) {
                ces += candidate
                if (candidate.ownEffects.isNotEmpty()) when {
                    isFlatFive(candidate.ownEffects) -> ownedFivePercent += candidate
                    candidate.ownEffects.any { it.targetOrAll.isNotEmpty() || it.targetPartial.isNotEmpty() } -> traitRestricted += ce.id
                    BondCeIdentityMatcher.isUnique(ce) -> limited += ce.id
                    else -> repeatable += ce.id
                }
            }
        }
        if (ownedFivePercent.isNotEmpty()) {
            val reusableFive = ownedFivePercent.filterNot { BondCeIdentityMatcher.isUnique(it.ce) }
            val pool = reusableFive.ifEmpty { ownedFivePercent }
            val minCost = pool.minOf { it.ce.cost }
            val ids = pool.filter { it.ce.cost == minCost }.map { it.ce.id }.distinct().sorted()
            if (reusableFive.isNotEmpty()) repeatable += ids.first() else limited += ids
        }
        limited.removeAll(traitRestricted)
        repeatable.removeAll(traitRestricted)
        val summary = CandidateCesSummary(traitRestricted.toList(), limited.toList(), repeatable.toList())
        val ownedPool = mergeFreeVariants(ces.filter { it.ownEffects.isNotEmpty() }, support = false)
        val supportPool = mergeFreeVariants(ces.filter { it.supportEffects.isNotEmpty() }, support = true)
        val relevantTraits = collectRelevantTraits(dataset, quest, formation, option, servants, ownedPool, supportPool)
        val positions = buildPositionCandidates(dataset, quest, formation, option, account, servants, release, relevantTraits)
        val combinations = CombinationCounter.product(servants.size.toLong().coerceAtLeast(1), ces.size.toLong().coerceAtLeast(1))
        val fixedGrandCount = formation.slots.take(option.maxServants.coerceIn(1, 6)).count { !it.isSupport && it.grandSvt }
        val maxGrand = BondGrandRules.forQuest(quest)?.ownedLimit(option.maxGrandServants)
            ?: if (quest.isUseGrandBoard) fixedGrandCount else 0
        return PreparedCandidates(positions, ces, summary, fixedCost, max, combinations, fixedGrandCount, maxGrand, ownedPool, supportPool)
    }

    internal fun collectRelevantTraits(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        formation: FormationSetup,
        option: BondSolverOption,
        servants: List<ServantData>,
        ownedPool: List<CandidateCe>,
        supportPool: List<CandidateCe>
    ): Set<Int> {
        val relevant = HashSet<Int>()
        fun addEffects(effects: List<BondEffectData>) {
            for (effect in effects) {
                for (t in effect.wearerActIndiv) if (t != 0) relevant += kotlin.math.abs(t)
                if (effect.wearerRequiredIndiv != 0) relevant += kotlin.math.abs(effect.wearerRequiredIndiv)
                for (group in effect.targetOrAll) for (t in group) if (t != 0) relevant += kotlin.math.abs(t)
                for (t in effect.targetPartial) if (t != 0) relevant += kotlin.math.abs(t)
            }
        }
        for (ce in ownedPool) addEffects(ce.ownEffects)
        for (ce in supportPool) addEffects(ce.supportEffects)
        for (slot in formation.slots.take(option.maxServants.coerceIn(1, 6))) {
            slot.equip1?.let { choice ->
                dataset.craftEssences[choice.id]?.let { ce ->
                    addEffects(BondEffectExtractor.extractAll(ce, choice.limitBreak, quest, slot.isSupport))
                }
            }
            if (quest.isUseGrandBoard && slot.grandSvt) {
                slot.equip3?.let { choice ->
                    dataset.craftEssences[choice.id]?.let { ce ->
                        addEffects(BondEffectExtractor.extractAll(ce, choice.limitBreak, quest, slot.isSupport))
                    }
                }
            }
            if (!slot.isSupport && slot.servantId != null && !quest.isCustom && option.enableEvent) {
                dataset.servants[slot.servantId]?.let { svt ->
                    BondReleaseRules.resolveBondEventSkills(svt, quest).forEach { addEffects(it.bondEffects) }
                }
            }
        }
        if (!quest.isCustom && option.enableEvent) {
            for (svt in servants) {
                BondReleaseRules.resolveBondEventSkills(svt, quest).forEach { addEffects(it.bondEffects) }
            }
        }
        for (restriction in quest.restrictions) {
            for (t in restriction.targetVals) if (t != 0) relevant += kotlin.math.abs(t)
        }
        return relevant
    }

    internal fun projectTraits(rawTraits: List<Int>, relevantTraits: Set<Int>): List<Int> {
        if (rawTraits.isEmpty()) return emptyList()
        val projected = rawTraits.filter { it in relevantTraits }
        return projected.ifEmpty { listOf(0) }
    }

    internal fun matchesQuestRestrictions(quest: QuestPhaseData, rawTraits: List<Int>): Boolean {
        val restrictions = quest.restrictions.filter { it.type == "individuality" }
        if (restrictions.isEmpty()) return true
        return restrictions.all { RestrictionChecker.checkSvtIndiv(it.rangeType, it.targetVals, rawTraits) }
    }

    private fun buildPositionCandidates(dataset: CompactBondDataset, quest: QuestPhaseData, formation: FormationSetup,
                                        option: BondSolverOption, account: UserAccountProfile?, freeServants: List<ServantData>,
                                        reference: ReleaseReference, relevantTraits: Set<Int>): List<PreparedPosition> {
        val releasedCostumes = BondReleaseRules.releasedCostumeIds(dataset, reference.region)
        val fixedServantIds = formation.slots.take(option.maxServants.coerceIn(1, 6))
            .filter { !it.isSupport }.mapNotNull { it.servantId }.toSet()
        val grandEligibleSet = if (quest.isUseGrandBoard) {
            freeServants.filter { servant ->
                account?.ownedServants?.get(servant.id)?.let { it.owned && it.grandSvt } == true
            }.map { it.id }.toSet()
        } else emptySet()
        val groupedFree = freeServants.flatMap { servant ->
            BondReleaseRules.ascensionLimits(servant, releasedCostumes)
                .filter { limit ->
                    matchesQuestRestrictions(
                        quest,
                        BondReleaseRules.traits(dataset, servant, limit, quest.logicEventId, reference)
                    )
                }
                .groupBy { limit -> servantVariantKey(dataset, quest, option, servant, limit, reference, relevantTraits, servant.id in grandEligibleSet) }
                .values.map { limits -> servant to limits.first() }
        }.filter { it.first.id !in fixedServantIds }
            .groupBy { (servant, limit) -> servantVariantKey(dataset, quest, option, servant, limit, reference, relevantTraits, servant.id in grandEligibleSet) }
            .values.flatMap { group -> group.sortedWith(compareBy({ it.first.id }, { it.second })).take(6) }
        return formation.slots.take(option.maxServants.coerceIn(1, 6)).mapIndexed { position, input ->
            val support = input.isSupport
            val fixed = !support && input.servantId != null
            val ids = when {
                support -> listOf(null to null)
                fixed -> {
                    val servant = dataset.servants[input.servantId]
                    val limits = if (servant != null && option.searchFixedAscensions) {
                        BondReleaseRules.ascensionLimits(servant, releasedCostumes)
                            .filter { limit ->
                                matchesQuestRestrictions(
                                    quest,
                                    BondReleaseRules.traits(dataset, servant, limit, quest.logicEventId, reference)
                                )
                            }
                            .groupBy { limit -> servantVariantKey(dataset, quest, option, servant, limit, reference, relevantTraits, input.grandSvt) }
                            .values
                            .map { group -> if (input.limitCount in group) input.limitCount else group.first() }
                    } else listOf(input.limitCount)
                    limits.map { input.servantId to it }
                }
                else -> listOf(null to null) + groupedFree.map { (servant, limit) -> servant.id to limit }
            }
            val grandIds = if (quest.isUseGrandBoard && !support && !fixed) {
                groupedFree.map { it.first.id }.filter { it in grandEligibleSet }.toSet()
            } else emptySet()
            PreparedPosition(position, input, fixed, ids, grandIds)
        }
    }

    private fun servantVariantKey(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption,
                                  servant: ServantData, limit: Int, reference: ReleaseReference,
                                  relevantTraits: Set<Int>, grandEligible: Boolean): String {
        val traits = projectTraits(BondReleaseRules.traits(dataset, servant, limit, quest.logicEventId, reference), relevantTraits)
        val passives = if (quest.isCustom || !option.enableEvent) emptyList() else
            BondReleaseRules.resolveBondEventSkills(servant, quest).flatMap { it.bondEffects }
        val campaign = if (quest.isCustom) emptyList() else
            BondEventInspector.campaignBonusesFor(dataset, quest, option, servant.id)
        return buildString {
            append(BondReleaseRules.getAscendedOverwriteCost(servant, limit)).append('|')
            append(if (grandEligible) 'G' else 'N').append('|')
            append(traits.joinToString(",")).append('|')
            append(campaign.joinToString(",")).append('|')
            passives.forEach { effect ->
                append(effect.scope).append(':').append(effect.rate).append(':').append(effect.value).append(':')
                    .append(effect.wearerActIndiv.joinToString(",")).append(':')
                    .append(effect.wearerRequiredIndiv).append(':')
                    .append(effect.targetPartial.joinToString(",")).append(';')
            }
        }
    }

    suspend fun optionsFor(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption,
                          prepared: PreparedCandidates, position: PreparedPosition): List<SolvedSlot> {
        val result = mutableListOf<SolvedSlot>()
        forEachOption(dataset, quest, option, prepared, position) { slot -> result += slot; true }
        return result
    }

    suspend fun forEachOption(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption,
                              prepared: PreparedCandidates, position: PreparedPosition,
                              emit: suspend (SolvedSlot) -> Boolean) {
        val input = position.input
        val support = input.isSupport
        val cePool = if (support) prepared.supportCePool else prepared.ownedCePool
        val ce1s: List<Pair<SolvedCe?, Boolean>> = if (input.equip1 != null) listOf(input.equip1 to true)
            else listOf(null to false) + cePool.map { SolvedCe(it.ce.id, it.limitBreak) to false }
        val servantCandidates = position.servants.mapNotNull { it.first }.distinct()
        val ceCandidates = cePool.map { it.ce.id }.distinct()
        for ((servantId, limit) in position.servants) {
            currentCoroutineContext().ensureActive()
            val autoGrandAvailable = !support && !position.fixedServant && servantId in position.freeGrandEligibleIds
            val grandOptions = when {
                !quest.isUseGrandBoard -> listOf(false)
                support -> listOf(input.grandSvt)
                position.fixedServant -> listOf(input.grandSvt)
                input.grandSvt -> if (servantId != null) listOf(true) else listOf(false)
                servantId != null && autoGrandAvailable -> listOf(false, true)
                else -> listOf(false)
            }
            for (grand in grandOptions) {
                currentCoroutineContext().ensureActive()
                val hasThird = quest.isUseGrandBoard && grand
                val ce3s: List<Pair<SolvedCe?, Boolean>> = if (!hasThird) listOf(null to false)
                    else if (input.equip3 != null) listOf(input.equip3 to true)
                    else if (autoGrandAvailable && grand) cePool.map { SolvedCe(it.ce.id, it.limitBreak) to false }
                    else listOf(null to false) + cePool.map { SolvedCe(it.ce.id, it.limitBreak) to false }
                for ((equip1, fixedEquip1) in ce1s) for ((equip3, fixedEquip3) in ce3s) {
                    currentCoroutineContext().ensureActive()
                    val slot = SolvedSlot(position.position, servantId, limit, equip1, equip3, support, position.fixedServant,
                        grand, 0, 0, servantCandidates, ceCandidates, ceCandidates, emptyMap(), emptyMap(), emptyMap(), fixedEquip1, fixedEquip3)
                    if (!emit(slot)) return
                }
            }
        }
    }

    fun isFreeEffect(effect: BondEffectData) = effect.scope == BondEffectScope.TEAM && effect.wearerActIndiv.isEmpty() && effect.wearerRequiredIndiv == 0
    fun isFlatFive(effects: List<BondEffectData>) = BondFlatFiveRule.isFlatFiveEffects(effects)

    private fun mergeFreeVariants(variants: List<CandidateCe>, support: Boolean): List<CandidateCe> {
        val flatFive = variants.filter { isFlatFive(if (support) it.supportEffects else it.ownEffects) }
        val other = variants.filterNot { isFlatFive(if (support) it.supportEffects else it.ownEffects) }
        val merged = other.groupBy { item ->
            val effects = if (support) item.supportEffects else item.ownEffects
            item.ce.cost.toString() + "|" + BondCeIdentityMatcher.isUnique(item.ce) + "|" + effects.joinToString(";") { effectSignature(it) }
        }.values.flatMap { group ->
            if (BondCeIdentityMatcher.isUnique(group.first().ce)) group.groupBy { it.ce.id }.values.map { sameCe -> sameCe.maxBy { it.limitBreak } }
            else listOf(group.minWith(compareBy<CandidateCe>({ it.ce.id }, { !it.limitBreak })))
        }.toMutableList()
        if (flatFive.isNotEmpty()) {
            val reusable = flatFive.filterNot { BondCeIdentityMatcher.isUnique(it.ce) }
            if (reusable.isNotEmpty()) {
                val lowestCost = reusable.minOf { it.ce.cost }
                val classMembers = reusable.filter { it.ce.cost == lowestCost }
                val chosenId = classMembers.minOf { it.ce.id }
                merged += classMembers.filter { it.ce.id == chosenId }.maxBy { it.limitBreak }
            } else {
                val lowestCost = flatFive.minOf { it.ce.cost }
                merged += flatFive.filter { it.ce.cost == lowestCost }.minBy { it.ce.id }
            }
        }
        return merged.distinctBy { it.ce.id to it.limitBreak }
    }

    private fun effectSignature(effect: BondEffectData): String = listOf(effect.scope, effect.rate, effect.value,
        effect.wearerActIndiv, effect.wearerRequiredIndiv, effect.targetOrAll, effect.targetPartial,
        effect.questTraits, effect.eventId).joinToString("|")

    internal fun ceEffectsDominate(
        stronger: List<BondEffectData>,
        weaker: List<BondEffectData>,
        rateCap: Int
    ): Boolean {
        if (weaker.isEmpty()) return true
        if (stronger.size != weaker.size) return false
        for (i in weaker.indices) {
            val s = stronger[i]
            val w = weaker[i]
            if (s.scope != w.scope ||
                s.wearerActIndiv != w.wearerActIndiv ||
                s.wearerRequiredIndiv != w.wearerRequiredIndiv ||
                s.targetOrAll != w.targetOrAll ||
                s.targetPartial != w.targetPartial ||
                s.rate < w.rate ||
                s.value < w.value
            ) return false
            // If both variants already saturate the global rate cap individually with equal flat
            // value, keep the lower-rate variant so capped tie-breaking stays exact.
            if (s.rate != w.rate && s.rate >= rateCap && w.rate >= rateCap && s.value == w.value) {
                return false
            }
        }
        return true
    }

    fun meetsMinimumOwn(ce: CraftEssenceData, effects: List<BondEffectData>, bond: Int): Boolean {
        if (meetsMinimum(effects, bond)) return true
        if (effects.isEmpty()) return false
        // Admit low-COST (< 12) positive-bond CEs (such as 5-COST +50 Heroic Portrait and
        // 9-COST +2% CEs) so leftover 5..11 COST gaps can still gain bond instead of staying empty.
        if (ce.cost in 1 until 12) {
            val rate = effects.sumOf { it.rate }
            val value = effects.sumOf { it.value }
            if ((value > 0 && rate >= 0) || (rate >= 20 && value >= 0)) return true
        }
        return false
    }

    fun meetsMinimumSupport(effects: List<BondEffectData>, bond: Int, explicitAllow: Boolean): Boolean {
        if (effects.isEmpty()) return false
        if (meetsMinimum(effects, bond)) return true
        if (!explicitAllow) return false
        val rate = effects.sumOf { it.rate }
        val value = effects.sumOf { it.value }
        return (rate > 0 && value >= 0) || (value > 0 && rate >= 0)
    }

    fun meetsMinimum(effects: List<BondEffectData>, bond: Int): Boolean {
        if (effects.isEmpty()) return false
        val rate = effects.sumOf { it.rate }; val value = effects.sumOf { it.value }
        return rate >= kMinFreeCeBondRate && value >= 0 || value > 0 && (bond <= 0 || rate * bond + value * 1000 >= kMinFreeCeBondRate * bond)
    }
}

class CandidateValidationException(val error: ValidationError) : IllegalArgumentException(error.toString())

