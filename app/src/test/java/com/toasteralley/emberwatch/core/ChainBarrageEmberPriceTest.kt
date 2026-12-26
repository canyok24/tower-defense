package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 22, 2026: Chain Barrage Workshop Ember price rework. L1-L20 gentle (about x1.35 per level), L21-L49 rise by a
 * multiple that grows smoothly (about x1.345 at L21 to about x1.53 at L49), L50-L99 (opened by Chain Barrage Research)
 * continue without a jump but ease toward smaller steps. L1-L49 total about 5.53 billion Ember, sized to roughly a
 * tenth of the higher rough estimate of Ember a free player has earned by Stage 5 Wave 1,000.
 * Index l is the current permanent level (emberCost(l) is the price of level l + 1).
 */
class ChainBarrageEmberPriceTest {
    private val cb = Upgrade.CHAIN_BARRAGE
    private fun price(level: Int) = cb.emberCost(level - 1)   // price of buying [level]
    private fun ratio(level: Int) = price(level) / price(level - 1)

    /**
     * The price paid before Dec 22, 2026: 1.3.64 table, x100 per level from L13, then the early-game tenth.
     * Dec 26, 2026: Assault upgrades no longer get the early-game tenth, so the comparison uses that old price x10.
     */
    private fun oldPrice(level: Int): Double {
        val table = doubleArrayOf(2_000.0, 10_000.0, 40_000.0, 100_000.0, 250_000.0, 250_000.0,
            500_000.0, 1_000_000.0, 10_000_000.0, 1e9, 1e11, 1e13)
        fun orig(p: Int) = if (p < table.size) table[p] else table.last() * 100.0.pow(p - (table.size - 1))
        var price = maxOf(floor(orig(0) / 10.0), 1.0)
        for (k in 1 until level) {
            val tenth = maxOf(floor(orig(k) / 10.0), 1.0)
            price = if (orig(k) > orig(k - 1)) maxOf(tenth, price + 1.0) else tenth
        }
        return price
    }

    @Test fun pricesAreWholeNumbersAndRiseStrictly() {
        for (l in 0..1000) {
            val c = cb.emberCost(l)
            assertTrue("finite L${l + 1}", c.isFinite() && c > 0.0)
            assertEquals("whole L${l + 1}", floor(c), c, 0.0)
            if (l > 0) assertTrue("rising L${l + 1}: ${cb.emberCost(l - 1)} -> $c", c > cb.emberCost(l - 1))
        }
        for (l in listOf(10_000, 1_000_000, Int.MAX_VALUE)) assertTrue("finite L$l", cb.emberCost(l).isFinite())
    }

    @Test fun earlyLevelsAreGentleAndNeverDearerThanBefore() {
        assertEquals(2_000.0, price(1), 0.0)   // Dec 26, 2026: original table price (200 with the early-game discount)
        for (n in 2..20) assertTrue("L$n step ${ratio(n)}", ratio(n) < 1.4)
        val t20 = (1..20).sumOf { price(it) }
        assertTrue("L1-L20 total $t20", t20 < 2_500_000.0)
        for (n in 1..200) assertTrue("L$n ${price(n)} vs old ${oldPrice(n)}", price(n) <= oldPrice(n) * 10.0)
    }

    @Test fun noJumpAtL21OrL50AndNoHundredfoldSteps() {
        assertTrue("L20 ratio ${ratio(20)} L21 ratio ${ratio(21)}", Math.abs(ratio(21) / ratio(20) - 1.0) < 0.02)
        assertTrue("L49 ratio ${ratio(49)} L50 ratio ${ratio(50)}", ratio(50) <= ratio(49) && ratio(50) > ratio(49) * 0.9)
        for (n in 2..200) assertTrue("step into L$n = ${ratio(n)}", ratio(n) < 2.0)
        // Past L20 the step multiple grows level by level up to L49.
        for (n in 23..49) assertTrue("ratio grows at L$n", ratio(n) > ratio(n - 1))
        assertTrue("L49 clearly steeper than L21", ratio(49) > ratio(21) * 1.1)
        // L50-L99 growth gets gentler.
        for (n in 51..99) assertTrue("tail eases at L$n", ratio(n) < ratio(n - 1))
    }

