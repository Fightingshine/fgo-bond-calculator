package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*

/** Materialized unordered CE search; large forced requests use the bounded-memory traversal. */
internal object CeFirstSolver {
    const val materializeThreshold = 250_000
    const val supportMaterializeThreshold = 60_000
    const val ownCacheThreshold = 60_000
    const val probeThreshold = 32
    const val maxTieEvaluations = 80

    fun materializeLimit(problem: CeFirstProblem): Long =
        if (problem.supportCombinations > 1L) supportMaterializeThreshold.toLong()
        else materializeThreshold.toLong()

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
        streaming = problem.estimatedMultisets > materializeLimit(problem),
        onWitness, onProgress
    )
}
