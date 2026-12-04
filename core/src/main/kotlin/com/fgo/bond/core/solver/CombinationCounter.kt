package com.fgo.bond.core.solver

object CombinationCounter {
    fun binomial(n: Int, k: Int): Long {
        require(n >= 0 && k >= 0) { "n 与 k 必须非负" }
        if (k > n) return 0
        var count = 1L
        val take = minOf(k, n - k)
        for (index in 1..take) {
            val numerator = (n - take + index).toLong()
            val divisor = index.toLong()
            val reducedNumerator = numerator / gcd(numerator, divisor)
            val reducedDivisor = divisor / gcd(numerator, divisor)
            val shared = gcd(count, reducedDivisor)
            val left = count / shared
            val rightDivisor = reducedDivisor / shared
            if (rightDivisor != 1L && reducedNumerator % rightDivisor != 0L) return Long.MAX_VALUE
            val factor = reducedNumerator / rightDivisor
            if (factor != 0L && left > Long.MAX_VALUE / factor) return Long.MAX_VALUE
            count = left * factor
        }
        return count
    }

    fun multiset(types: Int, choose: Int): Long {
        require(types >= 0 && choose >= 0)
        if (choose == 0) return 1
        if (types == 0) return 0
        val n = types.toLong() + choose - 1
        if (n > Int.MAX_VALUE) return Long.MAX_VALUE
        return binomial(n.toInt(), choose)
    }

    fun product(vararg factors: Long): Long = factors.fold(1L) { value, factor ->
        if (value == 0L || factor == 0L) 0L
        else if (value > Long.MAX_VALUE / factor) Long.MAX_VALUE else value * factor
    }

    private fun gcd(a: Long, b: Long): Long {
        var left = a
        var right = b
        while (right != 0L) {
            val next = left % right
            left = right
            right = next
        }
        return left
    }
}
