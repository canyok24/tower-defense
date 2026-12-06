package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StageMithrilTest {
    @Test fun totalsPerStage() {
        assertEquals(listOf(10, 25, 50, 150, 300, 500, 1_500, 2_000, 4_000, 6_000, 8_000, 10_000), StageMithril.WAVES.toList())
        assertEquals(573L, StageMithril.total(1))
        assertEquals(765L, StageMithril.total(2))
        assertEquals(1_146L, StageMithril.total(3))
        assertEquals(1_527L, StageMithril.total(4))
        assertEquals(1_911L, StageMithril.total(5))
        assertEquals(2L, StageMithril.amount(1, 0))
        assertEquals(500L, StageMithril.amount(5, 11))
    }

    @Test fun onceOnlyOnRunEnd() {
        // Pre-mark unrelated one-time awards so this test only measures the stage table.
        val s = SaveData().apply {
            totalRuns = 1; bestWave = 50
            awardedEvents += "ach:FIRST_RUN"; awardedEvents += "ach:WAVE_50"
        }
        val first = RunRewards.applyRunEnd(s, 11, 1)   // cleared wave 10
        assertEquals(2L, first.stones)
        assertEquals(2L, s.mithril)
        assertTrue(StageMithril.isClaimed(s, 1, 10))
        val again = RunRewards.applyRunEnd(s, 11, 1)
        assertEquals(0L, again.stones)
        assertEquals(2L, s.mithril)
        val later = RunRewards.applyRunEnd(s, 51, 1)    // cleared 50: +5 +7
        assertEquals(12L, later.stones)
        assertEquals(14L, s.mithril)
        // Gems/Ember milestones are paid at waves 20, 50 (final milestone is 20,000 on every stage).
        assertEquals(2, Stages.claimed(s, 1))
        assertEquals(10L + 15L, s.gems)
    }

    @Test fun gemsAndEmberMilestonesUnchanged() {
        val s = SaveData()
        Stages.recordWave(s, 1, 20)
        assertEquals(10L, s.gems)
        assertEquals(2L, s.ember.toLong())
        assertEquals(0L, s.mithril)   // recordWave itself does not pay Mithril
    }

    @Test fun retroactiveGrantMinusOldMilestoneMithril() {
        // Stage 1 fully cleared under the old 5×stage table: 11 × 5 = 55 already paid.
        val s = SaveData().apply {
            stageBestWave[1] = 10_000
            mithril = 55
            repeat(11) { awardedEvents += "stage:1:m$it" }
        }
        val granted = StageMithril.settle(s)
        assertEquals(573L - 55L, granted)
        assertEquals(573L, s.mithril)
        assertTrue(StageMithril.WAVES.all { StageMithril.isClaimed(s, 1, it) })
        assertEquals(0L, StageMithril.settle(s))
        assertEquals(0L, StageMithril.grantReached(s, 1))
        assertEquals(573L, s.mithril)

        // Stage 1 at wave 50: new table 2+5+7=14, old paid 3×5=15 → net 0, no claw-back.
        val partial = SaveData().apply {
            stageBestWave[1] = 50
            mithril = 15
            for (i in 0..2) awardedEvents += "stage:1:m$i"
        }
        assertEquals(0L, StageMithril.settle(partial))
        assertEquals(15L, partial.mithril)
        assertTrue(listOf(10, 25, 50).all { StageMithril.isClaimed(partial, 1, it) })
        // A later cleared-wave of 150 pays the next row in full (no claw-back of the extra 1).
        Stages.recordWave(partial, 1, 150)
        assertEquals(10L, StageMithril.grantReached(partial, 1))
        assertEquals(25L, partial.mithril)

        // No old keys: a completed stage 2 save is owed the full new table.
        val fresh = SaveData().apply { stageBestWave[2] = 10_000 }
        assertEquals(765L, StageMithril.settle(fresh))
        assertEquals(765L, fresh.mithril)
        assertEquals(0L, SaveMigrations.normalize(fresh).let { StageMithril.settle(it) })
    }

    @Test fun normalizeSettlesExistingSaves() {
        val s = SaveData().apply { stageBestWave[5] = 10_000 }
        SaveMigrations.normalize(s)
        assertEquals(1_911L, s.mithril)
        SaveMigrations.normalize(s)
        assertEquals(1_911L, s.mithril)
    }
}
