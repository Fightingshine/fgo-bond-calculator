package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class ScoredTeam(
    val slotBonds: List<Int>,
    val totalCost: Int,
    val slotRates: List<Int> = emptyList(),
    val slotValues: List<Int> = emptyList()
)
internal data class RecipientEffects(
    val ceBonuses: List<RecipientCeBonus>,
    val eventBonuses: List<EventSkillBonus>,
    val campaigns: List<Pair<Int, Int>>,
    val bond15Sources: List<Int>,
    val frontlineRate: Int,
    val supportFrontlineRate: Int,
    val customRate: Int,
    val customValue: Int,
    val uncappedRate: Int,
    val cappedRate: Int,
    val totalValue: Int,
    val atBondLimit: Boolean
)

internal object SolverConcreteScorer {
    fun score(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption, slots: List<SolvedSlot>): ScoredTeam {
        val size = slots.size
        val traits = slots.map { slot ->
            if (slot.isSupport || slot.servantId == null) emptyList()
            else dataset.servants[slot.servantId]?.let { servant ->
                BondReleaseRules.traits(dataset, servant, slot.limitCount ?: 4, quest.logicEventId,
                    BondReleaseRules.resolve(option.releaseReference, quest))
            }.orEmpty()
        }
        val rates = IntArray(size)
        val values = IntArray(size)
        var totalCost = 0
        val bond15Sources = slots.filter { slot ->
            !slot.isSupport && slot.servantId != null && slot.fixedServant &&
                option.svtBonus.getOrNull(slot.position)?.isBond15 == true
        }.map { it.position }
        val supportFront = if (option.frontlineBonus) slots.count { it.isSupport && it.position < 3 } * 40 else 0

        slots.forEachIndexed { index, slot ->
            val servant = slot.servantId?.let(dataset.servants::get)
            val wearerTraits = traits[index]
            if (!slot.isSupport && servant != null) {
                totalCost += BondNumericKernel.servantCost(servant, slot.limitCount ?: 4)
                slot.equip1?.let { totalCost += dataset.craftEssences[it.id]?.cost ?: 0 }
                val bonus = option.svtBonus.getOrNull(slot.position) ?: SlotCustomBonus()
                rates[index] += bonus.addRate
                values[index] += bonus.addValue
                BondEventInspector.campaignBonusesFor(dataset, quest, option, servant.id).forEach { (_, rate) -> rates[index] += rate }
                if (slot.fixedServant && bonus.isBond15) repeat(size) { rates[it] += 250 }
            }
            if (!quest.isCustom && option.enableEvent && !slot.isSupport && servant != null) {
                for (passive in BondReleaseRules.resolveBondEventSkills(servant, quest)) {
                    for (effect in passive.bondEffects) {
                        if (effect.scope != BondEffectScope.SELF || !BondEffectExtractor.wearerMatches(effect, wearerTraits)) continue
                        for (target in slots.indices) {
                            if (target != index || !BondEffectExtractor.targetMatches(effect, traits[target])) continue
                            rates[target] += effect.rate
                            values[target] += effect.value
                        }
                    }
                }
            }
            val equipments = buildList {
                slot.equip1?.let { add(it to slot.fixedEquip1) }
                if (quest.isUseGrandBoard && slot.enableGrand) slot.equip3?.let { add(it to slot.fixedEquip3) }
            }
            for ((ceChoice, fixed) in equipments) {
                val ce = dataset.craftEssences[ceChoice.id] ?: continue
                val effects = BondEffectExtractor.extractAll(ce, ceChoice.limitBreak, quest, slot.isSupport)
                    .let { if (slot.isSupport && !fixed) it.filter(::isFreeCeEffect) else it }
                for (effect in effects) {
                    if (!BondEffectExtractor.wearerMatches(effect, wearerTraits)) continue
                    for (target in slots.indices) {
                        if (effect.scope == BondEffectScope.SELF && target != index) continue
                        if (!BondEffectExtractor.targetMatches(effect, traits[target])) continue
                        rates[target] += effect.rate
                        values[target] += effect.value
                    }
                }
            }
        }
        val bonds = slots.mapIndexed { index, slot ->
            if (slot.isSupport || slot.servantId == null ||
                (slot.fixedServant && option.svtBonus.getOrNull(slot.position)?.isBondReachLimit == true)) return@mapIndexed 0
            val front = if (option.frontlineBonus && slot.position < 3) 200 else 0
            BondNumericKernel.computeSlotBond(quest.bond, front + supportFront, rates[index],
                dataset.maxFriendShipUpRatio, values[index], 1)
        }
        return ScoredTeam(bonds, totalCost, rates.toList(), values.toList())
    }

    fun scoreManual(dataset: CompactBondDataset, quest: QuestPhaseData?, option: BondSolverOption,
                    formation: FormationSetup): ManualFormationSummary =
        ManualBondCalculatorImpl.calculate(dataset, quest, formation, option)

    fun isFreeCeEffect(effect: BondEffectData): Boolean =
        effect.scope == BondEffectScope.TEAM && effect.wearerActIndiv.isEmpty() && effect.wearerRequiredIndiv == 0

