package com.fgo.bond.core.solver

import com.fgo.bond.core.model.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.LinkedHashMap

internal object CeFirstSearchEngine {
    private data class Entry(val selection: CeFirstSelection, val upper: Int)
    private data class ComboRef(val supportIdx: Int, val ownIdx: Int, val upper: Int, val ceCost: Int)
    private data class Cached(val allocation: CeFirstAllocation?)

    private fun comboKey(supportIdx: Int, ownIdx: Int): Long =
        (supportIdx.toLong() shl 32) or (ownIdx.toLong() and 0xFFFFFFFFL)

    private fun toSelection(
        own: OwnCeSelection,
        supportIndexes: IntArray,
        layout: Set<Int>
    ): CeFirstSelection = CeFirstSelection(
        equip1Classes = own.equip1Classes,
        equip3Classes = own.equip3Classes,
        matchedIds = own.matchedIds,
        supportChoiceIndexes = supportIndexes.toList(),
        layout = layout,
        ceCost = own.ceCost
    )

    private fun enumerateSupportTuples(problem: CeFirstProblem): List<IntArray> {
        val supports = problem.supportPositions
        if (supports.isEmpty()) return listOf(IntArray(0))
        if (supports.size == 1) {
            val count = problem.positions[supports[0]].supportChoices.size
            return List(count) { intArrayOf(it) }
        }
        val tuples = ArrayList<IntArray>()
        val current = IntArray(supports.size)
        fun walk(idx: Int) {
            if (idx == supports.size) {
                tuples += current.copyOf()
                return
            }
            val choices = problem.positions[supports[idx]].supportChoices
            for (c in choices.indices) {
                current[idx] = c
                walk(idx + 1)
            }
        }
        walk(0)
        return tuples
    }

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

        val scratchRates = IntArray(problem.profiles.size)
        val scratchValues = IntArray(problem.profiles.size)
        val scratchOptScores = IntArray(problem.positions.size)
        val runnerUpCap = (maxCandidates * 4).coerceAtMost(400)

