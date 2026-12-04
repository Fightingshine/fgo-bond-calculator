package com.fgo.bond.core.solver

internal object CeFirstMatcher {
    fun match(problem: CeFirstProblem, classes: List<Int>): List<Int>? {
        if (classes.isEmpty()) return emptyList()
        val order = classes.indices.sortedWith(compareBy { problem.ownCes[classes[it]].variants.size })
        val used = problem.fixedCeIdentities.toMutableSet()
        val assigned = IntArray(classes.size) { -1 }
        fun visit(depth: Int): Boolean {
            if (depth == order.size) return true
            val slot = order[depth]
            val ce = problem.ownCes[classes[slot]]
            for (id in ce.sortedIds) {
                val identity = ce.identityById[id] ?: id
                if (!ce.repeatable && !used.add(identity)) continue
                assigned[slot] = id
                if (visit(depth + 1)) return true
                if (!ce.repeatable) used.remove(identity)
            }
            return false
        }
        return if (visit(0)) assigned.toList() else null
    }
}
