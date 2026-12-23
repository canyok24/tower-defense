package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.toasteralley.emberwatch.data.SaveStore

class GameSpeedTest {
    private class FakeClock(var t: Long = 1_000L) : Clock { override fun now() = t }
    private val ALL = listOf(1f, 1.5f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f, 15f)
    private fun lvl(k: Int) = SaveData().apply { research[ResearchProject.GAME_SPEED.saveKey] = k }

    @Test fun oneProjectFifteenLevelsMapsToSpeedsCappedAt15x() {
        val p = ResearchProject.GAME_SPEED
        assertEquals("Game Speed", p.label)
        assertEquals(15, p.maxLevel)
        assertEquals(15, GameSpeeds.MAX_LEVEL)
        assertEquals(16, GameSpeeds.SPEEDS.size)   // L0 (1x) + 15 research levels
        assertEquals(0, p.gateWave)
        assertEquals(1, ResearchProject.entries.count { it == p || it.name.startsWith("GAME_SPEED") })
        assertTrue(GameSpeeds.isUnlocked(SaveData(), 1))
        assertEquals(listOf(1f), GameSpeeds.unlocked(SaveData()))
        val expected = mapOf(0 to 1f, 1 to 1.5f, 2 to 2f, 3 to 3f, 14 to 14f, 15 to 15f)
        for ((k, v) in expected) assertEquals("L$k", v, GameSpeeds.speedAtLevel(k), 0f)
        for (k in 2..15) assertEquals("L$k", k.toFloat(), GameSpeeds.speedAtLevel(k), 0f)
        for (k in 0..15) {
            val s = lvl(k)
            assertEquals(ALL[k], GameSpeeds.maxUnlockedSpeed(s), 0f)
            assertEquals(ALL.subList(0, k + 1), GameSpeeds.unlocked(s))
            for (v in ALL.subList(0, k + 1)) assertTrue("L$k unlocks $v", GameSpeeds.isUnlocked(s, v))
            if (k < 15) assertFalse(GameSpeeds.isUnlocked(s, ALL[k + 1]))
            assertTrue(GameSpeeds.maxUnlockedSpeed(s) <= 15f)
        }
        // 16x no longer exists anywhere.
        assertFalse(GameSpeeds.SPEEDS.any { it > 15f })
        assertFalse(GameSpeeds.isUnlocked(lvl(15), 16))
        assertFalse(GameSpeeds.isUnlocked(lvl(15), 16f))
        assertEquals(15f, GameSpeeds.MAX_SPEED, 0f)
        assertTrue(p.description.contains("1.5x"))
        assertFalse(p.description.contains("16x"))
    }

    @Test fun labelsFormatWholeNumbersAndHalf() {
        assertEquals(listOf("1x", "1.5x", "2x", "3x", "15x"),
            listOf(1f, 1.5f, 2f, 3f, 15f).map { GameSpeeds.label(it) })
        assertEquals(ALL.map { if (it == 1.5f) "1.5x" else "${it.toInt()}x" }, ALL.map { GameSpeeds.label(it) })
    }

