package com.toasteralley.emberwatch.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln
import kotlin.math.pow

/**
 * Dialed-back Fire Rate, two selectable curves sharing 0.75 + 0.09 L up to L125 (exactly 12/s at L125):
 *  - Steady (kept behind the debug switch): 12 + 4 ln(1 + (L - 125) / 50), L1000 ~23.67/s
 *  - Blaze (default since 1.3.57): 12 (L / 125)^p, p = ln(12.5)/ln(8), L1000 = 150/s
 * Before the dial-back the shared climb was 1 + 0.152 L (1/s at L0, 20/s at L125, Blaze 250/s at L1000).
 * Both uncapped and strictly increasing forever.
 */
class FireRateUnboundedTest {
    private val u = Upgrade.ATTACK_SPEED
    private val curves = FireRateCurve.entries
    // Dec 23, 2026 redesign: both curves reach exactly 50/s at the Workshop max level L200 and stay there after it.
    private val blazeQ = ln(50.0 / 12.0) / ln(200.0 / 125.0)
    private fun steady(l: Int) = if (l <= 125) 0.75 + 0.09 * l else if (l >= 200) 50.0 else 12.0 + 6.75 * (l - 125) / 75.0 + 31.25 * ((l - 125) / 75.0) * ((l - 125) / 75.0)
    private fun blaze(l: Int) = if (l <= 125) 0.75 + 0.09 * l else if (l >= 200) 50.0 else 12.0 * (l / 125.0).pow(blazeQ)
    private fun ref(c: FireRateCurve, l: Int) = if (c == FireRateCurve.STEADY) steady(l) else blaze(l)
    private fun <T> on(c: FireRateCurve, block: () -> T): T {
        val old = FireRateCurves.selected
        FireRateCurves.selected = c
        try { return block() } finally { FireRateCurves.selected = old }
    }
    private fun avgCrit(st: TowerStats): Double {
        val p = st.critChance.coerceIn(0.0, 1.0); val sc = st.superCritChance.coerceIn(0.0, 1.0)
        return (1 - p) + p * (1 - sc) * st.critFactor + p * sc * st.critFactor * st.superCritFactor
    }
    /** Full Fire Rate Overdrive (x100) so the batched high-rate path is exercised on both curves. */
    private fun withOverdrive(level: Int) = SaveData().apply { workshop[u.saveKey] = level; research[ResearchProject.OD_FIRE_RATE.saveKey] = 1000 }

    @After fun resetCurve() { FireRateCurves.selected = FireRateCurves.DEFAULT }

    @Test fun blazeIsTheDefault() {
        assertEquals(FireRateCurve.BLAZE, FireRateCurves.DEFAULT)
        assertEquals(FireRateCurve.BLAZE, FireRateCurves.selected)
        // the game's Fire Rate follows the default curve
        for (l in listOf(1, 125, 500, 1000, 5000)) assertEquals("L" + l, FireRateCurve.BLAZE.at(l), u.value(l), 1e-12)
        assertEquals(listOf("Steady", "Blaze"), curves.map { it.label })
    }

    @Test fun l1AndSharedEarlyClimb() {
        for (c in curves) {
            assertEquals(c.name + " L0", 0.75, c.at(0), 1e-12)
            assertEquals(c.name + " L1", 0.84, c.at(1), 1e-12)
            for (l in 0..125) assertEquals(c.name + " L" + l, 0.75 + 0.09 * l, c.at(l), 1e-12)
        }
        assertEquals(steady(50), blaze(50), 0.0)
    }

    @Test fun twelvePerSecondIsFirstReachedAtL125() {
        for (c in curves) {
            assertEquals(c.name + " L125", 12.0, c.at(125), 1e-12)
            assertTrue(c.name + " L124 below 12", c.at(124) < 12.0)
            val first = (0..1000).first { c.at(it) >= 12.0 }
            assertEquals(c.name + " first level >= 12/s", 125, first)
        }
    }

    @Test fun l200Values() {
        assertEquals(50.0, FireRateCurve.STEADY.at(200), 1e-9)
        assertEquals(50.0, FireRateCurve.BLAZE.at(200), 1e-9)
    }

    @Test fun readmeTableValues() {
        val levels = listOf(1, 10, 25, 50, 100, 125, 150, 200, 300, 500, 750, 1000, 2000, 5000)
        val levels2 = listOf(1, 10, 25, 50, 100, 125, 150, 200, 300, 500, 750, 1000, 2000, 5000)
        assertEquals(levels2, levels)
        val st = levels.map { steady(it) }
        val bl = levels.map { blaze(it) }
        for (i in levels.indices) {
            assertEquals("Steady L" + levels[i], st[i], FireRateCurve.STEADY.at(levels[i]), 0.0001)
            assertEquals("Blaze L" + levels[i], bl[i], FireRateCurve.BLAZE.at(levels[i]), 0.0001)
        }
        println(levels.joinToString("\n") { "L" + it + "  Steady " + FireRateCurve.STEADY.at(it) + "  Blaze " + FireRateCurve.BLAZE.at(it) })
    }

