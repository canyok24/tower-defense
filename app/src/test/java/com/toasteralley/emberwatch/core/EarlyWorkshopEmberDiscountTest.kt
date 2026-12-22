package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 19, 2026: every Workshop upgrade's Ember price is one tenth of its original curve through L150,
 * blends back over L151-299, and is exactly the original curve from L300 on. In-run Cash prices are unchanged.
 * Index l is the current permanent level (the price of level l + 1).
 */
class EarlyWorkshopEmberDiscountTest {
    /** Original Strike Ember curve: 25 x 1.14^L to L5000, x1.008 per level to L10,000, power-law tail after. */
    private fun strikeOriginal(l: Int): Double = when {
        l <= 5000 -> floor(25.0 * 1.14.pow(l))
        l <= 10_000 -> floor(25.0 * 1.14.pow(5000) * 1.008.pow(l - 5000))
        else -> floor(strikeOriginal(10_000) * (l.toDouble() / 10_000).pow(0.5))
    }

    @Test fun strikeIsOneTenthThroughL150AndBackOnTheOriginalCurveFromL300() {
        val d = Upgrade.DAMAGE
        assertEquals(25.0, strikeOriginal(0), 0.0)
        assertEquals(312_672.0, strikeOriginal(72), 0.0)
        assertEquals(2.0, d.emberCost(0), 0.0)
        assertEquals(31_267.0, d.emberCost(72), 0.0)          // L72 -> 73, about 10x cheaper than 312,672
        // Dec 21, 2026: Strike keeps this earlier price through L73; from L74 it follows its own lower curve (StrikeEmberPriceTest).
        for (l in 16..73) assertEquals("L$l", floor(strikeOriginal(l) / 10.0), d.emberCost(l), 0.0)
        for (l in 74..150) assertTrue("L$l", d.emberCost(l) < floor(strikeOriginal(l) / 10.0))
        for (l in 151..299) {
            val f = 0.10.pow(1.0 - (l - 150) / 150.0)
            assertTrue("L$l", d.emberCost(l) < floor(strikeOriginal(l) * f))
        }
        for (l in listOf(300, 301, 500, 1000, 5000, 5001, 10_000, 10_001, 20_000, 1_000_000)) {
            assertTrue("L$l", d.emberCost(l) < strikeOriginal(l))
        }
        for (l in 1..300) assertTrue("Strike rising L$l", d.emberCost(l) > d.emberCost(l - 1))
    }

    @Test fun firstPricesAreOneTenthWhereNoLiftIsNeeded() {
        for (u in Upgrade.entries) assertTrue(u.name + " L0 at least 1 Ember", u.emberCost(0) >= 1.0)
        assertEquals(2.0, Upgrade.HULL_INTEGRITY.emberCost(0), 0.0)   // 20 before
        assertEquals(3.0, Upgrade.ATTACK_SPEED.emberCost(0), 0.0)     // 30 before
        assertEquals(10.0, Upgrade.BOUNTY_GAIN.emberCost(0), 0.0)     // 100 before
        assertEquals(6.0, Upgrade.TRIBUTE.emberCost(0), 0.0)          // 60 before
        assertEquals(200.0, Upgrade.CHAIN_BARRAGE.emberCost(0), 0.0)  // 2,000 before
        // Chain Barrage L5 and L6 were both 250,000; the flat step stays flat at 25,000.
        assertEquals(25_000.0, Upgrade.CHAIN_BARRAGE.emberCost(4), 0.0)
        assertEquals(Upgrade.CHAIN_BARRAGE.emberCost(4), Upgrade.CHAIN_BARRAGE.emberCost(5), 0.0)
    }

    @Test fun emberPricesNeverDropAndOnlyChainBarrageKeepsItsFlatStep() {
        for (u in Upgrade.entries) {
            var prev = u.emberCost(0)
            val last = if (u.uncapped || u.maxLevel >= 10_000 || u == Upgrade.ATTACK_SPEED) 12_000 else if (u == Upgrade.CHAIN_BARRAGE) 110 else u.maxLevel + 200
            for (l in 1..last) {
                val c = u.emberCost(l)
                assertTrue(u.name + " finite L" + l, c.isFinite())
                if (u == Upgrade.CHAIN_BARRAGE && l == 5) assertEquals(prev, c, 0.0)
                else assertTrue(u.name + " rising L" + l + ": " + prev + " -> " + c, c > prev)
                prev = c
            }
            // Strike, Strike Rate and Emberplate have late tails that stay finite forever; check those.
            if (u.uncapped || u == Upgrade.DAMAGE || u == Upgrade.ATTACK_SPEED) {
                for (l in listOf(100_000, 1_000_000, Int.MAX_VALUE)) {
                    val c = u.emberCost(l)
                    assertTrue(u.name + " finite L" + l, c.isFinite() && c >= u.emberCost(12_000))
                }
            }
        }
    }

    @Test fun blendIsSmoothAtBothEnds() {
        for (u in Upgrade.entries) {
            for (l in listOf(150, 151, 299, 300)) {
                if (!u.emberCost(l).isFinite()) continue   // Chain Barrage's x100 table is already past Double range here
                val step = u.emberCost(l) / u.emberCost(l - 1)
                val hi = if (u == Upgrade.CHAIN_BARRAGE) 101.0 else 1.5   // Chain Barrage's own table jumps x100
                assertTrue(u.name + " step into L" + l + " = " + step, step > 1.0 && step < hi + 1.0)
            }
        }
    }

    @Test fun inRunCashPricesFollowTheStretchedCurve() {
        // Dec 21, 2026: Strike's in-run Cash curve is the uniform 2.9x curve (was 15 x 1.16^L).
        for (l in listOf(0, 72, 100, 150, 2500)) {
            assertEquals((15.0 / 2.9) * 1.16.pow(l / 2.9), Upgrade.DAMAGE.cashCost(l), (15.0 / 2.9) * 1.16.pow(l / 2.9) * 1e-12)
        }
        // Ember Gain and Tribute keep their own 4-tier Cash curve.
        assertEquals(50.0, Upgrade.BOUNTY_GAIN.cashCost(0), 0.0)
        assertEquals(30.0, Upgrade.TRIBUTE.cashCost(0), 0.0)
        assertEquals(20.0 / 2.9, Upgrade.ATTACK_SPEED.cashCost(0), 1e-12)
    }
}
