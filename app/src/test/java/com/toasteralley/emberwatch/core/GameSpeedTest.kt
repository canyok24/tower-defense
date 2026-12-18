package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.toasteralley.emberwatch.data.SaveStore

class GameSpeedTest {
    private class FakeClock(var t: Long = 1_000L) : Clock { override fun now() = t }

    @Test fun oneProjectFifteenLevelsMapsToSpeeds() {
        val p = ResearchProject.GAME_SPEED
        assertEquals("Game Speed", p.label)
        assertEquals(15, p.maxLevel)
        assertEquals(15, GameSpeeds.MAX_LEVEL)
        assertEquals(16, GameSpeeds.SPEEDS.size)
        assertEquals(0, p.gateWave)
        assertEquals(1, ResearchProject.entries.count { it == p || it.name.startsWith("GAME_SPEED") })
        assertTrue(GameSpeeds.isUnlocked(SaveData(), 1))
        assertEquals(listOf(1), GameSpeeds.unlocked(SaveData()))
        for (k in 0..15) {
            val s = SaveData().apply { research[p.saveKey] = k }
            assertEquals(1 + k, GameSpeeds.maxUnlockedSpeed(s))
            assertEquals((1..(1 + k)).toList(), GameSpeeds.unlocked(s))
            for (n in 1..(1 + k)) assertTrue(GameSpeeds.isUnlocked(s, n))
            if (k < 15) assertFalse(GameSpeeds.isUnlocked(s, k + 2))
        }
        assertFalse(GameSpeeds.isUnlocked(SaveData().apply { research[p.saveKey] = 15 }, 17))
        assertEquals("Game Speed — up to 5x; next: 6x, 10h 0m",
            GameSpeeds.rowDescription(SaveData().apply { research[p.saveKey] = 4 }))
        assertTrue(GameSpeeds.rowDescription(SaveData().apply { research[p.saveKey] = 15 }).contains("up to 16x"))
    }

    /** 1.3.59: exact Game Speed research durations, research level 1..15 (unlocks 2x..16x). */
    @Test fun ownerDurationCurveExactForEveryLevel() {
        val min = 60_000L; val hour = 3_600_000L
        val expected = linkedMapOf(
            1 to 1 * min, 2 to 5 * min, 3 to 30 * min, 4 to 1 * hour,
            5 to 10 * hour, 6 to 30 * hour, 7 to 90 * hour,
            8 to 356_400_000L,    // 99.0 h
            9 to 392_040_000L,    // 108.9 h
            10 to 431_244_000L,   // 119.79 h
            11 to 474_368_400L,   // 131.769 h
            12 to 521_805_240L,   // 144.9459 h
            13 to 573_985_764L,   // 159.44049 h
            14 to 631_384_340L,   // 175.384539 h
            15 to 694_522_774L,   // 192.9229929 h
        )
        val p = ResearchProject.GAME_SPEED
        assertEquals(15, expected.size)
        var prev = 0L
        for ((level, ms) in expected) {
            val speed = level + 1
            assertEquals("L$level (${speed}x) GameSpeeds", ms, GameSpeeds.durationMs(speed))
            assertEquals("L$level (${speed}x) project", ms, p.durationMs(level - 1))
            assertEquals("L$level days", ms.toDouble() / GameSpeeds.DAY_MS, GameSpeeds.durationDays(speed), 1e-12)
            assertTrue("L$level $ms after $prev", ms > prev)
            prev = ms
        }
        // Fixed ratios from the schedule.
        assertEquals(3 * 10 * hour, p.durationMs(5))          // L6 = 3x L5
        assertEquals(3 * 30 * hour, p.durationMs(6))          // L7 = 3x L6
        for (level in 8..15) {
            val ratio = p.durationMs(level - 1).toDouble() / p.durationMs(level - 2)
            assertEquals("L$level / L${level - 1}", 1.1, ratio, 1e-6)
        }
        // No generic cap clips the long levels (largest is well under 14 days).
        assertTrue(p.durationMs(14) < 14 * GameSpeeds.DAY_MS)
        // Level 15 (16x) is 192.92 h = 8d 0h 55m, NOT rounded down to 192 h.
        assertEquals(694_522_774L, p.durationMs(14))
        assertTrue(p.durationMs(14) > 192 * hour)
        // Outside the chain there is nothing to research.
        assertEquals(0L, GameSpeeds.durationMs(1))
        assertEquals(0L, GameSpeeds.durationMs(17))
    }

