package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 26, 2026: The Tower's Tier 1 curves x 0.99 through wave 1,000, anchored at Stage 1 Wave 20,000.
 * Previous steeper mob curves (kept as legacyHpScale / legacyDamageScale for the anchor and tail):
 *   damage 4 x w^0.8946 x 1.0005916^(w-1)    (Stage 1 Wave 100 ~ 261; Wave 20,000 ~ 3.86 billion)
 *   HP     6 x w^1.6087 x 1.0015147^(w-1)    (Stage 1 Wave 100 ~ 11,498; Wave 20,000 ~ 697 quintillion)
 */
class MobDamageCurveTest {
    /** Dec 26, 2026: waves 1-1,000 follow The Tower's Tier 1 attack x 0.99; the tail bends to the unchanged wave-20,000 anchor. */
    @Test fun damageConstantsAndMilestones() {
        assertEquals(0.8946, WaveRules.DAMAGE_WAVE_EXPONENT, 0.0)
        assertEquals(1.0005916, WaveRules.DAMAGE_GROWTH, 0.0)
        assertEquals(0.99, WaveRules.TOWER_EASE, 0.0)
        assertEquals(1_000, WaveRules.TOWER_FOLLOW_UNTIL)
        assertEquals(1.1641806, WaveRules.damageScale(1), 1e-6)
        assertEquals(4.7613127, WaveRules.damageScale(10), 1e-6)
        assertEquals(80.521179, WaveRules.damageScale(50), 1e-5)
        assertEquals(398.916786, WaveRules.damageScale(100), 1e-5)
        assertEquals(38_552.4596, WaveRules.damageScale(500), 1e-3)
        assertEquals(478_118.7545, WaveRules.damageScale(1_000), 1e-3)
        for (w in 1..1_000) assertEquals("wave $w", 0.99 * WaveRules.towerAttack(w), WaveRules.damageScale(w), WaveRules.damageScale(w) * 1e-12)
        assertEquals(5_596_006.975, WaveRules.damageScale(5_000), 0.01)
        assertEquals(56_510_850.44, WaveRules.damageScale(10_000), 0.1)
        // Stage 1 Wave 20,000 anchor unchanged: ~3.86 billion baseline damage.
        assertEquals(3_859_735_036.58, WaveRules.damageScale(20_000), 0.5)
        assertTrue(WaveRules.damageScale(20_000) in 3.8e9..3.9e9)
        // Boss baseline damage is x25 the Trooper baseline (before the 0.12 enemy damage scale).
        assertEquals(96_493_375_914.49, WaveRules.damageScale(20_000) * MobProfiles.of(MobShape.SPIRAL).damage, 5.0)
        for (w in 2..20_000) assertTrue("damage grows at wave $w", WaveRules.damageScale(w) > WaveRules.damageScale(w - 1))
    }

    /** Dec 26, 2026: waves 1-1,000 follow The Tower's Tier 1 health x 0.99; the tail bends to the unchanged wave-20,000 anchor. */
    @Test fun hpConstantsAndMilestones() {
        assertEquals(1.6087, WaveRules.HP_WAVE_EXPONENT, 0.0)
        assertEquals(1.0015147, WaveRules.HP_GROWTH, 0.0)
        assertEquals(2.3265, WaveRules.hpScale(1), 1e-9)
        assertEquals(18.173074, WaveRules.hpScale(10), 1e-5)
        assertEquals(472.69215, WaveRules.hpScale(50), 1e-4)
        assertEquals(4_321.04926, WaveRules.hpScale(100), 1e-4)
        assertEquals(4_479_993.155, WaveRules.hpScale(500), 1e-2)
        assertEquals(734_678_865.38, WaveRules.hpScale(1_000), 1.0)
        for (w in 1..1_000) assertEquals("wave $w", 0.99 * WaveRules.towerHealth(w), WaveRules.hpScale(w), WaveRules.hpScale(w) * 1e-12)
        assertEquals(8.8965120e11, WaveRules.hpScale(5_000), 1e5)
        assertEquals(1.1128534e15, WaveRules.hpScale(10_000), 1e8)
        // Stage 1 Wave 20,000 anchor unchanged: ~697 quintillion baseline HP.
        assertEquals(6.9682524021e20, WaveRules.hpScale(20_000), 1e11)
        assertTrue(WaveRules.hpScale(20_000) in 6.9e20..7.0e20)
        for (w in 2..20_000) assertTrue("HP grows at wave $w", WaveRules.hpScale(w) > WaveRules.hpScale(w - 1))
    }

    /** The Tower Tier 1 reference values used for the 1%-easier curve (Towerstats enemy stats formula). */
    @Test fun towerReferenceMatchesTowerstats() {
        assertEquals(2.35, WaveRules.towerHealth(1), 1e-9)
        assertEquals(1.17594, WaveRules.towerAttack(1), 1e-9)
        assertEquals(4_364.696, WaveRules.towerHealth(100), 1e-3)
        assertEquals(402.946, WaveRules.towerAttack(100), 1e-3)
    }

    /** In-run Cash per kill follows The Tower's base enemy cash value x 1.01. */
    @Test fun killCashFollowsTheTowerPlusOnePercent() {
        val table = mapOf(1 to 1.0, 9 to 1.0, 10 to 2.0, 100 to 11.0, 189 to 19.0, 190 to 20.0, 219 to 20.0,
            220 to 21.0, 300 to 25.0, 500 to 35.0, 1_000 to 60.0, 2_000 to 110.0, 5_000 to 260.0)
        for ((w, v) in table) {
            assertEquals("tower cash wave $w", v, WaveRules.towerCashBase(w), 0.0)
            assertEquals("cash wave $w", v * 1.01, WaveRules.cashScale(w), 1e-12)
        }
        assertEquals(1.01, WaveRules.TOWER_CASH_ADJUST, 0.0)
        for (w in 2..100_000) assertTrue("cash never drops at $w", WaveRules.cashScale(w) >= WaveRules.cashScale(w - 1))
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
        // Dec 26, 2026 Tower x 0.99 wave curve: Stage 2 step = 0.85 x hpScale(100) / hpScale(1).
        assertEquals(1_628.90, StageDefinitions.hpMultFor(2), 0.01)
        assertEquals(1.0, StageDefinitions.damageMultFor(1), 0.0)
        assertEquals(55.47, StageDefinitions.damageMultFor(2), 0.01)
    }
}