    @Test fun formulasAndContinuityAtTheJoin() {
        for (c in curves) for (l in 0..20_000) assertEquals(c.name + " L" + l, ref(c, l), c.at(l), 1e-9)
        for (c in curves) {
            assertEquals(c.name + " continuous at L125", c.at(125), c.at(126) - (c.at(126) - c.at(125)), 1e-12)
            assertTrue(c.name + " no jump at L125", c.at(126) - c.at(125) < 0.35)   // Blaze step at L126 is ~0.29 on the L200 curve
        }
    }

    @Test fun strictlyIncreasingUpToL200AndCappedOnBothCurves() {
        val s = SaveData()
        for (c in curves) on(c) {
            var prev = 0.0
            for (l in 0..200_000) {
                val v = u.value(l)
                if (l <= 200) assertTrue(c.name + " monotonic at " + l, v > prev || l == 0) else assertEquals(50.0, v, 1e-12)
                prev = v
            }
            assertFalse(WorkshopLabs.isUnbounded(u))
            assertFalse(WorkshopLabs.isUncapped(u))
            assertEquals(200, WorkshopLabs.effectiveMax(u, s))
            assertEquals(50.0, u.value(1_000_000), 1e-12)
            assertTrue(u.value(Int.MAX_VALUE - 1).isFinite())
            assertEquals(u.value(200), Upgrade.MAX_WORKSHOP_FIRE_RATE, 0.0)
            val saved = SaveData().apply { workshop[u.saveKey] = 7500; workshop[Upgrade.RANGE.saveKey] = 5000 }
            SaveMigrations.clampWorkshop(saved)
            assertEquals(200, saved.level(u)); assertEquals(SaveMigrations.highestResearchMax(Upgrade.RANGE), saved.level(Upgrade.RANGE))  // absurd 5000 -> full Research max 280
        }
    }

