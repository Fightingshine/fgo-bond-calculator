package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.*

internal data class SlotEffects(
    val equipRate: Int = 0,
    val equipValue: Int = 0,
    val eventRate: Int = 0,
    val eventValue: Int = 0
)

object ManualBondCalculatorImpl {
    fun calculate(dataset: CompactBondDataset, quest: QuestPhaseData?, formation: FormationSetup,
                  option: BondSolverOption): ManualFormationSummary {
        val slots = formation.slots.take(option.maxServants.coerceIn(1, 6))
        val actual = slots + List(6 - slots.size) { FormationSlotInput() }
        val traits = actual.map { slot ->
            if (slot.isSupport || slot.servantId == null) emptyList()
            else dataset.servants[slot.servantId]?.let { servant ->
                BondReleaseRules.traits(dataset, servant, slot.limitCount, quest?.logicEventId ?: 0,
                    BondReleaseRules.resolve(option.releaseReference, quest))
            }.orEmpty()
        }
        val rates = IntArray(6)
        val values = IntArray(6)
        val bond15Rates = IntArray(6)
        val equipmentRate = IntArray(6)
        val equipmentValue = IntArray(6)
        val eventRate = IntArray(6)
        val eventValue = IntArray(6)
        val supportFront = if (option.frontlineBonus) actual.take(3).count { it.isSupport } * 40 else 0
        actual.forEachIndexed { position, slot ->
            val servant = slot.servantId?.let(dataset.servants::get)
            val wearerTraits = traits[position]
            if (servant != null && !slot.isSupport && option.enableEvent && quest?.isCustom != true && quest != null) {
                val records = BondReleaseRules.resolveBondEventSkills(servant, quest)
                records.forEach { record ->
                    record.bondEffects.forEach { effect ->
                        if (!BondEffectExtractor.wearerMatches(effect, wearerTraits)) return@forEach
                        for (target in actual.indices) {
                            if (effect.scope == BondEffectScope.SELF && target != position) continue
                            if (!BondEffectExtractor.targetMatches(effect, traits[target])) continue
                            eventRate[target] += effect.rate
                            eventValue[target] += effect.value
                        }
                    }
                }
            }
            if (servant != null && !slot.isSupport && quest?.isCustom != true && quest != null) {
                BondEventInspector.campaignBonusesFor(dataset, quest, option, servant.id).forEach { (_, bonus) ->
                    eventRate[position] += bonus
                }
            }
            if (servant != null && !slot.isSupport) {
                val custom = option.svtBonus.getOrElse(position) { SlotCustomBonus() }
                rates[position] += custom.addRate
                values[position] += custom.addValue
                if (custom.isBond15) repeat(6) { index -> bond15Rates[index] += 250 }
            }
            val equipments = buildList {
                slot.equip1?.let { add(it) }
                if (quest?.isUseGrandBoard == true && slot.grandSvt) slot.equip3?.let { add(it) }
            }
            equipments.forEach { solved ->
                val ce = dataset.craftEssences[solved.id] ?: return@forEach
                if (quest == null) return@forEach
                val effects = BondEffectExtractor.extractAll(ce, solved.limitBreak, quest, slot.isSupport)
                effects.forEach { effect ->
                    if (!BondEffectExtractor.wearerMatches(effect, wearerTraits)) return@forEach
                    for (target in actual.indices) {
                        if (!BondEffectExtractor.targetMatches(effect, traits[target])) continue
                        if (effect.scope == BondEffectScope.SELF && target != position) continue
                        equipmentRate[target] += effect.rate
                        equipmentValue[target] += effect.value
                    }
                }
            }
            if (option.frontlineBonus && position < 3) {
                if (!slot.isSupport && servant != null) rates[position] += 200
                if (slot.isSupport) repeat(6) { index -> rates[index] += 40 }
            }
        }
        val results = actual.mapIndexed { position, slot ->
            val servant = slot.servantId?.let(dataset.servants::get)
            val custom = option.svtBonus.getOrElse(position) { SlotCustomBonus() }
            val front = if (option.frontlineBonus && position < 3 && !slot.isSupport && servant != null) 200 else 0
            val totalRate = equipmentRate[position] + eventRate[position] + custom.addRate + bond15Rates[position]
            val totalValue = equipmentValue[position] + eventValue[position] + custom.addValue
            val bond = if (slot.isSupport || servant == null || custom.isBondReachLimit) 0
            else BondNumericKernel.computeSlotBond(quest?.bond ?: 0, front + supportFront, totalRate,
                dataset.maxFriendShipUpRatio, totalValue, option.teapotTimes.coerceIn(1, 3))
            SlotBondResult(position, quest?.bond ?: 0, equipmentRate[position], equipmentValue[position],
                eventRate[position], eventValue[position], custom.addRate + bond15Rates[position], custom.addValue, front + supportFront,
                totalRate.coerceAtMost(dataset.maxFriendShipUpRatio), totalValue,
                option.teapotTimes.coerceIn(1, 3), bond, slot.isSupport, custom.isBondReachLimit)
        }
        return ManualFormationSummary(results, results.sumOf { it.totalBond }, BondNumericKernel.formationCost(dataset, actual))
    }
}
