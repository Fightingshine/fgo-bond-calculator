package com.fgo.bond.core.rules

import com.fgo.bond.core.model.RestrictionRangeType

object IndividualityMatcher {
    fun checkSignedIndivPartialMatch(self: List<Int>?, signedTarget: List<Int>?): Boolean =
        check(self, signedTarget, List<Int>::any)

    fun checkSignedIndivAllMatch(self: List<Int>?, signedTarget: List<Int>?): Boolean =
        check(self, signedTarget, List<Int>::all)

    private fun check(
        self: List<Int>?, signedTarget: List<Int>?, match: (List<Int>, (Int) -> Boolean) -> Boolean
    ): Boolean {
        if (self == null || signedTarget.isNullOrEmpty()) return true
        if (self.isEmpty()) return false
        val (positive, signed) = signedTarget.partition { it > 0 }
        return (positive.isEmpty() || match(positive, self::contains)) &&
            (signed.isEmpty() || !match(signed) { -it in self })
    }
}

object RestrictionChecker {
    fun checkSvtIndiv(rangeType: RestrictionRangeType, targetVals: List<Int>, svtIndivs: List<Int>): Boolean {
        if (targetVals.isEmpty() || targetVals == listOf(0)) return true
        return when (rangeType) {
            RestrictionRangeType.EQUAL -> targetVals.any(svtIndivs::contains)
            RestrictionRangeType.NOT_EQUAL -> targetVals.none(svtIndivs::contains)
            else -> true
        }
    }
}
