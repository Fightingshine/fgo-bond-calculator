package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondCeIdentity

object BondCeIdentityMatcher {
    fun identityOf(id: Int): Int = BondCeIdentity.of(id)
    fun isUnique(ce: CraftEssenceData): Boolean = BondCeIdentity.requiresUniqueOwnedIdentity(ce)
    fun excluded(id: Int, exclusions: Set<Int>): Boolean = BondCeIdentity.excluded(id, exclusions)

    fun representative(
        candidates: List<CraftEssenceData>, region: Region, account: UserAccountProfile?, excluded: Set<Int>
    ): CraftEssenceData? {
        val eligible = candidates.asSequence().filter { it.collectionNo > 0 && !it.isRegionSpecific }
            .filter { it.id !in excluded }.sortedBy { it.id }.toList()
        val owned = eligible.filter { ce ->
            account?.ownedCes?.get(com.fgo.bond.core.rules.BondReleaseRules.collectionNo(ce.id, ce.collectionNo, region))?.owned == true
        }
        return (owned.ifEmpty { eligible }).firstOrNull()
    }

    fun fixedConflicts(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        formation: FormationSetup,
        maxServants: Int
    ): List<ConflictSlot> {
        val owned = mutableMapOf<Int, MutableList<ConflictSlot>>()
        val supports = mutableMapOf<Int, MutableList<ConflictSlot>>()
        formation.slots.take(maxServants.coerceIn(1, 6)).forEachIndexed { position, slot ->
            if (slot.isSupport && !(quest.isUseGrandBoard && slot.grandSvt)) return@forEachIndexed
            val pool = if (slot.isSupport) supports else owned
            listOfNotNull(slot.equip1?.let { 1 to it },
                if (quest.isUseGrandBoard && slot.grandSvt) slot.equip3?.let { 3 to it } else null)
                .forEach { (equipSlot, ce) ->
                    val data = dataset.craftEssences[ce.id] ?: return@forEach
                    if (isUnique(data)) pool.getOrPut(identityOf(ce.id)) { mutableListOf() }
                        .add(ConflictSlot(position, equipSlot, ce.id))
                }
        }
        return (owned.values + supports.values).filter { it.size > 1 }.flatten()
    }

    fun sameFixedIdentity(dataset: CompactBondDataset, id: Int, otherIds: Set<Int>): Boolean {
        if (dataset.craftEssences[id]?.let(::isUnique) != true) return false
        return otherIds.any { identityOf(it) == identityOf(id) }
    }

    fun allowedVariants(
        dataset: CompactBondDataset,
        isSupport: Boolean,
        first: SolvedCe?,
        second: SolvedCe?,
        candidates: List<Pair<CraftEssenceData, Boolean>>
    ): List<Pair<CraftEssenceData, Boolean>> = candidates.filter { (ce, _) ->
        val chosen = listOfNotNull(first?.id, second?.id).mapNotNull(dataset.craftEssences::get)
        if (chosen.none { isUnique(it) } && !isUnique(ce)) true
        else chosen.none { it.id != ce.id && identityOf(it.id) == identityOf(ce.id) }
    }
}
