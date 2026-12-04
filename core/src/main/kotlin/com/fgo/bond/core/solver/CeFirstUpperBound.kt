package com.fgo.bond.core.solver

internal object CeFirstUpperBound {
    internal class UpperGroup(
        val first: Int,
        val count: Int,
        val costSensitive: Boolean,
        val minCost: Int,
        val profiles: IntArray,
        val selfRates: IntArray,
        val selfValues: IntArray,
        val costs: IntArray
    )

    internal class UpperBoundPlan(
        val infeasible: Boolean,
        val mandatoryGroups: Array<UpperGroup>,
        val optionalGroups: Array<UpperGroup>,
        val minMandatoryCost: Int,
        val optionalSlotCount: Int,
        val minCostForOptionalCount: IntArray,
        val nonOptionalFreeCe1Count: Int,
        val hasMandatoryOwn: Boolean
    )

    fun buildPlan(problem: CeFirstProblem, layout: Set<Int>): UpperBoundPlan {
        data class GroupKey(
            val first: Int,
            val costSensitive: Boolean,
            val minCost: Int,
            val fixedCe1Add: Int,
            val candidates: List<CeFirstServant>
        )

        val mandatoryGrouped = LinkedHashMap<GroupKey, Int>()
        val optionalGrouped = LinkedHashMap<GroupKey, Int>()
        val optionalServantMinCost = HashMap<Int, Int>()
        var infeasible = false
        var minMandatoryCost = 0
        var optionalSlotCount = 0
        var nonOptionalFreeCe1Count = 0
        var hasMandatoryOwn = false

        val positions = problem.positions
        for (positionIndex in positions.indices) {
            val position = positions[positionIndex]
            if (position.support) continue
            val isGrandSlot = positionIndex in layout
            val rawCandidates = if (isGrandSlot) {
                position.servants.filter { it.grandEligible }
            } else {
                position.servants
            }
            val ubCandidates = if (isGrandSlot) {
                problem.upperBoundGrandServants[positionIndex]
            } else {
                problem.upperBoundServants[positionIndex]
            }
            val fixedCe1Add = if (position.input.equip1 != null && !position.fixedServant) position.fixedCe1Cost else 0
            val first = kotlin.math.floor(problem.baseBond * (1.0 + problem.frontlineRates[position.position] / 1000.0)).toInt()
            val isNonVariable = !position.variableServant
            val isMandatory = isNonVariable || position.mandatory || isGrandSlot

            if (isMandatory) {
                hasMandatoryOwn = true
                if (position.freeCe1) nonOptionalFreeCe1Count++
                if (rawCandidates.isEmpty()) {
                    infeasible = true
                    continue
                }
                val minCost = if (isNonVariable) 0 else rawCandidates.minOf { it.cost + fixedCe1Add }
                minMandatoryCost += minCost
                if (ubCandidates.isNotEmpty()) {
                    val key = GroupKey(first, costSensitive = !isNonVariable, minCost = minCost, fixedCe1Add = fixedCe1Add, candidates = ubCandidates)
                    mandatoryGrouped[key] = (mandatoryGrouped[key] ?: 0) + 1
                }
            } else {
                optionalSlotCount++
                for (c in rawCandidates) {
                    val effCost = c.cost + fixedCe1Add
                    val prev = optionalServantMinCost[c.id]
                    if (prev == null || effCost < prev) optionalServantMinCost[c.id] = effCost
                }
                if (ubCandidates.isNotEmpty()) {
                    val key = GroupKey(first, costSensitive = true, minCost = 0, fixedCe1Add = fixedCe1Add, candidates = ubCandidates)
                    optionalGrouped[key] = (optionalGrouped[key] ?: 0) + 1
                }
            }
        }

        val sortedOptionalCosts = optionalServantMinCost.values.sorted()
        val minCostForOptionalCount = IntArray(optionalSlotCount + 1)
        var runningCost = 0
        for (k in 1..optionalSlotCount) {
            if (k <= sortedOptionalCosts.size) {
                runningCost += sortedOptionalCosts[k - 1]
                minCostForOptionalCount[k] = runningCost
            } else {
                minCostForOptionalCount[k] = Int.MAX_VALUE / 4
            }
        }

        fun toGroups(map: LinkedHashMap<GroupKey, Int>): Array<UpperGroup> {
            val out = ArrayList<UpperGroup>(map.size)
            for ((key, count) in map) {
                val candidates = key.candidates
                val size = candidates.size
                val profiles = IntArray(size)
                val selfRates = IntArray(size)
                val selfValues = IntArray(size)
                val costs = IntArray(size)
                for (i in 0 until size) {
                    val c = candidates[i]
                    profiles[i] = c.profile
                    selfRates[i] = c.selfRate
                    selfValues[i] = c.selfValue
                    costs[i] = c.cost + key.fixedCe1Add
                }
                out += UpperGroup(key.first, count, key.costSensitive, key.minCost, profiles, selfRates, selfValues, costs)
            }
            return out.toTypedArray()
        }

        return UpperBoundPlan(
            infeasible = infeasible,
            mandatoryGroups = toGroups(mandatoryGrouped),
            optionalGroups = toGroups(optionalGrouped),
            minMandatoryCost = minMandatoryCost,
            optionalSlotCount = optionalSlotCount,
            minCostForOptionalCount = minCostForOptionalCount,
            nonOptionalFreeCe1Count = nonOptionalFreeCe1Count,
            hasMandatoryOwn = hasMandatoryOwn
        )
    }

