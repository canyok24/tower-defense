package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dec 19, 2026: Ember Gain and Tribute share a smooth 4-tier Workshop cost curve (Ember and in-run Cash). */
class GainTributeCostCurveTest {
    private val upgrades = listOf(Upgrade.BOUNTY_GAIN, Upgrade.TRIBUTE)
    private fun curves(u: Upgrade) = listOf<(Int) -> Double>({ l -> u.emberCost(l) }, { l -> u.cashCost(l) })

    @Test fun strictlyIncreasingAndFiniteThroughL1000() {
        for (u in upgrades) for (cost in curves(u)) {
            for (l in 1..1100) {
                assertTrue("${u.name} finite L$l", cost(l).isFinite())
                assertTrue("${u.name} rising L$l: ${cost(l - 1)} -> ${cost(l)}", cost(l) > cost(l - 1))
            }
            assertTrue(cost(999).isFinite() && cost(1000).isFinite())
        }
    }

    @Test fun continuousAcrossBandBoundaries() {
        // Index l is the current level (price of level l + 1). Boundaries: buying L101, L201, L501, L751.
        for (u in upgrades) for (cost in curves(u)) {
            for (b in listOf(100, 200, 500, 750)) {
                val stepIn = cost(b) / cost(b - 1)        // growth into the boundary price
                val stepOut = cost(b + 1) / cost(b)      // growth out of it
                assertTrue("${u.name} boundary $b in $stepIn", stepIn > 1.0 && stepIn < 1.2)
                assertTrue("${u.name} boundary $b out $stepOut", stepOut > 1.0 && stepOut < 1.2)
                // No jump: the step across the boundary is within 6% of the step before it.
                assertEquals("${u.name} boundary $b", stepIn, stepOut, 0.06 * stepIn)
            }
        }
    }

    @Test fun lateGrowthIsClearlySteeperThanEarlierBands() {
        for (u in upgrades) for ((ci, cost) in curves(u).withIndex()) {
            fun avgGrowth(fromBought: Int, toBought: Int): Double {
                // price of level n is cost(n - 1)
                val a = cost(fromBought - 1); val b = cost(toBought - 1)
                return Math.pow(b / a, 1.0 / (toBought - fromBought))
            }
            val early = avgGrowth(1, 100)
            val mid = avgGrowth(101, 200)
            val hard = avgGrowth(201, 500)
            val late = avgGrowth(751, 1000)
            // Dec 19, 2026: Workshop Ember prices are one tenth of the original through L150 and blend back to it
            // over L151-299 (a steeper climb), so the Ember curve is checked on its own bands from L300 on, plus
            // the one-tenth stretch L30-100. Cash prices are unchanged and keep the original band checks.
            val ember = ci == 0
            if (ember) {
                val tenth = avgGrowth(50, 120)
                val afterBlend = avgGrowth(300, 500)
                assertTrue("tenth $tenth", tenth in 1.04..1.06)
                assertTrue("after blend $afterBlend", afterBlend in 1.08..1.09)
                assertTrue("late $late", late in 1.13..1.16)
            } else {
                assertTrue("early $early", early in 1.045..1.055)
                assertTrue("mid $mid", mid in 1.065..1.075)
                assertTrue("hard $hard", hard in 1.08..1.09)
                assertTrue("late $late", late in 1.13..1.16)
            }
            assertTrue("late > early", late > early + 0.05)
            assertTrue("late > mid", late > mid + 0.05)
            assertTrue("late > hard", late > hard + 0.04)
            assertTrue("bands ordered", early < mid && mid < hard && hard < late)
        }
    }

    @Test fun earlyCostsStayModestAndEndgameStaysWellBelowDoubleLimit() {
        val eg = Upgrade.BOUNTY_GAIN
        assertTrue(eg.emberCost(99) in 1_000.0..50_000.0)      // price of L100
        for (u in upgrades) for (cost in curves(u)) {
            assertTrue(cost(999) < 1e60)
            assertTrue(cost(999) > 1e30)
        }
    }
}
