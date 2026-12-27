package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Dec 21, 2026: two-part in-run Cash upgrade curve.
 *  - Strike, Health, Heal, Emberplate, Strike Rate: uniform 2.9x curve.
 *  - Every other capped upgrade: soft 2.9x curve for L1-L20, then x1.75 per level past L20.
 *  - Free Assault / Free Shield / Free Vault, Ember Gain / Tribute, and all permanent Ember prices unchanged.
 */
class InRunCashCurve29Test {
    private val deep = listOf(Upgrade.DAMAGE, Upgrade.HEALTH, Upgrade.HEAL, Upgrade.PLATING, Upgrade.ATTACK_SPEED)
    private val special = listOf(Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER, Upgrade.BOUNTY_GAIN, Upgrade.TRIBUTE)
    private val capped = Upgrade.entries.filter { it !in deep && it !in special }

    private fun stretched(u: Upgrade, l: Int): Double {
        val b = 0.99 * u.cashBase
        val g = u.cashGrowth
        if (u.cashSoftFrom == Int.MAX_VALUE) return b * g.pow(l)
        val from = u.cashSoftFrom
        val soft = u.cashSoftGrowth
        return if (l <= from) b * g.pow(l) else b * g.pow(from) * soft.pow(l - from)
    }

    private fun close(expected: Double, actual: Double, rel: Double = 1e-9) =
        assertEquals("expected $expected got $actual", expected, actual, Math.abs(expected) * rel)

    @Test fun deepMainStatsUseTheUniformStretchedCurve() {
        // 150th upgrade = price at runLevel 149.
        // Dec 26, 2026: stretch removed, plain curve x 0.99.
        assertEquals(0.99 * 15 * 1.15.pow(149), Upgrade.HEALTH.cashCost(149), 1e3)
        assertEquals(0.99 * 15 * 1.16.pow(149), Upgrade.DAMAGE.cashCost(149), 1e3)
        assertEquals(0.99 * 20 * 1.18.pow(149), Upgrade.ATTACK_SPEED.cashCost(149), 1e4)
        assertEquals(0.99 * 20 * 1.18.pow(149), Upgrade.HEAL.cashCost(149), 1e4)
        // Dec 22, 2026: Emberplate in-run Cash follows the reference Defense Absolute cash curve instead (x0.99 from Dec 26).
        assertEquals(10419.0 * 0.99994 * 0.99, Upgrade.PLATING.cashCost(149), 1.0)
        for (u in deep.filter { it != Upgrade.PLATING }) {
            var prev = 0.0
            for (l in 0..10_000) {
                val c = u.cashCost(l)
                close(stretched(u, l), c)
                assertTrue("${u.name} L$l rises", c > prev && c.isFinite()); prev = c
            }
        }
    }

    @Test fun deepMainStatsStayFiniteAndRisingFarPastTenThousand() {
        // Health and Heal have a max level of 10,000; their plain exponential tail (like the old curve)
        // is only required to stay finite through that max.
        for (u in listOf(Upgrade.HEALTH, Upgrade.HEAL)) {
            assertTrue("${u.name} L10000", u.cashCost(10_000).isFinite() && u.cashCost(10_000) > u.cashCost(9_999))
        }
        for (u in listOf(Upgrade.DAMAGE, Upgrade.ATTACK_SPEED, Upgrade.PLATING)) {
            var prev = u.cashCost(10_000)
            for (l in listOf(10_001, 29_000, 29_001, 31_900, 31_901, 60_000, 1_000_000, 100_000_000, Int.MAX_VALUE - 1)) {
                val c = u.cashCost(l)
                assertTrue("${u.name} L$l $c", c.isFinite() && c >= prev && c > 0); prev = c
            }
        }
        // Strike tail is continuous at the anchor L10,000.
        val d = Upgrade.DAMAGE
        assertTrue(d.cashCost(10_001) >= d.cashCost(10_000))
        assertTrue(d.cashCost(10_001) / d.cashCost(10_000) < 1.001)
    }

    @Test fun cappedStatsAreSoftThroughTwentyThenHitTheWall() {
        val cb = Upgrade.CHAIN_BARRAGE
        assertEquals(0.99 * 70 * 1.24.pow(19), cb.cashCost(19), 1.0)          // L20 price
        assertEquals(0.99 * 70 * 1.24.pow(19) * 1.75.pow(30), cb.cashCost(49), 1e6)     // L50 price
        for (u in capped) {
            for (l in 0 until 20) close(stretched(u, l), u.cashCost(l))
            val at20 = u.cashCost(19)
            val top = u.maxLevel + 5
            for (l in 20..top) close(at20 * 1.75.pow(l - 19), u.cashCost(l), 1e-9)
            var prev = 0.0
            for (l in 0..top) {
                val c = u.cashCost(l)
                assertTrue("${u.name} L$l $c", c > prev && c.isFinite() && c > 0); prev = c
            }
            if (u.maxLevel > 20) assertTrue("${u.name} wall step", u.cashCost(20) / u.cashCost(19) > 1.7)
        }
        for (u in listOf(Upgrade.BARRIER, Upgrade.RANGE)) {
            assertTrue(u.cashCost(u.maxLevel).isFinite())
        }
    }

    @Test fun specialCurvesAndPermanentEmberPricesAreUnchanged() {
        for (u in listOf(Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER)) {
            for (l in 0 until 50) assertEquals(kotlin.math.floor(u.cashBase * u.cashGrowth.pow(l)), u.cashCost(l), 0.0)
            val at50 = kotlin.math.floor(u.cashBase * u.cashGrowth.pow(49))
            for (l in 50 until 85) assertEquals(kotlin.math.floor(at50 * 1.9.pow(l - 49)), u.cashCost(l), 1.0)
        }
        for (u in listOf(Upgrade.BOUNTY_GAIN, Upgrade.TRIBUTE)) {
            assertEquals(u.cashBase, u.cashCost(0), 0.0)
            var c = u.cashBase
            for (l in 1..1000) {
                c *= Upgrade.gainCostGrowth(l + 1)
                assertEquals("${u.name} L$l", kotlin.math.floor(c), u.cashCost(l), 0.0)
            }
        }
        // Permanent Ember prices: original curves (with the Dec 19 early discount) are untouched.
        // Dec 21, 2026: Strike's permanent Ember price follows its own curve from L74 (StrikeEmberPriceTest).
        assertEquals(23_611_878.0, Upgrade.DAMAGE.emberCost(1000), 23_611_878.0 * 0.0002)
        assertEquals(1_560_000_000.0, Upgrade.DAMAGE.emberCost(5000), 0.0)
        assertEquals(kotlin.math.floor(20 * 1.13.pow(2500)), Upgrade.HEALTH.emberCost(2500), 0.0)
        for (u in Upgrade.entries) for (l in listOf(0, 1, 10, 49)) {
            assertTrue("${u.name} ember L$l", u.emberCost(l).isFinite() && u.emberCost(l) > 0)
        }
    }
}
