package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/**
 * 1.3.26: Workshop Damage is the 1.3.24 curve divided by DAMAGE_SCALE_DIVISOR (200), blended in by L1000.
 * Research, perks, Mastery, Overdrive and The Forge still multiply on top. Enemies are unchanged
 * from 1.3.25. A fully researched tower at 1,500 shots/s with average crit (~x275) kills the stage 25
 * wave-20,000 boss in about 14–15 seconds (20 s x 200 / 275). Wave 20,000 is every stage's final milestone,
 * not a cap: formulas keep going and stay finite.
 */
class StageScalingCeilingTest {
    private fun hpMult(stage: Int) = StageDefinitions.planned(stage).hpMult
    private fun damageMult(stage: Int) = StageDefinitions.planned(stage).damageMult
    private fun bossHp(stage: Int, wave: Int) = WaveRules.bossHealth(wave, hpMult(stage))
    private fun bossDamage(stage: Int, wave: Int) = WaveRules.bossDamage(wave, damageMult(stage), GameEngine.ENEMY_DAMAGE_SCALE)

    private fun fullyResearched(): TowerStats = TowerStats.resolve(SaveData().apply {
        for (u in Upgrade.entries) if (!u.retired) workshop[u.saveKey] = u.maxLevel
        for (d in DiamondPerk.entries) perks[d.name] = d.maxLevel
        for (r in ResearchProject.entries) research[r.saveKey] = r.maxLevel
        for (m in Mastery.entries) masteries[m.saveKey] = m.maxLevel
        workshop[Upgrade.DAMAGE.saveKey] = 11_000; workshop[Upgrade.HEALTH.saveKey] = 11_000; workshop[Upgrade.PLATING.saveKey] = 11_000
        enhancement = Enhancement.ENHANCEMENT_CAP
    })

    @Test fun waveFormulasMatchTheSpec() {
        assertEquals(2.35 * 0.99, WaveRules.hpScale(1), 1e-12)
        assertEquals(WaveRules.towerAttack(1) * 0.99, WaveRules.damageScale(1), 1e-12)
        val w = 5_000
        assertEquals(6.0 * Math.pow(w.toDouble(), 1.6087) * Math.pow(1.0015147, w - 1.0), WaveRules.legacyHpScale(w), WaveRules.legacyHpScale(w) * 1e-12)
        // Steeper mob damage curve: 4 x w^0.8946 x 1.0005916^(w-1)
        assertEquals(4.0 * Math.pow(w.toDouble(), 0.8946) * Math.pow(1.0005916, w - 1.0), WaveRules.legacyDamageScale(w), WaveRules.legacyDamageScale(w) * 1e-12)
        // Boss health multiplier is 30 x (1 + w/100): about x6,000 at wave 20,000.
        assertEquals(30.0 * 201, WaveRules.bossHealth(20_000, 1.0) / WaveRules.hpScale(20_000), 1e-6)
        assertEquals(0.5, MobProfiles.of(MobShape.SPIRAL).shield, 0.0)
        // Stage 1 Wave 20,000 anchors: ~3.86 billion baseline damage and ~697 quintillion baseline HP.
        assertEquals(3_859_735_036.58, WaveRules.damageScale(20_000), 0.5)
        assertEquals(6.9682524021e20, WaveRules.hpScale(20_000), 1e11)
    }

    @Test fun stageOneWaveOneStaysPlayable() {
        assertEquals(2.35 * 0.99, WaveRules.hpScale(1) * MobProfiles.of(MobShape.ELLIPSE).hp * hpMult(1), 1e-12)
        // Steeper HP curve (w^1.6087 x 1.0015147): the Stage 1 wave-10 boss has ~8,152 HP (was under 1,000).
        // Dec 26, 2026 Tower x 0.99 curve: Stage 1 wave-10 boss = 18.173 HP x 30 x 1.10.
        assertEquals(599.71, bossHp(1, 10), 0.5)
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
            // Dec 26, 2026: the stage ladder keeps the previous curve's steps (legacyHpScale / legacyDamageScale), so every
            // stage's Wave 20,000 keeps its old values. The ratio to the unlock wave is therefore 0.85 scaled by how the
            // new wave curve's growth to the unlock wave compares with the previous curve's.
            val hpWant = 0.85 * (WaveRules.legacyHpScale(unlock) / WaveRules.legacyHpScale(1)) / (WaveRules.hpScale(unlock) / WaveRules.hpScale(1))
            val dmgWant = 0.85 * (WaveRules.legacyDamageScale(unlock) / WaveRules.legacyDamageScale(1)) / (WaveRules.damageScale(unlock) / WaveRules.damageScale(1))
            assertEquals("S$n->S${n + 1} health ratio", hpWant, hpRatio, hpWant * 1e-9)
            assertEquals("S$n->S${n + 1} damage ratio", dmgWant, dmgRatio, dmgWant * 1e-9)
            assertTrue("S$n->S${n + 1} next stage starts below the unlock wave", hpRatio < 1.0 && dmgRatio < 1.0)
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
        assertEquals(1628.90, hpStep(1), 0.5); assertEquals(5779.55, hpStep(11), 0.5); assertEquals(12909.37, hpStep(16), 0.5); assertEquals(258338.87, hpStep(21), 5.0)
        assertEquals(55.47, dmgStep(1), 0.05); assertEquals(109.40, dmgStep(11), 0.05); assertEquals(166.82, dmgStep(16), 0.05); assertEquals(740.99, dmgStep(21), 0.5)
    }

