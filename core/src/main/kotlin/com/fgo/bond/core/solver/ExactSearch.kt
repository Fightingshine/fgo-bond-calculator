package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondCeIdentity
import com.fgo.bond.core.rules.BondEffectExtractor
import com.fgo.bond.core.rules.BondEventInspector
import com.fgo.bond.core.rules.BondReleaseRules
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.LinkedHashMap
import kotlin.math.max

internal data class SearchOutput(
    val best: SolvedTeam?,
    val ties: List<SolvedTeam>,
    val candidates: List<SolvedTeam>,
    val visited: Int,
    val proven: Boolean,
    val allTies: Boolean,
    val cacheHits: Int = 0
)

internal enum class SearchOrder { CE_FIRST, CE_STREAM, GENERAL }

internal data class SearchChoices(
    val choices: List<List<SolvedSlot>>,
    val possible: Long?,
    val materialized: Boolean,
    val order: SearchOrder
)

internal fun slotIdentityIds(slot: SolvedSlot): List<Int> = listOfNotNull(
    slot.equip1?.id,
    if (slot.enableGrand) slot.equip3?.id else null
)

internal fun slotCost(dataset: CompactBondDataset, slot: SolvedSlot): Int =
    if (slot.isSupport || slot.servantId == null) 0 else {
        val servantCost = dataset.servants[slot.servantId]?.let {
            BondNumericKernel.servantCost(it, slot.limitCount ?: 4)
        } ?: 0
        servantCost + (dataset.craftEssences[slot.equip1?.id]?.cost ?: 0)
    }

internal fun estimatedCeRate(dataset: CompactBondDataset, slot: SolvedSlot): Int =
    slotIdentityIds(slot).sumOf { id ->
        val ce = dataset.craftEssences[id] ?: return@sumOf 0
        (ce.normalBondEffects + ce.mlbBondEffects).sumOf { it.rate }
    }

internal fun signature(team: SolvedTeam): String = team.slots.joinToString("|") {
    "${it.position}:${it.servantId}:${it.limitCount}:${it.equip1?.id}:${it.equip1?.limitBreak}:${it.equip3?.id}:${it.equip3?.limitBreak}"
}

internal suspend fun materializeChoices(
    dataset: CompactBondDataset,
    quest: QuestPhaseData,
    option: BondSolverOption,
    prepared: PreparedCandidates,
    order: SearchOrder,
    limit: Long? = null
): SearchChoices {
    if (limit == 0L) return SearchChoices(emptyList(), null, false, order)
    val lists = ArrayList<List<SolvedSlot>>(prepared.positions.size)
    var product = 1L
    var totalOptions = 0L
    for (position in prepared.positions) {
        currentCoroutineContext().ensureActive()
        val list = ArrayList<SolvedSlot>()
        var overflow = false
        CandidatePreparer.forEachOption(dataset, quest, option, prepared, position) { slot ->
            totalOptions++
            if (limit != null && totalOptions > limit) {
                overflow = true
                return@forEachOption false
            }
            list += slot
            true
        }
        if (overflow) return SearchChoices(emptyList(), null, false, order)
        val ordered = when (order) {
            SearchOrder.CE_FIRST -> list.sortedWith(
                compareByDescending<SolvedSlot> { estimatedCeRate(dataset, it) }
                    .thenByDescending { it.enableGrand }
                    .thenBy { it.servantId ?: -1 }
                    .thenBy { it.equip1?.id ?: -1 }
                    .thenBy { it.equip3?.id ?: -1 }
            )
            SearchOrder.CE_STREAM -> list.sortedWith(
                compareBy<SolvedSlot> { it.equip1?.id ?: -1 }
                    .thenBy { it.equip3?.id ?: -1 }
                    .thenBy { it.servantId ?: -1 }
            )
            SearchOrder.GENERAL -> list.sortedWith(
                compareBy<SolvedSlot> { it.servantId ?: -1 }
                    .thenBy { it.equip1?.id ?: -1 }
                    .thenBy { it.equip3?.id ?: -1 }
                    .thenBy { it.limitCount ?: -1 }
            )
        }
        lists += ordered
        product = saturatingProduct(product, ordered.size.toLong())
        if (limit != null && product > limit) return SearchChoices(emptyList(), null, false, order)
    }
    return SearchChoices(lists, product, true, order)
}

internal fun saturatingProduct(left: Long, right: Long): Long = when {
    left == 0L || right == 0L -> 0L
    left > Long.MAX_VALUE / right -> Long.MAX_VALUE
    else -> left * right
}

