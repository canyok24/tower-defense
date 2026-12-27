package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Past wave 20,000 enemy health and damage double every 50 waves, smooth per wave, on every stage.
 * Wave 20,000 keeps the old curve values exactly. Nothing may become Infinity or NaN.
 */
class HellScalingTest {
    private fun oldHp(w: Int) = 6.0 * w.toDouble().pow(1.6087) * 1.0015147.pow(w - 1.0)
    private fun oldDmg(w: Int) = 4.0 * w.toDouble().pow(0.8946) * 1.0005916.pow(w - 1.0)
    private val waves = listOf(20_001, 20_050, 21_000, 25_000, 67_539, 100_000)

    @Test fun wavesUpToTwentyThousandAreUnchanged() {
        // Dec 26, 2026: waves 1-19,999 follow The Tower x 0.99 curve (see MobDamageCurveTest); the previous curves stay as the legacy anchor.
        for (w in 1..20_000) {
            assertEquals("legacy hp " + w, oldHp(w), WaveRules.legacyHpScale(w), oldHp(w) * 1e-12)
            assertEquals("legacy dmg " + w, oldDmg(w), WaveRules.legacyDamageScale(w), oldDmg(w) * 1e-12)
        }
        for (w in 1..1_000) {
            assertEquals("hp " + w, 0.99 * WaveRules.towerHealth(w), WaveRules.hpScale(w), WaveRules.hpScale(w) * 1e-12)
            assertEquals("dmg " + w, 0.99 * WaveRules.towerAttack(w), WaveRules.damageScale(w), WaveRules.damageScale(w) * 1e-12)
        }
        assertEquals(6.9682524021e20, WaveRules.hpScale(20_000), 1e11)
        assertEquals(3_859_735_036.58, WaveRules.damageScale(20_000), 0.5)
    }

    @Test fun pastTwentyThousandDoublesEveryFiftyWaves() {
        assertEquals(20_000, WaveRules.HELL_START_WAVE)
        assertEquals(50.0, WaveRules.HELL_DOUBLE_EVERY_WAVES, 0.0)
        for (w in waves) {
            val f = 2.0.pow((w - 20_000) / 50.0)
            val hp = WaveRules.hpScale(20_000) * f
            val dmg = WaveRules.damageScale(20_000) * f
            if (hp < Double.MAX_VALUE) assertEquals("hp " + w, hp, WaveRules.hpScale(w), hp * 1e-9)
            if (dmg < Double.MAX_VALUE) assertEquals("dmg " + w, dmg, WaveRules.damageScale(w), dmg * 1e-9)
        }
        // Smooth: one wave is 2^(1/50), and 50 waves is exactly x2.
        assertEquals(2.0.pow(1.0 / 50), WaveRules.hpScale(20_001) / WaveRules.hpScale(20_000), 1e-9)
        assertEquals(2.0, WaveRules.hpScale(20_050) / WaveRules.hpScale(20_000), 1e-9)
        assertEquals(2.0, WaveRules.damageScale(25_050) / WaveRules.damageScale(25_000), 1e-9)
        assertEquals(1024.0, WaveRules.damageScale(20_500) / WaveRules.damageScale(20_000), 1e-6)
        // Continuous at 20,000 and strictly increasing afterwards.
        assertTrue(WaveRules.hpScale(20_001) > WaveRules.hpScale(20_000))
        for (w in 20_001 until 40_000) assertTrue("hp grows at " + w, WaveRules.hpScale(w) >= WaveRules.hpScale(w - 1))
    }

