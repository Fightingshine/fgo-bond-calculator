package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** General exact branch and bound with COST feasibility and an admissible DP bound. */
internal object GeneralBranchBoundSolver {
    suspend fun solve(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        option: BondSolverOption,
        prepared: PreparedCandidates,
        maxNodes: Int?,
        onWitness: suspend (SolvedTeam, Boolean) -> Unit,
        onProgress: suspend (Int) -> Unit
    ): SearchOutput {
        currentCoroutineContext().ensureActive()
        val choices = materializeChoices(dataset, quest, option, prepared, SearchOrder.GENERAL, CeFirstSolver.materializeThreshold.toLong())
        val output = ExactSearchEngine(
            dataset, quest, option, prepared, choices, maxNodes, onWitness, onProgress,
            useUpperBound = true
        ).run()
        currentCoroutineContext().ensureActive()

        // ExactSearchEngine conservatively marks a budgeted lazy-choice walk as
        // unproven even when it completed before consuming the node budget.
        // Below the budget, the walk was exhaustive; at the limit, retain the
        // engine's unproven result because it may have stopped at that boundary.
        return if (!choices.materialized && maxNodes != null && output.visited < maxNodes) {
            output.copy(proven = true)
        } else {
            output
        }
    }
}
