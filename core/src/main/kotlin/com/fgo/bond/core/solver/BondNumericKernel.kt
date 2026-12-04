package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondReleaseRules

object BondNumericKernel {
    fun computeSlotBond(baseBond: Int, frontlineRate: Int, totalRate: Int,
                        maxFriendShipUpRatio: Int, totalValue: Int, teapotTimes: Int): Int {
        val first = kotlin.math.floor(baseBond * (1.0 + frontlineRate / 1000.0)).toInt()
        val cappedRate = totalRate.coerceAtMost(maxFriendShipUpRatio)
        val second = kotlin.math.floor(first * (1.0 + cappedRate / 1000.0)).toInt()
        return (second + totalValue) * teapotTimes
    }

    fun servantCost(servant: ServantData, limit: Int): Int = BondReleaseRules.getAscendedOverwriteCost(servant, limit)

    fun formationCost(dataset: CompactBondDataset, slots: List<FormationSlotInput>): Int =
        slots.sumOf { slot ->
            if (slot.isSupport || slot.servantId == null) 0 else {
                val servant = dataset.servants[slot.servantId] ?: return@sumOf 0
                servantCost(servant, slot.limitCount) + (slot.equip1?.let { dataset.craftEssences[it.id]?.cost ?: 0 } ?: 0)
            }
        }
}
