package com.fgo.bond.core.solver

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class OwnCeSelection(
    val equip1Classes: List<Int>,
    val equip3Classes: List<Int>,
    val matchedIds: List<Int>,
    val ceCost: Int,
    val rates: IntArray,
    val values: IntArray
)

internal object CeFirstSelectionEnumerator {
    suspend fun enumerateOwn(
        problem: CeFirstProblem,
        layout: Set<Int>
    ): List<OwnCeSelection> {
        val slots1 = problem.freeCe1Slots.size
        val slots3 = problem.freeCe3Slots(layout).size
        val selected1 = ArrayList<Int>(slots1)
        val selected3 = ArrayList<Int>(slots3)
        val counts = IntArray(problem.ownCes.size)
        val result = ArrayList<OwnCeSelection>()
        var equip1Cost = 0
        var emitted = 0
        val context = currentCoroutineContext()

        fun addLeaf() {
            if (selected3.size < layout.size) return
            val selected = ArrayList<Int>(selected1.size + selected3.size)
            selected.addAll(selected1)
            selected.addAll(selected3)
            val matched = CeFirstMatcher.match(problem, selected) ?: return
            val rates = problem.fixedRates.copyOf()
            val values = problem.fixedValues.copyOf()
            for (i in selected.indices) {
                val ce = problem.ownCes[selected[i]]
                val cr = ce.rates
                val cv = ce.values
                for (p in rates.indices) {
                    rates[p] += cr[p]
                    values[p] += cv[p]
                }
            }
            result += OwnCeSelection(
                equip1Classes = selected1.toList(),
                equip3Classes = selected3.toList(),
                matchedIds = matched,
                ceCost = equip1Cost,
                rates = rates,
                values = values
            )
            emitted++
            if (emitted and 63 == 0) context.ensureActive()
        }

        fun visitThird(start: Int) {
            if (selected3.size < slots3) {
                for (index in start until problem.ownCes.size) {
                    val ce = problem.ownCes[index]
                    if (!ce.repeatable && counts[index] >= ce.capacity) continue
                    counts[index]++
                    selected3 += index
                    visitThird(index)
                    selected3.removeAt(selected3.lastIndex)
                    counts[index]--
                }
            }
            addLeaf()
        }

        fun visitFirst(start: Int) {
            if (selected1.size < slots1) {
                for (index in start until problem.ownCes.size) {
                    val ce = problem.ownCes[index]
                    if (!ce.repeatable && counts[index] >= ce.capacity) continue
                    if (problem.fixedCost + equip1Cost + ce.cost > problem.maxCost) continue
                    counts[index]++
                    selected1 += index
                    equip1Cost += ce.cost
                    visitFirst(index)
                    equip1Cost -= ce.cost
                    selected1.removeAt(selected1.lastIndex)
                    counts[index]--
                }
            }
            visitThird(0)
        }

        visitFirst(0)
        return result
    }

    suspend fun enumerate(
        problem: CeFirstProblem,
        layout: Set<Int>,
        shouldPrune: suspend (List<Int>, List<Int>, IntArray, Int) -> Boolean = { _, _, _, _ -> false },
        onSelection: suspend (CeFirstSelection) -> Boolean
    ): Boolean {
        val slots1 = problem.freeCe1Slots.size
        val slots3 = problem.freeCe3Slots(layout).size
        val supportPositions = problem.supportPositions
        val supportIndexes = IntArray(supportPositions.size)
        val selected1 = ArrayList<Int>()
        val selected3 = ArrayList<Int>()
        val counts = IntArray(problem.ownCes.size)
        var equip1Cost = 0
        var emitted = 0
        lateinit var visitFirst: suspend (Int) -> Boolean
        lateinit var visitThird: suspend (Int) -> Boolean

        suspend fun emit(): Boolean {
            if (selected3.size < layout.size) return true
            val selected = selected1 + selected3
            val matched = CeFirstMatcher.match(problem, selected) ?: return true
            emitted++
            if (emitted and 63 == 0) currentCoroutineContext().ensureActive()
            return onSelection(CeFirstSelection(
                selected1.toList(), selected3.toList(), matched, supportIndexes.toList(), layout,
                equip1Cost
            ))
        }

        visitThird = third@{ start ->
            currentCoroutineContext().ensureActive()
            if (shouldPrune(selected1, selected3, supportIndexes, supportPositions.size)) return@third true
            if (selected3.size < slots3) {
                for (index in start until problem.ownCes.size) {
                    val ce = problem.ownCes[index]
                    if (!ce.repeatable && counts[index] >= ce.capacity) continue
                    counts[index]++
                    selected3 += index
                    val keepGoing = visitThird(index)
                    selected3.removeAt(selected3.lastIndex)
                    counts[index]--
                    if (!keepGoing) return@third false
                }
            }
            emit()
        }

        visitFirst = first@{ start ->
            currentCoroutineContext().ensureActive()
            if (shouldPrune(selected1, selected3, supportIndexes, supportPositions.size)) return@first true
            if (selected1.size < slots1) {
                for (index in start until problem.ownCes.size) {
                    val ce = problem.ownCes[index]
                    if (!ce.repeatable && counts[index] >= ce.capacity) continue
                    if (problem.fixedCost + equip1Cost + ce.cost > problem.maxCost) continue
                    counts[index]++
                    selected1 += index
                    equip1Cost += ce.cost
                    val keepGoing = visitFirst(index)
                    equip1Cost -= ce.cost
                    selected1.removeAt(selected1.lastIndex)
                    counts[index]--
                    if (!keepGoing) return@first false
                }
            }
            visitThird(0)
        }

        suspend fun supports(index: Int): Boolean {
            currentCoroutineContext().ensureActive()
            if (shouldPrune(selected1, selected3, supportIndexes, index)) return true
            if (index == supportPositions.size) return visitFirst(0)
            val choices = problem.positions[supportPositions[index]].supportChoices
            for (choice in choices.indices) {
                supportIndexes[index] = choice
                if (!supports(index + 1)) return false
            }
            return true
        }
        return supports(0)
    }
}