internal class ExactSearchEngine(
    private val dataset: CompactBondDataset,
    private val quest: QuestPhaseData,
    private val option: BondSolverOption,
    private val prepared: PreparedCandidates,
    private val choices: SearchChoices,
    private val maxNodes: Int?,
    private val onWitness: suspend (SolvedTeam, Boolean) -> Unit,
    private val onProgress: suspend (Int) -> Unit,
    private val useUpperBound: Boolean = true,
    private val cache: LinkedHashMap<String, ScoredTeam>? = null,
    private val allocationCache: LinkedHashMap<Long, Int>? = null
) {
    private val selected = arrayOfNulls<SolvedSlot>(prepared.positions.size)
    private val symmetryKeys = prepared.positions.map { position ->
        val slot = position.input
        listOf(
            slot.servantId, slot.dispServantId, slot.limitCount, slot.equip1, slot.equip2, slot.equip3,
            slot.isSupport, slot.grandSvt, position.fixedServant, position.servants,
            position.freeGrandEligibleIds.sorted(), option.svtBonus.getOrNull(position.position),
            if (option.frontlineBonus && position.position < 3) position.position else -1
        ).joinToString("|")
    }
    private val ownServants = HashSet<Int>()
    private val ownCeIdentities = HashSet<Int>()
    private val supportCeIdentities = HashMap<Int, MutableSet<Int>>()
    private var grandUsed = prepared.fixedGrandCount
    private var visited = 0
    private var exhausted = false
    private var cacheHits = 0
    private var tiesPruned = false
    private var best: SolvedTeam? = null
    private val ties = LinkedHashMap<String, SolvedTeam>()
    private val candidates = LinkedHashMap<String, SolvedTeam>()
    private var lastProgressNanos = System.nanoTime()
    private lateinit var upper: UpperBoundTable

    suspend fun run(): SearchOutput {
        currentCoroutineContext().ensureActive()
        upper = UpperBoundTable.build(dataset, quest, option, prepared, choices)
        if (choices.materialized && choices.choices.any { it.isEmpty() }) return SearchOutput(null, emptyList(), emptyList(), 0, true, true)
        // Explicit node budgets measure the formal search walk. Keep the seed
        // out of that budget so a budget of one still has the documented
        // "best known, not proven" semantics and cannot manufacture a witness
        // before the first counted node.
        if (maxNodes == null) seedIncumbent()
        visit(0, 0, 0)
        if (maxNodes != null && !choices.materialized) exhausted = true
        val orderedCandidates = candidates.values.sortedWith(teamComparator()).take(option.maxCandidateTeams.coerceIn(1, 200))
        val orderedTies = ties.values.sortedWith(compareBy<SolvedTeam> { signature(it) }).take(20)
        return SearchOutput(best, orderedTies, orderedCandidates, visited, !exhausted, !tiesTruncated && !tiesPruned, cacheHits)
    }

    private suspend fun seedIncumbent() {
        val picked = ArrayList<SolvedSlot>(prepared.positions.size)
        val usedServants = HashSet<Int>()
        val usedOwnedIds = HashSet<Int>()
        val usedSupportIds = HashMap<Int, MutableSet<Int>>()
        var cost = 0
        var grands = prepared.fixedGrandCount
        var hasOwn = false
        for ((index, position) in prepared.positions.withIndex()) {
            currentCoroutineContext().ensureActive()
            val pool = ArrayList<SolvedSlot>(512)
            suspend fun consider(slot: SolvedSlot): Boolean {
                if (pool.size < 2048) pool += slot
                return pool.size < 2048
            }
            if (choices.materialized) {
                choices.choices[index].take(2048).forEach { pool += it }
            } else {
                CandidatePreparer.forEachOption(dataset, quest, option, prepared, position, ::consider)
            }
            val ordered = pool.sortedWith(
                compareByDescending<SolvedSlot> { estimatedCeRate(dataset, it) }
                    .thenByDescending { it.enableGrand }
                    .thenBy { it.servantId ?: Int.MAX_VALUE }
                    .thenBy { it.equip1?.id ?: -1 }
                    .thenBy { it.equip3?.id ?: -1 }
            )
            val chosen = ordered.firstOrNull { slot ->
                val slotCeCost = slotCost(dataset, slot)
                if (cost + slotCeCost > prepared.maxCost) return@firstOrNull false
                if (!slot.isSupport && slot.servantId != null && slot.servantId in usedServants) return@firstOrNull false
                if (slot.enableGrand && !slot.isSupport && !slot.fixedServant && grands >= prepared.maxGrand) return@firstOrNull false
                val ids = slotIdentityIds(slot).mapNotNull { id ->
                    dataset.craftEssences[id]?.takeIf(BondCeIdentity::requiresUniqueOwnedIdentity)?.let { BondCeIdentity.of(it.id) }
                }
                val used = if (slot.isSupport) usedSupportIds.getOrPut(slot.position) { HashSet() } else usedOwnedIds
                ids.distinct().size == ids.size && ids.none { it in used }
            } ?: return
            picked += chosen
            cost += slotCost(dataset, chosen)
            if (chosen.servantId != null && !chosen.isSupport) {
                usedServants += chosen.servantId
                hasOwn = true
            }
            if (chosen.enableGrand && !chosen.isSupport && !chosen.fixedServant) grands++
            val ids = slotIdentityIds(chosen).mapNotNull { id ->
                dataset.craftEssences[id]?.takeIf(BondCeIdentity::requiresUniqueOwnedIdentity)?.let { BondCeIdentity.of(it.id) }
            }
            (if (chosen.isSupport) usedSupportIds.getOrPut(chosen.position) { HashSet() } else usedOwnedIds).addAll(ids)
        }
        if (!hasOwn || picked.size != selected.size || cost > prepared.maxCost) return
        picked.forEachIndexed { index, slot -> selected[index] = slot }
        evaluateLeaf()
        selected.indices.forEach { selected[it] = null }
    }

    private suspend fun visit(index: Int, spent: Int, upperSoFar: Int) {
        currentCoroutineContext().ensureActive()
        if (exhausted) return
        if (index == selected.size) {
            evaluateLeaf()
            reportProgress(false)
            return
        }
        val remaining = prepared.maxCost - spent
        if (remaining < 0) return
        if (useUpperBound && best != null) {
            val (suffix, hit) = upper.bound(index, remaining, allocationCache)
            if (hit) cacheHits++
            if (suffix == UpperBoundTable.IMPOSSIBLE || upperSoFar + suffix <= best!!.totalBond) {
                tiesPruned = true
                return
            }
        }
        if (choices.materialized) {
            for (choice in choices.choices[index]) {
                currentCoroutineContext().ensureActive()
                if (!visitChoice(index, spent, remaining, upperSoFar, choice)) return
            }
        } else {
            var continueSearch = true
            CandidatePreparer.forEachOption(dataset, quest, option, prepared, prepared.positions[index]) { choice ->
                if (!continueSearch) false else visitChoice(index, spent, remaining, upperSoFar, choice).also { continueSearch = it }
            }
        }
    }

    private suspend fun visitChoice(index: Int, spent: Int, remaining: Int, upperSoFar: Int, choice: SolvedSlot): Boolean {
        currentCoroutineContext().ensureActive()
        if (maxNodes != null && visited >= maxNodes) {
            exhausted = true
            return false
        }
        visited++
        val cost = slotCost(dataset, choice)
        if (cost > remaining || !accept(choice)) return true
        val previous = (index - 1 downTo 0).firstOrNull { symmetryKeys[it] == symmetryKeys[index] }
        if (previous != null && selected[previous]?.let { slotCanonicalKey(it) > slotCanonicalKey(choice) } == true) {
            release(choice)
            return true
        }
        selected[index] = choice
        visit(index + 1, spent + cost, upperSoFar + upper.localUpper(index, choice))
        selected[index] = null
        release(choice)
        return !exhausted
    }

    private fun accept(slot: SolvedSlot): Boolean {
        if (!slot.isSupport && slot.servantId != null && !ownServants.add(slot.servantId)) return false
        if (slot.enableGrand && !slot.fixedServant && !slot.isSupport && ++grandUsed > prepared.maxGrand) {
            grandUsed--
            if (slot.servantId != null) ownServants.remove(slot.servantId)
            return false
        }
        val ids = slotIdentityIds(slot).mapNotNull { id ->
            dataset.craftEssences[id]?.takeIf { BondCeIdentity.requiresUniqueOwnedIdentity(it) }?.let { BondCeIdentity.of(it.id) }
        }
        val pool = if (slot.isSupport) supportCeIdentities.getOrPut(slot.position) { HashSet() } else ownCeIdentities
        if (ids.any { it in pool } || ids.distinct().size != ids.size) {
            if (slot.enableGrand && !slot.fixedServant && !slot.isSupport) grandUsed--
            if (!slot.isSupport && slot.servantId != null) ownServants.remove(slot.servantId)
            return false
        }
        pool.addAll(ids)
        return true
    }

    private fun release(slot: SolvedSlot) {
        if (slot.enableGrand && !slot.fixedServant && !slot.isSupport) grandUsed--
        if (!slot.isSupport && slot.servantId != null) ownServants.remove(slot.servantId)
        val ids = slotIdentityIds(slot).mapNotNull { id ->
            dataset.craftEssences[id]?.takeIf { BondCeIdentity.requiresUniqueOwnedIdentity(it) }?.let { BondCeIdentity.of(it.id) }
        }
        val pool = if (slot.isSupport) supportCeIdentities[slot.position] else ownCeIdentities
        ids.forEach { pool?.remove(it) }
        if (slot.isSupport && pool?.isEmpty() == true) supportCeIdentities.remove(slot.position)
    }

    private suspend fun evaluateLeaf() {
        val padded = ArrayList<SolvedSlot>(6)
        selected.filterNotNullTo(padded)
        if (padded.none { !it.isSupport && it.servantId != null }) return
        while (padded.size < 6) padded += emptySlot(padded.size)
        val key = signature(SolvedTeam(0, 0, padded, padded))
        val scored = cache?.let { map ->
            map[key]?.also { cacheHits++ } ?: SolverConcreteScorer.score(dataset, quest, option, padded).also { map[key] = it }
        } ?: SolverConcreteScorer.score(dataset, quest, option, padded)
        if (scored.totalCost > prepared.maxCost) return
        val slots = padded.mapIndexed { index, slot -> slot.copy(bond = scored.slotBonds[index], cost = slotCost(dataset, slot)) }
        val team = SolvedTeam(scored.slotBonds.sum(), scored.totalCost, slots, slots)
        val keyTeam = signature(team)
        recordCandidate(keyTeam, team)
        val previous = best
        when {
            previous == null || teamComparator().compare(team, previous) < 0 -> {
                val improved = previous == null || team.totalBond > previous.totalBond
                best = team
                if (improved) {
                    ties.clear()
                    ties[keyTeam] = team
                    onWitness(team, false)
                } else recordTie(keyTeam, team)
            }
            team.totalBond == previous.totalBond -> recordTie(keyTeam, team)
        }
    }

    private var tiesTruncated = false

    private fun recordTie(key: String, team: SolvedTeam) {
        if (key in ties) return
        if (ties.size < 20) ties[key] = team else tiesTruncated = true
    }

    private fun recordCandidate(key: String, team: SolvedTeam) {
        val cap = option.maxCandidateTeams.coerceIn(1, 200)
        if (key in candidates) return
        if (candidates.size < cap) {
            candidates[key] = team
            return
        }
        val worst = candidates.values.maxWithOrNull(teamComparator()) ?: return
        if (teamComparator().compare(team, worst) < 0) {
            candidates.remove(signature(worst))
            candidates[key] = team
        }
    }

    private suspend fun reportProgress(force: Boolean) {
        val now = System.nanoTime()
        if (force || now - lastProgressNanos >= 200_000_000L) {
            lastProgressNanos = now
            onProgress(visited)
        }
    }

    private fun teamComparator(): Comparator<SolvedTeam> = compareByDescending<SolvedTeam> { it.totalBond }
        .thenByDescending { it.totalCost }
        .thenBy { signature(it) }

    private fun emptySlot(position: Int) = emptySearchSlot(position)
}

