package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.sqrt

/** Momentum (per-mob survival) + Emberwatch-native mass scaling on Repulse push distance and mob speed (Dec 23, 2026). */
class MomentumMassTest {
    private fun engine(wave: Int, repulse: Boolean = true) = GameEngine(
        SaveData().apply { if (repulse) workshop[Upgrade.REPULSE.saveKey] = Upgrade.REPULSE.maxLevel },
        UltimateLoadout.NONE, 1.0, stage = 1, startWave = wave, seed = 5, godMode = true,
    )

    private fun dist(e: GameEngine, m: Mob) = sqrt((m.x - e.towerX) * (m.x - e.towerX) + (m.y - e.towerY) * (m.y - e.towerY))

    /** Push distance of one Repulse push (as the Repulse hit path applies it) on a fresh mob of [shape]. */
    private fun repulsePush(e: GameEngine, shape: MobShape, spawnWave: Int? = null, boss: Boolean = false): Double {
        val m = if (boss) e.spawnBoss() else e.spawnMob(shape, 0.5f, e.towerY - 0.4f)
        if (spawnWave != null) m.inheritedSpawnWave = spawnWave
        val before = dist(e, m)
        e.knockBack(m, (e.stats.knockbackForce * e.repulseMomentumMassScale(m)).toFloat())
        val after = dist(e, m)
        e.mobs.clear()
        return (after - before).toDouble()
    }

    private fun plainPush(e: GameEngine, shape: MobShape): Double {
        val m = e.spawnMob(shape, 0.5f, e.towerY - 0.4f)
        val before = dist(e, m)
        e.knockBack(m, e.stats.knockbackForce.toFloat())
        val after = dist(e, m)
        e.mobs.clear()
        return (after - before).toDouble()
    }

    // ------------------------------------------------------------------ formulas
    @Test fun momentumPushIsFourPercentCompoundingPerWaveAlive() {
        for (n in listOf(0, 1, 2, 5, 10, 17, 25, 50, 100, 300)) {
            assertEquals("wavesAlive " + n, 0.96.pow(n), MomentumMass.momentumPushFactor(n), 1e-12)
        }
        assertEquals(0.6648, MomentumMass.momentumPushFactor(10), 1e-4)
        assertEquals(0.1299, MomentumMass.momentumPushFactor(50), 1e-4)
    }

    @Test fun momentumSpeedRampsThreePercentPerWaveAliveAndCapsAtThreeTimes() {
        assertEquals(1.0, MomentumMass.momentumSpeedFactor(0), 0.0)
        assertEquals(1.03, MomentumMass.momentumSpeedFactor(1), 1e-12)
        assertEquals(1.30, MomentumMass.momentumSpeedFactor(10), 1e-12)
        assertEquals(2.50, MomentumMass.momentumSpeedFactor(50), 1e-12)
        assertEquals(3.0, MomentumMass.momentumSpeedFactor(67), 1e-12)
        for (n in listOf(68, 100, 1_000, 1_000_000, Int.MAX_VALUE)) assertEquals(3.0, MomentumMass.momentumSpeedFactor(n), 0.0)
    }

    @Test fun extremeWavesAliveStayFiniteAndNonNegative() {
        for (n in listOf(-5, 0, 1_000, 100_000, 6_500_000, Int.MAX_VALUE)) {
            val p = MomentumMass.momentumPushFactor(n)
            val s = MomentumMass.momentumSpeedFactor(n)
            assertTrue("push " + n + " = " + p, p.isFinite() && p >= 0.0 && p <= 1.0)
            assertTrue("speed " + n + " = " + s, s.isFinite() && s >= 1.0 && s <= 3.0)
        }
        assertEquals(0.0, MomentumMass.momentumPushFactor(Int.MAX_VALUE), 0.0)
    }

    @Test fun wavesAliveCountsFromSpawnWaveAndDefaultsSafely() {
        assertEquals(0, MomentumMass.wavesAlive(50_000, 0))          // unset spawn wave: treated as just spawned
        assertEquals(0, MomentumMass.wavesAlive(50_000, -3))
        assertEquals(0, MomentumMass.wavesAlive(100, 100))
        assertEquals(0, MomentumMass.wavesAlive(100, 120))
        assertEquals(25, MomentumMass.wavesAlive(125, 100))
        assertEquals(Int.MAX_VALUE - 1, MomentumMass.wavesAlive(Int.MAX_VALUE, 1))
    }

