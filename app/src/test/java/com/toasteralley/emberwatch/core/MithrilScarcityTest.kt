package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MithrilScarcityTest {
    @Test fun fiveThousandWavesYieldsFiftyFarmableAtL0AndL5() {
        assertEquals(50L, GameEvents.farmableMithril(5_000))
        assertEquals(0L, GameEvents.farmableMithril(99))
        assertEquals(1L, GameEvents.farmableMithril(100))
        assertEquals(1L, GameEvents.farmableMithril(199))
        for (freq in listOf(0, 5)) {
            val s = SaveData().apply {
                research[ResearchProject.BOSS_FREQUENCY.saveKey] = freq
                // A high stage used to multiply boss-kill Mithril; it must not affect the farmable rate.
            }
            var farmed = 0L
            val interval = BossFrequency.interval(s)
            var bosses = 0
            for (cleared in 1..5_000) {
                if (WaveRules.isBossWave(cleared, interval)) {
                    bosses++
                    farmed += GameEvents.handle(s, GameEvent.BossKill(24))
                }
                farmed += GameEvents.handle(s, GameEvent.WaveCleared(cleared))
            }
            assertTrue("freq $freq should still spawn bosses", bosses > 0)
            if (freq == 5) assertTrue(bosses > 500)   // L5 is every 5 waves: 1,000 bosses in 5,000 waves
            assertEquals("freq $freq", 50L, farmed)
            assertEquals(50L, s.mithril)
        }
    }

    @Test fun awardIsOnClearingTheMultipleNotOnStartingIt() {
        val s = SaveData()
        assertEquals(0L, GameEvents.handle(s, GameEvent.WaveCleared(0)))
        assertEquals(0L, GameEvents.handle(s, GameEvent.WaveCleared(99)))
        assertEquals(1L, GameEvents.handle(s, GameEvent.WaveCleared(100)))
        assertEquals(1L, GameEvents.handle(s, GameEvent.WaveCleared(200)))
        // Repeatable: the same run (or a later one) can be paid again.
        assertEquals(1L, GameEvents.handle(s, GameEvent.WaveCleared(100)))
    }

    @Test fun engineEmitsOnClearAndNotOnDebugJump() {
        val s = SaveData()
        val atHundred = GameEngine(s, AncientLoadout.NONE, 1.0, startWave = 100, seed = 1, godMode = true)
        val steps = ((GameEngine.WAVE_SPAWN_SECONDS + GameEngine.WAVE_OVERTIME) * 60).toInt() + 60
        repeat(steps) { atHundred.step() }
        assertTrue("should have reached wave 101, was ${atHundred.wave}", atHundred.wave >= 101)
        val cleared = atHundred.stoneEvents.filterIsInstance<GameEvent.WaveCleared>()
        assertEquals(listOf(100), cleared.map { it.wave })
        assertEquals(1L, GameEvents.handleAll(SaveData(), atHundred.stoneEvents))

        val jumped = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, startWave = 50, seed = 1, godMode = true)
        jumped.debugJumpToWave(200)
        assertTrue(jumped.stoneEvents.none { it is GameEvent.WaveCleared })
        assertEquals(200, jumped.wave)
    }

    @Test fun oneTimeSourcesAreUnchanged() {
        assertEquals(10L, GameEvents.WAVE_MILESTONE_STONES)
        assertEquals(5L, GameEvents.STAGE_MILESTONE_STONES_PER_STAGE)
        assertEquals(100L, GameEvents.STAGE_CLEAR_STONES_PER_STAGE)
        assertEquals(mapOf(
            GameAchievement.FIRST_RUN to 5L,
            GameAchievement.FIRST_BOSS to 10L,
            GameAchievement.WAVE_50 to 15L,
            GameAchievement.STAGE_2 to 25L,
            GameAchievement.FIRST_ANCIENT to 10L,
            GameAchievement.WORKSHOP_MAXED to 250L,
        ), GameAchievement.entries.associateWith { it.stones })
        assertEquals(315L, GameAchievement.entries.sumOf { it.stones })
        val clears = (1..StageDefinitions.STAGE_COUNT).sumOf { GameEvents.STAGE_CLEAR_STONES_PER_STAGE * it }
        assertEquals(listOf(6_022L, 9_029L, 12_044L, 15_051L, 18_066L), (1..5).map { StageMithril.total(it) })
        assertEquals(60_212L, (1..5).sumOf { StageMithril.total(it) })
        assertEquals(1_500L, clears)
        assertEquals(listOf(75L, 160L, 250L, 625L, 1_100L), StonePacks.ALL.map { it.mithril })
    }
}
