package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext

internal class FormationBondSolverImpl(private val dataset: CompactBondDataset) {
    fun validateFormation(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                          account: UserAccountProfile?): ValidationError? = try {
        CandidatePreparer.validateFormation(dataset, quest, formation, option, account)
            ?: if (quest.isCustom) null else {
                val hasFreeServant = formation.slots.take(option.maxServants.coerceIn(1, 6)).any { !it.isSupport && it.servantId == null }
                if (hasFreeServant && option.releaseReference != ReleaseReference.JP) BondReleaseRules.releasedEntityIds(dataset, BondReleaseRules.resolve(option.releaseReference, quest).region)
                null
            }
    } catch (error: BondValidationException) { error.error }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun solveProgressively(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                           account: UserAccountProfile?, maxNodes: Int?, forcePath: SolverPathMode): Flow<BondSolverUpdate> = channelFlow {
        val started = System.nanoTime()
        send(BondSolverUpdate(SolverPhase.PREPARING))
        try {
            // The search runs from value snapshots so callers can update their UI state without
            // changing a search that is already in flight. CompactBondDataset itself is a
            // read-only snapshot published by DatasetRepository.
            val questSnapshot = quest.copy(
                questIndividuality = quest.questIndividuality.toList(),
                restrictions = quest.restrictions.toList(),
                grandBoardInitPos = quest.grandBoardInitPos.toList(),
                phases = quest.phases.toList(),
                phasesNoBattle = quest.phasesNoBattle.toList()
            )
            val formationSnapshot = formation.copy(slots = formation.slots.toList())
            val optionSnapshot = option.copy(
                campaigns = option.campaigns.mapValues { (_, values) -> values.toMap() },
                svtBonus = option.svtBonus.toList(),
                excludedSvts = option.excludedSvts.toSet(),
                excludedCes = option.excludedCes.toSet(),
                supportAllowedCes = option.supportAllowedCes.toSet()
            )
            val accountSnapshot = account?.copy(
                ownedServants = account.ownedServants.toMap(),
                ownedCes = account.ownedCes.toMap()
            )
            val prepared = withContext(Dispatchers.Default) {
                currentCoroutineContext().ensureActive()
                CandidatePreparer.prepare(dataset, questSnapshot, formationSnapshot, optionSnapshot, accountSnapshot)
            }
            send(BondSolverUpdate(SolverPhase.SEARCHING))
            val ceProblem = if (forcePath == SolverPathMode.FORCE_GENERAL) null else
                CeFirstProblemBuilder.build(dataset, questSnapshot, optionSnapshot, prepared)
            val path = selectPath(forcePath, prepared, ceProblem)
            val publication = SearchPublication(
                prepared = prepared,
                ceProblem = ceProblem,
                path = path,
                startedNanos = started,
                maxCandidates = optionSnapshot.maxCandidateTeams.coerceIn(1, 200),
                emit = { update -> send(update) }
            )
            val output = withContext(Dispatchers.Default) {
                currentCoroutineContext().ensureActive()
                val witness: suspend (SolvedTeam, Boolean) -> Unit = { team, isCandidateOnly ->
                    currentCoroutineContext().ensureActive()
                    if (!isCandidateOnly) {
                        val verified = SolverConcreteScorer.score(dataset, questSnapshot, optionSnapshot, team.slots)
                        check(verified.slotBonds == team.slots.map { it.bond } && verified.totalCost == team.totalCost) {
                            "求解见证未通过独立复算"
                        }
                    }
                    publication.witness(team, isCandidateOnly)
                }
                val progress: suspend (Int) -> Unit = { nodes ->
                    currentCoroutineContext().ensureActive()
                    publication.progress(nodes)
                }
                when (path) {
                    SearchOrder.CE_FIRST -> CeFirstSolver.solve(
                        dataset, questSnapshot, optionSnapshot, prepared, requireNotNull(ceProblem), maxNodes, witness, progress
                    )
                    SearchOrder.CE_STREAM -> CeStreamSolver.solve(
                        dataset, questSnapshot, optionSnapshot, prepared, requireNotNull(ceProblem), maxNodes, witness, progress
                    )
                    SearchOrder.GENERAL -> GeneralBranchBoundSolver.solve(
                        dataset, questSnapshot, optionSnapshot, prepared, maxNodes, witness, progress
                    )
                }
            }
            currentCoroutineContext().ensureActive()
            output.best?.let { best ->
                val verified = SolverConcreteScorer.score(dataset, questSnapshot, optionSnapshot, best.slots)
                check(verified.slotBonds == best.slots.map { it.bond } && verified.totalCost == best.totalCost) {
                    "最终求解结果未通过独立复算"
                }
            }
            val elapsed = (System.nanoTime() - started) / 1_000_000L
            val result = toResult(output.best, output.ties, output.candidates, output.visited, output.proven,
                output.allTies, prepared, ceProblem, path, elapsed)
            if (output.proven) {
                // Proof and terminal snapshots are critical events and bypass progress throttling.
                send(BondSolverUpdate(SolverPhase.PROVEN_COLLECTING_CANDIDATES, result))
            }
            send(BondSolverUpdate(if (output.proven) SolverPhase.COMPLETED else SolverPhase.BUDGET_EXHAUSTED, result))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: CandidateValidationException) {
            send(BondSolverUpdate(SolverPhase.FAILED, errorMessage = failure.error.toString()))
        } catch (failure: BondValidationException) {
            send(BondSolverUpdate(SolverPhase.FAILED, errorMessage = failure.error.toString()))
        } catch (failure: Exception) {
            send(BondSolverUpdate(SolverPhase.FAILED, errorMessage = failure.message ?: failure.javaClass.simpleName))
        }
    }

