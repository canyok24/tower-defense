package com.toasteralley.emberwatch.core

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StageTest {
    @Test fun tableShape() {
        assertEquals(5, StageDefinitions.ALL.size)
        assertEquals(5, StageDefinitions.STAGE_COUNT)
        assertEquals(listOf(0, 100, 100, 100, 100), StageDefinitions.ALL.map { it.unlockWave })
        assertEquals(listOf(20_000, 20_000, 20_000, 20_000, 20_000), StageDefinitions.ALL.map { it.fullRewardWave })
        assertEquals(listOf(1.6, 2.9, 4.1, 5.8, 7.9), StageDefinitions.ALL.map { it.bountyMult })
        assertEquals(doubleArrayOf(1.6, 2.9, 4.1, 5.8, 7.9).toList(), StageDefinitions.REWARD_MULTIPLIER.toList())
        for (d in StageDefinitions.ALL) {
            assertEquals(StageDefinitions.rewardMultiplier(d.number), d.bountyMult, 0.0)
            assertEquals("Reward multiplier ×%.1f".format(Locale.US, d.bountyMult), StageDefinitions.rewardMultiplierLabel(d.number))
            assertEquals(StageDefinitions.hpMultFor(d.number), d.hpMult, 1e-9 * d.hpMult)
            assertEquals(StageDefinitions.damageMultFor(d.number), d.damageMult, 1e-9 * d.damageMult); assertEquals(1 + 0.03 * (d.number - 1), d.speedMult, 1e-9)
        }
        val s1 = StageDefinitions.get(1); val s2 = StageDefinitions.get(2)
        assertEquals(20_000, s1.fullRewardWave)
        assertEquals(100, s2.unlockWave)
        assertEquals(20_000, s1.milestones.last().wave)
        for (i in 1 until StageDefinitions.STAGE_COUNT) {
            val a = StageDefinitions.ALL[i - 1]; val b = StageDefinitions.ALL[i]
            assertTrue(b.unlockWave >= a.unlockWave)
            assertEquals(a.fullRewardWave, b.fullRewardWave)  // 20,000 final milestone on every stage
            assertTrue(b.hpMult > a.hpMult && b.damageMult > a.damageMult && b.speedMult > a.speedMult && b.bountyMult > a.bountyMult)
            assertTrue("unlock within previous stage's range", b.unlockWave <= a.fullRewardWave)
            assertEquals(b.fullRewardWave, b.milestones.last().wave)
            assertTrue(b.milestones.zipWithNext().all { (x, y) -> y.wave > x.wave })
        }
    }

    @Test fun stage2UnlocksAfterClearing100InStage1() {
        val s = SaveData()
        assertTrue(Stages.isUnlocked(s, 1)); assertFalse(Stages.isUnlocked(s, 2))
        RunRewards.applyRunEnd(s, waveReached = 100, stage = 1)  // died on 100 -> cleared 99
        assertFalse(Stages.isUnlocked(s, 2))
        RunRewards.applyRunEnd(s, waveReached = 101, stage = 1)  // cleared 100
        assertTrue(Stages.isUnlocked(s, 2)); assertFalse(Stages.isUnlocked(s, 3))
        assertEquals(2, Stages.highestUnlocked(s))
        // Clearing wave 100 on stage 2 opens stage 3 (stages 1-10 all need wave 100).
        RunRewards.applyRunEnd(s, waveReached = 101, stage = 2)
        assertTrue(Stages.isUnlocked(s, 3))
        assertTrue(Stages.isUnlocked(s, 5, bypass = true)); assertFalse(Stages.isUnlocked(s, 6, bypass = true))
        assertEquals(5, Stages.highestUnlocked(s, bypass = true))
    }

    @Test fun unlockWavesForAllTwentyFivePlannedStages() {
        val expected = listOf(0) + List(10) { 100 } + List(5) { 200 } + List(5) { 300 } + List(4) { 1_000 }
        assertEquals(25, StageDefinitions.PLANNED_STAGE_COUNT)
        assertEquals(expected, (1..25).map { StageDefinitions.planned(it).unlockWave })
        for (n in 1..10) assertEquals(100, StageDefinitions.waveToUnlockNext(n))
        for (n in 11..15) assertEquals(200, StageDefinitions.waveToUnlockNext(n))
        for (n in 16..20) assertEquals(300, StageDefinitions.waveToUnlockNext(n))
        for (n in 21..25) assertEquals(1_000, StageDefinitions.waveToUnlockNext(n))
        for (n in 1..25) assertEquals(20_000, StageDefinitions.planned(n).fullRewardWave)
        assertEquals(5, StageDefinitions.STAGE_COUNT)
    }

    @Test fun stageRewardsCompleteAtFinalMilestone20000() {
        val s = SaveData()
        val r1 = Stages.recordWave(s, 1, 19_999)
        assertFalse(Stages.isComplete(s, 1))
        assertEquals(20_000, Stages.nextMilestone(s, 1)!!.wave)
        val r2 = Stages.recordWave(s, 1, 20_000)
        assertTrue(Stages.isComplete(s, 1))
        val all = StageDefinitions.get(1).milestones
        assertEquals(all.sumOf { it.reward.diamonds }, r1.diamonds + r2.diamonds)
        assertEquals(all.sumOf { it.reward.diamonds }, s.diamonds)
        assertEquals(all.sumOf { it.reward.ember }.toDouble(), s.ember, 0.0)
        // replaying pays nothing
        assertEquals(0L, Stages.recordWave(s, 1, 20_000).diamonds)
        // Waves are endless: the best wave keeps recording past the final milestone, with nothing more to pay.
        assertEquals(0L, Stages.recordWave(s, 1, 55_000).diamonds)
        assertEquals(55_000, Stages.best(s, 1))
        assertEquals(all.fold(1.0) { m, x -> m * (1 + x.reward.bountyBonus) }, Stages.bountyBonus(s), 1e-12)
    }

    @Test fun milestonesPaidAlongTheWay() {
        val s = SaveData()
        assertEquals(50L + 100L, Stages.recordWave(s, 1, 20).diamonds)   // waves 10 and 20
        assertEquals(125L, Stages.recordWave(s, 1, 49).diamonds)   // wave 35 milestone
        assertEquals(0L, Stages.recordWave(s, 1, 49).diamonds)
        assertEquals(150L + 200L + 250L, Stages.recordWave(s, 1, 100).diamonds)
        assertEquals(6, Stages.claimed(s, 1))
        assertEquals(100, Stages.best(s, 1))
        assertEquals(0, Stages.best(s, 2))
    }

    @Test fun stageMultipliersApplyToEngineAndBounty() {
        val stats = SaveData()
        val e1 = GameEngine(stats, AncientLoadout.NONE, 1.0, stage = 1, seed = 4)
        val e5 = GameEngine(stats, AncientLoadout.NONE, 1.0, stage = 5, seed = 4)
        val m1 = e1.spawnMob(MobShape.ELLIPSE); val m5 = e5.spawnMob(MobShape.ELLIPSE)
        assertEquals(m1.maxHp * StageDefinitions.get(5).hpMult, m5.maxHp, 1e-6)
        assertTrue(m5.speed > m1.speed)
        val s = SaveData().apply { selectedStage = 5 }
        assertEquals(StageDefinitions.get(5).bountyMult, EmberMultipliers.total(s, emptySet(), 0), 1e-9)
    }

    @Test fun stageRewardMultiplierStacksOnTopOfShopEmberGain() {
        val s = SaveData().apply { selectedStage = 1 }
        val baseGain = TowerStats.resolve(s).emberGain
        s.workshop[Upgrade.BOUNTY_GAIN.saveKey] = 10
        val shopGain = TowerStats.resolve(s).emberGain
        assertTrue("permanent Ember Gain raises emberGain", shopGain > baseGain)
        val run = IntArray(Upgrade.entries.size)
        run[Upgrade.BOUNTY_GAIN.ordinal] = 8
        val withRun = TowerStats.resolve(s, run)
        assertTrue("in-run Ember Gain stacks on the workshop level", withRun.emberGain > shopGain)
        val stage1 = EmberMultipliers.total(s, emptySet(), 0)
        assertEquals(1.6, stage1, 1e-9)
        assertEquals(1.6 * withRun.emberGain, stage1 * withRun.emberGain, 1e-12)
        s.selectedStage = 2
        val stage2 = EmberMultipliers.total(s, emptySet(), 0)
        assertEquals(2.9, stage2, 1e-9)
        assertEquals(2.9 / 1.6, stage2 / stage1, 1e-12)
        assertEquals(2.9 * withRun.emberGain, stage2 * withRun.emberGain, 1e-12)
    }

    @Test fun savesAboveFiveClampToFive() {
        val s = SaveData().apply { selectedStage = 17; legacyUnlockedStage = 24 }
        SaveMigrations.normalize(s)
        assertEquals(5, s.selectedStage); assertEquals(5, s.legacyUnlockedStage)
        assertEquals(5, Stages.highestUnlocked(s))
        assertEquals(5, StageDefinitions.get(24).number)
        val v1 = SaveMigrations.migrate(SaveData().apply { version = 1 }, 1, LegacyFields(unlockedTier = 9, selectedTier = 8))
        assertEquals(5, v1.selectedStage); assertEquals(5, v1.legacyUnlockedStage)
    }
}