        for (layout in problem.grandLayouts) {
            val materialized = !streaming && problem.estimatedMultisets <= CeFirstSolver.materializeLimit(problem)
            if (materialized) {
                val ownSelections = CeFirstSelectionEnumerator.enumerateOwn(problem, layout)
                val supportTuples = enumerateSupportTuples(problem)
                val plan = CeFirstUpperBound.buildPlan(problem, layout)
                val entries = ArrayList<ComboRef>()
                val runnerUpQueue = java.util.PriorityQueue<ComboRef>(
                    compareBy<ComboRef> { it.upper }.thenByDescending { it.ceCost }
                )
                val seeded = HashSet<Long>()
                var seedUpper = Int.MIN_VALUE
                var checkTicks = 0

                for (sIdx in supportTuples.indices) {
                    val supportTuple = supportTuples[sIdx]
                    for (oIdx in ownSelections.indices) {
                        if (++checkTicks and 4095 == 0) context.ensureActive()
                        val own = ownSelections[oIdx]
                        val bound = CeFirstUpperBound.calculateComplete(
                            problem, plan, own.rates, own.values, supportTuple,
                            own.ceCost, own.equip1Classes.size, scratchRates, scratchValues, scratchOptScores
                        )
                        if (seeded.size < 4 && bound > seedUpper &&
                            (best == null || bound > best!!.totalBond) &&
                            (maxNodes == null || visited < maxNodes)
                        ) {
                            seedUpper = bound
                            seeded += comboKey(sIdx, oIdx)
                            visited++
                            evaluate(toSelection(own, supportTuple, layout))
                            onProgress(visited)
                        }
                        val incumbent = best?.totalBond
                        if (incumbent == null || bound >= incumbent) {
                            entries += ComboRef(sIdx, oIdx, bound, own.ceCost)
                        } else if (maxNodes == null && maxCandidates > 1) {
                            if (runnerUpQueue.size < runnerUpCap) {
                                runnerUpQueue.offer(ComboRef(sIdx, oIdx, bound, own.ceCost))
                            } else if (bound > runnerUpQueue.peek().upper) {
                                runnerUpQueue.poll()
                                runnerUpQueue.offer(ComboRef(sIdx, oIdx, bound, own.ceCost))
                            }
                        }
                    }
                }
                if (entries.isNotEmpty()) {
                    entries.sortWith(
                        compareByDescending<ComboRef> { it.upper }
                            .thenBy { it.ceCost }
                            .thenBy { it.supportIdx }
                            .thenBy { it.ownIdx }
                    )
                }
                onProgress(visited)

                var stopIndex = entries.size
                for (i in entries.indices) {
                    val entry = entries[i]
                    context.ensureActive()
                    if (comboKey(entry.supportIdx, entry.ownIdx) in seeded) continue
                    val incumbent = best?.totalBond
                    if (incumbent != null && entry.upper <= incumbent) {
                        stopIndex = i
                        break
                    }
                    if (maxNodes != null && visited >= maxNodes) {
                        exhausted = true
                        break
                    }
                    visited++
                    evaluate(toSelection(ownSelections[entry.ownIdx], supportTuples[entry.supportIdx], layout))
                    if (++ticks and 15 == 0) {
                        context.ensureActive()
                        onProgress(visited)
                    }
                }
                if (exhausted) break

                // Optimal score is proven for this layout. Explore bounded equal-upper ties next.
                var subStart = stopIndex
                val provenBond = best?.totalBond
                if (provenBond != null) {
                    var tieEvaluations = 0
                    while (subStart < entries.size && entries[subStart].upper == provenBond) {
                        val entry = entries[subStart]
                        subStart++
                        context.ensureActive()
                        if (comboKey(entry.supportIdx, entry.ownIdx) in seeded) continue
                        if (tieEvaluations >= CeFirstSolver.maxTieEvaluations ||
                            (maxNodes != null && visited >= maxNodes)
                        ) {
                            allTies = false
                            break
                        }
                        tieEvaluations++
                        visited++
                        evaluate(toSelection(ownSelections[entry.ownIdx], supportTuples[entry.supportIdx], layout))
                        if (++ticks and 15 == 0) {
                            context.ensureActive()
                            onProgress(visited)
                        }
                    }
                    while (subStart < entries.size && entries[subStart].upper >= provenBond) {
                        subStart++
                    }
                }

                // Collect runner-up score bands so the results screen displays multiple tiers.
                if (provenBond != null && maxNodes == null && maxCandidates > 1) {
                    val remainingSub = (entries.size - subStart).coerceAtLeast(0)
                    val subEntries = ArrayList<ComboRef>(runnerUpQueue.size + remainingSub)
                    for (i in subStart until entries.size) subEntries += entries[i]
                    subEntries.addAll(runnerUpQueue)
                    subEntries.sortWith(
                        compareByDescending<ComboRef> { it.upper }
                            .thenBy { it.ceCost }
                            .thenBy { it.supportIdx }
                            .thenBy { it.ownIdx }
                    )
                    var extraEvaluations = 0
                    val maxExtra = maxCandidates * 3
                    for (entry in subEntries) {
                        context.ensureActive()
                        if (extraEvaluations >= maxExtra) break
                        if (comboKey(entry.supportIdx, entry.ownIdx) in seeded) continue
                        val cutoff = worstCandidateBond()
                        if (cutoff != null && entry.upper < cutoff) break
                        extraEvaluations++
                        visited++
                        evaluate(toSelection(ownSelections[entry.ownIdx], supportTuples[entry.supportIdx], layout))
                        if (++ticks and 15 == 0) onProgress(visited)
                    }
                }
            } else if (problem.ownEstimatedMultisets <= CeFirstSolver.ownCacheThreshold) {
                val ownSelections = CeFirstSelectionEnumerator.enumerateOwn(problem, layout)
                val plan = CeFirstUpperBound.buildPlan(problem, layout)
                val supports = problem.supportPositions
                val supportIndexes = IntArray(supports.size)
                val runnerUpQueue = java.util.PriorityQueue<Entry>(
                    compareBy<Entry> { it.upper }.thenByDescending { it.selection.ceCost }
                )
                var tieEvaluations = 0
                var checkTicks = 0

                suspend fun walkSupport(slotIdx: Int): Boolean {
                    if (slotIdx == supports.size) {
                        for (oIdx in ownSelections.indices) {
                            if (++checkTicks and 4095 == 0) {
                                context.ensureActive()
                                if (checkTicks and 16383 == 0) onProgress(visited)
                            }
                            val own = ownSelections[oIdx]
                            val bound = CeFirstUpperBound.calculateComplete(
                                problem, plan, own.rates, own.values, supportIndexes,
                                own.ceCost, own.equip1Classes.size, scratchRates, scratchValues, scratchOptScores
                            )
                            val incumbent = best?.totalBond
                            if (incumbent == null || bound > incumbent) {
                                if (maxNodes != null && visited >= maxNodes) {
                                    exhausted = true
                                    return false
                                }
                                visited++
                                val prevBest = incumbent
                                evaluate(toSelection(own, supportIndexes, layout))
                                if (best?.totalBond != prevBest) tieEvaluations = 0
                                if (++ticks and 15 == 0) {
                                    context.ensureActive()
                                    onProgress(visited)
                                }
                            } else if (bound == incumbent) {
                                if (tieEvaluations < CeFirstSolver.maxTieEvaluations &&
                                    (maxNodes == null || visited < maxNodes)
                                ) {
                                    tieEvaluations++
                                    visited++
                                    evaluate(toSelection(own, supportIndexes, layout))
                                    if (++ticks and 15 == 0) {
                                        context.ensureActive()
                                        onProgress(visited)
                                    }
                                } else {
                                    allTies = false
                                }
                            } else if (maxNodes == null && maxCandidates > 1) {
                                if (runnerUpQueue.size < runnerUpCap) {
                                    runnerUpQueue.offer(Entry(toSelection(own, supportIndexes, layout), bound))
                                } else if (bound > runnerUpQueue.peek().upper) {
                                    runnerUpQueue.poll()
                                    runnerUpQueue.offer(Entry(toSelection(own, supportIndexes, layout), bound))
                                }
                            }
                        }
                        return true
                    }
                    val choices = problem.positions[supports[slotIdx]].supportChoices
                    for (c in choices.indices) {
                        supportIndexes[slotIdx] = c
                        if (!walkSupport(slotIdx + 1)) return false
                    }
                    return true
                }

                walkSupport(0)
                if (exhausted) break
                if (best != null && maxNodes == null && maxCandidates > 1 && runnerUpQueue.isNotEmpty()) {
                    val subEntries = runnerUpQueue.sortedWith(
                        compareByDescending<Entry> { it.upper }
                            .thenBy { it.selection.ceCost }
                            .thenBy { it.selection.normalizedKey() }
                    )
                    var extraEvaluations = 0
                    val maxExtra = maxCandidates * 3
                    for (entry in subEntries) {
                        context.ensureActive()
                        if (extraEvaluations >= maxExtra) break
                        val cutoff = worstCandidateBond()
                        if (cutoff != null && entry.upper < cutoff) break
                        if (entry.upper >= best!!.totalBond) continue
                        extraEvaluations++
                        visited++
                        evaluate(entry.selection)
                        if (++ticks and 15 == 0) onProgress(visited)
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
                    if (ticks and 15 == 0) {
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
                            if (++ticks and 15 == 0) onProgress(visited)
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