    @Test fun archetypeMassByKind() {
        assertEquals(0.85, MomentumMass.archetypeMass(MobShape.PARALLELOGRAM), 0.0)
        assertEquals(1.0, MomentumMass.archetypeMass(MobShape.ELLIPSE), 0.0)
        assertEquals(2.0, MomentumMass.archetypeMass(MobShape.HEXAGON), 0.0)
        assertEquals(2.5, MomentumMass.archetypeMass(MobShape.OCTAGON), 0.0)
        assertEquals(3.0, MomentumMass.archetypeMass(MobShape.NONAGON), 0.0)
        assertEquals(3.5, MomentumMass.archetypeMass(MobShape.YIN_YANG), 0.0)
        assertEquals(3.5, MomentumMass.archetypeMass(MobShape.HOLLOW_EYE), 0.0)
        assertEquals(5.0, MomentumMass.archetypeMass(MobShape.SPIRAL, isBoss = true), 0.0)
        for (s in MobShape.entries) {
            val m = MomentumMass.archetypeMass(s)
            assertTrue(s.name + " mass " + m, m in 0.85..5.0)
        }
    }

    @Test fun waveMassCurveAtKeyWaves() {
        for (w in listOf(1, 50, 100, 200)) assertEquals("wave " + w, 1.0, MomentumMass.waveMass(w), 0.0)
        assertEquals(2.0, MomentumMass.waveMass(5_000), 1e-9)
        assertEquals(4.0, MomentumMass.waveMass(20_000), 1e-9)
        assertEquals(8.0, MomentumMass.waveMass(30_000), 1e-9)
        assertEquals(32.0, MomentumMass.waveMass(50_000), 1e-9)
        assertEquals(1024.0, MomentumMass.waveMass(100_000), 1e-6)
        var prev = 0.0
        for (w in 1..200_000 step 50) {
            val m = MomentumMass.waveMass(w)
            assertTrue("wave mass never falls at " + w, m >= prev)
            prev = m
        }
        for (w in listOf(1_000_000, 6_500_000, 1_000_000_000, Int.MAX_VALUE)) {
            val m = MomentumMass.waveMass(w)
            assertTrue("wave " + w + " mass " + m, m.isFinite() && m > 0.0)
            for (s in MobShape.entries) {
                val sc = MomentumMass.repulsePushScale(w, 1, s, s == MobShape.SPIRAL)
                assertTrue("scale " + w + " " + s + " = " + sc, !sc.isNaN() && sc >= 0.0 && sc.isFinite())
            }
        }
        println("WAVE_MASS " + listOf(1, 200, 500, 1_000, 5_000, 10_000, 20_000, 30_000, 50_000, 100_000, 6_500_000).joinToString { it.toString() + "=" + MomentumMass.waveMass(it) })
    }

    // ------------------------------------------------------------------ engine
    @Test fun spawnedMobsRecordTheirSpawnWave() {
        val e = engine(12_345)
        val m = e.spawnMob(MobShape.ELLIPSE)
        assertEquals(12_345, m.spawnWave)
        assertEquals(12_345, e.spawnBoss().spawnWave)
        // unset spawn wave (older in-memory state) behaves as just spawned
        val legacy = Mob(m.look, m.profile, 1.0, 1.0, 0.5f, 0.2f, 0.1f, 0.03f, 1.0, 1.0)
        assertEquals(0, legacy.spawnWave)
        assertEquals(1.0, e.repulseMomentumMassScale(legacy) * MomentumMass.effectiveMass(MobShape.ELLIPSE, false, 12_345), 1e-9)
    }

