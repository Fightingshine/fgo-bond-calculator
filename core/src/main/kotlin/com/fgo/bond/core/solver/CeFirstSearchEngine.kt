package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.LinkedHashMap

internal object CeFirstSearchEngine {
    private data class Entry(val selection: CeFirstSelection, val upper: Int)
    private data class Cached(val allocation: CeFirstAllocation?)

    suspend fun solve(
        dataset: CompactBondDataset,
        quest: QuestPhaseData,
        option: BondSolverOption,
        prepared: PreparedCandidates,
        problem: CeFirstProblem,
        maxNodes: Int?,
        streaming: Boolean,
        onWitness: suspend (SolvedTeam, Boolean) -> Unit,
        onProgress: suspend (Int) -> Unit
    ): SearchOutput {
        val context = currentCoroutineContext()
        val cache = object : LinkedHashMap<String, Cached>(CeStreamSolver.cacheCapacity, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean =
                size > CeStreamSolver.cacheCapacity
        }
        var best: SolvedTeam? = null
        val ties = linkedMapOf<String, SolvedTeam>()
        val candidates = linkedMapOf<String, SolvedTeam>()
        var visited = 0
        var exhausted = false
        var ticks = 0
        var allTies = true
        val maxCandidates = option.maxCandidateTeams.coerceIn(1, 200)
        val comparator = compareByDescending<SolvedTeam> { it.totalBond }
            .thenByDescending { it.totalCost }.thenBy { signature(it) }
        fun compare(a: SolvedTeam, b: SolvedTeam): Int = comparator.compare(a, b)
        fun worstCandidateBond(): Int? =
            if (candidates.size < maxCandidates) null else candidates.values.minOfOrNull { it.totalBond }

        suspend fun evaluate(selection: CeFirstSelection): Int {
            val key = "${selection.normalizedKey()}|${selection.ceCost}"
            val remaining = problem.maxCost - selection.ceCost - problem.fixedCost
            val cacheKey = "$key|$remaining"
            val allocation = if (streaming) {
                if (cache.containsKey(cacheKey)) cache.getValue(cacheKey).allocation else {
                    CeFirstKnapsackDp.allocate(dataset, quest, option, prepared, problem, selection)
                        .also { cache[cacheKey] = Cached(it) }
                }
            } else CeFirstKnapsackDp.allocate(dataset, quest, option, prepared, problem, selection)
            if (allocation != null) {
                val team = SolvedTeam(allocation.totalBond, allocation.totalCost, allocation.slots, allocation.slots)
                val keyTeam = signature(team)
                var addedCandidate = false
                if (keyTeam !in candidates) {
                    if (candidates.size < maxCandidates) {
                        candidates[keyTeam] = team
                        addedCandidate = true
                    } else {
                        val worst = candidates.values.maxWithOrNull(comparator)!!
                        if (compare(team, worst) < 0) {
                            candidates.remove(signature(worst))
                            candidates[keyTeam] = team
                            addedCandidate = true
                        }
                    }
                }
                val current = best
                if (current == null || compare(team, current) < 0) {
                    val strictlyImproved = current == null || team.totalBond > current.totalBond
                    best = team
                    if (strictlyImproved) {
                        ties.clear()
                        ties[keyTeam] = team
                        onWitness(team, false)
                    } else {
                        ties[keyTeam] = team
                        if (addedCandidate) onWitness(team, true)
                    }
                } else if (team.totalBond == current.totalBond) {
                    ties[keyTeam] = team
                    if (ties.size > 20) {
                        allTies = false
                        val worst = ties.values.maxWithOrNull(comparator)!!
                        ties.remove(signature(worst))
                    }
                    if (addedCandidate) onWitness(team, true)
                } else if (addedCandidate) {
                    onWitness(team, true)
                }
            }
            return allocation?.totalBond ?: 0
        }

        suspend fun upper(
            layout: Set<Int>, selected1: List<Int>, selected3: List<Int>, support: IntArray, supportCount: Int
        ) = CeFirstUpperBound.calculate(problem, layout, selected1, selected3, support, supportCount)

        for (layout in problem.grandLayouts) {
            val materialized = !streaming && problem.estimatedMultisets <= CeFirstSolver.materializeThreshold
            if (materialized) {
                val entries = ArrayList<Entry>()
                val runnerUpCap = (maxCandidates * 4).coerceAtMost(400)
                val runnerUpQueue = java.util.PriorityQueue<Entry>(compareBy<Entry> { it.upper }.thenByDescending { it.selection.ceCost })
                val probeKeys = HashSet<String>()
                var probedCount = 0
                var enumTicks = 0
                CeFirstSelectionEnumerator.enumerate(
                    problem,
                    layout,
                    shouldPrune = { one, three, support, count ->
                        if (probedCount < CeFirstSolver.probeThreshold) return@enumerate false
                        val incumbent = best?.totalBond ?: return@enumerate false
                        val bound = upper(layout, one, three, support, count)
                        if (bound >= incumbent) return@enumerate false
                        // Keep exploring until runner-up score bands have enough high-bound candidates.
                        if (maxNodes != null) return@enumerate true
                        runnerUpQueue.size >= runnerUpCap && bound <= runnerUpQueue.peek().upper
                    }
                ) { selection ->
                    if (maxNodes != null && visited >= maxNodes) {
                        exhausted = true
                        return@enumerate false
                    }
                    if (probedCount < CeFirstSolver.probeThreshold) {
                        probedCount++
                        visited++
                        probeKeys += selection.normalizedKey()
                        evaluate(selection)
                        if (probedCount and 15 == 0) onProgress(visited)
                    } else {
                        val bound = upper(layout, selection.equip1Classes, selection.equip3Classes,
                            selection.supportChoiceIndexes.toIntArray(), problem.supportPositions.size)
                        val incumbent = best?.totalBond
                        if (incumbent == null || bound >= incumbent) {
                            entries += Entry(selection, bound)
                        } else if (maxNodes == null) {
                            if (runnerUpQueue.size < runnerUpCap) {
                                runnerUpQueue.offer(Entry(selection, bound))
                            } else if (bound > runnerUpQueue.peek().upper) {
                                runnerUpQueue.poll()
                                runnerUpQueue.offer(Entry(selection, bound))
                            }
                        }
                        if (++enumTicks and 255 == 0) {
                            context.ensureActive()
                            onProgress(visited)
                        }
                    }
                    true
                }
                if (exhausted) break
                if (entries.isNotEmpty()) {
                    entries.sortWith(compareByDescending<Entry> { it.upper }.thenBy { it.selection.ceCost }
                        .thenBy { it.selection.normalizedKey() })
                }
                var stopIndex = entries.size
                for (i in entries.indices) {
                    val entry = entries[i]
                    context.ensureActive()
                    if (probeKeys.remove(entry.selection.normalizedKey())) continue
                    if (maxNodes != null && visited >= maxNodes) {
                        exhausted = true
                        break
                    }
                    val incumbent = best?.totalBond
                    if (incumbent != null && entry.upper < incumbent) {
                        stopIndex = i
                        break
                    }
                    visited++
                    evaluate(entry.selection)
                    ticks++
                    if (ticks and 63 == 0) {
                        context.ensureActive()
                        onProgress(visited)
                    }
                }
                if (exhausted) break
                // Optimal score is now proven for this layout. Collect top runner-up score bands so
                // the results screen shows both optimal and lower score groups (not optimal-only).
                if (maxNodes == null && maxCandidates > 1) {
                    val subEntries = ArrayList<Entry>(runnerUpQueue.size + (entries.size - stopIndex).coerceAtLeast(0))
                    if (stopIndex < entries.size) {
                        for (i in stopIndex until entries.size) subEntries += entries[i]
                    }
                    subEntries.addAll(runnerUpQueue)
                    subEntries.sortWith(compareByDescending<Entry> { it.upper }.thenBy { it.selection.ceCost }
                        .thenBy { it.selection.normalizedKey() })
                    var extraEvaluations = 0
                    val maxExtra = maxCandidates * 3
                    for (entry in subEntries) {
                        context.ensureActive()
                        if (extraEvaluations >= maxExtra) break
                        if (probeKeys.remove(entry.selection.normalizedKey())) continue
                        val cutoff = worstCandidateBond()
                        if (cutoff != null && entry.upper < cutoff) break
                        extraEvaluations++
                        visited++
                        evaluate(entry.selection)
                        if (++ticks and 63 == 0) onProgress(visited)
                    }
                }
            } else {
                var probe = 0
                val probedKeys = HashSet<String>()
                if (best == null) {
                    CeFirstSelectionEnumerator.enumerate(problem, layout) { selection ->
                        context.ensureActive()
                        if (maxNodes != null && visited >= maxNodes) {
                            exhausted = true
                            return@enumerate false
                        }
                        visited++
                        evaluate(selection)
                        probedKeys += selection.normalizedKey()
                        probe++
                        if (probe and 15 == 0) onProgress(visited)
                        probe < CeFirstSolver.probeThreshold && (maxNodes == null || visited < maxNodes)
                    }
                }
                CeFirstSelectionEnumerator.enumerate(problem, layout,
                    shouldPrune = { one, three, support, count ->
                        val incumbent = best?.totalBond ?: return@enumerate false
                        upper(layout, one, three, support, count) < incumbent
                    }) { selection ->
                    context.ensureActive()
                    if (probedKeys.remove(selection.normalizedKey())) return@enumerate true
                    if (maxNodes != null && visited >= maxNodes) {
                        exhausted = true
                        return@enumerate false
                    }
                    val bound = upper(layout, selection.equip1Classes, selection.equip3Classes,
                        selection.supportChoiceIndexes.toIntArray(), problem.supportPositions.size)
                    if (best != null && bound < best!!.totalBond) return@enumerate true
                    visited++
                    evaluate(selection)
                    ticks++
                    if (ticks and 63 == 0) {
                        context.ensureActive()
                        onProgress(visited)
                    }
                    true
                }
                if (!exhausted && maxNodes == null && maxCandidates > 1) {
                    val distinctScores = candidates.values.map { it.totalBond }.distinct().size
                    if (candidates.size < maxCandidates || distinctScores <= 1) {
                        var extraEvaluations = 0
                        val maxExtra = maxCandidates * 2
                        CeFirstSelectionEnumerator.enumerate(problem, layout,
                            shouldPrune = { one, three, support, count ->
                                val cutoff = worstCandidateBond() ?: return@enumerate false
                                upper(layout, one, three, support, count) < cutoff
                            }) { selection ->
                            context.ensureActive()
                            if (extraEvaluations >= maxExtra) return@enumerate false
                            val bound = upper(layout, selection.equip1Classes, selection.equip3Classes,
                                selection.supportChoiceIndexes.toIntArray(), problem.supportPositions.size)
                            val cutoff = worstCandidateBond()
                            if (cutoff != null && bound < cutoff) return@enumerate true
                            if (best != null && bound >= best!!.totalBond) return@enumerate true
                            extraEvaluations++
                            visited++
                            evaluate(selection)
                            if (++ticks and 63 == 0) onProgress(visited)
                            true
                        }
                    }
                }
            }
            if (exhausted) break
        }
        return SearchOutput(
            best,
            ties.values.sortedWith(compareBy { signature(it) }),
            candidates.values.sortedWith(comparator),
            visited,
            !exhausted,
            allTies,
            0
        )
    }
}
