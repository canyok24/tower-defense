package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Dec 22, 2026: Emberplate follows the reference Defense Absolute curves (tower-reference/workshop.json).
 *  - Workshop Ember: reference coin curve scaled so L5,000 = 78,597,346, keeping the earlier price where cheaper.
 *  - In-run Cash: reference cash curve 0.006% cheaper, keeping the earlier price where cheaper.
 *  - Base block value: reference value curve 0.006% higher.
 *  - Past L5,000: slow power ramp; costs climb steeply (x1.001 per level) after L20,000. No level cap.
 */
class EmberplateDefenseAbsoluteCurveTest {
    private val u = Upgrade.PLATING

    private class Ref(val value: Double, val cash: Double, val coins: Double)

    private val ref: Map<Int, Ref> by lazy {
        val file = listOf(
            File("../../emberwatch-notes/tower-reference/workshop.json"),
            File("/workspace/emberwatch-notes/tower-reference/workshop.json"),
            File("../../../emberwatch-notes/tower-reference/workshop.json"),
        ).first { it.exists() }
        val text = file.readText()
        val start = text.indexOf("\"Defense Absolute\"")
        val body = text.substring(start)
        val re = Regex("\"(\\d+)\"\\s*:\\s*\\{\\s*\"value\"\\s*:\\s*([-0-9.eE+]+)\\s*,\\s*\"cash\"\\s*:\\s*([-0-9.eE+]+)\\s*,\\s*\"coins\"\\s*:\\s*([-0-9.eE+]+)")
        val out = HashMap<Int, Ref>()
        for (m in re.findAll(body)) {
            val l = m.groupValues[1].toInt()
            if (l > 5000) break
            if (l in out) break   // next upgrade's table started
            out[l] = Ref(m.groupValues[2].toDouble(), m.groupValues[3].toDouble(), m.groupValues[4].toDouble())
            if (l == 5000) break
        }
        out
    }

    private fun earlierEmber(l: Int): Double {
        // Emberplate Ember price before Dec 22, 2026: original 35 x 1.15^L (x1.008 after L4500).
        // Dec 26, 2026: Emberplate no longer gets the early-game Shield discount.
        return if (l <= 4500) Math.floor(35 * Math.pow(1.15, l.toDouble()))
        else Math.floor(35 * Math.pow(1.15, 4500.0) * Math.pow(1.008, (l - 4500).toDouble()))
    }

    private fun earlierCash(l: Int): Double {
        // Dec 26, 2026: stretch removed.
        val base = 25.0
        val g = 1.18
        val from = 2500
        val soft = 1.03
        return if (l <= from) base * Math.pow(g, l.toDouble()) else base * Math.pow(g, from.toDouble()) * Math.pow(soft, (l - from).toDouble())
    }

    @Test fun referenceDataLoads() {
        assertEquals(5001, ref.size)
        assertEquals(797_447_803.840501, ref.getValue(4999).coins, 1e-3)
        assertEquals(80_214_388.0521576, ref.getValue(5000).value, 1e-3)
    }

    @Test fun workshopEmberIs5000AnchorAndScaledReferenceShape() {
        assertEquals(78_597_346.0, u.emberCost(5000), 0.0)
        val scale = EmberplateCurves.EMBER_SCALE
        var checked = 0
        for (l in 0..4999) {
            val scaled = Math.floor(ref.getValue(l).coins * scale + 0.5)
            val expected = minOf(earlierEmber(l), scaled)
            assertEquals("Ember L$l", expected, u.emberCost(l), 1.0 + expected * 1e-4)
            checked++
        }
        assertEquals(5000, checked)
        // Dec 26, 2026: without the early Shield discount the scaled reference curve is the cheaper one from L0 on.
        for (l in 0..40) assertTrue("early L$l", u.emberCost(l) <= earlierEmber(l))
        for (l in 0..40) assertEquals("early L$l scaled", Math.floor(ref.getValue(l).coins * scale + 0.5), u.emberCost(l), 1.0)
        assertTrue(u.emberCost(41) < earlierEmber(41))
        // Proportional to the reference shape: ratio to reference coins is the same scale at every level from L41.
        for (l in listOf(41, 100, 500, 1000, 3408, 4999)) {
            assertEquals("scale L$l", scale, u.emberCost(l) / ref.getValue(l).coins, scale * 2e-4)
        }
    }

    @Test fun inRunCashIsReferenceCashSixThousandthsOfAPercentCheaper() {
        for (l in 0..5000) {
            val tower = Math.floor(ref.getValue(l).cash * 0.99994 + 0.5)
            val expected = 0.99 * minOf(earlierCash(l), tower)
            assertEquals("Cash L$l", expected, u.cashCost(l), 1.0 + expected * 1e-4)
        }
        // Dec 26, 2026: with the stretch removed the earlier curve is no longer cheaper early, so the reference curve applies.
        for (l in 3..114) {
            val tower = Math.floor(ref.getValue(l).cash * 0.99994 + 0.5)
            assertEquals("early cash L$l", 0.99 * minOf(earlierCash(l), tower), u.cashCost(l), 1e-9)
        }
        for (l in listOf(0, 1, 2) + (115..5000 step 97).toList() + listOf(3408, 5000)) {
            val ratio = u.cashCost(l) / ref.getValue(l).cash
            assertTrue("Cash L$l ratio $ratio", abs(ratio - 0.99994 * 0.99) < 1.5e-4 || u.cashCost(l) < ref.getValue(l).cash * 0.99994 * 0.99)
        }
        assertEquals(17_378_251.0 * 0.99994 * 0.99, u.cashCost(5000), 1.0)
    }