private fun slotCanonicalKey(slot: SolvedSlot): String = listOf(
    slot.servantId ?: -1,
    slot.limitCount ?: -1,
    slot.enableGrand,
    slot.equip1?.id ?: -1,
    slot.equip1?.limitBreak ?: false,
    slot.equip3?.id ?: -1,
    slot.equip3?.limitBreak ?: false
).joinToString("|")

internal class UpperBoundTable private constructor(
    private val maxBudget: Int,
    private val local: List<Map<SolvedSlot, Int>>,
    private val dp: Array<java.util.NavigableMap<Int, Int>>,
    private val dataset: CompactBondDataset,
    private val quest: QuestPhaseData,
    private val option: BondSolverOption,
    private val prepared: PreparedCandidates,
    private val supportFront: Int,
    private val maxRate: IntArray,
    private val maxValue: IntArray
) {
    companion object {
        const val IMPOSSIBLE: Int = Int.MIN_VALUE / 4

        suspend fun build(
            dataset: CompactBondDataset,
            quest: QuestPhaseData,
            option: BondSolverOption,
            prepared: PreparedCandidates,
            choices: SearchChoices
        ): UpperBoundTable {
            val count = prepared.positions.size
            val maxRate = IntArray(count)
            val maxValue = IntArray(count)
            val maxCost = LongArray(count)

            suspend fun forEachPosition(index: Int, action: suspend (SolvedSlot) -> Boolean) {
                if (choices.materialized) {
                    for (slot in choices.choices[index]) {
                        currentCoroutineContext().ensureActive()
                        if (!action(slot)) return
                    }
                } else {
                    CandidatePreparer.forEachOption(dataset, quest, option, prepared, prepared.positions[index], action)
                }
            }

            for (index in 0 until count) {
                currentCoroutineContext().ensureActive()
                forEachPosition(index) { slot ->
                    maxRate[index] = max(maxRate[index], sourceRateUpper(dataset, quest, option, slot))
                    maxValue[index] = max(maxValue[index], sourceValueUpper(dataset, quest, option, slot))
                    maxCost[index] = max(maxCost[index], slotCost(dataset, slot).toLong())
                    true
                }
            }
            val totalCost = maxCost.sum().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val maxBudget = minOf(prepared.maxCost.coerceAtLeast(0), totalCost)
            val keepLocal = choices.materialized
            val local = ArrayList<Map<SolvedSlot, Int>>(count)
            val byCost = Array(count) { HashMap<Int, Int>() }
            val supportFront = if (option.frontlineBonus) prepared.positions.count { it.input.isSupport && it.position < 3 } * 40 else 0

            for (index in 0 until count) {
                currentCoroutineContext().ensureActive()
                val localScores = HashMap<SolvedSlot, Int>()
                forEachPosition(index) { slot ->
                    val score = optimisticSlotScore(dataset, quest, option, prepared, index, slot, supportFront,
                        maxRate, maxValue)
                    val cost = slotCost(dataset, slot)
                    if (cost <= maxBudget) byCost[index][cost] = max(byCost[index][cost] ?: IMPOSSIBLE, score)
                    if (keepLocal) localScores[slot] = score
                    true
                }
                local += localScores
            }

            val dp: Array<java.util.NavigableMap<Int, Int>> = Array(count + 1) { java.util.TreeMap<Int, Int>() }
            dp[count][0] = 0
            for (index in count - 1 downTo 0) {
                currentCoroutineContext().ensureActive()
                for ((tailCost, tailScore) in dp[index + 1]) {
                    currentCoroutineContext().ensureActive()
                    for ((cost, score) in byCost[index]) {
                        val combinedCost = tailCost.toLong() + cost
                        if (combinedCost <= maxBudget) {
                            val key = combinedCost.toInt()
                            dp[index][key] = max(dp[index][key] ?: IMPOSSIBLE, tailScore + score)
                        }
                    }
                }
                var prefixBest = IMPOSSIBLE
                val dominated = ArrayList<Int>()
                for ((cost, score) in dp[index]) {
                    if (score <= prefixBest) dominated += cost else prefixBest = score
                }
                dominated.forEach(dp[index]::remove)
            }
            return UpperBoundTable(maxBudget, local, dp, dataset, quest, option, prepared, supportFront, maxRate, maxValue)
        }

        private fun optimisticSlotScore(
            dataset: CompactBondDataset,
            quest: QuestPhaseData,
            option: BondSolverOption,
            prepared: PreparedCandidates,
            index: Int,
            slot: SolvedSlot,
            supportFront: Int,
            maxRate: IntArray,
            maxValue: IntArray
        ): Int {
            if (slot.isSupport || slot.servantId == null) return 0
            val servant = dataset.servants[slot.servantId] ?: return 0
            val release = BondReleaseRules.resolve(option.releaseReference, quest)
            val traits = BondReleaseRules.traits(dataset, servant, slot.limitCount ?: 4, quest.logicEventId, release)
            val bonus = option.svtBonus.getOrNull(index) ?: SlotCustomBonus()
            var rate = bonus.addRate + BondEventInspector.campaignBonusesFor(dataset, quest, option, servant.id).sumOf { it.second }
            var value = bonus.addValue
            if (slot.fixedServant && bonus.isBond15) rate += 250
            if (!quest.isCustom && option.enableEvent) {
                BondReleaseRules.resolveBondEventSkills(servant, quest).forEach { passive ->
                    passive.bondEffects.forEach { effect ->
                        if (effect.scope == BondEffectScope.SELF && BondEffectExtractor.wearerMatches(effect, traits) &&
                            BondEffectExtractor.targetMatches(effect, traits)) {
                            rate += effect.rate
                            value += effect.value
                        }
                    }
                }
            }
            listOfNotNull(slot.equip1, if (slot.enableGrand) slot.equip3 else null).forEach { choice ->
                val ce = dataset.craftEssences[choice.id] ?: return@forEach
                BondEffectExtractor.extractAll(ce, choice.limitBreak, quest, false).forEach { effect ->
                    if (BondEffectExtractor.wearerMatches(effect, traits) && BondEffectExtractor.targetMatches(effect, traits)) {
                        rate += effect.rate
                        value += effect.value
                    }
                }
            }
            if (slot.fixedServant && option.svtBonus.getOrNull(index)?.isBondReachLimit == true) return 0
            val extraRate = maxRate.indices.filter { it != index }.sumOf { maxRate[it] }
            val extraValue = maxValue.indices.filter { it != index }.sumOf { maxValue[it] }
            val front = if (option.frontlineBonus && index < 3) 200 + supportFront else supportFront
            return BondNumericKernel.computeSlotBond(
                quest.bond, front, rate + extraRate,
                dataset.maxFriendShipUpRatio, value + extraValue, 1
            )
        }

        private fun sourceRateUpper(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption,
                                    slot: SolvedSlot): Int {
            var result = 0
            listOfNotNull(slot.equip1, if (slot.enableGrand) slot.equip3 else null).forEach { choice ->
                val ce = dataset.craftEssences[choice.id] ?: return@forEach
                result += BondEffectExtractor.extractAll(ce, choice.limitBreak, quest, slot.isSupport)
                    .sumOf { max(0, it.rate) }
            }
            if (!slot.isSupport && slot.servantId != null) {
                val bonus = option.svtBonus.getOrNull(slot.position) ?: SlotCustomBonus()
                result += max(0, bonus.addRate)
                if (slot.fixedServant && bonus.isBond15) result += 250
                if (!quest.isCustom) {
                    result += BondEventInspector.campaignBonusesFor(dataset, quest, option, slot.servantId).sumOf { max(0, it.second) }
                    if (option.enableEvent) {
                        dataset.servants[slot.servantId]?.let { servant ->
                            result += BondReleaseRules.resolveBondEventSkills(servant, quest)
                                .flatMap { it.bondEffects }.sumOf { max(0, it.rate) }
                        }
                    }
                }
            }
            return result
        }

        private fun sourceValueUpper(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption,
                                     slot: SolvedSlot): Int {
            var result = listOfNotNull(slot.equip1, if (slot.enableGrand) slot.equip3 else null).sumOf { choice ->
                val ce = dataset.craftEssences[choice.id] ?: return@sumOf 0
                BondEffectExtractor.extractAll(ce, choice.limitBreak, quest, slot.isSupport).sumOf { max(0, it.value) }
            }
            if (!slot.isSupport && slot.servantId != null) {
                result += max(0, option.svtBonus.getOrNull(slot.position)?.addValue ?: 0)
                if (!quest.isCustom && option.enableEvent) {
                    dataset.servants[slot.servantId]?.let { servant ->
                        result += BondReleaseRules.resolveBondEventSkills(servant, quest)
                            .flatMap { it.bondEffects }.sumOf { max(0, it.value) }
                    }
                }
            }
            return result
        }
    }

    suspend fun localUpper(index: Int, slot: SolvedSlot): Int = local.getOrNull(index)?.get(slot)
        ?: optimisticSlotScore(dataset, quest, option, prepared, index, slot, supportFront, maxRate, maxValue)
    fun bound(index: Int, budget: Int, cache: LinkedHashMap<Long, Int>?): Pair<Int, Boolean> {
        val key = (index.toLong() shl 32) xor (budget.toLong() and 0xffffffffL)
        cache?.get(key)?.let { return it to true }
        val result = dp[index].floorEntry(budget.coerceAtMost(maxBudget))?.value ?: IMPOSSIBLE
        cache?.put(key, result)
        return result to false
    }
}

internal fun emptySearchSlot(position: Int): SolvedSlot = SolvedSlot(
    position, null, null, null, null, false, false, false, 0, 0,
    emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyMap(), false, false
)
