package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Hollow Eye (Dec 22, 2026): from wave 1,000, one at a time, hovers at range, ~5 s charge, beam past Wall / Barrier / Emberplate. */
class HollowEyeTest {
    private fun engine(stage: Int = 1, wave: Int = 1000, defenses: Boolean = false) = GameEngine(SaveData().apply {
        if (defenses) {
            workshop[Upgrade.BARRIER.saveKey] = Upgrade.BARRIER.maxLevel
            workshop[Upgrade.PLATING.saveKey] = Upgrade.PLATING.maxLevel
            workshop[Upgrade.FORTIFICATION.saveKey] = Upgrade.FORTIFICATION.maxLevel
            workshop[Upgrade.REPULSE.saveKey] = Upgrade.REPULSE.maxLevel
        }
    }, UltimateLoadout.NONE, 1.0, stage = stage, startWave = wave, seed = 7, godMode = !defenses)

    private fun eyes(e: GameEngine) = e.mobs.filter { it.alive && it.look.shape == MobShape.HOLLOW_EYE }

    @Test fun profileAndCodex() {
        val p = MobProfiles.of(MobShape.HOLLOW_EYE)
        assertEquals(EliteTier.HIGH, p.eliteTier)
        assertTrue(p.ranged)
        assertTrue(p.damage > 1.0)
        assertEquals("Hollow Eye", MobShape.HOLLOW_EYE.label)
        assertFalse(MobShape.HOLLOW_EYE in MobShape.SPAWNABLE)
        assertTrue(MobShape.HOLLOW_EYE in MobShape.RANKED)
        assertEquals(21, MobShape.entries.size)
        assertEquals(21, Stats.CODEX_SIZE)
        val l = LifetimeStats()
        for (s in MobShape.entries) l.codex[s.ordinal]
    }

    @Test fun neverBeforeWaveOneThousandAndNeverInTheNormalPool() {
        for (stage in 1..5) {
            val e = engine(stage, 1)
            var steps = 0
            while (e.wave < 1000 && steps < 60 * 60 * 2000) {
                e.step(); steps++
                if (steps % 30 == 0) e.mobs.clear()
                // The step that reaches wave 1000 may spawn the first Hollow Eye; only waves before 1000 are checked.
                if (e.wave < 1000) assertTrue("stage " + stage + " wave " + e.wave, eyes(e).isEmpty())
            }
            assertEquals(1000, e.wave)
        }
        for (w in listOf(1000, 5000, 30000)) repeat(20_000) { assertTrue(WaveRules.pickShape(w, kotlin.random.Random(it)) != MobShape.HOLLOW_EYE) }
    }

    @Test fun oneAtATimeOnEveryStageAndRespawnsAfterDeath() {
        for (stage in 1..5) {
            val e = engine(stage, 1000)
            var maxSeen = 0
            repeat(60 * 120) {
                e.step()
                maxSeen = maxOf(maxSeen, eyes(e).size)
            }
            assertEquals("stage " + stage, 1, maxSeen)
            val eye = eyes(e).single()
            e.hit(eye, 1e300, HitSource.TOWER, DamageKind.TOWER, 0, 1)
            assertFalse("dies to regular damage", eye.alive)
            var back = false
            println("EYE after kill: alive=" + eye.alive + " inList=" + e.mobs.contains(eye) + " wave=" + e.wave + " mobs=" + e.mobs.size)
            repeat(60 * 12) { e.step(); if (eyes(e).isNotEmpty()) back = true }
            assertTrue("stage " + stage + " respawn", back)
            assertTrue(eyes(e).size <= 1)
        }
    }

    @Test fun hoversAtRangeAndChargesAboutFiveSecondsThenFires() {
        val e = engine()
        var eye: Mob? = null
        repeat(60 * 120) { if (eye == null) { e.step(); eye = eyes(e).firstOrNull { it.engaged } } }
        val m = eye!!
        val d = hypot(m.x - e.towerX, m.y - e.towerY)
        assertTrue("hover distance " + d, d > GameEngine.TOWER_RADIUS + m.radius * 2)
        val beams0 = e.hollowEyeBeams
        var chargeSteps = 0
        var maxCharge = 0f
        while (e.hollowEyeBeams == beams0 && chargeSteps < 60 * 30) {
            maxCharge = maxOf(maxCharge, m.eyeCharge)
            e.step(); chargeSteps++
        }
        val secs = chargeSteps / 60f
        println("HOLLOW EYE first beam after " + secs + " s engaged, peak charge " + maxCharge + ", hover " + d)
        assertTrue(e.hollowEyeBeams > beams0)
        assertTrue("charge visible", maxCharge > 0.9f)
        // Next full cycle is about 5 s.
        val b1 = e.hollowEyeBeams
        var n = 0
        while (e.hollowEyeBeams == b1 && n < 60 * 30) { e.step(); n++ }
        println("HOLLOW EYE cycle " + n / 60f + " s")
        assertEquals(5f, n / 60f, 0.2f)
    }

    @Test fun beamGoesPastWallBarrierAndEmberplate() {
        val e = engine(defenses = true)
        assertTrue(e.wallUp)
        assertTrue(e.stats.defense > 0 || e.stats.defenseAbs > 0)
        var eye: Mob? = null
        repeat(60 * 120) { if (eye == null) { e.step(); eye = eyes(e).firstOrNull() } }
        val m = eye!!
        val raw = m.damage
        var wall = e.wallHp
        var h0 = e.health
        e.hurtTower(raw, false, m)
        val beamLoss = h0 - e.health
        assertEquals("wall untouched by beam", wall, e.wallHp, 1e-9)
        assertEquals("beam hits hull in full", raw, beamLoss, raw * 1e-9)
        // A plain contact hit of the same size loses something to the defenses.
        val other = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.2f)
        h0 = e.health; wall = e.wallHp
        e.hurtTower(raw, false, other)
        val plainLoss = h0 - e.health
        println("HOLLOW EYE beam loss " + beamLoss + " plain loss " + plainLoss + " wall " + wall + " -> " + e.wallHp)
        assertTrue(plainLoss < beamLoss || e.wallHp < wall)
    }

    @Test fun repulsePushesItAndHighTierNegatesThirtyPercent() {
        val e = engine(defenses = true)
        var pushed = 0
        val n = 30_000
        repeat(n) {
            val m = e.spawnMob(MobShape.HOLLOW_EYE, 0.5f, 0.3f)
            m.hp = 1e300; m.shield = 0.0
            val y0 = m.y
            e.hit(m, 1.0, HitSource.TOWER, DamageKind.TOWER, 0, 1)
            if (m.y < y0 - 1e-6f || m.x != 0.5f) pushed++
            e.mobs.clear()
        }
        val share = pushed.toDouble() / n
        val expected = e.stats.knockbackChance * 0.7
        println("HOLLOW EYE push share " + share + " expected " + expected)
        assertTrue(share > 0)
        assertEquals(expected, share, 0.012)
    }
}
