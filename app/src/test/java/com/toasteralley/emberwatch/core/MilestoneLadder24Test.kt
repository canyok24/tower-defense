package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 24-milestone stage ladder: shared waves, Diamond / Ember / Mithril curves, unlock gates and save v14 realignment. */
class MilestoneLadder24Test {
    private val waves = listOf(
        10, 20, 35, 50, 75, 100, 150, 200, 300, 500, 750, 1_000, 1_500, 2_000, 3_000, 4_000, 5_000, 6_500, 8_000, 10_000,
        12_500, 15_000, 17_500, 20_000,
    )

    @Test fun twentyFourSharedMilestonesAndEveryUnlockGateIsAMilestone() {
        for (n in 1..StageDefinitions.PLANNED_STAGE_COUNT) {
            val ms = StageDefinitions.planned(n).milestones
            assertEquals(24, ms.size)
            assertEquals(waves, ms.map { it.wave })
            assertEquals(waves, StageMithril.entries(n).map { it.first })
            assertTrue(ms.zipWithNext().all { (a, b) -> b.wave > a.wave })
        }
        for (g in StageUnlocks.MILESTONE_GATES.values) assertTrue("gate wave ${g.wave}", g.wave in waves)
        for (w in listOf(20, 50, 100, 200, 500, 1_000, 2_000, 5_000, 10_000, 15_000, 20_000)) assertTrue(w in waves)
    }

    @Test fun stage1AnchorsAndCurves() {
        val ms = StageDefinitions.get(1).milestones
        fun diamond(w: Int) = ms.first { it.wave == w }.reward.diamonds
        fun ember(w: Int) = ms.first { it.wave == w }.reward.ember
        fun mith(w: Int) = StageMithril.entries(1).first { it.first == w }.second
        assertEquals(listOf(50L, 100, 125, 150, 200, 250, 325, 400, 500, 600, 800, 1_000, 1_250, 1_500, 1_800, 2_150, 2_500, 3_000, 3_500, 4_000, 6_000, 8_000, 10_000, 20_000), ms.map { it.reward.diamonds })
        assertEquals(50L, diamond(10)); assertEquals(20_000L, ember(10)); assertEquals(0L, mith(10))
        assertEquals(100L, diamond(20)); assertEquals(40_000L, ember(20)); assertEquals(0L, mith(20))
        assertEquals(125L, diamond(35)); assertEquals(0L, mith(35))
        assertEquals(150L, diamond(50)); assertEquals(100_000L, ember(50)); assertEquals(50L, mith(50))
        assertEquals(0L, mith(75))
        assertEquals(250L, diamond(100)); assertEquals(250_000L, ember(100)); assertEquals(150L, mith(100))
        assertEquals(4_000L, diamond(10_000)); assertEquals(20_000L, diamond(20_000))
        assertEquals(listOf(6_000L, 8_000L, 10_000L, 20_000L), listOf(diamond(12_500), diamond(15_000), diamond(17_500), diamond(20_000)))
        assertTrue(ms.zipWithNext().all { (a, b) -> b.reward.diamonds > a.reward.diamonds })
        assertTrue(ms.zipWithNext().all { (a, b) -> b.reward.ember > a.reward.ember })
        // Post-10,000 escalation on Ember and Mithril: x2, x2, x2, x3 of wave 10,000.
        for (get in listOf<(Int) -> Long>({ ember(it) }, { mith(it) })) {
            val a = get(10_000)
            assertEquals(2 * a, get(12_500)); assertEquals(4 * a, get(15_000)); assertEquals(8 * a, get(17_500)); assertEquals(24 * a, get(20_000))
        }
        fun cumM(w: Int) = StageMithril.entries(1).filter { it.first <= w }.sumOf { it.second }
        assertEquals(200L, cumM(100))
        assertEquals(500L, cumM(500))
        assertEquals(1_500L, cumM(10_000))
        assertEquals(1_738L, cumM(12_500))
        assertEquals(2_214L, cumM(15_000))
        assertEquals(3_166L, cumM(17_500))
        assertEquals(6_022L, cumM(20_000))
        assertEquals(68_200L, ms.sumOf { it.reward.diamonds })
    }