    @Test fun earlyGamePushAndSpeedAreVirtuallyUnchanged() {
        for (w in listOf(1, 50, 100, 200)) {
            val e = engine(w)
            for (shape in listOf(MobShape.ELLIPSE)) {
                val plain = plainPush(e, shape)
                val scaled = repulsePush(e, shape)
                assertEquals("wave " + w + " " + shape, plain, scaled, plain * 1e-5)
            }
            // light mob is pushed a bit further, armored a bit less, but within the archetype range
            assertTrue(repulsePush(e, MobShape.PARALLELOGRAM) > plainPush(e, MobShape.PARALLELOGRAM))
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.05f)
            assertEquals(1.0f, e.momentumSpeedFactor(m), 0f)
        }
    }

    @Test fun momentumCutsLivePushAndSpeedsUpTheMob() {
        val e = engine(300)
        val fresh = repulsePush(e, MobShape.ELLIPSE)
        for (n in listOf(1, 5, 10, 25, 50)) {
            val old = repulsePush(e, MobShape.ELLIPSE, spawnWave = 300 - n)
            assertEquals("wavesAlive " + n, 0.96.pow(n), old / fresh, 1e-4)
        }
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.05f)
        m.inheritedSpawnWave = 290
        assertEquals(1.30f, e.momentumSpeedFactor(m), 1e-6f)
        m.inheritedSpawnWave = 200
        assertEquals(3.0f, e.momentumSpeedFactor(m), 1e-6f)
    }

    @Test fun momentumSpeedMovesTheMobFurtherPerStep() {
        fun travel(spawnWave: Int): Float {
            val e = engine(300)
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.05f)
            m.inheritedSpawnWave = spawnWave
            val y0 = m.y
            e.step()
            return m.y - y0
        }
        val fresh = travel(300)
        val ten = travel(290)
        val capped = travel(100)
        assertTrue(fresh > 0f)
        assertEquals(1.30, (ten / fresh).toDouble(), 1e-3)
        assertEquals(3.0, (capped / fresh).toDouble(), 1e-3)
    }

    @Test fun massReducesLiveRepulsePush() {
        val early = engine(100)
        val base = repulsePush(early, MobShape.ELLIPSE)
        for (w in listOf(5_000, 20_000, 50_000, 100_000)) {
            val e = engine(w)
            val push = repulsePush(e, MobShape.ELLIPSE)
            assertEquals("wave " + w, 1.0 / MomentumMass.waveMass(w), push / base, 1e-3)
        }
        val e = engine(100)
        assertEquals(1.0 / 2.0, repulsePush(e, MobShape.HEXAGON) / base, 1e-3)
        assertEquals(1.0 / 0.85, repulsePush(e, MobShape.PARALLELOGRAM) / base, 1e-3)
        // boss: existing x0.2 resistance stays, then divided by boss mass 5
        val b = e.spawnBoss()
        val before = dist(e, b)
        e.knockBack(b, (e.stats.knockbackForce * e.repulseMomentumMassScale(b)).toFloat())
        assertEquals(0.2 / 5.0, (dist(e, b) - before).toDouble() / base, 1e-3)
    }

    @Test fun pulseKnockbackIsNotScaledByMomentumOrMass() {
        val e = engine(60_000)
        val m = e.spawnMob(MobShape.NONAGON, 0.5f, e.towerY - 0.4f)
        m.inheritedSpawnWave = 1
        val before = dist(e, m)
        e.knockBack(m, 0.06f)
        assertEquals(0.06, (dist(e, m) - before).toDouble(), 1e-5)
    }

    @Test fun wavesAliveGrowsAsWavesAdvanceAndSplitChildrenInherit() {
        val e = engine(1)
        val m = e.spawnMob(MobShape.CLOVER, 0.5f, 0.05f)
        m.hp = 1e300; m.shield = 0.0
        var steps = 0
        while (e.wave < 6 && steps < 12_000) { m.hp = 1e300; e.step(); steps++ }   // five 33.00 s wave cycles
        assertEquals(6, e.wave)
        assertEquals(5, MomentumMass.wavesAlive(e.wave, m.momentumSpawnWave))
        assertEquals(0.96.pow(5), MomentumMass.momentumPushFactor(MomentumMass.wavesAlive(e.wave, m.momentumSpawnWave)), 1e-12)
        m.hp = 0.0
        e.hit(m, 1e9, HitSource.OTHER, DamageKind.OTHER)
        val kids = e.mobs.filter { it.isChild }
        assertTrue("splitter split into children", kids.isNotEmpty())
        for (k in kids) assertEquals(1, k.momentumSpawnWave)
    }
}