    /** Exact Game Speed research durations, research level 1..15 (1.3.60 curve, unchanged in 1.3.61). */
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
            assertEquals("L$level GameSpeeds", ms, GameSpeeds.durationMs(level))
            assertEquals("L$level project", ms, p.durationMs(level - 1))
            assertEquals("L$level days", ms.toDouble() / GameSpeeds.DAY_MS, GameSpeeds.durationDays(level), 1e-12)
            assertTrue("L$level $ms after $prev", ms > prev)
            prev = ms
        }
        assertEquals(3 * 10 * hour, p.durationMs(5))          // L6 = 3x L5
        assertEquals(3 * 30 * hour, p.durationMs(6))          // L7 = 3x L6
        for (level in 8..15) {
            val ratio = p.durationMs(level - 1).toDouble() / p.durationMs(level - 2)
            assertEquals("L$level / L${level - 1}", 1.1, ratio, 1e-6)
        }
        assertTrue(p.durationMs(14) < 14 * GameSpeeds.DAY_MS)
        assertEquals(694_522_774L, p.durationMs(14))
        assertTrue(p.durationMs(14) > 192 * hour)
        assertEquals(0L, GameSpeeds.durationMs(0))
        assertEquals(0L, GameSpeeds.durationMs(16))
    }

    @Test fun rowDescriptionShowsMinutesAndHours() {
        assertEquals("Game Speed — up to 1x; next: 1.5x, 1m 0s", GameSpeeds.rowDescription(SaveData()))
        assertEquals("Game Speed — up to 1.5x; next: 2x, 5m 0s", GameSpeeds.rowDescription(lvl(1)))
        assertEquals("Game Speed — up to 4x; next: 5x, 10h 0m", GameSpeeds.rowDescription(lvl(4)))
        assertEquals("Game Speed — up to 7x; next: 8x, 4d 3h", GameSpeeds.rowDescription(lvl(7)))
        assertEquals("Game Speed — up to 13x; next: 14x, 7d 7h", GameSpeeds.rowDescription(lvl(13)))
        assertEquals("Game Speed — up to 14x; next: 15x, 8d", GameSpeeds.rowDescription(lvl(14)))
        assertTrue(GameSpeeds.rowDescription(lvl(15)).contains("up to 15x (complete)"))
        for (k in 0..15) assertFalse(GameSpeeds.rowDescription(lvl(k)).contains("16x"))
    }

    @Test fun debugUnlockAllAndLockAll() {
        val p = ResearchProject.GAME_SPEED
        val s = SaveData()
        GameSpeeds.unlockAll(s)
        assertEquals(15, s.level(p))
        assertTrue(GameSpeeds.allUnlocked(s))
        assertEquals(ALL, GameSpeeds.unlocked(s))
        s.speedIndex = 15
        GameSpeeds.lockAll(s)
        assertEquals(0, s.level(p))
        assertFalse(GameSpeeds.allUnlocked(s))
        assertEquals(listOf(1f), GameSpeeds.unlocked(s))
        assertEquals(0, s.speedIndex)
        assertTrue(s.activeResearch.none { it.project == p })
    }

    @Test fun existingSaveKeepsGameSpeedLevel() {
        val s = SaveStore.fromJson(SaveStore.toJson(lvl(6)))
        assertEquals(6, s.level(ResearchProject.GAME_SPEED))
        assertEquals(6f, GameSpeeds.maxUnlockedSpeed(s), 0f)   // L6 = 6x under the 1.3.61 mapping
        assertEquals(90 * 3_600_000L, ResearchProject.GAME_SPEED.durationMs(6))   // next level L7 = 7x
    }

    @Test fun costsFollowTheNewCurve() {
        val p = ResearchProject.GAME_SPEED
        val expected = listOf(
            150.0, 1_500.0, 20_000.0, 100_000.0, 250_000.0, 1_000_000.0,
            2_500_000.0, 6_250_000.0, 15_625_000.0, 39_062_500.0, 97_656_250.0,
            244_140_625.0, 610_351_563.0, 1_525_878_906.0, 3_814_697_266.0,
        )
        assertEquals(15, expected.size)
        assertEquals(expected, (1..15).map { GameSpeeds.emberCost(it) })
        assertEquals(expected, (0 until 15).map { p.emberCost(it) })
        for (i in 1 until 15) assertTrue("L${i + 1} > L$i", expected[i] > expected[i - 1])
        for (level in 7..15) {
            assertEquals("L$level x2.5", 2.5, expected[level - 1] / expected[level - 2], 1e-6)
        }
        assertEquals(0.0, GameSpeeds.emberCost(0), 0.0)
        assertEquals(0.0, GameSpeeds.emberCost(16), 0.0)
    }

    @Test fun onlyOneLevelAtATimeAndNextAfterComplete() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e12 }
        val bay = ResearchBay(s, clock)
        val p = ResearchProject.GAME_SPEED
        assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
        assertTrue(bay.check(p) is ResearchBay.StartResult.Blocked)   // in progress
        clock.t += GameSpeeds.durationMs(1)
        assertEquals(listOf(p), bay.tick())
        assertEquals(1, s.level(p))
        assertEquals(listOf(1f, 1.5f), GameSpeeds.unlocked(s))
        assertEquals(ResearchBay.StartResult.Ok, bay.start(p))         // L2 = 2x
        bay.completeAllNow()
        assertEquals(2, s.level(p))
        assertEquals(listOf(1f, 1.5f, 2f), GameSpeeds.unlocked(s))
    }

    @Test fun buttonCyclesOnlyUnlockedSpeedsAndWraps() {
        val s = lvl(2)   // up to 2x: 1x, 1.5x, 2x
        assertEquals(listOf(1f, 1.5f, 2f), GameSpeeds.unlocked(s))
        assertEquals(1, GameSpeeds.cycleIndex(s, 0))
        assertEquals(2, GameSpeeds.cycleIndex(s, 1))
        assertEquals(0, GameSpeeds.cycleIndex(s, 2))
        assertEquals(1, GameSpeeds.cycleIndex(s, 4))   // 4x locked: clamp to 1x, cycle to 1.5x
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        e.cycleSpeed(); assertEquals(1.5f, e.speed, 0f)
        e.cycleSpeed(); assertEquals(2f, e.speed, 0f)
        e.cycleSpeed(); assertEquals(1f, e.speed, 0f)
        val fresh = SaveData()
        assertEquals(0, GameSpeeds.cycleIndex(fresh, 0))
        assertEquals(0, GameSpeeds.cycleIndex(fresh, 7))
    }

    @Test fun levelOneUnlocksOnePointFiveOnly() {
        val s = lvl(1)
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(1f, e.speed, 0f)
        e.cycleSpeed(); assertEquals(1.5f, e.speed, 0f)
        assertEquals("1.5x", GameSpeeds.label(e.speed))
        // Fixed-step engine: over two 1/60 s frames at 1.5x, three simulation steps run.
        val t0 = e.time
        e.advance(GameEngine.STEP); e.advance(GameEngine.STEP)
        assertEquals(3 * GameEngine.STEP, e.time - t0, 1e-6f)
        e.cycleSpeed(); assertEquals(1f, e.speed, 0f)
    }

    @Test fun invalidSavedIndexFallsBackTo1x() {
        val s = SaveData().apply { speedIndex = 4 }
        SaveMigrations.normalize(s)
        assertEquals(0, s.speedIndex)
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(1f, e.speed, 0f)
        e.speedIndex = 14
        assertEquals(1f, e.speed, 0f)
    }

    @Test fun fifteenXRunsCorrectStepsPerFrame() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 15 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(15f, e.speed, 0f)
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
            speedIndex = 2   // old 3x
        }
        val m = SaveMigrations.migrate(s, 7, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(3, m.level(ResearchProject.GAME_SPEED))
        assertEquals(listOf(1f, 1.5f, 2f, 3f), GameSpeeds.unlocked(m))
        assertEquals(4, m.level(ResearchProject.BOUNTY_BONUS))
        GameSpeeds.OLD_KEYS.forEach { assertFalse(it in m.research) }
        assertEquals(3, m.speedIndex)   // still 3x after the v13 index shift
        assertEquals(3f, GameEngine(m, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true).speed, 0f)
    }

    @Test fun v7InProgressNextTierKeepsRemainingTime() {
        val end = 1_000L + GameSpeeds.durationMs(4)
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
        assertEquals(13.0 + GameSpeeds.legacyEmberCost(5) + GameSpeeds.legacyCoreCost(5), m.ember, 0.0)
        assertEquals(3_000_000.0, GameSpeeds.legacyEmberCost(5), 0.0)
    }

    @Test fun migrationDoesNotGrantLegacyFreeSpeeds() {
        val s = SaveData().apply { version = 6; speedIndex = 3; ember = 10.0 }
        val m = SaveMigrations.migrate(s, 6, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(0, m.speedIndex)
        assertEquals(0, m.level(ResearchProject.GAME_SPEED))
        assertEquals(listOf(1f), GameSpeeds.unlocked(m))
        assertEquals(10.0, m.ember, 0.0)
    }

    @Test fun v12SaveKeepsItsChosenSpeedAfterIndexShift() {
        // v12: index i meant (i+1)x. L15 unlocks 15x now, so old 15x and 16x both land on 15x.
        val cases = mapOf(0 to 0, 1 to 2, 2 to 3, 5 to 6, 13 to 14, 14 to 15, 15 to 15)
        for ((old, new) in cases) {
            val json = SaveStore.toJson(SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = old })
                .put("version", 12)
            val m = SaveStore.fromJson(json)
            assertEquals("old index $old", new, m.speedIndex)
            assertEquals(15, m.level(ResearchProject.GAME_SPEED))
        }
        // A current (v13) save is not shifted again.
        val cur = SaveStore.fromJson(SaveStore.toJson(SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 1 }))
        assertEquals(1, cur.speedIndex)
        assertEquals(1.5f, GameEngine(cur, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true).speed, 0f)
    }
}

