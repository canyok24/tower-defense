package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** 1.3.16: Fire Rate 1/s -> 1000/s at L1000, resolved in batches above 60 shots/s. */
class FireRateTest {
    @Test fun curveHitsTheCapAndNeverNerfsEarlyLevels() {
        assertEquals(1.0, Upgrade.ATTACK_SPEED.value(0), 1e-12)
        assertEquals(1000.0, Upgrade.ATTACK_SPEED.value(1000), 1e-9)
        assertEquals(1000.0, Upgrade.MAX_WORKSHOP_FIRE_RATE, 0.0)
        var prev = 0.0
        for (l in 0..1000) {
            val v = Upgrade.ATTACK_SPEED.value(l)
            assertTrue("monotonic at $l", v >= prev); prev = v
            assertTrue("never below the old linear ramp at $l", v >= 1.0 + 0.039 * l - 1e-9)
            assertEquals(maxOf(1.0 + 0.039 * l, 1000.0.pow(l / 1000.0)), v, 1e-9)
        }
        // values quoted in the README
        val table = mapOf(1 to 1.039, 100 to 4.9, 250 to 10.75, 500 to 31.62, 750 to 177.83, 1000 to 1000.0)
        for ((l, v) in table) assertEquals("L$l", v, Upgrade.ATTACK_SPEED.value(l), v * 0.005)
    }

    @Test fun batchedFireDealsPerShotDamageTimesRate() {
        val s = SaveData().apply { workshop[Upgrade.ATTACK_SPEED.saveKey] = 1000 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f)
        m.hp = 1e12; m.shield = 0.0
        val perShot = e.effectiveDamage
        val crit = 1 + e.stats.critChance * (e.stats.critFactor - 1)
        repeat(60 * 10) { for (o in e.mobs) if (o !== m) o.alive = false; e.step() }
        val dealt = 1e12 - m.hp
        val expected = 1000.0 * 10 * perShot * crit
        assertEquals("damage over 10 s", expected, dealt, expected * 0.03)
        assertTrue("no projectile objects in batch mode", e.shots.isEmpty())
        assertTrue(e.streamTimer > 0f)
    }

    @Test fun lowRatesStillUseIndividualProjectiles() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f); m.hp = 1e12
        repeat(30) { e.step() }
        assertTrue(e.effectiveFireRate <= GameEngine.BATCH_FIRE_RATE)
        assertTrue("1 shot/s base rate", e.shotsFired in 1..2)
    }

    @Test(timeout = 120_000) fun tenThousandTicksAt1000ShotsPerSecondWith200EnemiesIsFast() {
        val s = SaveData().apply { workshop[Upgrade.ATTACK_SPEED.saveKey] = 1000; workshop[Upgrade.SPLASH.saveKey] = 60; workshop[Upgrade.BOUNCE_SHOT.saveKey] = 60; workshop[Upgrade.MULTISHOT.saveKey] = 110 }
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
        println("10,000 ticks @1000 shots/s, 200 enemies: ${"%.0f".format(ms)} ms, shots=${e.shotsFired}")
        assertTrue("took $ms ms", ms < 30_000)
        assertEquals("shots over 10,000 ticks", 1000.0 * 10_000 / 60, e.shotsFired.toDouble(), 1000.0 * 10_000 / 60 * 0.02)
        assertTrue(e.shots.isEmpty())
    }
}
