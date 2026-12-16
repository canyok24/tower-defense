package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln
import kotlin.math.pow

/** Fire Rate past L1000: no max level, no cap, logarithmic continuation matching value and slope at L1000. */
class FireRateUnboundedTest {
    private val u = Upgrade.ATTACK_SPEED
    private fun old(l: Int) = maxOf(1.0 + 0.039 * l, 1000.0.pow(l / 1000.0))
    private fun avgCrit(st: TowerStats): Double {
        val p = st.critChance.coerceIn(0.0, 1.0); val sc = st.superCritChance.coerceIn(0.0, 1.0)
        return (1 - p) + p * (1 - sc) * st.critFactor + p * sc * st.critFactor * st.superCritFactor
    }

    @Test fun levelsUpTo1000AreUnchanged() {
        for (l in 0..1000) assertEquals("L" + l, old(l), u.value(l), 0.0)
        assertEquals(1.0, u.value(0), 0.0)
        assertEquals(1000.0, u.value(1000), 1e-9)
    }

    @Test fun noMaxLevelAndNoCapPast1000() {
        val s = SaveData()
        assertTrue(WorkshopLabs.isUnbounded(u))
        assertEquals(Int.MAX_VALUE, WorkshopLabs.effectiveMax(u, s))
        assertTrue(WorkshopLabs.extendedValue(u, 1001) > 1000.0)
        assertTrue(u.value(1_000_000) > u.value(10_000))
        val hi = SaveData().apply { workshop[u.saveKey] = 100_000 }
        assertTrue(TowerStats.resolve(hi).fireRate > TowerStats.MAX_FIRE_RATE)
        val saved = SaveData().apply { workshop[u.saveKey] = 7500; workshop[Upgrade.RANGE.saveKey] = 5000 }
        SaveMigrations.clampWorkshop(saved)
        assertEquals(7500, saved.level(u)); assertEquals(Upgrade.RANGE.maxLevel, saved.level(Upgrade.RANGE))
    }

    @Test fun buyingPastTheOldCapWorks() {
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

    @Test fun strictlyIncreasingAndContinuousAt1000() {
        var prev = 0.0
        for (l in 0..200_000) {
            val v = u.value(l)
            assertTrue("monotonic at " + l, v > prev || l == 0); prev = v
        }
        assertEquals(ln(1000.0), u.value(1001) - 1000.0, 0.01)
        val incoming = 1000.0 - old(999)
        val outgoing = u.value(1001) - u.value(1000)
        assertEquals(incoming, outgoing, incoming * 0.005)
    }

    @Test fun perLevelGainsDiminishBeyond1000() {
        var prevGain = Double.MAX_VALUE
        for (l in 1000 until 100_000) {
            val gain = u.value(l + 1) - u.value(l)
            assertTrue("gain positive at " + l, gain > 0.0)
            assertTrue("gain diminishes at " + l, gain < prevGain)
            prevGain = gain
        }
        val k = 1000.0 * ln(1000.0)
        for (l in listOf(1001, 5000, 10_000, 1_000_000)) assertEquals("L" + l, 1000.0 + k * ln(l / 1000.0), u.value(l), 1e-9)
    }

    @Test fun costsStayFiniteAndMonotonicForever() {
        for (l in listOf(1, 100, 1000, 5000, 10_000, 11_000, 11_001, 100_000, 1_000_000, Int.MAX_VALUE - 1)) {
            assertTrue("ember L" + l, u.emberCost(l).isFinite() && u.emberCost(l) > 0)
            assertTrue("cash L" + l, u.cashCost(l).isFinite() && u.cashCost(l) > 0)
        }
        assertEquals(Math.floor(30.0 * 1.15.pow(300) * 1.05.pow(9700)), u.emberCost(10_000), 1e220)
        assertEquals(Math.floor(20.0 * 1.18.pow(300) * 1.06.pow(9700)), u.cashCost(10_000), 1e263)
        var pe = 0.0; var pc = 0.0
        for (l in 0..12_000) {
            assertTrue("ember mono " + l, u.emberCost(l) >= pe); pe = u.emberCost(l)
            assertTrue("cash mono " + l, u.cashCost(l) >= pc); pc = u.cashCost(l)
        }
        println("costs: " + listOf(1, 100, 1000, 5000, 10_000, 100_000).map { "L" + it + " ember=" + u.emberCost(it) + " cash=" + u.cashCost(it) })
        println("rates: " + listOf(1, 100, 1000, 5000, 10_000).map { "L" + it + "=" + u.value(it) })
    }

    @Test fun bigValuesDisplayCompactly() {
        assertEquals("1000.00/s", u.format(1000))
        assertFalse(u.format(10_000).contains("E"))
        println("display: " + listOf(1, 100, 1000, 5000, 10_000, 1_000_000).map { "L" + it + "=" + u.format(it) })
    }

    @Test(timeout = 120_000) fun damagePerSecondMatchesVeryHighFireRates() {
        for (level in listOf(1000, 5000, 10_000, 1_000_000)) {
            val s = SaveData().apply { workshop[u.saveKey] = level }
            val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 5, godMode = true)
            val rate = e.stats.fireRate
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f)
            var dealt = 0.0
            repeat(60 * 10) {
                for (o in e.mobs) if (o !== m) o.alive = false
                m.alive = true; m.hp = 1e15; m.shield = 0.0
                e.step()
                dealt += 1e15 - m.hp
            }
            val expected = rate * 10 * e.effectiveDamage * avgCrit(e.stats)
            println("L" + level + " rate=" + rate + " dealt=" + dealt + " expected=" + expected + " shots=" + e.shotsFired)
            assertEquals("DPS at L" + level, expected, dealt, expected * 0.01)
            assertEquals("shots at L" + level, rate * 10, e.shotsFired.toDouble(), rate * 10 * 0.001 + 2)
            assertTrue(e.shots.isEmpty())
        }
    }

    @Test(timeout = 120_000) fun extremeRateWithManyEnemiesStaysFast() {
        val s = SaveData().apply { workshop[u.saveKey] = 1_000_000; research[ResearchProject.OD_FIRE_RATE.saveKey] = 1000 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 11, godMode = true)
        assertTrue(e.stats.fireRate > 1e6)
        repeat(200) {
            val a = it * 0.6283f
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + kotlin.math.cos(a) * (0.1f + (it % 5) * 0.08f), e.towerY + kotlin.math.sin(a) * (0.1f + (it % 5) * 0.08f))
            m.hp = 1e15; m.shield = 0.0
        }
        val t0 = System.nanoTime()
        repeat(10_000) { for (m in e.mobs) { m.hp = 1e15; m.alive = true }; e.step() }
        val ms = (System.nanoTime() - t0) / 1e6
        println("extreme perf ms=" + ms + " rate=" + e.stats.fireRate + " shots=" + e.shotsFired)
        assertTrue("took " + ms + " ms", ms < 30_000)
        assertEquals(e.stats.fireRate * 10_000 / 60, e.shotsFired.toDouble(), e.stats.fireRate * 10_000 / 60 * 0.001)
    }
}
