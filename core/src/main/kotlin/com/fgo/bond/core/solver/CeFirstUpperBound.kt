package com.fgo.bond.core.solver

internal object CeFirstUpperBound {
    internal class UpperGroup(
        val first: Int,
        val count: Int,
        val profiles: IntArray,
        val selfRates: IntArray,
        val selfValues: IntArray
    )

    internal class UpperBoundPlan(val groups: Array<UpperGroup>)

    fun buildPlan(problem: CeFirstProblem, layout: Set<Int>): UpperBoundPlan {
        val grouped = LinkedHashMap<Pair<Int, List<CeFirstServant>>, Int>()
        val positions = problem.positions
        for (positionIndex in positions.indices) {
            val position = positions[positionIndex]
            if (position.support) continue
            val candidates = if (positionIndex in layout) {
                problem.upperBoundGrandServants[positionIndex]
            } else {
                problem.upperBoundServants[positionIndex]
            }
            if (candidates.isEmpty()) continue
            val first = kotlin.math.floor(problem.baseBond * (1.0 + problem.frontlineRates[position.position] / 1000.0)).toInt()
            val key = first to candidates
            grouped[key] = (grouped[key] ?: 0) + 1
        }
        val groups = Array(grouped.size) { index ->
            val entry = grouped.entries.elementAt(index)
            val (first, candidates) = entry.key
            val size = candidates.size
            val profiles = IntArray(size)
            val selfRates = IntArray(size)
            val selfValues = IntArray(size)
            for (i in 0 until size) {
                val c = candidates[i]
                profiles[i] = c.profile
                selfRates[i] = c.selfRate
                selfValues[i] = c.selfValue
            }
            UpperGroup(first, entry.value, profiles, selfRates, selfValues)
        }
        return UpperBoundPlan(groups)
    }

    fun calculateComplete(
        problem: CeFirstProblem,
        plan: UpperBoundPlan,
        ownRates: IntArray,
        ownValues: IntArray,
        supportChoiceIndexes: IntArray,
        scratchRates: IntArray,
        scratchValues: IntArray
    ): Int {
        System.arraycopy(ownRates, 0, scratchRates, 0, ownRates.size)
        System.arraycopy(ownValues, 0, scratchValues, 0, ownValues.size)
        val supports = problem.supportPositions
        for (i in supports.indices) {
            val choice = problem.positions[supports[i]].supportChoices[supportChoiceIndexes[i]]
            add(scratchRates, choice.rates)
            add(scratchValues, choice.values)
        }
        val rateCap = problem.rateCap
        var total = 0
        val groups = plan.groups
        for (g in groups.indices) {
            val group = groups[g]
            val first = group.first
            val profs = group.profiles
            val sRates = group.selfRates
            val sVals = group.selfValues
            var posBest = 0
            for (i in profs.indices) {
                val prof = profs[i]
                var rate = sRates[i] + scratchRates[prof]
                if (rate > rateCap) rate = rateCap
                val s = kotlin.math.floor(first * (1.0 + rate / 1000.0)).toInt() + sVals[i] + scratchValues[prof]
                if (s > posBest) posBest = s
            }
            total += posBest * group.count
        }
        return total
    }

    fun calculate(
        problem: CeFirstProblem,
        layout: Set<Int>,
        selected1: List<Int>,
        selected3: List<Int>,
        supportChoiceIndexes: IntArray,
        supportCount: Int
    ): Int {
        val profileCount = problem.profiles.size
        val rates = problem.fixedRates.copyOf()
        val values = problem.fixedValues.copyOf()
        val ownCes = problem.ownCes
        val counts = IntArray(ownCes.size)
        var selected1Cost = 0
        for (i in selected1.indices) {
            val idx = selected1[i]
            val ce = ownCes[idx]
            counts[idx]++
            selected1Cost += ce.cost
            add(rates, ce.rates)
            add(values, ce.values)
        }
        for (i in selected3.indices) {
            val idx = selected3[i]
            val ce = ownCes[idx]
            counts[idx]++
            add(rates, ce.rates)
            add(values, ce.values)
        }
        val supports = problem.supportPositions
        for (i in supports.indices) {
            if (i < supportCount) {
                val choice = problem.positions[supports[i]].supportChoices[supportChoiceIndexes[i]]
                add(rates, choice.rates)
                add(values, choice.values)
            } else {
                add(rates, problem.supportMaxRates[i])
                add(values, problem.supportMaxValues[i])
            }
        }
        val future1 = (problem.freeCe1Slots.size - selected1.size).coerceAtLeast(0)
        val future3 = (problem.freeCe3Slots(layout).size - selected3.size).coerceAtLeast(0)
        val remainingCeCost = problem.maxCost - problem.fixedCost - selected1Cost
        if (future1 > 0 || future3 > 0) {
            for (profile in 0 until profileCount) {
                val rateOrder = problem.ownCeRateOrder[profile]
                if (rateOrder.isNotEmpty()) {
                    if (future1 > 0) rates[profile] += bestContribution(ownCes, rateOrder, profile, future1, counts, remainingCeCost, rate = true)
                    if (future3 > 0) rates[profile] += bestContribution(ownCes, rateOrder, profile, future3, counts, -1, rate = true)
                }
                val valueOrder = problem.ownCeValueOrder[profile]
                if (valueOrder.isNotEmpty()) {
                    if (future1 > 0) values[profile] += bestContribution(ownCes, valueOrder, profile, future1, counts, remainingCeCost, rate = false)
                    if (future3 > 0) values[profile] += bestContribution(ownCes, valueOrder, profile, future3, counts, -1, rate = false)
                }
            }
        }
        var total = 0
        val positions = problem.positions
        for (positionIndex in positions.indices) {
            val position = positions[positionIndex]
            if (position.support) continue
            val candidates = if (positionIndex in layout) {
                problem.upperBoundGrandServants[positionIndex]
            } else {
                problem.upperBoundServants[positionIndex]
            }
            var posBest = 0
            for (i in candidates.indices) {
                val s = CeFirstKnapsackDp.score(problem, position, candidates[i], rates, values)
                if (s > posBest) posBest = s
            }
            total += posBest
        }
        return total
    }

    private fun bestContribution(
        ownCes: List<CeFirstCeClass>,
        ordered: IntArray,
        profile: Int,
        slots: Int,
        counts: IntArray,
        costLeft: Int,
        rate: Boolean
    ): Int {
        var remaining = slots
        var result = 0
        for (k in ordered.indices) {
            val index = ordered[k]
            val ce = ownCes[index]
            if (costLeft >= 0 && ce.cost > costLeft) continue
            val value = if (rate) ce.rates[profile] else ce.values[profile]
            val amount = if (ce.repeatable) remaining else {
                val avail = ce.capacity - counts[index]
                if (avail <= 0) 0 else if (avail < remaining) avail else remaining
            }
            if (amount == 0) continue
            result += amount * value
            remaining -= amount
            if (remaining == 0) break
        }
        return result
    }

    private fun add(target: IntArray, source: IntArray) {
        for (i in target.indices) target[i] += source[i]
    }
}
