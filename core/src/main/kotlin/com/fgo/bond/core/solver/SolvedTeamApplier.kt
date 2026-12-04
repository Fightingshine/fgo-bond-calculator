package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*

internal object SolvedTeamApplierImpl {
    fun applyTo(team: SolvedTeam, sourceFormation: FormationSetup, sourceOption: BondSolverOption,
                dataset: CompactBondDataset): Pair<FormationSetup, BondSolverOption> {
        val slots = sourceFormation.slots.toMutableList().apply {
            while (size < 6) add(FormationSlotInput())
        }
        val bonuses = sourceOption.svtBonus.toMutableList().apply {
            while (size < 6) add(SlotCustomBonus())
        }
        for (position in sourceOption.maxServants.coerceIn(1, 6)..5) slots[position] = FormationSlotInput()
        for (solved in team.slots) {
            val position = solved.position
            if (position !in 0..5) continue
            val original = slots[position]
            if (solved.isSupport) {
                slots[position] = original.copy(servantId = null, dispServantId = null,
                    equip1 = solved.equip1, equip3 = solved.equip3)
                continue
            }
            if (solved.servantId == null) {
                slots[position] = FormationSlotInput()
                continue
            }
            val current = if (!solved.fixedServant) {
                val old = bonuses[position]
                bonuses[position] = old.copy(isBond15 = false, isBondReachLimit = false)
                FormationSlotInput(servantId = solved.servantId, dispServantId = solved.servantId,
                    limitCount = solved.limitCount ?: 4, equip1 = solved.equip1, equip3 = solved.equip3,
                    grandSvt = solved.enableGrand)
            } else original.copy(limitCount = solved.limitCount ?: original.limitCount,
                equip1 = solved.equip1, equip3 = solved.equip3)
            slots[position] = current
        }
        return FormationSetup(slots.take(6)) to sourceOption.copy(svtBonus = bonuses.take(6))
    }
}