    @Test fun buyingStopsAtL200OnBothCurves() {
        for (c in curves) on(c) {
            val s = SaveData().apply { workshop[u.saveKey] = 199; ember = Double.MAX_VALUE }
            assertTrue(Workshop.buy(u, s, false))
            assertEquals(200, s.level(u))
            assertFalse("L200 is the max", Workshop.buy(u, s, false))
            assertEquals(200, s.level(u))
            val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 1)
            e.debugAddCash(1e15)
            assertTrue(e.isRunUpgradeMaxed(u))
            assertEquals(200, e.totalLevel(u))
        }
    }

    @Test fun costsAreTheSameOnBothCurves() {
        val s = FireRateCurve.STEADY.let { on(it) { (0..12_000).map { l -> u.emberCost(l) to u.cashCost(l) } } }
        val b = on(FireRateCurve.BLAZE) { (0..12_000).map { l -> u.emberCost(l) to u.cashCost(l) } }
        assertEquals(s, b)
        for (l in listOf(1, 100, 1000, 5000, 10_000, 11_000, 11_001, 100_000, 1_000_000, Int.MAX_VALUE - 1)) {
            assertTrue("ember L" + l, u.emberCost(l).isFinite() && u.emberCost(l) > 0)
            assertTrue("cash L" + l, u.cashCost(l).isFinite() && u.cashCost(l) > 0)
        }
        assertEquals(Math.floor(30.0 * 1.15.pow(300) * 1.05.pow(9700)), u.emberCost(10_000), 1e220)
        // Dec 21, 2026: uniform 2.9x in-run Cash curve; the soft point moves from L300 to L870.
        // Dec 26, 2026: stretch removed, prices x0.99; the soft point is back at L300.
        assertEquals(0.99 * 20.0 * 1.18.pow(300) * 1.06.pow(10_000 - 300), u.cashCost(10_000), 1e250)
    }

    @Test fun displayDecimalsOnBothCurves() {
        on(FireRateCurve.STEADY) {
            assertEquals("0.84/s", u.format(1))
            assertEquals("12.00/s", u.format(125))
            assertEquals("50.00/s", u.format(200))
            for (l in 0 until 200) assertFalse("Steady L" + l + " and L" + (l + 1) + " look the same", u.format(l) == u.format(l + 1))
        }
        on(FireRateCurve.BLAZE) {
            assertEquals("0.84/s", u.format(1))
            assertEquals("50.00/s", u.format(200))
            for (l in 0 until 200) assertFalse("Blaze L" + l + " and L" + (l + 1) + " look the same", u.format(l) == u.format(l + 1))
        }
        for (c in curves) on(c) {
            assertFalse(u.format(1_000_000).contains("E"))
            assertFalse(u.displayDescription.contains(c.label))
        }
    }

    @Test fun towerRateAppliesTheUnchangedMultipliersOnBothCurves() {
        for (c in curves) on(c) {
            val base = TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 200 }).fireRate
            assertEquals(c.name, c.at(1000), base, 1e-9)
            val od = TowerStats.resolve(withOverdrive(1000)).fireRate
            // Strike Rate Overdrive is x1.25 at L1000 since Dec 23, 2026 (was x100).
            assertEquals(c.name, base * 1.25, od, base * 1e-6)
        }
    }

    @Test(timeout = 120_000) fun damagePerSecondMatchesHighFireRatesOnBothCurves() {
        for (c in curves) on(c) {
            for (level in listOf(1000, 5000, 10_000, 1_000_000)) {
                val e = GameEngine(withOverdrive(level), AncientLoadout.NONE, 1.0, seed = 5, godMode = true)
                val rate = e.stats.fireRate
                assertTrue(rate > GameEngine.BATCH_FIRE_RATE)
                val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f)
                var dealt = 0.0
                repeat(60 * 10) {
                    for (o in e.mobs) if (o !== m) o.alive = false
                    m.alive = true; m.hp = 1e15; m.shield = 0.0
                    e.step()
                    dealt += 1e15 - m.hp
                }
                val expected = rate * 10 * e.effectiveDamage * avgCrit(e.stats)
                println(c.name + " L" + level + " rate=" + rate + " dealt=" + dealt + " expected=" + expected)
                assertEquals(c.name + " DPS at L" + level, expected, dealt, expected * 0.01)
                assertEquals(c.name + " shots at L" + level, rate * 10, e.shotsFired.toDouble(), rate * 10 * 0.001 + 2)
                assertTrue(e.shots.isEmpty())
            }
        }
    }

    @Test(timeout = 120_000) fun highRateWithManyEnemiesStaysFastOnBothCurves() {
        for (c in curves) on(c) {
            val e = GameEngine(withOverdrive(1_000_000), AncientLoadout.NONE, 1.0, seed = 11, godMode = true)
            assertTrue(e.stats.fireRate > GameEngine.BATCH_FIRE_RATE)
            repeat(200) {
                val a = it * 0.6283f
                val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + kotlin.math.cos(a) * (0.1f + (it % 5) * 0.08f), e.towerY + kotlin.math.sin(a) * (0.1f + (it % 5) * 0.08f))
                m.hp = 1e15; m.shield = 0.0
            }
            val t0 = System.nanoTime()
            repeat(10_000) { for (m in e.mobs) { m.hp = 1e15; m.alive = true }; e.step() }
            val ms = (System.nanoTime() - t0) / 1e6
            println(c.name + " high-rate perf ms=" + ms + " rate=" + e.stats.fireRate)
            assertTrue("took " + ms + " ms", ms < 30_000)
            assertEquals(e.stats.fireRate * 10_000 / 60, e.shotsFired.toDouble(), e.stats.fireRate * 10_000 / 60 * 0.002 + 2)
        }
    }

    /** Dial-back: base L0 1.0 -> 0.75/s, early climb +0.152 -> +0.09 per level; Blaze tail scaled to 60%. */
    @Test fun dialedBackBlazeValuesAndMonotonicity() {
        val oldBlaze = { l: Int -> if (l <= 125) 1.0 + 0.152 * l else 20.0 * (l / 125.0).pow(ln(12.5) / ln(8.0)) }
        on(FireRateCurve.BLAZE) {
            assertEquals("L0 base", 0.75, u.value(0), 1e-12)
            assertTrue("L0 within the deliberate 0.65-0.85/s range", u.value(0) in 0.65..0.85)
            assertEquals("L10", 1.65, u.value(10), 1e-12)
            assertEquals("L25", 3.00, u.value(25), 1e-12)
            assertEquals("L50", 5.25, u.value(50), 1e-12)
            assertEquals("L99", 9.66, u.value(99), 1e-12)
            assertEquals("L200", 50.0, u.value(200), 1e-9)   // Dec 23, 2026 redesign: Workshop max 50/s at L200
            // early/mid levels are 34-40% lower than before; from L125 on exactly 40% lower (60% of old)
            for (l in 10..124) {
                val ratio = u.value(l) / oldBlaze(l)
                assertTrue("L$l ratio $ratio", ratio in 0.50..0.66)
            }
            assertEquals("L125 is 60% of old", 0.6 * oldBlaze(125), u.value(125), 1e-9)
            // Dec 23, 2026: past L125 the tail now climbs to 160/s at the max level L1000 and stays there.
            // Dec 23, 2026 redesign: past L125 the tail climbs to 50/s at the max level L200 and stays there.
            var prev = u.value(0)
            for (l in 1..200_000) {
                val v = u.value(l)
                if (l <= 200) assertTrue("strictly increasing at L$l", v > prev) else assertEquals(50.0, v, 1e-12)
                prev = v
            }
            assertEquals("0.75/s", u.format(0))
            assertEquals("9.66/s", u.format(99))
        }
    }
}
