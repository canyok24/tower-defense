package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameSpeedTest {
    private class FakeClock(var t: Long = 1_000L) : Clock { override fun now() = t }

    @Test fun fourteenSpeedProjectsAnd1xIsFree() {
        assertEquals((1..15).toList(), GameSpeeds.SPEEDS.toList())
        assertEquals(null, GameSpeeds.projectOf(1))
        assertEquals(14, GameSpeeds.PROJECTS.size)
        assertTrue(GameSpeeds.isUnlocked(SaveData(), 1))
        for (n in 2..15) {
            val p = GameSpeeds.projectOf(n)!!
            assertEquals("Game Speed ${n}x", p.label)
            assertEquals(1, p.maxLevel)
            assertEquals(0, p.gateWave)
            assertEquals(n, p.gameSpeed)
            assertEquals(if (n == 2) null else GameSpeeds.projectOf(n - 1), p.requires)
            assertFalse(GameSpeeds.isUnlocked(SaveData(), n))
        }
        assertTrue(ResearchProject.LIGHT_SPEED_SHOTS.gameSpeed == null)
        assertTrue(ResearchProject.BAY_EXPANSION.requires == null)
    }

    @Test fun durationsExactAndNonDecreasing() {
        val days = mapOf(
            2 to 1.0, 3 to 3.0, 4 to 5.0, 5 to 7.0, 6 to 8.0, 7 to 9.0,
            8 to 10.5, 9 to 11.0, 10 to 12.0, 11 to 14.0, 12 to 16.0,
            13 to 20.0, 14 to 30.0, 15 to 50.0,
        )
        // Original seven stay exact; in-betweens were raised only enough to keep the chain non-decreasing.
        for ((n, d) in mapOf(2 to 1.0, 3 to 3.0, 5 to 7.0, 7 to 9.0, 10 to 12.0, 13 to 20.0, 15 to 50.0)) {
            assertEquals("original ${n}x", d, days[n]!!, 0.0)
        }
        var prev = -1.0
        for (n in 2..15) {
            val d = days[n]!!
            assertEquals(d, GameSpeeds.durationDays(n), 0.0)
            val ms = GameSpeeds.projectOf(n)!!.durationMs(0)
            assertEquals("${n}x ms", (d * GameSpeeds.DAY_MS).toLong(), ms)
            assertEquals(d * 24 * 3_600_000.0, ms.toDouble(), 0.0)
            assertTrue("${n}x $d after $prev", d >= prev)
            prev = d
        }
        assertEquals((21 * GameSpeeds.DAY_MS) / 2, ResearchProject.GAME_SPEED_8X.durationMs(0))
    }

    @Test fun costsEscalateAlongTheChain() {
        var prevB = -1.0; var prevC = -1L
        for (n in 2..15) {
            val p = GameSpeeds.projectOf(n)!!
            val b = p.bountyCost(0); val c = p.coreCost(0)
            assertTrue("${n}x bounty $b after $prevB", b > prevB)
            assertTrue("${n}x cores $c after $prevC", c > prevC)
            assertTrue(b.isFinite())
            prevB = b; prevC = c
        }
        assertEquals(3_000_000.0, ResearchProject.GAME_SPEED_5X.bountyCost(0), 0.0)
    }

    @Test fun chainOrderBlocksUntilPreviousIsDone() {
        val clock = FakeClock()
        val s = SaveData().apply { bounty = 1e12; cores = 100_000 }
        val bay = ResearchBay(s, clock)
        assertTrue(bay.check(ResearchProject.GAME_SPEED_3X) is ResearchBay.StartResult.Blocked)
        assertTrue(bay.check(ResearchProject.GAME_SPEED_15X) is ResearchBay.StartResult.Blocked)
        assertEquals(ResearchBay.StartResult.Ok, bay.check(ResearchProject.GAME_SPEED_2X))
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.GAME_SPEED_2X))
        // still blocked while 2x is in progress
        assertTrue(bay.check(ResearchProject.GAME_SPEED_3X) is ResearchBay.StartResult.Blocked)
        clock.t += GameSpeeds.durationMs(2)
        assertEquals(listOf(ResearchProject.GAME_SPEED_2X), bay.tick())
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.GAME_SPEED_3X))
        bay.completeAllNow()
        // cannot skip 4x to start 5x
        assertTrue(bay.check(ResearchProject.GAME_SPEED_5X) is ResearchBay.StartResult.Blocked)
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.GAME_SPEED_4X))
    }

    @Test fun buttonCyclesOnlyUnlockedSpeedsAndWraps() {
        val s = SaveData()
        assertEquals(listOf(1), GameSpeeds.unlocked(s))
        assertEquals(0, GameSpeeds.cycleIndex(s, 0))          // only 1x: tap is a no-op
        assertEquals(0, GameSpeeds.cycleIndex(s, 7))
        s.research[ResearchProject.GAME_SPEED_2X.name] = 1
        s.research[ResearchProject.GAME_SPEED_3X.name] = 1     // 4x not unlocked
        assertEquals(listOf(1, 2, 3), GameSpeeds.unlocked(s))
        assertEquals(1, GameSpeeds.cycleIndex(s, 0))           // 1x -> 2x
        assertEquals(2, GameSpeeds.cycleIndex(s, 1))           // 2x -> 3x
        assertEquals(0, GameSpeeds.cycleIndex(s, 2))           // 3x -> 1x (wrap)
        assertEquals(1, GameSpeeds.cycleIndex(s, 4))           // 5x unavailable: clamp to 1x then cycle to 2x
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(1, e.speed)
        e.cycleSpeed(); assertEquals(2, e.speed); assertEquals(1, s.speedIndex)
        e.cycleSpeed(); assertEquals(3, e.speed)
        e.cycleSpeed(); assertEquals(1, e.speed); assertEquals(0, s.speedIndex)
    }

    @Test fun invalidSavedIndexFallsBackTo1x() {
        val s = SaveData().apply { speedIndex = 4 }            // would be 5x, not researched
        assertEquals(0, GameSpeeds.clampIndex(s, s.speedIndex))
        SaveMigrations.normalize(s)
        assertEquals(0, s.speedIndex)
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(0, e.speedIndex)
        assertEquals(1, e.speed)
        // even if the engine index is poked at an unavailable speed, gameplay stays at 1x
        e.speedIndex = 14
        assertEquals(1, e.speed)
    }

    @Test fun fifteenXRunsCorrectStepsPerFrame() {
        val s = SaveData().apply {
            GameSpeeds.PROJECTS.forEach { research[it.name] = 1 }
            speedIndex = 14                                    // 15x
        }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(15, e.speed)
        val t0 = e.time
        e.advance(GameEngine.STEP)                             // one 60 fps frame
        assertEquals(15 * GameEngine.STEP, e.time - t0, 1e-5f)
        val t1 = e.time
        e.advance(0.1f)                                        // hitch: 15x * 0.1 / STEP = 90 steps, under the 120 cap
        assertEquals(90 * GameEngine.STEP, e.time - t1, 1e-5f)
        assertTrue(GameEngine.MAX_STEPS_PER_FRAME >= 90)
    }

    @Test fun migrationDoesNotGrantLegacyFreeSpeedsAndResetsIndex() {
        val s = SaveData().apply { version = 6; speedIndex = 3; bounty = 10.0 }  // old 5x slot; now 4x and locked
        val m = SaveMigrations.migrate(s, 6, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(7, m.version)
        assertEquals(0, m.speedIndex)
        for (p in GameSpeeds.PROJECTS) assertEquals(0, m.level(p))
        assertEquals(10.0, m.bounty, 0.0)
        // a later migrate does not invent levels either
        m.speedIndex = 5
        val again = SaveMigrations.migrate(m, SaveData.CURRENT_VERSION, LegacyFields())
        assertEquals(0, again.speedIndex)
        for (p in GameSpeeds.PROJECTS) assertEquals(0, again.level(p))
    }
}
