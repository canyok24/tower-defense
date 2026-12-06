package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/**
 * 25-stage scaling plan. Wave 20,000 is every stage's final milestone, not a cap: the formulas keep
 * going afterwards and stay finite so endless runs are stable.
 */
class StageScalingCeilingTest {
    // The same functions the engine's spawnBoss uses (stage multipliers computed straight from the 56x / 68x ladder).
    private fun bossHp(stage: Int, wave: Int) = WaveRules.bossHealth(wave, hpMult(stage))
    private fun bossDamage(stage: Int, wave: Int) = WaveRules.bossDamage(wave, damageMult(stage), GameEngine.ENEMY_DAMAGE_SCALE)
    private fun hpMult(stage: Int) = Math.pow(StageDefinitions.HP_STAGE_STEP, stage - 1.0)
    private fun damageMult(stage: Int) = Math.pow(StageDefinitions.DAMAGE_STAGE_STEP, stage - 1.0)

    @Test fun plannedStagesAreTwentyFive() {
        assertEquals(25, StageDefinitions.PLANNED_STAGE_COUNT)
        assertEquals(20_000, StageDefinitions.FINAL_MILESTONE_WAVE)
    }

    @Test fun waveFormulasMatchTheSpec() {
        assertEquals(6.0, WaveRules.hpScale(1), 1e-12)
        assertEquals(4.0, WaveRules.damageScale(1), 1e-12)
        val w = 5_000
        assertEquals(6.0 * (1 + 0.22 * (w - 1)) * Math.pow(1.00099, w - 1.0), WaveRules.hpScale(w), WaveRules.hpScale(w) * 1e-12)
        assertEquals(4.0 * (1 + 0.12 * (w - 1)) * Math.pow(1.00087, w - 1.0), WaveRules.damageScale(w), WaveRules.damageScale(w) * 1e-12)
    }

    @Test fun stage25WaveTwentyThousandBossIsAboutE59HealthAndE56Damage() {
        assertEquals(59.1, log10(bossHp(25, 20_000)), 1.0)
        println("S25 W20000 boss hp=%.3e dmg=%.3e".format(bossHp(25, 20_000), bossDamage(25, 20_000)))
        assertEquals(56.0, log10(bossDamage(25, 20_000)), 1.0)
    }

    @Test fun stage5WaveTwentyThousandBossIsAboutE24Health() {
        assertEquals(24.1, log10(bossHp(5, 20_000)), 1.0)
        assertEquals(19.3, log10(bossDamage(5, 20_000)), 1.0)
    }

    @Test fun stageMultipliersLadderUpEvenly() {
        for (s in 1..4) {
            val a = StageDefinitions.get(s); val b = StageDefinitions.get(s + 1)
            assertEquals(56.0, b.hpMult / a.hpMult, 1e-9 * 56)
            assertEquals(68.0, b.damageMult / a.damageMult, 1e-9 * 68)
        }
    }

    @Test fun valuesStayFinitePastTheMilestoneOnStage25() {
        for (wave in listOf(20_001, 50_000, 100_000, 500_000, 2_000_000, Int.MAX_VALUE)) {
            val hp = bossHp(25, wave); val dmg = bossDamage(25, wave)
            assertTrue("hp finite at $wave", hp.isFinite() && !hp.isNaN() && hp > 0)
            assertTrue("damage finite at $wave", dmg.isFinite() && !dmg.isNaN() && dmg > 0)
            assertTrue(WaveRules.hpScale(wave).isFinite() && WaveRules.damageScale(wave).isFinite())
        }
        assertTrue(WaveRules.hpScale(100_000) > WaveRules.hpScale(20_000))
        assertEquals(Double.MAX_VALUE, WaveRules.hpScale(Int.MAX_VALUE), 0.0)  // clamped, never Infinity
        assertEquals(Double.MAX_VALUE, WaveRules.finite(Double.POSITIVE_INFINITY), 0.0)
        assertEquals(Double.MAX_VALUE, WaveRules.finite(Double.NaN), 0.0)
    }

    @Test fun nothingCapsTheWaveAtTheMilestone() {
        val s = SaveData()
        Stages.recordWave(s, 1, 20_000)
        assertTrue(Stages.isComplete(s, 1))
        Stages.recordWave(s, 1, 123_456)
        assertEquals(123_456, Stages.best(s, 1))
        RunRewards.applyRunEnd(s, waveReached = 200_001, stage = 1)
        assertEquals(200_000, Stages.best(s, 1))
    }
}
