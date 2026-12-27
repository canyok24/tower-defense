package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StageMithrilTest {
    @Test fun totalsPerStage() {
        assertEquals(StageDefinitions.MILESTONE_WAVES.toList(), StageMithril.WAVES.toList())
        assertEquals(24, StageMithril.WAVES.size)
        assertEquals(6_022L, StageMithril.total(1))
        assertEquals(9_029L, StageMithril.total(2))
        assertEquals(12_044L, StageMithril.total(3))
        assertEquals(15_051L, StageMithril.total(4))
        assertEquals(18_066L, StageMithril.total(5))
        assertEquals(0L, StageMithril.amount(1, 0))
        assertEquals(50L, StageMithril.amount(1, 3))
        assertEquals(2_856L, StageMithril.amount(1, 23))
        assertEquals(8_568L, StageMithril.amount(5, 23))
        assertEquals(0L, StageMithril.total(26))
    }

    @Test fun onceOnlyOnRunEnd() {
        // Pre-mark unrelated one-time awards so this test only measures the stage table.
        val s = SaveData().apply {
            totalRuns = 1; bestWave = 50
            awardedEvents += "ach:FIRST_RUN"; awardedEvents += "ach:WAVE_50"
        }
        val first = RunRewards.applyRunEnd(s, 11, 1)   // cleared wave 10: first milestone, 0 Mithril
        assertEquals(0L, first.stones)
        val second = RunRewards.applyRunEnd(s, 21, 1)  // cleared wave 20: 0 Mithril
        assertEquals(0L, second.stones)
        assertTrue(StageMithril.isClaimed(s, 1, 20))
        val again = RunRewards.applyRunEnd(s, 21, 1)
        assertEquals(0L, again.stones)
        val later = RunRewards.applyRunEnd(s, 51, 1)    // cleared 50: waves 35 (0) + 50 (50)
        assertEquals(50L, later.stones)
        assertEquals(50L, s.mithril)
        // Diamond/Ember milestones are paid at waves 10, 20, 35, 50.
        assertEquals(4, Stages.claimed(s, 1))
        assertEquals(50L + 100L + 125L + 150L, s.diamonds)
    }

    @Test fun diamondsAndEmberMilestones() {
        val s = SaveData()
        Stages.recordWave(s, 1, 20)
        assertEquals(50L + 100L, s.diamonds)   // waves 10 and 20
        assertEquals(20_000L + 40_000L, s.ember.toLong())
        assertEquals(0L, s.mithril)   // recordWave itself does not pay Mithril
    }

    @Test fun retroactiveGrantMinusOldMilestoneMithril() {
        // Direct settle() keeps the retired-flat-award rule for callers that use it.
        // Stage 1 at wave 10,000: new ladder 1,500, old flat 11 × 5 = 55 already paid.
        val s = SaveData().apply {
            stageBestWave[1] = 10_000
            mithril = 55
            repeat(11) { awardedEvents += "stage:1:m$it" }
        }
        val granted = StageMithril.settle(s)
        assertEquals(1_500L - 55L, granted)
        assertEquals(1_500L, s.mithril)
        assertTrue(StageMithril.WAVES.filter { it <= 10_000 }.all { StageMithril.isClaimed(s, 1, it) })
        assertEquals(0L, StageMithril.settle(s))
        assertEquals(0L, StageMithril.grantReached(s, 1))
        assertEquals(1_500L, s.mithril)
    }

    @Test fun loadMigratesExistingSavesOnce() {
        val s = SaveData().apply { version = 13; stageBestWave[5] = 10_000 }
        val m = SaveMigrations.migrate(s, 13, LegacyFields())
        assertEquals(4_500L, m.mithril)
        SaveMigrations.normalize(m)
        assertEquals(4_500L, m.mithril)
    }
}