    @Test fun stageScalingIsAscending() {
        val totals = (1..25).map { StageMithril.total(it) }
        assertEquals(listOf(6_022L, 9_029L, 12_044L, 15_051L, 18_066L), totals.take(5))
        assertTrue(totals.zipWithNext().all { (a, b) -> b > a })
        val diamonds = (1..25).map { n -> StageDefinitions.planned(n).milestones.sumOf { it.reward.diamonds } }
        assertTrue(diamonds.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun permanentEmberBonusStaysAbout115PerStage() {
        for (n in 1..5) {
            val p = StageDefinitions.get(n).milestones.fold(1.0) { m, x -> m * (1 + x.reward.bountyBonus) }
            assertEquals(1.1486878649865648, p, 1e-12)
        }
        val s = SaveData()
        Stages.recordWave(s, 1, 20_000)
        assertEquals(1.1486878649865648, Stages.bountyBonus(s), 1e-12)
    }

    @Test fun v13SaveClaimedIndicesAreRealignedWithoutDoublePay() {
        // Old ladder: 11 milestones, claimed 3 = waves 20, 50, 100 paid (old Stage 1: 10+15+25 Diamonds, 2+4+6 Ember).
        val s = SaveData().apply {
            version = 13
            stageBestWave[1] = 150
            stageMilestonesClaimed[1] = 3
            diamonds = 50; ember = 12.0
        }
        val m = SaveMigrations.migrate(s, 13, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        // New index: milestones up to wave 100 = 10, 20, 35, 50, 75, 100 -> 6.
        assertEquals(6, Stages.claimed(m, 1))
        // Added milestones 10, 35 and 75 are paid now (50 + 125 + 200 Diamonds, 20,000 + 70,000 + 171,000 Ember).
        assertEquals(50L + 50 + 125 + 200, m.diamonds)
        assertEquals(12.0 + 20_000 + 70_000 + 171_000, m.ember, 0.0)
        assertEquals(1.0, Stages.bountyBonus(m), 1e-12)
        // Wave 150 milestone is reached but unpaid: paid normally, once.
        assertEquals(325L, Stages.recordWave(m, 1, 150).diamonds)
        assertEquals(0L, Stages.recordWave(m, 1, 150).diamonds)
        assertEquals(7, Stages.claimed(m, 1))
    }

    @Test fun v13CompletedStageStaysCompleteWithSameBonus() {
        val s = SaveData().apply { version = 13; stageBestWave[2] = 20_000; stageMilestonesClaimed[2] = 11 }
        val m = SaveMigrations.migrate(s, 13, LegacyFields())
        assertEquals(24, Stages.claimed(m, 2))
        assertTrue(Stages.isComplete(m, 2))
        assertEquals(1.1486878649865648, Stages.bountyBonus(m), 1e-12)
        assertEquals(0L, Stages.recordWave(m, 2, 20_000).diamonds)
    }

    @Test fun v13MithrilLadderCreditsDifferenceOnce() {
        // Stage 1 cleared to 10,000 under the old 12-wave Mithril table: 573 paid and every old key marked.
        val s = SaveData().apply {
            version = 13; stageBestWave[1] = 10_000; mithril = 573
            StageMithril.LEGACY_WAVES.forEach { awardedEvents += StageMithril.key(1, it) }
        }
        val m = SaveMigrations.migrate(s, 13, LegacyFields())
        assertEquals(1_500L, m.mithril)
        assertTrue(StageMithril.LADDER_V14_KEY in m.awardedEvents)
        SaveMigrations.normalize(m)
        assertEquals(1_500L, m.mithril)
        assertEquals(0L, StageMithril.grantReached(m, 1))

        // Old table fully paid on a stage past 20,000: difference to the full new ladder.
        val full = SaveData().apply {
            version = 13; stageBestWave[1] = 25_000; mithril = 573
            StageMithril.LEGACY_WAVES.forEach { awardedEvents += StageMithril.key(1, it) }
        }
        assertEquals(6_022L, SaveMigrations.migrate(full, 13, LegacyFields()).mithril)

        // Never settled under the old table, old flat awards: 11 x 5 = 55 -> 1,500 - 55.
        val flat = SaveData().apply {
            version = 12; stageBestWave[1] = 10_000; mithril = 55
            repeat(11) { awardedEvents += "stage:1:m$it" }
        }
        assertEquals(1_500L, SaveMigrations.migrate(flat, 12, LegacyFields()).mithril)
    }
}
