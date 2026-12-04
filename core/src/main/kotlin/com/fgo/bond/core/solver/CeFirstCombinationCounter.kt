package com.fgo.bond.core.solver

internal object CeFirstCombinationCounter {
    fun count(
        ces: List<CeFirstCeClass>,
        positions: List<CeFirstPosition>,
        layout: Set<Int>,
        budget: Int,
        cap: Long = CeFirstSolver.materializeThreshold.toLong() + 1
    ): Long {
        if (budget < 0) return 0
        val slots1 = positions.count { it.freeCe1 }
        val slots3 = positions.count { it.freeCe3 || it.position in layout }
        val counts = IntArray(ces.size)
        var total = 0L
        var cost = 0
        fun addOne() { if (total < cap) total++ }
        fun third(start: Int, used: Int) {
            if (used >= layout.size) addOne()
            if (total >= cap || used >= slots3) return
            for (index in start until ces.size) {
                val ce = ces[index]
                if (!ce.repeatable && counts[index] >= ce.capacity) continue
                counts[index]++
                third(index, used + 1)
                counts[index]--
                if (total >= cap) return
            }
        }
        fun first(start: Int, used: Int) {
            third(0, 0)
            if (total >= cap || used >= slots1) return
            for (index in start until ces.size) {
                val ce = ces[index]
                if (!ce.repeatable && counts[index] >= ce.capacity) continue
                if (cost + ce.cost > budget) continue
                counts[index]++
                cost += ce.cost
                first(index, used + 1)
                cost -= ce.cost
                counts[index]--
                if (total >= cap) return
            }
        }
        first(0, 0)
        return total
    }
}