    private fun selectPath(forcePath: SolverPathMode, prepared: PreparedCandidates, ceProblem: CeFirstProblem?): SearchOrder = when (forcePath) {
        SolverPathMode.FORCE_CE_FIRST -> if (ceProblem != null) SearchOrder.CE_FIRST else SearchOrder.GENERAL
        SolverPathMode.FORCE_CE_STREAM -> if (ceProblem != null) SearchOrder.CE_STREAM else SearchOrder.GENERAL
        SolverPathMode.FORCE_GENERAL -> SearchOrder.GENERAL
        SolverPathMode.AUTO -> when {
            ceProblem == null -> SearchOrder.GENERAL
            ceProblem.estimatedMultisets <= CeFirstSolver.materializeLimit(ceProblem) -> SearchOrder.CE_FIRST
            else -> SearchOrder.CE_STREAM
        }
    }

    private inner class SearchPublication(
        private val prepared: PreparedCandidates,
        private val ceProblem: CeFirstProblem?,
        private val path: SearchOrder,
        private val startedNanos: Long,
        private val maxCandidates: Int,
        private val emit: suspend (BondSolverUpdate) -> Unit
    ) {
        private val teamComparator = compareByDescending<SolvedTeam> { it.totalBond }
            .thenByDescending { it.totalCost }
            .thenBy { signature(it) }
        private var best: SolvedTeam? = null
        private val liveCandidates = LinkedHashMap<String, SolvedTeam>()
        private var lastWitnessBond: Int? = null
        private var lastVisited: Int = 0
        private var lastProgressNanos: Long = 0L

        suspend fun witness(team: SolvedTeam, isCandidateOnly: Boolean) {
            currentCoroutineContext().ensureActive()
            val key = signature(team)
            if (key !in liveCandidates) {
                if (liveCandidates.size < maxCandidates) {
                    liveCandidates[key] = team
                } else {
                    val worst = liveCandidates.values.maxWithOrNull(teamComparator)
                    if (worst != null && teamComparator.compare(team, worst) < 0) {
                        liveCandidates.remove(signature(worst))
                        liveCandidates[key] = team
                    }
                }
            }
            if (!isCandidateOnly && (lastWitnessBond == null || team.totalBond > lastWitnessBond!!)) {
                best = team
                lastWitnessBond = team.totalBond
                lastVisited = maxOf(lastVisited, 0)
                emitSnapshot(SolverPhase.SEARCHING, force = true)
            } else if (best != null) {
                emitSnapshot(SolverPhase.SEARCHING, force = false)
            }
        }

        suspend fun progress(nodes: Int) {
            currentCoroutineContext().ensureActive()
            lastVisited = maxOf(lastVisited, nodes)
            emitSnapshot(SolverPhase.SEARCHING, force = false)
        }

        private suspend fun emitSnapshot(phase: SolverPhase, force: Boolean) {
            currentCoroutineContext().ensureActive()
            val now = System.nanoTime()
            if (!force && lastProgressNanos != 0L && now - lastProgressNanos < 200_000_000L) return
            lastProgressNanos = now
            val snapshot = best
            val sortedCandidates = liveCandidates.values.sortedWith(teamComparator)
            val bestTies = if (snapshot == null) emptyList() else sortedCandidates.filter { it.totalBond == snapshot.totalBond }.take(20)
            emit(
                BondSolverUpdate(
                    phase = phase,
                    result = toResult(
                        best = snapshot,
                        ties = bestTies.ifEmpty { snapshot?.let(::listOf).orEmpty() },
                        candidates = sortedCandidates.ifEmpty { snapshot?.let(::listOf).orEmpty() },
                        visited = lastVisited,
                        proven = false,
                        allTies = false,
                        prepared = prepared,
                        ceProblem = ceProblem,
                        path = path,
                        elapsed = (now - startedNanos) / 1_000_000L
                    )
                )
            )
        }
    }