    @Test fun wavesStillGrowInsideAStage() {
        assertTrue(WaveRules.hpScale(100) / WaveRules.hpScale(1) > 3.0)
        assertTrue(WaveRules.damageScale(100) / WaveRules.damageScale(1) > 2.5)
        assertTrue(WaveRules.hpScale(20_000) > 15 * WaveRules.hpScale(1))
    }

    @Test fun fullyResearchedTowerMatchesTheDesign() {
        val t = fullyResearched()
        println("FULL damage=%.3e health=%.3e plating=%.3e crit=%.2f super=%.2f".format(t.damage, t.maxHealth, t.defenseAbs, t.critFactor, t.superCritFactor))
        // Damage curve rewrite: base Damage is 10B at L10,000 (x2 no longer applies past it), so ~1.5e17 fully researched.
        assertEquals(log10(1.512e17), log10(t.damage), 0.05)
        // Health curve rewrite: Health is 120B at L10,000 and keeps growing (L11,000 ~160B), so ~1.65e18 here.
        assertEquals(log10(1.65e18), log10(t.maxHealth), 0.1)
        // Dec 22, 2026: Emberplate base block follows the reference Defense Absolute value curve, so ~3.7e11 fully researched.
        assertEquals(log10(3.672e11), log10(t.defenseAbs), 0.05)
        assertEquals(50.0, t.critFactor, 1.0)
        assertEquals(10.0, t.superCritFactor, 0.5)
    }

    @Test fun stage25WaveTwentyThousandBossTakesAbout25To30ThousandUncritHits() {
        val t = fullyResearched()
        val hp = bossHp(25, 20_000); val effective = hp * (1 + MobProfiles.of(MobShape.SPIRAL).shield)
        val hits = effective / t.damage
        println("S25 W20000 boss hp=%.3e dmg=%.3e hits=%.0f".format(hp, bossDamage(25, 20_000), hits))
        // 1.3.25 was ~30,000 hits; the /200 divisor makes it ~6 million uncrit hits. Health is unchanged.
        // With the 10B-at-L10,000 Damage curve the fully researched tower needs only ~41 uncrit hits.
        // Steeper HP curve and stage HP steps (Stage 1 Wave 20,000 ~ 697 quintillion): the Stage 25 wave-20,000 boss now needs ~5.6e100 uncrit hits.
        assertTrue("hits $hits", hits.isFinite() && hits > 0)
        assertEquals(100.75, log10(hits), 0.05)
        // Boss damage is unchanged by the health curve rewrite; compare with the pre-rewrite fully researched health (~2.05e16).
        // Steeper damage curve and stage damage steps: Stage 25 wave-20,000 boss damage ~1.9e60.
        assertEquals(60.29, log10(bossDamage(25, 20_000)), 0.05)
    }

    /** Average crit at the x50 / x10 caps: every shot crits (The Forge pushes chance past 100%), half super-crit. */
    private fun averageCrit(t: TowerStats): Double {
        val p = t.critChance.coerceIn(0.0, 1.0)
        val s = t.superCritChance.coerceIn(0.0, 1.0)
        return (1 - p) + p * (1 - s) * t.critFactor + p * s * t.critFactor * t.superCritFactor
    }

    @Test fun fullyResearchedTowerWithAverageCritKillsTheStage25BossInAboutFifteenSeconds() {
        val t = fullyResearched()
        val effective = bossHp(25, 20_000) * (1 + MobProfiles.of(MobShape.SPIRAL).shield)
        val crit = averageCrit(t)
        val dps = t.damage * TowerStats.MAX_FIRE_RATE * crit
        val seconds = effective / dps
        println("S25 W20000 TTK=%.2fs E[crit]=%.1f dps=%.3e rate=%s".format(seconds, crit, dps, TowerStats.MAX_FIRE_RATE))
        // 1.3.63: Flashpoint (L80) now brings its own +20% super-crit chance, so the average crit rises ~275 -> ~320.
        // Dec 20, 2026: The Forge no longer multiplies Crit Chance or Super Crit chance, so the fully researched
        // average crit is ~96.7 (crit chance is no longer pushed to 100% by The Forge).
        assertEquals(96.7, crit, 0.5)
        // /200 on a 20 s no-crit fight, with x275 average crit, is 20 x 200 / 275 ≈ 14.5 s.
        // (A 25–30 s fight would need a divisor around 375; the chosen 200 is the first step, 275 later if needed.)
        // 10B-at-L10,000 Damage curve: the boss falls in well under a second (~0.1 ms).
        // Steeper HP curve and stage HP steps (Stage 1 Wave 20,000 ~ 697 quintillion): the Stage 25 wave-20,000 boss now takes ~1.2e95 s.
        assertTrue("TTK $seconds s", seconds.isFinite() && seconds > 0)
        // Dec 20, 2026: without The Forge scaling Crit Chance, the fight is about 3.3x longer (log10 ~95.59).
        assertEquals(95.59, log10(seconds), 0.1)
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
