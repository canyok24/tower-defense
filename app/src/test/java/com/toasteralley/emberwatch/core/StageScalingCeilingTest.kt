package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/**
 * 1.3.24 scaling. Workshop Damage tops out near 1e7 and Hull near 1e9; research, perks, Mastery,
 * Overdrive and the Emberforge multiply on top (~x1e7). Enemies are anchored so the stage 25 wave-20,000
 * boss takes a fully researched tower about 30,000 hits (crits and Ultimate Weapons excluded).
 * Wave 20,000 is every stage's final milestone, not a cap: formulas keep going and stay finite.
 */
class StageScalingCeilingTest {
    private fun hpMult(stage: Int) = StageDefinitions.planned(stage).hpMult
    private fun damageMult(stage: Int) = StageDefinitions.planned(stage).damageMult
    private fun bossHp(stage: Int, wave: Int) = WaveRules.bossHealth(wave, hpMult(stage))
    private fun bossDamage(stage: Int, wave: Int) = WaveRules.bossDamage(wave, damageMult(stage), GameEngine.ENEMY_DAMAGE_SCALE)

    private fun fullyResearched(): TowerStats = TowerStats.resolve(SaveData().apply {
        for (u in Upgrade.entries) workshop[u.name] = u.maxLevel
        for (d in DiamondPerk.entries) perks[d.name] = d.maxLevel
        for (r in ResearchProject.entries) research[r.name] = r.maxLevel
        for (m in Mastery.entries) masteries[m.name] = m.maxLevel
        workshop[Upgrade.DAMAGE.name] = 11_000; workshop[Upgrade.HULL_INTEGRITY.name] = 11_000; workshop[Upgrade.PLATING.name] = 11_000
        enhancement = Enhancement.ENHANCEMENT_CAP
    })

    @Test fun waveFormulasMatchTheSpec() {
        assertEquals(6.0, WaveRules.hpScale(1), 1e-12)
        assertEquals(4.0, WaveRules.damageScale(1), 1e-12)
        val w = 5_000
        assertEquals(6.0 * Math.pow(w.toDouble(), 0.2577) * Math.pow(1.00002, w - 1.0), WaveRules.hpScale(w), WaveRules.hpScale(w) * 1e-12)
        assertEquals(4.0 * Math.pow(w.toDouble(), 0.2224) * Math.pow(1.00002, w - 1.0), WaveRules.damageScale(w), WaveRules.damageScale(w) * 1e-12)
        // Boss health multiplier is 30 x (1 + w/100): about x6,000 at wave 20,000.
        assertEquals(30.0 * 201, WaveRules.bossHealth(20_000, 1.0) / WaveRules.hpScale(20_000), 1e-6)
        assertEquals(0.5, MobProfiles.of(MobShape.SPIRAL).shield, 0.0)
    }

    @Test fun stageOneWaveOneStaysPlayable() {
        assertEquals(6.0, WaveRules.hpScale(1) * MobProfiles.of(MobShape.ELLIPSE).hp * hpMult(1), 1e-12)
        assertTrue(bossHp(1, 10) < 1_000)
    }

    private fun mobHp(stage: Int, wave: Int) = WaveRules.hpScale(wave) * MobProfiles.of(MobShape.ELLIPSE).hp * hpMult(stage)
    private fun mobDamage(stage: Int, wave: Int) =
        WaveRules.damageScale(wave) * MobProfiles.of(MobShape.ELLIPSE).damage * damageMult(stage) * GameEngine.ENEMY_DAMAGE_SCALE

