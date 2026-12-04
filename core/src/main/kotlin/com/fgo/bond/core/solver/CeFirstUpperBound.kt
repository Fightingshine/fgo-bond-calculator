package com.fgo.bond.core.solver

internal object CeFirstUpperBound {
    fun calculate(
        problem: CeFirstProblem,
        layout: Set<Int>,
        selected1: List<Int>,
        selected3: List<Int>,
        supportChoiceIndexes: IntArray,
        supportCount: Int
    ): Int {
        val rates = problem.fixedRates.copyOf()
        val values = problem.fixedValues.copyOf()
        for (index in selected1 + selected3) {
            val ce = problem.ownCes[index]
            add(rates, ce.rates); add(values, ce.values)
        }
        val supports = problem.supportPositions
        for (i in supports.indices) {
            if (i < supportCount) {
                val choice = problem.positions[supports[i]].supportChoices[supportChoiceIndexes[i]]
                add(rates, choice.rates); add(values, choice.values)
            } else {
                val choices = problem.positions[supports[i]].supportChoices
                for (profile in rates.indices) {
                    rates[profile] += choices.maxOfOrNull { it.rates[profile].coerceAtLeast(0) } ?: 0
                    values[profile] += choices.maxOfOrNull { it.values[profile].coerceAtLeast(0) } ?: 0
                }
            }
        }
        val counts = IntArray(problem.ownCes.size)
        (selected1 + selected3).forEach { counts[it]++ }
        val future1 = (problem.freeCe1Slots.size - selected1.size).coerceAtLeast(0)
        val future3 = (problem.freeCe3Slots(layout).size - selected3.size).coerceAtLeast(0)
        val remainingCeCost = problem.maxCost - problem.fixedCost - selected1.sumOf { problem.ownCes[it].cost }
        for (profile in rates.indices) {
            rates[profile] += bestContribution(problem, profile, future1, counts, remainingCeCost, rate = true)
            values[profile] += bestContribution(problem, profile, future1, counts, remainingCeCost, rate = false)
            rates[profile] += bestContribution(problem, profile, future3, counts, null, rate = true)
            values[profile] += bestContribution(problem, profile, future3, counts, null, rate = false)
        }
        var total = 0
        for ((positionIndex, position) in problem.positions.withIndex()) {
            if (position.support) continue
            val candidates = position.servants.asSequence()
                .filter { positionIndex !in layout || it.grandEligible }
                .map { CeFirstKnapsackDp.score(problem, position, it, rates, values) }
            total += maxOf(0, candidates.maxOrNull() ?: 0)
        }
        return total
    }

    private fun bestContribution(
        problem: CeFirstProblem,
        profile: Int,
        slots: Int,
        counts: IntArray,
        costLeft: Int?,
        rate: Boolean
    ): Int {
        if (slots <= 0) return 0
        var remaining = slots
        var result = 0
        val ordered = problem.ownCes.indices.sortedByDescending { index ->
            (if (rate) problem.ownCes[index].rates[profile] else problem.ownCes[index].values[profile]).coerceAtLeast(0)
        }
        for (index in ordered) {
            if (remaining == 0) break
            val ce = problem.ownCes[index]
            if (costLeft != null && ce.cost > costLeft) continue
            val value = (if (rate) ce.rates[profile] else ce.values[profile]).coerceAtLeast(0)
            val amount = (if (ce.repeatable) remaining else (ce.capacity - counts[index]).coerceAtLeast(0)).coerceAtMost(remaining)
            if (amount == 0 || value == 0) continue
            result += amount * value
            remaining -= amount
        }
        return result
    }

    private fun add(target: IntArray, source: IntArray) = target.indices.forEach { target[it] += source[it] }
}
