package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal object CeFirstKnapsackDp {
    private data class Cell(val score: Int, val previous: Cell?, val choice: Choice?)
    private data class Choice(val position: Int, val servant: CeFirstServant, val score: Int, val cost: Int)

    suspend fun allocate(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        option: BondSolverOption,
        prepared: PreparedCandidates,
        problem: CeFirstProblem,
        selection: CeFirstSelection
    ): CeFirstAllocation? {
        val ctx = currentCoroutineContext()
        ctx.ensureActive()
        val rates = problem.fixedRates.copyOf()
        val values = problem.fixedValues.copyOf()
        for (i in selection.equip1Classes + selection.equip3Classes) {
            val ce = problem.ownCes[i]
            add(rates, ce.rates); add(values, ce.values)
        }
        for ((offset, position) in problem.supportPositions.withIndex()) {
            val choice = problem.positions[position].supportChoices[selection.supportChoiceIndexes[offset]]
            add(rates, choice.rates); add(values, choice.values)
        }

        val assigned = arrayOfNulls<CeFirstServant>(problem.positions.size)
        var fixedScore = 0
        val fixedCost = problem.fixedCost
        val freePositions = mutableListOf<Int>()
        for ((index, position) in problem.positions.withIndex()) {
            if (index and 63 == 0) ctx.ensureActive()
            if (position.support) continue
            if (position.variableServant) freePositions += index
            else {
                val servant = position.servants.singleOrNull() ?: return null
                assigned[index] = servant
                fixedScore += score(problem, position, servant, rates, values)
            }
        }
        val budget = problem.maxCost - selection.ceCost - fixedCost
        if (budget < 0) return null
        if (problem.fixedGrandCount + selection.layout.size > problem.maxGrand) return null
        if (freePositions.isEmpty()) return materialize(
            dataset, quest, option, prepared, problem, selection, rates, values, assigned.toList(), fixedCost + selection.ceCost, fixedScore
        )

        val maxBudget = budget.coerceAtMost(freePositions.sumOf { p ->
            val position = problem.positions[p]
            val ceCost = if (position.input.equip1 != null && !position.fixedServant) position.fixedCe1Cost else 0
            (position.servants.maxOfOrNull { it.cost } ?: 0) + ceCost
        })
        val width = maxBudget + 1
        if (freePositions.size > 6) return null
        val masks = 1 shl freePositions.size
        val table = Array(masks) { arrayOfNulls<Cell>(width) }
        table[0][0] = Cell(0, null, null)
        val byId = linkedMapOf<Int, MutableList<Choice>>()
        for ((bit, positionIndex) in freePositions.withIndex()) {
            val position = problem.positions[positionIndex]
            val choices = position.servants.asSequence()
                .filter { candidate -> positionIndex !in selection.layout || candidate.grandEligible }
                .groupBy { it.id to (it.cost + if (position.input.equip1 != null && !position.fixedServant) position.fixedCe1Cost else 0) }
                .values.map { variants -> variants.maxWith(compareBy<CeFirstServant>({ score(problem, position, it, rates, values) }, { -it.limit })) }
                .map { candidate ->
                    val ceCost = if (position.input.equip1 != null && !position.fixedServant) position.fixedCe1Cost else 0
                    Choice(bit, candidate, score(problem, position, candidate, rates, values), candidate.cost + ceCost)
                }
                .groupBy { it.cost }.values.flatMap { byCost ->
                    byCost.sortedWith(compareByDescending<Choice> { it.score }.thenBy { it.servant.id })
                        .take(freePositions.size)
                }
            for (choice in choices) byId.getOrPut(choice.servant.id) { mutableListOf() }.add(choice)
        }

        var ticks = 0
        for (choices in byId.values) {
            ctx.ensureActive()
            // Reverse mask sweep guarantees each servant id is used at most once without copying table.
            for (mask in masks - 1 downTo 0) {
                val row = table[mask]
                for (cost in 0..maxBudget) {
                    val cell = row[cost] ?: continue
                    for (choiceIndex in choices.indices) {
                        val choice = choices[choiceIndex]
                        if (++ticks and 255 == 0) ctx.ensureActive()
                        val bit = 1 shl choice.position
                        if (mask and bit != 0) continue
                        val nextCost = cost + choice.cost
                        if (nextCost > maxBudget) continue
                        val nextMask = mask or bit
                        val nextScore = cell.score + choice.score
                        val old = table[nextMask][nextCost]
                        if (old == null || nextScore > old.score ||
                            (nextScore == old.score && old.choice != null && choice.position > old.choice.position)
                        ) {
                            table[nextMask][nextCost] = Cell(nextScore, cell, choice)
                        }
                    }
                }
            }
        }

        val mandatoryMask = freePositions.indices.fold(0) { mask, bit ->
            val position = problem.positions[freePositions[bit]]
            if (position.mandatory || freePositions[bit] in selection.layout) mask or (1 shl bit) else mask
        }
        var bestMask = -1
        var bestCost = -1
        var bestScore = Int.MIN_VALUE
        val requiresOwnServant = problem.positions.none { !it.support && it.fixedServant }
        for (mask in 0 until masks) {
            if (mask and mandatoryMask != mandatoryMask) continue
            if (requiresOwnServant && mask == 0) continue
            val fixedCe1Slots = problem.freeCe1Slots.count { p -> !problem.positions[p].variableServant }
            val equippedCe1Slots = fixedCe1Slots + freePositions.indices.count { bit ->
                val position = freePositions[bit]
                position in problem.freeCe1Slots && mask and (1 shl bit) != 0
            }
            if (equippedCe1Slots < selection.equip1Classes.size) continue
            for (cost in 0..maxBudget) {
                val cell = table[mask][cost] ?: continue
                if (cell.score > bestScore || cell.score == bestScore && (bestCost < 0 || cost < bestCost)) {
                    bestMask = mask; bestCost = cost; bestScore = cell.score
                }
            }
        }
        if (bestMask < 0) return null
        var cell = table[bestMask][bestCost]
        while (cell?.choice != null) {
            ctx.ensureActive()
            val choice = cell.choice
            assigned[freePositions[choice.position]] = choice.servant
            cell = cell.previous
        }
        return materialize(
            dataset, quest, option, prepared, problem, selection, rates, values,
            assigned.toList(), fixedCost + selection.ceCost + bestCost, fixedScore + bestScore
        )
    }

    private suspend fun materialize(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        option: BondSolverOption,
        prepared: PreparedCandidates,
        problem: CeFirstProblem,
        selection: CeFirstSelection,
        rates: IntArray,
        values: IntArray,
        allocation: List<CeFirstServant?>,
        totalCost: Int,
        totalBond: Int
    ): CeFirstAllocation? {
        val ctx = currentCoroutineContext()
        val slots = MutableList(6) { emptySearchSlot(it) }
        val ce1Slots = problem.freeCe1Slots
        val ce3Slots = problem.freeCe3Slots(selection.layout)
        var firstIndex = 0
        for (position in ce1Slots) {
            val servant = allocation[position]
            if (servant == null && !problem.positions[position].mandatory) continue
            if (firstIndex >= selection.equip1Classes.size) break
            val ceIndex = selection.equip1Classes[firstIndex]
            val id = selection.matchedIds[firstIndex]
            val ce = problem.ownCes[ceIndex]
            val solved = SolvedCe(id, ce.variants[id] ?: return null)
            slots[position] = slots[position].copy(equip1 = solved, equip1Candidates = ce.sortedIds,
                equip1Variants = ce.variants)
            firstIndex++
        }
        if (firstIndex != selection.equip1Classes.size) return null
        val offset = selection.equip1Classes.size
        for (i in selection.equip3Classes.indices) {
            val ceIndex = selection.equip3Classes[i]
            val id = selection.matchedIds[offset + i]
            val ce = problem.ownCes[ceIndex]
            val position = ce3Slots.getOrNull(i) ?: return null
            val limitBreak = ce.variants[id] ?: return null
            slots[position] = slots[position].copy(equip3 = SolvedCe(id, limitBreak),
                equip3Candidates = ce.sortedIds, equip3Variants = ce.variants, enableGrand = position in selection.layout)
        }
        for ((i, position) in problem.supportPositions.withIndex()) {
            val choice = problem.positions[position].supportChoices[selection.supportChoiceIndexes[i]]
            slots[position] = slots[position].copy(equip1 = choice.equip1, equip3 = choice.equip3,
                isSupport = true, enableGrand = quest.isUseGrandBoard && problem.positions[position].input.grandSvt,
                equip1Candidates = choice.equip1Variants.keys.toList(), equip3Candidates = choice.equip3Variants.keys.toList(),
                equip1Variants = choice.equip1Variants, equip3Variants = choice.equip3Variants)
        }
        for ((index, position) in problem.positions.withIndex()) {
            ctx.ensureActive()
            val input = position.input
            var slot = slots[index].copy(position = index, isSupport = input.isSupport,
                fixedServant = position.fixedServant, fixedEquip1 = input.equip1 != null,
                fixedEquip3 = quest.isUseGrandBoard && input.grandSvt && input.equip3 != null,
                enableGrand = quest.isUseGrandBoard && (input.grandSvt || index in selection.layout))
            val servant = allocation[index]
            if (servant != null) {
                val candidates = position.servants.filter {
                    it.cost == servant.cost && it.profile == servant.profile &&
                        it.selfRate == servant.selfRate && it.selfValue == servant.selfValue
                }
                val variants = candidates.groupBy { it.id }.mapValues { (_, group) -> group.map { it.limit }.minOrNull() ?: servant.limit }
                slot = slot.copy(servantId = servant.id, limitCount = servant.limit,
                    servantCandidates = candidates.map { it.id }.distinct().sorted(), servantVariants = variants)
            }
            if (input.equip1 != null) slot = slot.copy(equip1 = input.equip1)
            if (quest.isUseGrandBoard && input.grandSvt && input.equip3 != null) slot = slot.copy(equip3 = input.equip3)
            val ceCandidates = (prepared.ownedCePool + prepared.supportCePool).map { it.ce.id }.distinct().sorted()
            slots[index] = slot.copy(equip1Candidates = slot.equip1Candidates.ifEmpty { ceCandidates },
                equip3Candidates = slot.equip3Candidates.ifEmpty { ceCandidates })
        }
        val padded = slots
        if (padded.none { !it.isSupport && it.servantId != null }) return null
        val scored = SolverConcreteScorer.score(dataset, quest, option, padded)
        if (scored.totalCost > prepared.maxCost || scored.totalCost != totalCost) return null
        val concrete = padded.mapIndexed { index, slot -> slot.copy(bond = scored.slotBonds[index], cost = slotCost(dataset, slot)) }
        val actualTotal = concrete.sumOf { it.bond }
        if (actualTotal != totalBond) return null
        return CeFirstAllocation(concrete, actualTotal, scored.totalCost)
    }

    internal fun score(problem: CeFirstProblem, position: CeFirstPosition, servant: CeFirstServant, rates: IntArray, values: IntArray): Int {
        if (servant.bondLimit) return 0
        val rate = (servant.selfRate + rates[servant.profile]).coerceAtMost(problem.rateCap)
        val first = kotlin.math.floor(problem.baseBond * (1.0 + problem.frontlineRates[position.position] / 1000.0)).toInt()
        return kotlin.math.floor(first * (1.0 + rate / 1000.0)).toInt() + servant.selfValue + values[servant.profile]
    }

    private fun add(target: IntArray, source: IntArray) = target.indices.forEach { target[it] += source[it] }
}