class GameSpeedCycleTest {
    private val ALL = listOf(1f, 1.5f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f, 15f)

    @Test fun allFifteenResearchedCycleIsExactly1To15IncludingHalfAndWraps() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this) }
        assertEquals(ALL, GameSpeeds.unlocked(s))
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        val seen = ArrayList<Float>()
        seen += e.speed
        repeat(16) { e.cycleSpeed(); seen += e.speed }
        assertEquals(ALL + 1f, seen)
        assertFalse(seen.any { it > 15f })
    }

    @Test fun maxSpeedIsFifteenXNeverSixteen() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 15 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(15f, e.speed, 0f)
        e.cycleSpeed(); assertEquals(1f, e.speed, 0f)   // wraps at 15x
    }

    @Test fun levelFourteenSaveStillHasOneLevelLeftToReachFifteenX() {
        val s = SaveStore.fromJson(SaveStore.toJson(SaveData().apply { research["GAME_SPEED"] = 14; ember = 1e12 }))
        val p = ResearchProject.GAME_SPEED
        assertEquals(14, s.level(p))
        assertEquals(14f, GameSpeeds.maxUnlockedSpeed(s), 0f)
        assertFalse(GameSpeeds.allUnlocked(s))
        assertFalse(GameSpeeds.isUnlocked(s, 15))
        val bay = ResearchBay(s)
        assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
        assertEquals(694_522_774L, s.activeResearch.single { it.project == p }.let { it.endMs - it.startMs })
        bay.completeAllNow()
        assertEquals(15, s.level(p))
        assertTrue(GameSpeeds.isUnlocked(s, 15))
        assertFalse(GameSpeeds.isUnlocked(s, 16))
        assertTrue(bay.check(p) is ResearchBay.StartResult.Blocked)
    }

    @Test fun everyLevelCyclesExactlyThroughItsUnlockedSpeeds() {
        for (k in 0..15) {
            val s = SaveData().apply { research[ResearchProject.GAME_SPEED.saveKey] = k }
            var idx = 0; val seen = ArrayList<Float>()
            repeat(k + 1) { seen += GameSpeeds.SPEEDS[idx]; idx = GameSpeeds.cycleIndex(s, idx) }
            assertEquals(ALL.subList(0, k + 1), seen)
            assertEquals(0, idx)
        }
    }

    @Test(timeout = 5_000) fun oldSavedSpeedIndexesNeverLoopOrThrowAndBecome1x() {
        for (old in listOf(0, 1, 2, 3, 4, 14, 15, 99, -1, Int.MAX_VALUE, Int.MIN_VALUE)) {
            val s = SaveData().apply { version = 6; speedIndex = old; ember = 5.0 }
            val m = SaveMigrations.migrate(s, 6, LegacyFields())
            assertEquals("old index $old", 0, m.speedIndex)
            val e = GameEngine(m, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
            assertEquals(1f, e.speed, 0f)
            e.cycleSpeed(); assertEquals(1f, e.speed, 0f)
        }
    }

    @Test fun v6SaveWithPartialOldKeysBecomesContiguousLevel() {
        val s = SaveData().apply { version = 6; speedIndex = 2; research["GAME_SPEED_2X"] = 1; research["BOUNTY_BONUS"] = 4 }
        val m = SaveMigrations.migrate(s, 6, LegacyFields())
        assertEquals(0, m.speedIndex)                         // pre-v7 index is wiped
        assertEquals(1, m.level(ResearchProject.GAME_SPEED))
        assertEquals(4, m.level(ResearchProject.BOUNTY_BONUS))
        assertEquals(listOf(1f, 1.5f), GameSpeeds.unlocked(m))
        assertFalse("GAME_SPEED_2X" in m.research)
    }
}

