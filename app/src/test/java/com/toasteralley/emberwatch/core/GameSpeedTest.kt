package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameSpeedTest {
    private class FakeClock(var t: Long = 1_000L) : Clock { override fun now() = t }

    @Test fun oneProjectFourteenLevelsMapsToSpeeds() {
        val p = ResearchProject.GAME_SPEED
        assertEquals("Game Speed", p.label)
        assertEquals(14, p.maxLevel)
        assertEquals(0, p.gateWave)
        assertEquals(1, ResearchProject.entries.count { it == p || it.name.startsWith("GAME_SPEED") })
        assertTrue(GameSpeeds.isUnlocked(SaveData(), 1))
        assertEquals(listOf(1), GameSpeeds.unlocked(SaveData()))
        for (k in 0..14) {
            val s = SaveData().apply { research[p.name] = k }
            assertEquals(1 + k, GameSpeeds.maxUnlockedSpeed(s))
            assertEquals((1..(1 + k)).toList(), GameSpeeds.unlocked(s))
            for (n in 1..(1 + k)) assertTrue(GameSpeeds.isUnlocked(s, n))
            if (k < 14) assertFalse(GameSpeeds.isUnlocked(s, k + 2))
        }
        assertEquals("Game Speed — up to 5x; next: 6x, 8 days, 6,000,000 Bounty + 90 cores",
            GameSpeeds.rowDescription(SaveData().apply { research[p.name] = 4 }))
        assertTrue(GameSpeeds.rowDescription(SaveData().apply { research[p.name] = 14 }).contains("up to 15x"))
    }

    @Test fun perLevelDurationsExactAndNonDecreasing() {
        val days = mapOf(
            2 to 1.0, 3 to 3.0, 4 to 5.0, 5 to 7.0, 6 to 8.0, 7 to 9.0,
            8 to 10.5, 9 to 11.0, 10 to 12.0, 11 to 14.0, 12 to 16.0,
            13 to 20.0, 14 to 30.0, 15 to 50.0,
        )
        for ((n, d) in mapOf(2 to 1.0, 3 to 3.0, 5 to 7.0, 7 to 9.0, 10 to 12.0, 13 to 20.0, 15 to 50.0)) {
            assertEquals("original ${n}x", d, days[n]!!, 0.0)
        }
        var prev = -1.0
        val p = ResearchProject.GAME_SPEED
        for (n in 2..15) {
            val d = days[n]!!
            val level = n - 2   // researching this level unlocks speed n
            assertEquals(d, GameSpeeds.durationDays(n), 0.0)
            assertEquals(p.durationMs(level), GameSpeeds.durationMs(n))
            assertEquals("${n}x ms", (d * GameSpeeds.DAY_MS).toLong(), p.durationMs(level))
            assertTrue("${n}x $d after $prev", d >= prev)
            prev = d
        }
        assertEquals((21 * GameSpeeds.DAY_MS) / 2, p.durationMs(6))   // 8x is level index 6
    }

    @Test fun costsEscalateAlongTheChain() {
        val p = ResearchProject.GAME_SPEED
        var prevB = -1.0; var prevC = -1L
        for (lvl in 0 until 14) {
            val b = p.bountyCost(lvl); val c = p.coreCost(lvl)
            assertTrue("L$lvl bounty $b after $prevB", b > prevB)
            assertTrue("L$lvl cores $c after $prevC", c > prevC)
            assertEquals(GameSpeeds.bountyCost(lvl + 2), b, 0.0)
            assertEquals(GameSpeeds.coreCost(lvl + 2), c)
            prevB = b; prevC = c
        }
        assertEquals(3_000_000.0, p.bountyCost(3), 0.0)   // researching L3→L4 unlocks 5x
        assertEquals(250_000.0, p.bountyCost(0), 0.0)
        assertEquals(3_000_000_000.0, p.bountyCost(13), 0.0)
    }

    @Test fun onlyOneLevelAtATimeAndNextAfterComplete() {
        val clock = FakeClock()
        val s = SaveData().apply { bounty = 1e12; cores = 100_000 }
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
        val s = SaveData().apply { research[ResearchProject.GAME_SPEED.name] = 2 }   // up to 3x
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
            version = 7; bounty = 10.0; cores = 3
            research["GAME_SPEED_2X"] = 1; research["GAME_SPEED_3X"] = 1   // level 2, next is 4x
        }
        val m = SaveMigrations.migrate(s, 7, LegacyFields(
            oldActiveResearch = listOf(LegacyActiveResearch("GAME_SPEED_5X", 1, 1L, 2L))))
        assertEquals(2, m.level(ResearchProject.GAME_SPEED))
        assertTrue(m.activeResearch.none { it.project == ResearchProject.GAME_SPEED })
        assertEquals(10.0 + GameSpeeds.bountyCost(5), m.bounty, 0.0)
        assertEquals(3L + GameSpeeds.coreCost(5), m.cores)
    }

    @Test fun migrationDoesNotGrantLegacyFreeSpeeds() {
        val s = SaveData().apply { version = 6; speedIndex = 3; bounty = 10.0 }
        val m = SaveMigrations.migrate(s, 6, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(0, m.speedIndex)
        assertEquals(0, m.level(ResearchProject.GAME_SPEED))
        assertEquals(listOf(1), GameSpeeds.unlocked(m))
        assertEquals(10.0, m.bounty, 0.0)
    }
}

class GameSpeedCycleTest {
    @Test fun allFourteenResearchedCycleIsExactly1To15AndWraps() {
        val s = SaveData().apply { GameSpeeds.unlockAll(this) }
        assertEquals((1..15).toList(), GameSpeeds.unlocked(s))
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        val seen = ArrayList<Int>()
        seen += e.speed
        repeat(15) { e.cycleSpeed(); seen += e.speed }
        assertEquals((1..15).toList() + 1, seen)
    }

    @Test fun everyLevelCyclesExactlyOneThroughKPlusOne() {
        for (k in 0..14) {
            val s = SaveData().apply { research[ResearchProject.GAME_SPEED.name] = k }
            var idx = 0; val seen = ArrayList<Int>()
            val top = k + 1
            repeat(top) { seen += GameSpeeds.SPEEDS[idx]; idx = GameSpeeds.cycleIndex(s, idx) }
            assertEquals((1..top).toList(), seen)
            assertEquals(0, idx)
        }
    }

    @Test(timeout = 5_000) fun oldSavedSpeedIndexesNeverLoopOrThrowAndBecome1x() {
        for (old in listOf(0, 1, 2, 3, 4, 14, 15, 99, -1, Int.MAX_VALUE, Int.MIN_VALUE)) {
            val s = SaveData().apply { version = 6; speedIndex = old; bounty = 5.0 }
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
