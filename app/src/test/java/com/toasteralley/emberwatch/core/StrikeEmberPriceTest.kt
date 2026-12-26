package com.toasteralley.emberwatch.core

import java.io.File
import kotlin.math.floor
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 21, 2026: Strike's permanent Workshop Ember price keeps the earlier price through L73 and from L74 follows the
 * reference Damage price one sixth of 1% under it, with eased user anchors L249 = 1,020,000 and L5,000 = 1,560,000,000,
 * then a slow power-law tail from L6,000. Index l is the current permanent level (the price of level l + 1).
 */
class StrikeEmberPriceTest {
    private val d = Upgrade.DAMAGE

    /**
     * The price before Dec 21, 2026 (c0ec199): 25 x 1.14^L curve with the Dec 19 early-game discount.
     * Dec 26, 2026: Strike no longer gets that discount, so the "earlier price" is now the original 25 x 1.14^L.
     */
    private fun earlier(l: Int): Double {
        fun orig(k: Int): Double = when {
            k <= 5000 -> floor(25.0 * 1.14.pow(k))
            k <= 10_000 -> floor(25.0 * 1.14.pow(5000) * 1.008.pow(k - 5000))
            else -> floor(orig(10_000) * (k.toDouble() / 10_000).pow(0.5))
        }
        return orig(l)
    }

    /** Dec 26, 2026: L57-L73 ease geometrically from the L56 original price (38,424) to the L74 curve price (40,539). */
    private fun bridge(l: Int): Double {
        val t = (l - 56).toDouble() / (74 - 56)
        return floor(38_424.0 * (40_539.0 / 38_424.0).pow(t))
    }

    /** The Tower's Damage coins by level, from the reference file when it is present on this machine. */
    private fun reference(): Map<Int, Double>? {
        val f = File("/workspace/emberwatch-notes/tower-reference/workshop.json")
        if (!f.isFile) return null
        val text = f.readText()
        val start = text.indexOf("\"Damage\": {")
        if (start < 0) return null
        val nextKey = text.indexOf("\"Damage / Meter\"", start)
        val block = text.substring(start, if (nextKey < 0) text.length else nextKey)
        val out = HashMap<Int, Double>()
        val entry = Regex("\"(\\d+)\"\\s*:\\s*\\{[^{}]*?\"coins\"\\s*:\\s*([0-9.eE+-]+)")
        entry.findAll(block).forEach { out[it.groupValues[1].toInt()] = it.groupValues[2].toDouble() }
        return if (out.size >= 6000) out else null
    }

    @Test fun earlierPriceIsKeptThroughL73AndCrossoverIsL74() {
        // Dec 26, 2026: original 25 x 1.14^L through L56, the eased bridge L57-L73, the Dec 21 curve from L74.
        for (l in 0..56) assertEquals("L$l", earlier(l), d.emberCost(l), 0.0)
        for (l in 57..73) assertEquals("L$l", bridge(l), d.emberCost(l), 0.0)
        assertEquals(25.0, d.emberCost(0), 0.0)
        assertEquals(28.0, d.emberCost(1), 0.0)
        assertEquals(17_505.0, d.emberCost(50), 0.0)
        assertEquals(38_424.0, d.emberCost(56), 0.0)
        assertTrue(d.emberCost(57) > 38_424.0 && d.emberCost(57) < earlier(57))
        assertEquals(40_539.0, d.emberCost(74), 0.0)
        assertTrue(d.emberCost(74) < earlier(74))
        for (l in 1..300) assertTrue("Strike rising L$l", d.emberCost(l) > d.emberCost(l - 1))
    }

