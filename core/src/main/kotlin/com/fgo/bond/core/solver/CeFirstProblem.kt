package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*

internal data class CeReceiverProfile(val traits: List<Int>)

internal data class CeFirstServant(
    val id: Int,
    val limit: Int,
    val cost: Int,
    val profile: Int,
    val selfRate: Int,
    val selfValue: Int,
    val bondLimit: Boolean,
    val grandEligible: Boolean
)

internal data class CeFirstCeClass(
    val index: Int,
    val cost: Int,
    val variants: Map<Int, Boolean>,
    val identityById: Map<Int, Int>,
    val repeatable: Boolean,
    val traitRestricted: Boolean,
    val ownEffects: List<BondEffectData>,
    val rates: IntArray,
    val values: IntArray
) {
    val capacity: Int = if (repeatable) Int.MAX_VALUE else identityById.values.distinct().size
    val sortedIds: List<Int> get() = variants.keys.sorted()
}

internal data class CeFirstSupportChoice(
    val equip1: SolvedCe?,
    val equip3: SolvedCe?,
    val equip1Variants: Map<Int, Boolean>,
    val equip3Variants: Map<Int, Boolean>,
    val rates: IntArray,
    val values: IntArray
)

internal data class CeFirstPosition(
    val position: Int,
    val input: FormationSlotInput,
    val fixedServant: Boolean,
    val freeCe1: Boolean,
    val freeCe3: Boolean,
    val autoGrand: Boolean,
    val variableServant: Boolean,
    val fixedCe1Cost: Int,
    val servants: List<CeFirstServant>,
    val supportChoices: List<CeFirstSupportChoice>,
    val pinnedGrand: Boolean = false
) {
    val support: Boolean get() = input.isSupport
    val mandatory: Boolean get() = !support && (fixedServant || input.equip1 != null || pinnedGrand || autoGrand)
}

internal data class CeFirstProblem(
    val positions: List<CeFirstPosition>,
    val ownCes: List<CeFirstCeClass>,
    val fixedCeIdentities: Set<Int>,
    val profiles: List<CeReceiverProfile>,
    val fixedRates: IntArray,
    val fixedValues: IntArray,
    val baseBond: Int,
    val rateCap: Int,
    val frontlineRates: IntArray,
    val teapotTimes: Int,
    val maxCost: Int,
    val fixedCost: Int,
    val fixedGrandCount: Int,
    val maxGrand: Int,
    val grandLayouts: List<Set<Int>>,
    val estimatedMultisets: Long,
    val ownEstimatedMultisets: Long = estimatedMultisets,
    val supportCombinations: Long = 1L
) {
    val supportPositions: List<Int> = positions.indices.filter { positions[it].support }
    val freeCe1Slots: List<Int> = positions.indices.filter { positions[it].freeCe1 }
    fun freeCe3Slots(layout: Set<Int>): List<Int> =
        layout.sorted() + positions.indices.filter { positions[it].freeCe3 && it !in layout }

    val ownCeRateOrder: Array<IntArray> = Array(profiles.size) { profile ->
        ownCes.indices
            .filter { ownCes[it].rates[profile] > 0 }
            .sortedByDescending { ownCes[it].rates[profile] }
            .toIntArray()
    }
    val ownCeValueOrder: Array<IntArray> = Array(profiles.size) { profile ->
        ownCes.indices
            .filter { ownCes[it].values[profile] > 0 }
            .sortedByDescending { ownCes[it].values[profile] }
            .toIntArray()
    }
    val supportMaxRates: Array<IntArray> = Array(supportPositions.size) { i ->
        val choices = positions[supportPositions[i]].supportChoices
        IntArray(profiles.size) { p -> choices.maxOfOrNull { it.rates[p].coerceAtLeast(0) } ?: 0 }
    }
    val supportMaxValues: Array<IntArray> = Array(supportPositions.size) { i ->
        val choices = positions[supportPositions[i]].supportChoices
        IntArray(profiles.size) { p -> choices.maxOfOrNull { it.values[p].coerceAtLeast(0) } ?: 0 }
    }
    val upperBoundServants: Array<List<CeFirstServant>> = Array(positions.size) { pos ->
        dedupeForUpperBound(positions[pos].servants)
    }
    val upperBoundGrandServants: Array<List<CeFirstServant>> = Array(positions.size) { pos ->
        dedupeForUpperBound(positions[pos].servants.filter { it.grandEligible })
    }

    private fun dedupeForUpperBound(servants: List<CeFirstServant>): List<CeFirstServant> {
        val active = servants.filterNot { it.bondLimit }
        if (active.isEmpty()) return emptyList()
        val result = ArrayList<CeFirstServant>()
        for ((_, group) in active.groupBy { it.profile }) {
            // Keep exact 3D Pareto frontier over (selfRate DESC, selfValue DESC, cost ASC)
            // so cost-aware upper bounds remain 100% admissible.
            val sorted = group.sortedWith(
                compareBy<CeFirstServant> { it.cost }
                    .thenByDescending { it.selfRate }
                    .thenByDescending { it.selfValue }
            )
            val kept = ArrayList<CeFirstServant>()
            for (s in sorted) {
                val dominated = kept.any { prev ->
                    prev.selfRate >= s.selfRate && prev.selfValue >= s.selfValue
                }
                if (!dominated) kept += s
            }
            result += kept
        }
        return result
    }
}

internal data class CeFirstSelection(
    val equip1Classes: List<Int>,
    val equip3Classes: List<Int>,
    val matchedIds: List<Int>,
    val supportChoiceIndexes: List<Int>,
    val layout: Set<Int>,
    val ceCost: Int
) {
    fun normalizedKey(): String = buildString {
        append(layout.sorted().joinToString(",")).append('|')
        append(equip1Classes.joinToString(",")).append('/').append(equip3Classes.joinToString(","))
        append('|').append(supportChoiceIndexes.joinToString(","))
        append('|').append(matchedIds.joinToString(","))
    }
}

internal data class CeFirstAllocation(
    val slots: List<SolvedSlot>,
    val totalBond: Int,
    val totalCost: Int
)
