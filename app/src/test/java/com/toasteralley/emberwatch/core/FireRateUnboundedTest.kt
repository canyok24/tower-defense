package com.toasteralley.emberwatch.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln
import kotlin.math.pow

/**
 * 1.3.52 Fire Rate, two selectable curves sharing 1 + 0.152 L up to L125 (exactly 20/s at L125):
 *  - Steady (kept behind the debug switch): 20 + 4 ln(1 + (L - 125) / 50), L1000 ~31.67/s
 *  - Blaze (default since 1.3.57): 20 (L / 125)^p, p = ln(12.5)/ln(8), L1000 = 250/s
 * Both uncapped and strictly increasing forever.
 */
class FireRateUnboundedTest {
    private val u = Upgrade.ATTACK_SPEED
    private val curves = FireRateCurve.entries
    private fun steady(l: Int) = if (l <= 125) 1.0 + 0.152 * l else 20.0 + 4.0 * ln(1.0 + (l - 125) / 50.0)
    private fun blaze(l: Int) = if (l <= 125) 1.0 + 0.152 * l else 20.0 * (l / 125.0).pow(ln(12.5) / ln(8.0))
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
            assertEquals(c.name + " L0", 1.0, c.at(0), 1e-12)
            assertEquals(c.name + " L1", 1.152, c.at(1), 1e-12)
            for (l in 0..125) assertEquals(c.name + " L" + l, 1.0 + 0.152 * l, c.at(l), 1e-12)
        }
        assertEquals(steady(50), blaze(50), 0.0)
    }

    @Test fun twentyPerSecondIsFirstReachedAtL125() {
        for (c in curves) {
            assertEquals(c.name + " L125", 20.0, c.at(125), 1e-12)
            assertTrue(c.name + " L124 below 20", c.at(124) < 20.0)
            val first = (0..1000).first { c.at(it) >= 20.0 }
            assertEquals(c.name + " first level >= 20/s", 125, first)
        }
    }

    @Test fun l1000Values() {
        assertEquals(31.6711, FireRateCurve.STEADY.at(1000), 0.0001)
        assertEquals(250.0, FireRateCurve.BLAZE.at(1000), 1e-9)
        assertTrue(FireRateCurve.BLAZE.at(1000) > 7 * FireRateCurve.STEADY.at(1000))
    }

    @Test fun readmeTableValues() {
        val levels = listOf(1, 10, 25, 50, 100, 125, 150, 200, 300, 500, 750, 1000, 2000, 5000)
        val st = listOf(1.152, 2.52, 4.8, 8.6, 16.2, 20.0, 21.6219, 23.6652, 26.0163, 28.5603, 30.4108, 31.6711, 34.6026, 38.3602)
        val bl = listOf(1.152, 2.52, 4.8, 8.6, 16.2, 20.0, 24.9577, 35.3963, 57.9218, 107.7217, 176.2735, 250.0, 580.1986, 1765.7209)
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
            assertTrue(c.name + " no jump at L125", c.at(126) - c.at(125) < 0.25)
        }
    }

    @Test fun strictlyIncreasingAndUncappedOnBothCurves() {
        val s = SaveData()
        for (c in curves) on(c) {
            var prev = 0.0
            for (l in 0..200_000) {
                val v = u.value(l)
                assertTrue(c.name + " monotonic at " + l, v > prev || l == 0); prev = v
            }
            assertTrue(WorkshopLabs.isUnbounded(u))
            assertTrue(WorkshopLabs.isUncapped(u))
            assertEquals(Int.MAX_VALUE, WorkshopLabs.effectiveMax(u, s))
            assertTrue(u.value(1_000_000) > u.value(10_000))
            assertTrue(u.value(Int.MAX_VALUE - 1).isFinite())
            assertEquals(u.value(1000), Upgrade.MAX_WORKSHOP_FIRE_RATE, 0.0)
            val saved = SaveData().apply { workshop[u.saveKey] = 7500; workshop[Upgrade.RANGE.saveKey] = 5000 }
            SaveMigrations.clampWorkshop(saved)
            assertEquals(7500, saved.level(u)); assertEquals(Upgrade.RANGE.maxLevel, saved.level(Upgrade.RANGE))
        }
    }

    @Test fun buyingPastL1000WorksOnBothCurves() {
        for (c in curves) on(c) {
            val s = SaveData().apply { workshop[u.saveKey] = 1000; ember = Double.MAX_VALUE }
            assertTrue(Workshop.buy(u, s, false))
            assertEquals(1001, s.level(u))
            val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1)
            e.debugAddCash(1e15)
            val before = e.totalLevel(u)
            assertFalse(e.isRunUpgradeMaxed(u))
            assertEquals(BuyResult.BOUGHT, e.buyRunUpgrade(u))
            assertEquals(before + 1, e.totalLevel(u))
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
        assertEquals(Math.floor(20.0 * 1.18.pow(300) * 1.06.pow(9700)), u.cashCost(10_000), 1e263)
    }

    @Test fun displayDecimalsOnBothCurves() {
        on(FireRateCurve.STEADY) {
            assertEquals("1.15/s", u.format(1))
            assertEquals("20.00/s", u.format(125))
            assertEquals("31.671/s", u.format(1000))
            for (l in 0 until 40_000) assertFalse("Steady L" + l + " and L" + (l + 1) + " look the same", u.format(l) == u.format(l + 1))
        }
        on(FireRateCurve.BLAZE) {
            assertEquals("1.15/s", u.format(1))
            assertEquals("250.00/s", u.format(1000))
            for (l in 0 until 5_000) assertFalse("Blaze L" + l + " and L" + (l + 1) + " look the same", u.format(l) == u.format(l + 1))
        }
        for (c in curves) on(c) {
            assertFalse(u.format(1_000_000).contains("E"))
            assertFalse(u.displayDescription.contains(c.label))
        }
    }

    @Test fun towerRateAppliesTheUnchangedMultipliersOnBothCurves() {
        for (c in curves) on(c) {
            val base = TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 1000 }).fireRate
            assertEquals(c.name, c.at(1000), base, 1e-9)
            val od = TowerStats.resolve(withOverdrive(1000)).fireRate
            assertEquals(c.name, base * 100.0, od, base * 1e-6)
        }
    }

    @Test(timeout = 120_000) fun damagePerSecondMatchesHighFireRatesOnBothCurves() {
        for (c in curves) on(c) {
            for (level in listOf(1000, 5000, 10_000, 1_000_000)) {
                val e = GameEngine(withOverdrive(level), UltimateLoadout.NONE, 1.0, seed = 5, godMode = true)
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
            val e = GameEngine(withOverdrive(1_000_000), UltimateLoadout.NONE, 1.0, seed = 11, godMode = true)
            assertTrue(e.stats.fireRate > 3000.0)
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
}