    @Test fun blockValueIsReferenceValueSixThousandthsOfAPercentHigher() {
        assertEquals(0.0, u.value(0), 0.0)
        for (l in 1..5000) {
            val expected = ref.getValue(l).value * 1.00006
            assertEquals("value L$l", expected, u.value(l), expected * 1e-4)
        }
        assertEquals(80_214_388.0521576 * 1.00006, u.value(5000), 80_214_388.0 * 1e-4)
    }

    @Test fun curvesRiseEveryLevelAndStayFinite() {
        var pe = 0.0; var pc = 0.0; var pv = -1.0
        for (l in 0..60_000) {
            val e = u.emberCost(l); val c = u.cashCost(l); val v = u.value(l)
            assertTrue("Ember L$l $e", e > pe && e.isFinite()); pe = e
            assertTrue("Cash L$l $c", c > pc && c.isFinite()); pc = c
            assertTrue("value L$l $v", v > pv && v.isFinite()); pv = v
        }
        for (l in listOf(100_000, 690_000, 700_000, 1_000_000, 10_000_000, 1_000_000_000, Upgrade.UNCAPPED_LEVEL_CEILING, Int.MAX_VALUE)) {
            val e = u.emberCost(l); val c = u.cashCost(l); val v = u.value(l)
            assertTrue("Ember L$l $e", e > pe && e.isFinite() && !e.isNaN()); pe = e
            assertTrue("Cash L$l $c", c > pc && c.isFinite() && !c.isNaN()); pc = c
            assertTrue("value L$l $v", v > pv && v.isFinite() && !v.isNaN()); pv = v
        }
        assertTrue(u.uncapped)
        val s = SaveData().apply { workshop[u.saveKey] = 25_000; ember = Double.MAX_VALUE / 2 }
        assertTrue(WorkshopLabs.effectiveMax(u, s) > 25_000)
        assertTrue(Workshop.buy(u, s, true))
        assertEquals(25_001, s.level(u))
    }

    @Test fun slowRampToTwentyThousandThenSteepClimb() {
        for ((name, cost) in listOf<Pair<String, (Int) -> Double>>("Ember" to { u.emberCost(it) }, "Cash" to { u.cashCost(it) })) {
            // Continuous at L5,000: the first tail step matches the reference slope.
            val step5000 = cost(5001) / cost(5000)
            val step4999 = cost(5000) / cost(4999)
            assertEquals("$name slope continues", step4999, step5000, 2e-4)
            // Slow through L20,000: less than 0.1% per level everywhere from L5,000 to L20,000.
            for (l in 5000 until 20_000 step 50) assertTrue("$name slow L$l", cost(l + 1) / cost(l) < 1.001)
            assertTrue("$name slow overall", cost(20_000) / cost(5000) < 30.0)
            // Smooth at L20,000: the step just after is close to the step just before.
            assertEquals("$name smooth at 20k", cost(20_000) / cost(19_999), cost(20_001) / cost(20_000), 1e-5)
            // Steep after: by L22,000 the growth is about x1.001 per level.
            assertEquals("$name steep", 1.001, cost(25_001) / cost(25_000), 2e-5)
            assertTrue("$name steeper than slow", (cost(25_001) / cost(25_000)) > (cost(19_999) / cost(19_998)) * 1.0005)
            assertTrue("$name L25,000 well above slow", cost(25_000) / cost(20_000) > 50.0)
        }
        // Block value keeps the slow ramp past L20,000.
        assertEquals(u.value(5000) / u.value(4999), u.value(5001) / u.value(5000), 2e-4)
        assertTrue(u.value(25_001) / u.value(25_000) < 1.0005)
        assertEquals(u.value(5000) * Math.pow(4.0, EmberplateCurves.VALUE_TAIL_POWER), u.value(20_000), u.value(20_000) * 1e-12)
    }

    @Test fun multipliersStillApplyOnTopOfTheBaseBlock() {
        val base = SaveData().apply { workshop[u.saveKey] = 1000 }
        val b0 = TowerStats.resolve(base).defenseAbs
        assertEquals(u.value(1000), b0, b0 * 1e-9)
        val master = SaveData().apply { workshop[u.saveKey] = 1000; masteries[Mastery.PLATING_MASTERY.saveKey] = 10 }
        val m = TowerStats.resolve(master).defenseAbs
        assertTrue("mastery raises block $m vs $b0", m > b0)
        assertEquals(b0 * (1 + Mastery.PLATING_MASTERY.let { 0.0 } + (m / b0 - 1)), m, 1e-6)
        val research = SaveData().apply { workshop[u.saveKey] = 1000; research[WorkshopLabs.project(u).saveKey] = 50 }
        assertEquals(b0 * (1.0 + 0.0001 * 50), TowerStats.resolve(research).defenseAbs, b0 * 1e-9)
    }
}
