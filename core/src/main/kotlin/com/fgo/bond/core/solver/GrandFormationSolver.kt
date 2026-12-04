package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondGrandRules

internal object GrandFormationSolver {
    fun layouts(quest: QuestPhaseData, maxGrand: Int, positions: List<Int>): List<Set<Int>> {
        if (BondGrandRules.forQuest(quest) == null) return listOf(emptySet())
        val result = mutableListOf<Set<Int>>()
        fun visit(index: Int, chosen: MutableSet<Int>) {
            if (chosen.size <= maxGrand) result += chosen.toSet()
            if (chosen.size == maxGrand) return
            for (i in index until positions.size) { chosen += positions[i]; visit(i + 1, chosen); chosen -= positions[i] }
        }
        visit(0, linkedSetOf())
        return result.distinct()
    }
}

internal object CandidateEquipmentCompleter {
    fun complete(team: SolvedTeam): SolvedTeam = team.copy(previewSlots = team.slots)
}

