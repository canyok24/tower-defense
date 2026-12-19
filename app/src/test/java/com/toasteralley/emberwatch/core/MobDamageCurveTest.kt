package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Steeper mob curves:
 *   damage 4 x w^0.8946 x 1.0005916^(w-1)    (Stage 1 Wave 100 ~ 261; Wave 20,000 ~ 3.86 billion)
 *   HP     6 x w^1.6087 x 1.0015147^(w-1)    (Stage 1 Wave 100 ~ 11,498; Wave 20,000 ~ 697 quintillion)
 */
class MobDamageCurveTest {
    @Test fun damageConstantsAndMilestones() {
        assertEquals(0.8946, WaveRules.DAMAGE_WAVE_EXPONENT, 0.0)
        assertEquals(1.0005916, WaveRules.DAMAGE_GROWTH, 0.0)
        assertEquals(4.00, WaveRules.damageScale(1), 0.005)
        assertEquals(31.55, WaveRules.damageScale(10), 0.005)
        assertEquals(136.32, WaveRules.damageScale(50), 0.005)
        assertEquals(261.03, WaveRules.damageScale(100), 0.005)
        assertEquals(1_395.49, WaveRules.damageScale(500), 0.005)
        assertEquals(3_487.03, WaveRules.damageScale(1_000), 0.005)
        assertEquals(156_734.62, WaveRules.damageScale(5_000), 0.005)
        assertEquals(5_606_987.64, WaveRules.damageScale(10_000), 0.005)
        assertEquals(3_859_735_036.58, WaveRules.damageScale(20_000), 0.5)
        assertTrue(WaveRules.damageScale(20_000) in 3.8e9..3.9e9)
        // Spiral Boss baseline damage is x25 the ellipse baseline (before the 0.12 enemy damage scale).
        assertEquals(96_493_375_914.49, WaveRules.damageScale(20_000) * MobProfiles.of(MobShape.SPIRAL).damage, 5.0)
    }

    @Test fun hpConstantsAndMilestones() {
        assertEquals(1.6087, WaveRules.HP_WAVE_EXPONENT, 0.0)
        assertEquals(1.0015147, WaveRules.HP_GROWTH, 0.0)
        assertEquals(6.0, WaveRules.hpScale(1), 1e-9)
        assertEquals(247.04, WaveRules.hpScale(10), 0.005)
        assertEquals(3_495.37, WaveRules.hpScale(50), 0.005)
        assertEquals(11_498.12, WaveRules.hpScale(100), 0.005)
        assertTrue(WaveRules.hpScale(100) in 11_400.0..12_000.0)
        assertEquals(280_537.58, WaveRules.hpScale(500), 0.005)
        assertEquals(1_823_568.46, WaveRules.hpScale(1_000), 0.005)
        assertEquals(10_343_504_731.29, WaveRules.hpScale(5_000), 1.0)
        assertEquals(61_034_504_152_742.56, WaveRules.hpScale(10_000), 5.0)
        assertEquals(6.9682524021e20, WaveRules.hpScale(20_000), 1e11)
        assertTrue(WaveRules.hpScale(20_000) in 6.9e20..7.0e20)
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
        assertEquals(1_628.90, StageDefinitions.hpMultFor(2), 0.01)
        assertEquals(1.0, StageDefinitions.damageMultFor(1), 0.0)
        assertEquals(55.47, StageDefinitions.damageMultFor(2), 0.01)
    }
}