    @Test fun totalsAndCeiling() {
        val t20 = (1..20).sumOf { price(it) }
        val t49 = (1..49).sumOf { price(it) }
        val t99 = (1..99).sumOf { price(it) }
        assertEquals(2_307_940.0, t20, 0.0)   // Dec 26, 2026: ten times the discounted 230,794
        assertEquals(5.5e10, t49, 5.5e10 * 0.01)   // Dec 26, 2026: ten times the discounted 5.5 billion
        for (n in 50..99) assertTrue("L$n under 1 trillion", price(n) < 1e12)   // table prices, ten times the old paid prices
        println("Chain Barrage totals: L1-20 $t20, L1-49 $t49, L1-99 $t99")
    }

    @Test fun bulkTotalsAreSumsOfTheLevelPrices() {
        val save = SaveData().apply { ember = 1e15; stageBestWave[3] = 20; WorkshopUnlocks.unlockAll(this); research[WorkshopLabs.project(cb).saveKey] = WorkshopLabs.lineLevels(cb) }
        for (from in listOf(0, 15, 19, 40, 49, 70)) {
            save.workshop[cb.saveKey] = from
            for (tier in listOf(BulkTier.X10, BulkTier.X25, BulkTier.X50, BulkTier.X100, BulkTier.MAX)) {
                val q = BulkBuy.workshopGridQuote(cb, save, tier)
                var expected = 0.0
                for (l in from until from + q.levels) expected += cb.emberCost(l)
                assertEquals("from $from $tier", expected, q.cost, expected * 1e-12)
                if (tier != BulkTier.MAX) assertEquals("from $from $tier levels", minOf(tier.count, 99 - from), q.levels)
            }
            val max = BulkBuy.workshopGridQuote(cb, save, BulkTier.MAX)
            var spent = 0.0
            for (l in from until from + max.levels) spent += cb.emberCost(l)
            assertTrue("Max affordable from $from", spent <= save.ember)
            if (from + max.levels < 99) assertTrue("Max stops", spent + cb.emberCost(from + max.levels) > save.ember)
        }
        // Buying keeps existing levels and charges exactly the quoted total.
        val s = SaveData().apply { ember = 1e15; workshop[cb.saveKey] = 19; stageBestWave[3] = 20; WorkshopUnlocks.unlockAll(this); research[WorkshopLabs.project(cb).saveKey] = WorkshopLabs.lineLevels(cb) }
        val q = BulkBuy.workshopGridQuote(cb, s, BulkTier.X10)
        val bought = BulkBuy.buyWorkshopGrid(cb, s, BulkTier.X10)
        assertEquals(q.levels, bought)
        assertEquals(19 + bought, s.level(cb))
        assertEquals(1e15 - q.cost, s.ember, 1.0)
    }

    @Test fun inRunCashPriceIsUnchanged() {
        // Dec 21, 2026: Chain Barrage Cash is the soft 2.9x curve for L1-L20, then x1.75 per level from the L20 price.
        for (l in 0..19) assertEquals("cash L$l", (70 / 2.9) * 1.24.pow(l / 2.9), cb.cashCost(l), 1e-9)
        val l20 = (70 / 2.9) * 1.24.pow(19.0 / 2.9)
        for (l in 20..98) assertEquals("cash L$l", l20 * 1.75.pow((l - 19).toDouble()), cb.cashCost(l), l20 * 1.75.pow((l - 19).toDouble()) * 1e-12)
    }

    @Test fun ownedLevelsStayOnExistingSaves() {
        val s = SaveData().apply { workshop[cb.saveKey] = 30; ember = 0.0 }
        assertEquals(30, s.level(cb))
        assertEquals(19_391_580.0, cb.emberCost(s.level(cb)), 0.0)   // next level, L31 (Dec 26, 2026: original table price)
    }
}