    @Test fun rowDescriptionShowsMinutesAndHours() {
        val p = ResearchProject.GAME_SPEED
        assertEquals("Game Speed — up to 1x; next: 2x, 1m 0s", GameSpeeds.rowDescription(SaveData()))
        assertEquals("Game Speed — up to 5x; next: 6x, 10h 0m",
            GameSpeeds.rowDescription(SaveData().apply { research[p.saveKey] = 4 }))
        assertEquals("Game Speed — up to 8x; next: 9x, 4d 3h",
            GameSpeeds.rowDescription(SaveData().apply { research[p.saveKey] = 7 }))
        assertEquals("Game Speed — up to 14x; next: 15x, 7d 7h",
            GameSpeeds.rowDescription(SaveData().apply { research[p.saveKey] = 13 }))
        assertEquals("Game Speed — up to 15x; next: 16x, 8d",
            GameSpeeds.rowDescription(SaveData().apply { research[p.saveKey] = 14 }))
    }

    @Test fun debugUnlockAllAndLockAll() {
        val p = ResearchProject.GAME_SPEED
        val s = SaveData()
        GameSpeeds.unlockAll(s)
        assertEquals(15, s.level(p))
        assertTrue(GameSpeeds.allUnlocked(s))
        assertEquals((1..16).toList(), GameSpeeds.unlocked(s))
        s.speedIndex = 15
        GameSpeeds.lockAll(s)
        assertEquals(0, s.level(p))
        assertFalse(GameSpeeds.allUnlocked(s))
        assertEquals(listOf(1), GameSpeeds.unlocked(s))
        assertEquals(0, s.speedIndex)
        assertTrue(s.activeResearch.none { it.project == p })
    }

    @Test fun existingSaveKeepsGameSpeedLevel() {
        val s = SaveStore.fromJson(SaveStore.toJson(SaveData().apply { research["GAME_SPEED"] = 6 }))
        assertEquals(6, s.level(ResearchProject.GAME_SPEED))
        assertEquals(7, GameSpeeds.maxUnlockedSpeed(s))
        assertEquals(90 * 3_600_000L, ResearchProject.GAME_SPEED.durationMs(6))   // next level L7 = 8x
    }

    @Test fun costsEscalateAlongTheChain() {
        val p = ResearchProject.GAME_SPEED
        var prev = -1.0
        for (lvl in 0 until 15) {
            val c = p.emberCost(lvl)
            assertTrue("L$lvl ember $c after $prev", c > prev)
            assertEquals(GameSpeeds.emberCost(lvl + 2), c, 0.0)
            prev = c
        }
        assertEquals(3_000_000.0, p.emberCost(3), 0.0)   // researching L3→L4 unlocks 5x
        assertEquals(250_000.0, p.emberCost(0), 0.0)
        assertEquals(3_000_000_000.0, p.emberCost(13), 0.0)
        assertEquals(6_000_000_000.0, p.emberCost(14), 0.0)   // L15 unlocks 16x
    }

