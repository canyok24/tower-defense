package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Steeper mob curves:
 *   damage 4 x w^0.90 x 1.0003444^(w-1)      (Stage 1 Wave 100 ~ 261; Wave 20,000 ~ 29.1 million)
 *   HP     6 x w^1.6375 x 1.0001747^(w-1)    (Stage 1 Wave 100 ~ 11,499; Wave 20,000 ~ 2.18 billion)
 */
class MobDamageCurveTest {
    @Test fun damageConstantsAndMilestones() {
        assertEquals(0.90, WaveRules.DAMAGE_WAVE_EXPONENT, 0.0)
        assertEquals(1.0003444, WaveRules.DAMAGE_GROWTH, 0.0)
        assertEquals(4.00, WaveRules.damageScale(1), 0.005)
        assertEquals(31.87, WaveRules.damageScale(10), 0.005)
        assertEquals(137.55, WaveRules.damageScale(50), 0.005)
        assertEquals(261.13, WaveRules.damageScale(100), 0.005)
        assertEquals(1_275.72, WaveRules.damageScale(500), 0.005)
        assertEquals(2_827.85, WaveRules.damageScale(1_000), 0.005)
        assertEquals(47_721.03, WaveRules.damageScale(5_000), 0.005)
        assertEquals(498_153.45, WaveRules.damageScale(10_000), 0.005)
        assertEquals(29_089_940.25, WaveRules.damageScale(20_000), 0.005)
        // Spiral Boss baseline damage is x25 the ellipse baseline (before the 0.12 enemy damage scale).
        assertEquals(727_248_506.14, WaveRules.damageScale(20_000) * MobProfiles.of(MobShape.SPIRAL).damage, 0.5)
    }

    @Test fun hpConstantsAndMilestones() {
        assertEquals(1.6375, WaveRules.HP_WAVE_EXPONENT, 0.0)
        assertEquals(1.0001747, WaveRules.HP_GROWTH, 0.0)
        assertEquals(6.0, WaveRules.hpScale(1), 1e-9)
        assertEquals(260.82, WaveRules.hpScale(10), 0.005)
        assertEquals(3_663.80, WaveRules.hpScale(50), 0.005)
        assertEquals(11_499.05, WaveRules.hpScale(100), 0.005)
        assertTrue(WaveRules.hpScale(100) in 11_400.0..12_000.0)
        assertEquals(584_036.52, WaveRules.hpScale(1_000), 0.005)
        assertEquals(122_101_663.24, WaveRules.hpScale(10_000), 0.05)
        assertEquals(2_179_236_638.08, WaveRules.hpScale(20_000), 0.5)
    }

    @Test fun stageMultipliersStayFiniteOnStagesOneToTwentyFive() {
        var prevDmg = 0.0
        var prevHp = 0.0
        for (n in 1..25) {
            val hm = StageDefinitions.planned(n).hpMult
            assertTrue("stage $n hp mult finite: $hm", hm.isFinite() && hm > 0)
            assertTrue("stage $n hp grows", hm > prevHp)
            prevHp = hm
            val m = StageDefinitions.planned(n).damageMult
            assertTrue("stage $n damage mult finite: $m", m.isFinite() && m > 0)
            assertTrue("stage $n damage grows", m > prevDmg)
            prevDmg = m
            for (wave in listOf(1, 100, 20_000, 1_000_000, Int.MAX_VALUE)) {
                val bh = WaveRules.bossHealth(wave, hm)
                assertTrue("stage $n wave $wave boss hp finite", bh.isFinite() && bh > 0)
                val d = WaveRules.bossDamage(wave, m, GameEngine.ENEMY_DAMAGE_SCALE)
                assertTrue("stage $n wave $wave boss damage finite", d.isFinite() && d > 0)
                assertTrue(WaveRules.finite(WaveRules.hpScale(wave) * hm).isFinite())
                assertTrue(WaveRules.finite(WaveRules.damageScale(wave) * m).isFinite())
            }
        }
        assertEquals(1.0, StageDefinitions.hpMultFor(1), 0.0)
        assertEquals(1_629.03, StageDefinitions.hpMultFor(2), 0.01)
        assertEquals(1.0, StageDefinitions.damageMultFor(1), 0.0)
        assertEquals(55.49, StageDefinitions.damageMultFor(2), 0.01)
    }
}