    @Test fun everyStageUsesTheSameHellCurve() {
        for (stage in 1..5) {
            val sd = StageDefinitions.get(stage)
            for (w in waves) {
                val e = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, stage = stage, startWave = w, seed = 7, godMode = true)
                val m = e.spawnMob(MobShape.ELLIPSE)
                val prof = WaveRules.veteran(MobProfiles.of(MobShape.ELLIPSE), m.statWave)
                val expHp = WaveRules.finiteProduct(WaveRules.hpScale(m.statWave), prof.hp, sd.hpMult)
                assertEquals("S" + stage + " W" + w, expHp, m.maxHp, expHp * 1e-9)
                val expDmg = WaveRules.finiteProduct(WaveRules.damageScale(m.statWave), prof.damage, sd.damageMult, GameEngine.ENEMY_DAMAGE_SCALE)
                assertEquals("S" + stage + " W" + w, expDmg, m.damage, expDmg * 1e-9)
                assertTrue(m.maxHp.isFinite() && m.damage.isFinite() && m.shield.isFinite())
                val b = e.spawnBoss()
                assertTrue(b.maxHp.isFinite() && b.maxHp > 0 && b.damage.isFinite() && b.shield.isFinite())
                assertEquals(WaveRules.bossHealth(w, sd.hpMult), b.maxHp, 0.0)
                // Boss keeps its extra (1 + w/100) health factor on top.
                if (b.maxHp < Double.MAX_VALUE / 2) assertEquals(30.0 * (1 + w / 100.0), b.maxHp / (WaveRules.hpScale(w) * sd.hpMult), 1e-6)
            }
        }
    }

    @Test fun extremeWavesStayFiniteAndClamped() {
        for (w in listOf(67_539, 100_000, 1_000_000, Int.MAX_VALUE)) {
            for (stage in 1..5) {
                val sd = StageDefinitions.get(stage)
                for (shape in MobShape.SPAWNABLE) {
                    val e = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, stage = stage, startWave = w, seed = 3, godMode = true)
                    val m = e.spawnMob(shape)
                    val vals = listOf(m.maxHp, m.hp, m.shield, m.maxShield, m.damage, WaveRules.finiteSum(m.hp, m.shield))
                    assertTrue("S" + stage + " W" + w + " " + shape + " " + vals, vals.all { it.isFinite() && it >= 0.0 && it <= Double.MAX_VALUE })
                }
                val bh = WaveRules.bossHealth(w, sd.hpMult)
                assertTrue(bh.isFinite() && bh > 0)
            }
        }
        assertEquals(Double.MAX_VALUE, WaveRules.hpScale(Int.MAX_VALUE), 0.0)
        assertEquals(Double.MAX_VALUE, WaveRules.damageScale(Int.MAX_VALUE), 0.0)
        // Overflowing intermediate products with a later factor below 1: clamped only when the true product overflows.
        assertEquals(Double.MAX_VALUE, WaveRules.finiteProduct(Double.MAX_VALUE, Double.MAX_VALUE, 0.12), 0.0)
        assertEquals(Double.MAX_VALUE, WaveRules.finiteProduct(1e308, 1e308, 0.12), 0.0)
        assertEquals(1.2e100, WaveRules.finiteProduct(1e150, 1e150, 1.2e-200), 1e86)
        assertEquals(Double.MAX_VALUE, WaveRules.finiteSum(Double.MAX_VALUE, Double.MAX_VALUE), 0.0)
    }

    /** Where each value first reaches Double.MAX_VALUE (printed for the report, asserted finite just before). */
    @Test fun clampWaves() {
        fun first(f: (Int) -> Double): Int {
            var w = 20_001
            while (w < 1_000_000 && !(f(w) >= Double.MAX_VALUE)) w++
            return w
        }
        for (stage in listOf(1, 5)) {
            val sd = StageDefinitions.get(stage)
            val basic = MobProfiles.of(MobShape.ELLIPSE)
            val rows = linkedMapOf(
                "hpScale" to { w: Int -> WaveRules.hpScale(w) },
                "damageScale" to { w: Int -> WaveRules.damageScale(w) },
                "basic hp" to { w: Int -> WaveRules.finiteProduct(WaveRules.hpScale(w), basic.hp, sd.hpMult) },
                "nonagon hp+shield" to { w: Int -> val h = WaveRules.finiteProduct(WaveRules.hpScale(w), 12.0, sd.hpMult); WaveRules.finiteSum(h, WaveRules.finite(h * 1.0)) },
                "elite hp+shield" to { w: Int -> val h = WaveRules.finiteProduct(WaveRules.hpScale(w), 25.0, sd.hpMult); WaveRules.finiteSum(h, WaveRules.finite(h * 1.5)) },
                "boss hp" to { w: Int -> WaveRules.bossHealth(w, sd.hpMult) },
                "boss hp+shield" to { w: Int -> val h = WaveRules.bossHealth(w, sd.hpMult); WaveRules.finiteSum(h, WaveRules.finite(h * 0.5)) },
                "basic damage landed" to { w: Int -> WaveRules.finiteProduct(WaveRules.damageScale(w), 1.0, sd.damageMult, 0.12) },
                "boss damage landed" to { w: Int -> WaveRules.bossDamage(w, sd.damageMult, 0.12) },
            )
            for ((k, f) in rows) {
                val c = first(f)
                println("CLAMP stage " + stage + " " + k + " first clamps at wave " + c)
                // Landed damage carries x0.12: once damageScale is clamped, the landed value tops out at 0.12 x MAX.
                assertTrue(k, f(c - 1).isFinite() && (f(c) == Double.MAX_VALUE || c == 1_000_000))
            }
        }
    }

    @Test fun clampedMobsSurviveHitsCounterfireDrainAndFormatting() {
        for (stage in listOf(1, 5)) for (w in listOf(67_539, 100_000)) {
            val save = SaveData().apply {
                workshop[Upgrade.COUNTERFIRE.saveKey] = Upgrade.COUNTERFIRE.maxLevel
                workshop[Upgrade.DRAIN.saveKey] = Upgrade.DRAIN.maxLevel
            }
            val e = GameEngine(save, AncientLoadout.NONE, 1.0, stage = stage, startWave = w, seed = 5)
            val m = e.spawnMob(MobShape.YIN_YANG, 0.5f, 0.3f)
            val before = m.hp
            e.hit(m, 1e300, HitSource.TOWER, DamageKind.TOWER)
            assertTrue(m.alive)
            assertTrue(m.hp.isFinite() && m.shield.isFinite())
            e.hurtTower(m.damage, false, m)
            val b = e.spawnBoss()
            e.hurtTower(b.damage, false, b)
            repeat(60 * 5) { if (!e.gameOver) e.step() }
            val rs = e.runStats
            val stats = listOf(rs.damageDealt, rs.damageTaken, rs.damageBlocked, rs.overkill, rs.healDrain, e.health)
            assertTrue("S" + stage + " W" + w + " " + stats, stats.all { it.isFinite() })
            for (v in listOf(m.maxHp, m.shield, b.maxHp, b.damage, rs.damageDealt)) {
                val s = NumberFormat.compact(v)
                assertTrue(s, !s.contains("inf") && !s.contains("NaN"))
            }
            // Saving the stats must not fail on a non-finite number.
            save.lifetime.toJson().toString()
            assertTrue(before > 0)
        }
    }

    @Test fun reportTable() {
        for (w in listOf(20_000, 20_050, 20_500, 21_000, 25_000, 67_539)) {
            val hp = WaveRules.hpScale(w)
            val bh = WaveRules.bossHealth(w, 1.0)
            val d = WaveRules.damageScale(w) * GameEngine.ENEMY_DAMAGE_SCALE
            val bd = WaveRules.bossDamage(w, 1.0, GameEngine.ENEMY_DAMAGE_SCALE)
            println("TABLE S1 W" + w + " basicHp=" + hp + " bossHp=" + bh + " basicLanded=" + d + " bossLanded=" + bd +
                " basicLandedFmt=" + NumberFormat.compact(d) + " bossHpFmt=" + NumberFormat.compact(bh))
        }
    }
}
