package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*

internal object CeStreamSolver {
    const val cacheCapacity = 512

    suspend fun solve(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        option: BondSolverOption,
        prepared: PreparedCandidates,
        problem: CeFirstProblem,
        maxNodes: Int?,
        onWitness: suspend (SolvedTeam, Boolean) -> Unit,
        onProgress: suspend (Int) -> Unit
    ): SearchOutput = CeFirstSearchEngine.solve(
        dataset, quest, option, prepared, problem, maxNodes, true, onWitness, onProgress
    )
}