    suspend fun recipientDetails(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                                 team: SolvedTeam, position: Int): RecipientBondDetails? =
        SolverConcreteScorer.recipientDetails(dataset, quest, option, team, position)?.let { details ->
            RecipientBondDetails(details.ceBonuses, details.eventBonuses, details.campaigns, details.bond15Sources,
                details.frontlineRate, details.supportFrontlineRate, details.customRate, details.customValue,
                details.uncappedRate, details.cappedRate, details.totalValue, details.atBondLimit)
        }

    suspend fun ascensionRequirement(quest: QuestPhaseData, formation: FormationSetup, option: BondSolverOption,
                                     team: SolvedTeam, position: Int): AscensionRequirement =
        SolverConcreteScorer.ascensionRequirement(dataset, quest, option, formation, team, position)

    private fun toResult(best: SolvedTeam?, ties: List<SolvedTeam>, candidates: List<SolvedTeam>, visited: Int,
                         proven: Boolean, allTies: Boolean, prepared: PreparedCandidates, ceProblem: CeFirstProblem?,
                         path: SearchOrder, elapsed: Long): BondSolverResult {
        val tiesByScore = ties.groupingBy { it.totalBond }.eachCount().toSortedMap(compareByDescending { it })
        val possibleCombinations = if (path == SearchOrder.GENERAL) null else {
            (ceProblem?.estimatedMultisets ?: prepared.possibleCombinations)
                ?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
        }
        return BondSolverResult(best, ties, candidates, tiesByScore.values.toList(), proven, allTies, visited,
            possibleCombinations, path != SearchOrder.GENERAL,
            elapsed, prepared.maxCost, prepared.fixedCost,
            prepared.positions.sumOf { position -> position.servants.mapNotNull { it.first }.distinct().size },
            prepared.candidateCes.limited.size + prepared.candidateCes.repeatable.size + prepared.candidateCes.traitRestricted.size,
            prepared.candidateCes.limited.size + prepared.candidateCes.repeatable.size,
            prepared.positions.flatMap { position -> position.servants.mapNotNull { it.first } }.distinct().size,
            prepared.positions.sumOf { it.servants.size },
            prepared.positions.flatMap { position -> position.servants.mapNotNull { it.first } }.distinct().sorted(),
            prepared.candidateCes)
    }

}

