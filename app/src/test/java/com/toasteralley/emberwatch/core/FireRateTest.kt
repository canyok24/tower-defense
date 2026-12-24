package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fire Rate, Blaze (default) and Steady curves, dialed back to 12/s at L125; resolved in batches above 60 shots/s. */
class FireRateTest {
    @Test fun bothCurvesShareTheEarlyClimbAndReach12AtL125() {
        try {
            for (c in FireRateCurve.entries) {
                FireRateCurves.selected = c
                assertEquals(0.75, Upgrade.ATTACK_SPEED.value(0), 1e-12)
                var prev = 0.0
                // Dec 23, 2026 redesign: strictly rising up to the max level L200 (50/s), flat after it.
                for (l in 0..5000) {
                    val v = Upgrade.ATTACK_SPEED.value(l)
                    if (l <= 200) assertTrue(c.name + " monotonic at $l", v > prev || l == 0) else assertEquals(c.name + " flat at $l", 50.0, v, 1e-12)
                    prev = v
                    if (l <= 125) assertEquals(0.75 + 0.09 * l, v, 1e-9)
                }
                assertEquals(c.name, 12.0, Upgrade.ATTACK_SPEED.value(125), 1e-12)
                assertEquals(c.name, c.at(1000), Upgrade.ATTACK_SPEED.value(1000), 0.0)
            }
        } finally { FireRateCurves.selected = FireRateCurves.DEFAULT }
    }

    @Test fun batchedFireDealsPerShotDamageTimesRate() {
        val s = SaveData().apply { workshop[Upgrade.ATTACK_SPEED.saveKey] = 1000; research[ResearchProject.OD_FIRE_RATE.saveKey] = 1000 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val rate = e.stats.fireRate
        assertTrue(rate > GameEngine.BATCH_FIRE_RATE)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f)
        m.hp = 1e12; m.shield = 0.0
        val perShot = e.effectiveDamage
        val crit = 1 + e.stats.critChance * (e.stats.critFactor - 1)
        repeat(60 * 10) { for (o in e.mobs) if (o !== m) o.alive = false; e.step() }
        val dealt = 1e12 - m.hp
        val expected = rate * 10 * perShot * crit
        assertEquals("damage over 10 s", expected, dealt, expected * 0.03)
        assertTrue("no projectile objects in batch mode", e.shots.isEmpty())
        assertTrue(e.streamTimer > 0f)
    }

    @Test fun lowRatesStillUseIndividualProjectiles() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f); m.hp = 1e12
        repeat(30) { e.step() }
        assertTrue(e.effectiveFireRate <= GameEngine.BATCH_FIRE_RATE)
        assertTrue("0.75 shots/s base rate", e.shotsFired in 0..2)
    }

    @Test(timeout = 120_000) fun tenThousandTicksAtHighFireRateWith200EnemiesIsFast() {
        val s = SaveData().apply { workshop[Upgrade.ATTACK_SPEED.saveKey] = 1000; research[ResearchProject.OD_FIRE_RATE.saveKey] = 1000; workshop[Upgrade.SPLASH.saveKey] = 60; workshop[Upgrade.BOUNCE_SHOT.saveKey] = 60; workshop[Upgrade.MULTISHOT.saveKey] = 110 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 11, godMode = true)
        val field = ArrayList<Mob>()
        repeat(200) {
            val a = it * 0.6283f
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + kotlin.math.cos(a) * (0.1f + (it % 5) * 0.08f), e.towerY + kotlin.math.sin(a) * (0.1f + (it % 5) * 0.08f))
            m.hp = 1e15; m.shield = 0.0; field += m
        }
        val t0 = System.nanoTime()
        repeat(10_000) { e.step() }
        val ms = (System.nanoTime() - t0) / 1e6
        println("10,000 ticks @${e.stats.fireRate} shots/s, 200 enemies: ${"%.0f".format(ms)} ms, shots=${e.shotsFired}")
        assertTrue("took $ms ms", ms < 30_000)
        assertEquals("shots over 10,000 ticks", e.stats.fireRate * 10_000 / 60, e.shotsFired.toDouble(), e.stats.fireRate * 10_000 / 60 * 0.02)
        assertTrue(e.shots.isEmpty())
    }
}
