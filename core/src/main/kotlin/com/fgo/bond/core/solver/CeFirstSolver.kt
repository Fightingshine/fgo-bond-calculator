package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*

/** Materialized unordered CE search; large forced requests use the bounded-memory traversal. */
internal object CeFirstSolver {
    const val materializeThreshold = 250_000
    const val probeThreshold = 20_000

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
        dataset, quest, option, prepared, problem, maxNodes,
        streaming = problem.estimatedMultisets > materializeThreshold,
        onWitness, onProgress
    )
}