    @Test fun settledAnchors() {
        val expected = mapOf(
            85 to 57_653.0, 95 to 73_606.0, 248 to 1_011_652.0, 249 to 1_020_000.0, 250 to 1_029_884.0,
            300 to 1_601_635.0, 500 to 5_010_511.0, 1_000 to 23_611_878.0, 4_999 to 866_876_462.0,
            5_000 to 1_560_000_000.0, 5_100 to 3_334_470_866.0, 5_999 to 5_094_414_316_654.0,
        )
        for ((l, e) in expected) {
            val p = d.emberCost(l)
            // Compact model tolerance: within 0.02 percentage points of discount, i.e. 0.02% of the price.
            assertEquals("L$l", e, p, e * 0.0002)
        }
        assertEquals(1_020_000.0, d.emberCost(249), 0.0)
        assertEquals(1_560_000_000.0, d.emberCost(5_000), 0.0)
    }

    @Test fun discountStaysWithinToleranceOfTheSettledSchedule() {
        if (!File("/workspace/emberwatch-notes/tower-reference/workshop.json").isFile) return
        val ref = reference()
        assertTrue("reference Damage coins could not be read", ref != null)
        for (l in 74..5_999) {
            val intended = StrikeEmberPrice.discount(l)
            val actual = 1.0 - d.emberCost(l) / ref!!.getValue(l)
            assertEquals("L$l discount", intended, actual, 0.0002)
        }
    }

    @Test fun strictlyIncreasingFiniteAndNeverAboveTheEarlierPrice() {
        var prev = d.emberCost(0)
        for (l in 1..20_000) {
            val c = d.emberCost(l)
            assertTrue("L$l finite", c.isFinite() && c > 0.0)
            assertTrue("L$l rising: $prev -> $c", c > prev)
            assertTrue("L$l above earlier price", c <= earlier(l))
            prev = c
        }
        for (l in listOf(100_000, 1_000_000, 100_000_000, Int.MAX_VALUE)) {
            val c = d.emberCost(l)
            assertTrue("L$l finite: $c", c.isFinite() && c > d.emberCost(20_000) && c <= earlier(l))
        }
        // Tail keeps shrinking: the rise per level at L100,000 is smaller than at L6,000.
        val r6 = d.emberCost(6_001) / d.emberCost(6_000)
        val r100k = d.emberCost(100_001) / d.emberCost(100_000)
        assertTrue(r100k < r6 && r100k > 1.0)
    }

    @Test fun tailStartsFromTheL5999PriceWithoutAJump() {
        val step = d.emberCost(6_000) / d.emberCost(5_999)
        assertTrue("step into L6000 = $step", step > 1.0002 && step < 1.0006)
    }

    @Test fun bulkBuyTotalsAndMaxBuyTerminate() {
        // Sum of the new prices from L0 to L999 equals a Max quote with a huge balance.
        var sum = 0.0
        for (l in 0 until 1_000) sum += d.emberCost(l)
        val q = BulkBuy.quote(0, 1_000, 1e300, BulkTier.MAX) { d.emberCost(it) }
        assertEquals(1_000, q.levels)
        assertEquals(sum, q.cost, sum * 1e-12)
        // Max buy across the whole reference range and into the tail stops at the step bound, never hangs.
        val big = BulkBuy.quote(0, Int.MAX_VALUE, Double.MAX_VALUE, BulkTier.MAX) { d.emberCost(it) }
        assertTrue(big.levels in 1..BulkBuy.MAX_STEPS)
        assertTrue(big.cost.isFinite())
        val t0 = System.nanoTime()
        BulkBuy.quote(5_900, Int.MAX_VALUE, 1e30, BulkTier.MAX) { d.emberCost(it) }
        assertTrue("bulk quote took too long", (System.nanoTime() - t0) / 1_000_000 < 5_000)
    }

    @Test fun otherUpgradesKeepTheirEarlierEmberPrices() {
        assertEquals(1.14, d.bountyGrowth, 0.0)
        assertEquals(floor(floor(20 * 1.13.pow(100)) / 10.0), Upgrade.HULL_INTEGRITY.emberCost(100), 0.0)
    }
}