    suspend fun recipientDetails(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption,
                                 team: SolvedTeam, position: Int): RecipientEffects? {
        val context = currentCoroutineContext()
        context.ensureActive()
        val target = team.slots.firstOrNull { it.position == position } ?: return null
        val servant = target.servantId?.let(dataset.servants::get)
        if (target.isSupport || servant == null) return null
        val targetTraits = BondReleaseRules.traits(dataset, servant, target.limitCount ?: 4, quest.logicEventId,
            BondReleaseRules.resolve(option.releaseReference, quest))
        val ceBonuses = mutableListOf<RecipientCeBonus>()
        val eventBonuses = mutableListOf<EventSkillBonus>()
        var totalValue = option.svtBonus.getOrNull(position)?.addValue ?: 0
        var uncapped = option.svtBonus.getOrNull(position)?.addRate ?: 0
        for ((_, rate) in BondEventInspector.campaignBonusesFor(dataset, quest, option, servant.id)) uncapped += rate
        if (option.enableEvent && !quest.isCustom) {
            for (passive in BondReleaseRules.resolveBondEventSkills(servant, quest)) {
                context.ensureActive()
                var rate = 0
                var value = 0
                for (effect in passive.bondEffects) {
                    if (effect.scope != BondEffectScope.SELF || !BondEffectExtractor.wearerMatches(effect, targetTraits) ||
                        !BondEffectExtractor.targetMatches(effect, targetTraits)) continue
                    rate += effect.rate
                    value += effect.value
                }
                if (rate != 0 || value != 0) eventBonuses.add(EventSkillBonus(passive.skillId, rate, value))
                uncapped += rate
                totalValue += value
            }
        }
        var frontline = 0
        var supportFrontline = 0
        for (slot in team.slots) {
            context.ensureActive()
            if (slot.isSupport && slot.position < 3) supportFrontline += if (option.frontlineBonus) 40 else 0
            if (!slot.isSupport && slot.servantId == positionServantId(team, position) && slot.position < 3 && option.frontlineBonus) frontline += 200
            val equipList = listOfNotNull(slot.equip1?.let { it to slot.fixedEquip1 },
                if (quest.isUseGrandBoard && slot.enableGrand) slot.equip3?.let { it to slot.fixedEquip3 } else null)
            for ((ceChoice, fixed) in equipList) {
                context.ensureActive()
                val ce = dataset.craftEssences[ceChoice.id] ?: continue
                val wearer = if (slot.isSupport || slot.servantId == null) emptyList() else {
                    val svt = dataset.servants[slot.servantId] ?: continue
                    BondReleaseRules.traits(dataset, svt, slot.limitCount ?: 4, quest.logicEventId,
                        BondReleaseRules.resolve(option.releaseReference, quest))
                }
                val effects = BondEffectExtractor.extractAll(ce, ceChoice.limitBreak, quest, slot.isSupport)
                    .let { if (slot.isSupport && !fixed) it.filter(::isFreeCeEffect) else it }
                for (effect in effects) {
                    if (!BondEffectExtractor.wearerMatches(effect, wearer) || !BondEffectExtractor.targetMatches(effect, targetTraits) ||
                        (effect.scope == BondEffectScope.SELF && slot.position != position)) continue
                    uncapped += effect.rate
                    totalValue += effect.value
                    val targets = if (effect.targetOrAll.isNotEmpty()) effect.targetOrAll else listOf(effect.targetPartial)
                    ceBonuses.add(RecipientCeBonus(slot.position, ceChoice, effect.rate, effect.value, targets))
                }
            }
        }
        val bond15Sources = team.slots.filter { it.fixedServant && !it.isSupport && it.servantId != null &&
            option.svtBonus.getOrNull(it.position)?.isBond15 == true }.map { it.position }
        uncapped += bond15Sources.size * 250
        val custom = option.svtBonus.getOrNull(position) ?: SlotCustomBonus()
        val capped = uncapped.coerceAtMost(dataset.maxFriendShipUpRatio)
        return RecipientEffects(ceBonuses, eventBonuses, BondEventInspector.campaignBonusesFor(dataset, quest, option, servant.id),
            bond15Sources, frontline, supportFrontline, custom.addRate, custom.addValue, uncapped, capped, totalValue,
            target.fixedServant && custom.isBondReachLimit)
    }

    private fun positionServantId(team: SolvedTeam, position: Int): Int? = team.slots.firstOrNull { it.position == position }?.servantId

    suspend fun ascensionRequirement(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption,
                                     formation: FormationSetup, team: SolvedTeam, position: Int): AscensionRequirement {
        val context = currentCoroutineContext()
        context.ensureActive()
        val target = team.slots.firstOrNull { it.position == position } ?: return AscensionRequirement(emptyList(), emptyList(), emptyList())
        val servant = target.servantId?.let(dataset.servants::get) ?: return AscensionRequirement(emptyList(), emptyList(), emptyList())
        val reference = BondReleaseRules.resolve(option.releaseReference, quest)
        val costumes = BondReleaseRules.releasedCostumeIds(dataset, reference.region)
        val all = BondReleaseRules.ascensionLimits(servant, costumes).toMutableSet()
        all.add(target.limitCount ?: 4)
        val original = SolverConcreteScorer.score(dataset, quest, option, team.slots)
        val allowed = all.sorted().filter { limit ->
            context.ensureActive()
            val changed = team.slots.map { slot -> if (slot.position == position) slot.copy(limitCount = limit) else slot }
            val candidate = SolverConcreteScorer.score(dataset, quest, option, changed)
            candidate.totalCost == original.totalCost && candidate.slotBonds == original.slotBonds
        }
        return AscensionRequirement(allowed, all.sorted(), BondReleaseRules.unreleasedCostumeLimits(servant, costumes, target.limitCount))
    }
}