    @Test fun onlyOneLevelAtATimeAndNextAfterComplete() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e12 }
        val bay = ResearchBay(s, clock)
        val p = ResearchProject.GAME_SPEED
        assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
        assertTrue(bay.check(p) is ResearchBay.StartResult.Blocked)   // in progress
        clock.t += GameSpeeds.durationMs(2)
        assertEquals(listOf(p), bay.tick())
        assertEquals(1, s.level(p))
        assertEquals(listOf(1, 2), GameSpeeds.unlocked(s))
        assertEquals(ResearchBay.StartResult.Ok, bay.start(p))         // L2 = 3x
        bay.completeAllNow()
        assertEquals(2, s.level(p))
        assertEquals(listOf(1, 2, 3), GameSpeeds.unlocked(s))
    }

    @Test fun buttonCyclesOnlyUnlockedSpeedsAndWraps() {
        val s = SaveData().apply { research[ResearchProject.GAME_SPEED.saveKey] = 2 }   // up to 3x
        assertEquals(listOf(1, 2, 3), GameSpeeds.unlocked(s))
        assertEquals(1, GameSpeeds.cycleIndex(s, 0))
        assertEquals(2, GameSpeeds.cycleIndex(s, 1))
        assertEquals(0, GameSpeeds.cycleIndex(s, 2))
        assertEquals(1, GameSpeeds.cycleIndex(s, 4))   // 5x locked: clamp to 1x, cycle to 2x
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        e.cycleSpeed(); assertEquals(2, e.speed)
        e.cycleSpeed(); assertEquals(3, e.speed)
        e.cycleSpeed(); assertEquals(1, e.speed)
        val fresh = SaveData()
        assertEquals(0, GameSpeeds.cycleIndex(fresh, 0))
        assertEquals(0, GameSpeeds.cycleIndex(fresh, 7))
    }

    @Test fun invalidSavedIndexFallsBackTo1x() {
        val s = SaveData().apply { speedIndex = 4 }
        SaveMigrations.normalize(s)
        assertEquals(0, s.speedIndex)
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(1, e.speed)
        e.speedIndex = 14
        assertEquals(1, e.speed)
    }

    @Test fun fifteenXRunsCorrectStepsPerFrame() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 14 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(15, e.speed)
        val t0 = e.time
        e.advance(GameEngine.STEP)
        assertEquals(15 * GameEngine.STEP, e.time - t0, 1e-5f)
        val t1 = e.time
        e.advance(0.1f)
        assertEquals(90 * GameEngine.STEP, e.time - t1, 1e-5f)
    }

    @Test fun v7KeysFoldToContiguousLevelAndDropOldKeys() {
        val s = SaveData().apply {
            version = 7
            research["GAME_SPEED_2X"] = 1; research["GAME_SPEED_3X"] = 1; research["GAME_SPEED_4X"] = 1
            research["GAME_SPEED_6X"] = 1   // gap at 5x: contiguous chain stops at 4x = level 3
            research["BOUNTY_BONUS"] = 4
            speedIndex = 2
        }
        val m = SaveMigrations.migrate(s, 7, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(3, m.level(ResearchProject.GAME_SPEED))
        assertEquals(listOf(1, 2, 3, 4), GameSpeeds.unlocked(m))
        assertEquals(4, m.level(ResearchProject.BOUNTY_BONUS))
        GameSpeeds.OLD_KEYS.forEach { assertFalse(it in m.research) }
        assertEquals(2, m.speedIndex)   // 3x, still unlocked
    }

    @Test fun v7InProgressNextTierKeepsRemainingTime() {
        val end = 1_000L + GameSpeeds.durationMs(5)
        val s = SaveData().apply {
            version = 7
            research["GAME_SPEED_2X"] = 1; research["GAME_SPEED_3X"] = 1; research["GAME_SPEED_4X"] = 1
        }
        val m = SaveMigrations.migrate(s, 7, LegacyFields(
            oldActiveResearch = listOf(LegacyActiveResearch("GAME_SPEED_5X", 1, 1_000L, end))))
        assertEquals(3, m.level(ResearchProject.GAME_SPEED))
        assertEquals(1, m.activeResearch.size)
        val a = m.activeResearch.single()
        assertEquals(ResearchProject.GAME_SPEED, a.project)
        assertEquals(4, a.targetLevel)
        assertEquals(1_000L, a.startMs)
        assertEquals(end, a.endMs)
        GameSpeeds.OLD_KEYS.forEach { assertFalse(it in m.research) }
    }

    @Test fun v7InProgressWithGapIsRefunded() {
        val s = SaveData().apply {
            version = 7; ember = 13.0
            research["GAME_SPEED_2X"] = 1; research["GAME_SPEED_3X"] = 1   // level 2, next is 4x
        }
        val m = SaveMigrations.migrate(s, 7, LegacyFields(
            oldActiveResearch = listOf(LegacyActiveResearch("GAME_SPEED_5X", 1, 1L, 2L))))
        assertEquals(2, m.level(ResearchProject.GAME_SPEED))
        assertTrue(m.activeResearch.none { it.project == ResearchProject.GAME_SPEED })
        assertEquals(13.0 + GameSpeeds.emberCost(5) + GameSpeeds.legacyCoreCost(5), m.ember, 0.0)
    }

    @Test fun migrationDoesNotGrantLegacyFreeSpeeds() {
        val s = SaveData().apply { version = 6; speedIndex = 3; ember = 10.0 }
        val m = SaveMigrations.migrate(s, 6, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(0, m.speedIndex)
        assertEquals(0, m.level(ResearchProject.GAME_SPEED))
        assertEquals(listOf(1), GameSpeeds.unlocked(m))
        assertEquals(10.0, m.ember, 0.0)
    }
}

class GameSpeedCycleTest {
    @Test fun allFifteenResearchedCycleIsExactly1To16AndWraps() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this) }
        assertEquals((1..16).toList(), GameSpeeds.unlocked(s))
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        val seen = ArrayList<Int>()
        seen += e.speed
        repeat(16) { e.cycleSpeed(); seen += e.speed }
        assertEquals((1..16).toList() + 1, seen)
    }

    @Test fun sixteenXRunsCorrectStepsPerFrame() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 15 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(16, e.speed)
        val t0 = e.time
        e.advance(GameEngine.STEP)
        assertEquals(16 * GameEngine.STEP, e.time - t0, 1e-5f)
        val t1 = e.time
        e.advance(0.1f)
        assertEquals(96 * GameEngine.STEP, e.time - t1, 1e-4f)
    }

    @Test fun levelFourteenSaveGainsTheNewSixteenthSpeedAsNextLevel() {
        // Old maxed saves (L14 = up to 15x) stay at L14 and can now research L15 = 16x.
        val s = SaveStore.fromJson(SaveStore.toJson(SaveData().apply { research["GAME_SPEED"] = 14; ember = 1e12 }))
        val p = ResearchProject.GAME_SPEED
        assertEquals(14, s.level(p))
        assertEquals(15, GameSpeeds.maxUnlockedSpeed(s))
        assertFalse(GameSpeeds.allUnlocked(s))
        assertFalse(GameSpeeds.isUnlocked(s, 16))
        val bay = ResearchBay(s)
        assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
        assertEquals(694_522_774L, s.activeResearch.single { it.project == p }.let { it.endMs - it.startMs })
        bay.completeAllNow()
        assertEquals(15, s.level(p))
        assertTrue(GameSpeeds.isUnlocked(s, 16))
        assertTrue(bay.check(p) is ResearchBay.StartResult.Blocked)
    }

    @Test fun everyLevelCyclesExactlyOneThroughKPlusOne() {
        for (k in 0..15) {
            val s = SaveData().apply { research[ResearchProject.GAME_SPEED.saveKey] = k }
            var idx = 0; val seen = ArrayList<Int>()
            val top = k + 1
            repeat(top) { seen += GameSpeeds.SPEEDS[idx]; idx = GameSpeeds.cycleIndex(s, idx) }
            assertEquals((1..top).toList(), seen)
            assertEquals(0, idx)
        }
    }

    @Test(timeout = 5_000) fun oldSavedSpeedIndexesNeverLoopOrThrowAndBecome1x() {
        for (old in listOf(0, 1, 2, 3, 4, 14, 15, 99, -1, Int.MAX_VALUE, Int.MIN_VALUE)) {
            val s = SaveData().apply { version = 6; speedIndex = old; ember = 5.0 }
            val m = SaveMigrations.migrate(s, 6, LegacyFields())
            assertEquals("old index $old", 0, m.speedIndex)
            val e = GameEngine(m, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
            assertEquals(1, e.speed)
            e.cycleSpeed(); assertEquals(1, e.speed)
        }
    }

    @Test fun v6SaveWithPartialOldKeysBecomesContiguousLevel() {
        val s = SaveData().apply { version = 6; speedIndex = 2; research["GAME_SPEED_2X"] = 1; research["BOUNTY_BONUS"] = 4 }
        val m = SaveMigrations.migrate(s, 6, LegacyFields())
        assertEquals(0, m.speedIndex)                         // pre-v7 index is wiped
        assertEquals(1, m.level(ResearchProject.GAME_SPEED))
        assertEquals(4, m.level(ResearchProject.BOUNTY_BONUS))
        assertEquals(listOf(1, 2), GameSpeeds.unlocked(m))
        assertFalse("GAME_SPEED_2X" in m.research)
    }
}

class FrameBudgetTest {
    @Test(timeout = 10_000) fun budgetBoundsWorkPerFrameInsteadOfSpiralling() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 14 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        val t0 = e.time
        e.advance(0.1f, budgetNanos = 1L)
        assertEquals(GameEngine.STEP, e.time - t0, 1e-6f)
        val t1 = e.time
        e.advance(GameEngine.STEP, budgetNanos = 1L)
        assertEquals(GameEngine.STEP, e.time - t1, 1e-6f)
        val t2 = e.time
        e.advance(0.1f)
        assertEquals(90 * GameEngine.STEP, e.time - t2, 1e-4f)
    }
    @Test(timeout = 20_000) fun everyFrameOfAMaxedRunAtMaxSpeedFinishesQuickly() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 14 }
        val e = GameEngine(s, UltimateLoadout.all(1000, true), 1.0, startWave = 200, seed = 3, godMode = true)
        repeat(60 * 30) { e.advance(0.1f, budgetNanos = 10_000_000L) }
        assertTrue(e.wave >= 200)
    }
}
