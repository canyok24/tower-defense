package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchTest {
    private class FakeClock(var t: Long = 1_000L) : Clock { override fun now() = t }

    @Test fun lightSpeedShotsSpec() {
        val p = ResearchProject.LIGHT_SPEED_SHOTS
        assertEquals(1, p.maxLevel)
        assertEquals(3_000_000.0, p.emberCost(0), 0.0)
        assertEquals(20 * 3_600_000L, p.durationMs(0))
        assertEquals(10, p.gateWave)
    }

    @Test fun timerCompletesOnWallClock() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 5_000_000.0; bestWave = 10; legacyUnlockedStage = 5 }
        val bay = ResearchBay(s, clock)
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.LIGHT_SPEED_SHOTS))
        assertEquals(2_000_000.0, s.ember, 0.0)
        clock.t += 19 * 3_600_000L
        assertTrue(bay.tick().isEmpty())
        assertEquals(0, s.level(ResearchProject.LIGHT_SPEED_SHOTS))
        clock.t += 3_600_000L
        assertEquals(listOf(ResearchProject.LIGHT_SPEED_SHOTS), bay.tick())
        assertEquals(1, s.level(ResearchProject.LIGHT_SPEED_SHOTS))
        assertTrue(bay.check(ResearchProject.LIGHT_SPEED_SHOTS) is ResearchBay.StartResult.Blocked)
    }

    @Test fun gatesSlotsAndBypass() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e9; bestWave = 0 }
        val bay = ResearchBay(s, clock)
        assertTrue(bay.check(ResearchProject.LIGHT_SPEED_SHOTS) is ResearchBay.StartResult.Blocked)
        assertEquals(ResearchBay.StartResult.Ok, bay.check(ResearchProject.LIGHT_SPEED_SHOTS, bypass = true))
        bay.start(ResearchProject.STARTING_CASH)
        s.bestWave = 50
        bay.start(ResearchProject.LAB_DAMAGE)
        // Bays 1-4 are free: fill the other two free bays, then the next line is blocked.
        val extra = ResearchProject.entries.filter { !it.isRetired && it != ResearchProject.STARTING_CASH && it != ResearchProject.LAB_DAMAGE && bay.gateOpen(it, false) && bay.check(it) == ResearchBay.StartResult.Ok }
        for (p in extra.take(2)) assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
        assertTrue(bay.check(ResearchProject.LAB_HEALTH) is ResearchBay.StartResult.Blocked) // all four free bays are busy (bays 5-7 cost Diamonds)
        bay.completeAllNow()
        assertEquals(1, s.level(ResearchProject.STARTING_CASH))
        assertTrue(s.activeResearch.isEmpty())
    }

    @Test fun lightSpeedConvertsVelocityIntoFireRate() {
        val s = SaveData().apply { research[ResearchProject.PROJECTILE_VELOCITY.saveKey] = 10 }
        val before = TowerStats.resolve(s)
        assertFalse(before.lightSpeed)
        s.research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
        val after = TowerStats.resolve(s)
        assertTrue(after.lightSpeed)
        assertTrue(after.projectileSpeed.isInfinite())
        assertEquals(before.fireRate * StrikeRate.VELOCITY_MAX, after.fireRate, 1e-9)
    }

    @Test fun lightSpeedHitsInstantly() {
        val s = SaveData().apply { research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1 }
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 5)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f)   // inside the 0.25*worldH base range
        val hp = m.hp
        e.step()
        assertTrue(e.shots.isEmpty())
        assertTrue(m.hp < hp || !m.alive)
    }
}