class FrameBudgetTest {
    @Test(timeout = 10_000) fun budgetBoundsWorkPerFrameAndKeepsOwedTime() {
        // Dec 22, 2026: a tiny budget still limits combat steps per frame, but owed game time is no longer dropped:
        // it is carried forward, and past the combat backlog bound the wave schedule is advanced on its own.
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 15 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        val t0 = e.time
        e.advance(0.1f, budgetNanos = 1L)
        // 0.1 s x 15 = 1.5 s owed: one combat step runs, up to 1 s stays owed for combat, the rest moves the wave clock.
        assertTrue("wave clock kept pace: ${e.time - t0}", e.time - t0 >= 0.45f)
        val t1 = e.time
        e.advance(GameEngine.STEP, budgetNanos = 1L)
        assertTrue(e.time - t1 >= GameEngine.STEP)
        // With no budget the carried combat time is run too, so total game time equals the real time x 15.
        repeat(10) { e.advance(0.1f) }
        assertEquals((0.2f + GameEngine.STEP) * 15f, e.time - t0, 2 * GameEngine.STEP)
    }
    @Test(timeout = 20_000) fun everyFrameOfAMaxedRunAtMaxSpeedFinishesQuickly() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this); speedIndex = 15 }
        val e = GameEngine(s, UltimateLoadout.all(1000, true), 1.0, startWave = 200, seed = 3, godMode = true)
        repeat(60 * 30) { e.advance(0.1f, budgetNanos = 10_000_000L) }
        assertTrue(e.wave >= 200)
    }
}