    /** Wave 1 of stage N+1 is about 85% of stage N at its unlock wave, for health and damage, on all 24 steps. */
    @Test fun nextStageWaveOneIsSlightlyEasierThanTheUnlockWave() {
        for (n in 1..24) {
            val unlock = StageDefinitions.waveToUnlockNext(n)
            assertEquals(unlock, StageDefinitions.planned(n + 1).unlockWave)
            val hpRatio = mobHp(n + 1, 1) / mobHp(n, unlock)
            val dmgRatio = mobDamage(n + 1, 1) / mobDamage(n, unlock)
            assertTrue("S$n->S${n + 1} health ratio $hpRatio", hpRatio >= 0.80 && hpRatio <= 0.90)
            assertTrue("S$n->S${n + 1} damage ratio $dmgRatio", dmgRatio >= 0.80 && dmgRatio <= 0.90)
            // ...but every stage starts clearly harder than the one before.
            assertTrue("S${n + 1} W1 health", mobHp(n + 1, 1) >= 2.0 * mobHp(n, 1))
            assertTrue("S${n + 1} W1 damage", mobDamage(n + 1, 1) >= 2.0 * mobDamage(n, 1))
            // The boss waves follow the same ordering.
            assertTrue(bossHp(n + 1, 1) > bossHp(n, 1) && bossDamage(n + 1, 1) > bossDamage(n, 1))
        }
    }

    @Test fun stageStepsAreSetByTheUnlockWaves() {
        fun hpStep(n: Int) = hpMult(n + 1) / hpMult(n)
        fun dmgStep(n: Int) = damageMult(n + 1) / damageMult(n)
        for (n in 1..10) assertEquals(hpStep(1), hpStep(n), 1e-9)
        for (n in 11..15) assertEquals(hpStep(11), hpStep(n), 1e-9)
        for (n in 16..20) assertEquals(hpStep(16), hpStep(n), 1e-9)
        for (n in 21..24) assertEquals(hpStep(21), hpStep(n), 1e-9)
        assertTrue(hpStep(1) < hpStep(11) && hpStep(11) < hpStep(16) && hpStep(16) < hpStep(21))
        assertTrue(dmgStep(1) < dmgStep(11) && dmgStep(11) < dmgStep(16) && dmgStep(16) < dmgStep(21))
        assertEquals(2.79, hpStep(1), 0.02); assertEquals(5.14, hpStep(21), 0.05)
    }

    @Test fun wavesStillGrowInsideAStage() {
        assertTrue(WaveRules.hpScale(100) / WaveRules.hpScale(1) > 3.0)
        assertTrue(WaveRules.damageScale(100) / WaveRules.damageScale(1) > 2.5)
        assertTrue(WaveRules.hpScale(20_000) > 15 * WaveRules.hpScale(1))
    }

    @Test fun fullyResearchedTowerMatchesTheDesign() {
        val t = fullyResearched()
        println("FULL damage=%.3e health=%.3e plating=%.3e crit=%.2f super=%.2f".format(t.damage, t.maxHealth, t.defenseAbs, t.critFactor, t.superCritFactor))
        assertEquals(log10(2.07e14), log10(t.damage), 0.1)
        assertEquals(log10(2.05e16), log10(t.maxHealth), 0.1)
        assertEquals(log10(6e12), log10(t.defenseAbs), 0.05)
        assertEquals(50.0, t.critFactor, 1.0)
        assertEquals(10.0, t.superCritFactor, 0.5)
    }

    @Test fun stage25WaveTwentyThousandBossTakesAbout30000FullyResearchedHits() {
        val t = fullyResearched()
        val hp = bossHp(25, 20_000); val effective = hp * (1 + MobProfiles.of(MobShape.SPIRAL).shield)
        val hits = effective / t.damage
        println("S25 W20000 boss hp=%.3e dmg=%.3e hits=%.0f".format(hp, bossDamage(25, 20_000), hits))
        assertTrue("hits $hits", hits > 25_000 && hits < 35_000)
        // The boss hits for about 1/2000 of the fully researched health (before Barrier and Plating).
        assertEquals(log10(t.maxHealth / 2000), log10(bossDamage(25, 20_000)), 0.15)
    }

    @Test fun valuesStayFinitePastTheMilestoneOnStage25() {
        for (wave in listOf(20_001, 50_000, 100_000, 1_000_000, 20_000_000, Int.MAX_VALUE)) {
            val hp = bossHp(25, wave); val dmg = bossDamage(25, wave)
            assertTrue("hp finite at $wave", hp.isFinite() && hp > 0)
            assertTrue("damage finite at $wave", dmg.isFinite() && dmg > 0)
        }
        assertTrue(WaveRules.hpScale(100_000) > WaveRules.hpScale(20_000))
        assertEquals(Double.MAX_VALUE, WaveRules.hpScale(Int.MAX_VALUE), 0.0)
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