    fun calculateComplete(
        problem: CeFirstProblem,
        plan: UpperBoundPlan,
        ownRates: IntArray,
        ownValues: IntArray,
        supportChoiceIndexes: IntArray,
        ceCost: Int,
        equip1Count: Int,
        scratchRates: IntArray,
        scratchValues: IntArray,
        scratchOptScores: IntArray
    ): Int {
        if (plan.infeasible) return 0
        val remainingBudget = problem.maxCost - problem.fixedCost - ceCost
        if (remainingBudget < plan.minMandatoryCost) return 0
        val optionalBudget = remainingBudget - plan.minMandatoryCost
        var maxOpt = 0
        val costTable = plan.minCostForOptionalCount
        while (maxOpt + 1 < costTable.size && costTable[maxOpt + 1] <= optionalBudget) {
            maxOpt++
        }
        val neededOptional = (equip1Count - plan.nonOptionalFreeCe1Count).coerceAtLeast(0)
        if (maxOpt < neededOptional) return 0
        if (!plan.hasMandatoryOwn && maxOpt == 0) return 0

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

        val mandatory = plan.mandatoryGroups
        for (g in mandatory.indices) {
            val group = mandatory[g]
            val maxAllowed = if (group.costSensitive) optionalBudget + group.minCost else Int.MAX_VALUE
            total += evalGroup(group, maxAllowed, rateCap, scratchRates, scratchValues) * group.count
        }

        if (maxOpt > 0 && plan.optionalGroups.isNotEmpty()) {
            val optional = plan.optionalGroups
            if (maxOpt >= plan.optionalSlotCount) {
                for (g in optional.indices) {
                    val group = optional[g]
                    total += evalGroup(group, optionalBudget, rateCap, scratchRates, scratchValues) * group.count
                }
            } else {
                var filled = 0
                for (g in optional.indices) {
                    val group = optional[g]
                    val score = evalGroup(group, optionalBudget, rateCap, scratchRates, scratchValues)
                    repeat(group.count) {
                        scratchOptScores[filled++] = score
                    }
                }
                // Insertion sort descending on <= 6 optional slots (zero allocation).
                for (i in 1 until filled) {
                    val key = scratchOptScores[i]
                    var j = i - 1
                    while (j >= 0 && scratchOptScores[j] < key) {
                        scratchOptScores[j + 1] = scratchOptScores[j]
                        j--
                    }
                    scratchOptScores[j + 1] = key
                }
                val take = if (maxOpt < filled) maxOpt else filled
                for (i in 0 until take) {
                    total += scratchOptScores[i]
                }
            }
        }
        return total
    }

    private fun evalGroup(
        group: UpperGroup,
        maxAllowedCost: Int,
        rateCap: Int,
        rates: IntArray,
        values: IntArray
    ): Int {
        val first = group.first
        val profs = group.profiles
        val sRates = group.selfRates
        val sVals = group.selfValues
        val costs = group.costs
        val checkCost = group.costSensitive
        var posBest = 0
        for (i in profs.indices) {
            if (checkCost && costs[i] > maxAllowedCost) continue
            val prof = profs[i]
            var rate = sRates[i] + rates[prof]
            if (rate > rateCap) rate = rateCap
            val s = kotlin.math.floor(first * (1.0 + rate / 1000.0)).toInt() + sVals[i] + values[prof]
            if (s > posBest) posBest = s
        }
        return posBest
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
