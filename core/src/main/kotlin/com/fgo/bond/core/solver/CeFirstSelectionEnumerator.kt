package com.fgo.bond.core.solver

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal object CeFirstSelectionEnumerator {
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
            if (!emit()) return@third false
            if (selected3.size >= slots3) return@third true
            for (index in start until problem.ownCes.size) {
                val ce = problem.ownCes[index]
                if (!ce.repeatable && counts[index] >= ce.capacity) continue
                if (problem.fixedCost + equip1Cost + ce.cost > problem.maxCost) continue
                counts[index]++
                selected3 += index
                val keepGoing = visitThird(index)
                selected3.removeAt(selected3.lastIndex)
                counts[index]--
                if (!keepGoing) return@third false
            }
            true
        }

        visitFirst = first@{ start ->
            currentCoroutineContext().ensureActive()
            if (shouldPrune(selected1, selected3, supportIndexes, supportPositions.size)) return@first true
            if (!visitThird(0)) return@first false
            if (selected1.size >= slots1) return@first true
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
            true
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
