package com.toasteralley.emberwatch.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 23, 2026 Strike Rate + Firestorm redesign: Workshop Strike Rate max L200 = 50/s; the four Research Bay
 * Strike Rate multipliers together x2 (50 -> 100/s); Strike Rate Overdrive up to x1.25 (100 -> 125/s);
 * sustained cap 198/s; Firestorm chance up to 28%, burst x4, 2.00 s up to 5.55 s, no restart while running,
 * and bursts are not clipped by the sustained cap.
 */
class StrikeRateCapTest {
    private val u = Upgrade.ATTACK_SPEED

    @After fun resetCurve() { FireRateCurves.selected = FireRateCurves.DEFAULT }

    private fun maxedResearch(overdrive: Int = 0, wsLevel: Int = 200) = SaveData().apply {
        workshop[u.saveKey] = wsLevel
        research[ResearchProject.ATTACK_SPEED_EXT.saveKey] = ResearchProject.ATTACK_SPEED_EXT.maxLevel
        research[ResearchProject.LAB_ATTACK_SPEED.saveKey] = ResearchProject.LAB_ATTACK_SPEED.maxLevel
        research[ResearchProject.PROJECTILE_VELOCITY.saveKey] = ResearchProject.PROJECTILE_VELOCITY.maxLevel
        research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
        research[ResearchProject.OD_FIRE_RATE.saveKey] = overdrive
        masteries[Mastery.ATTACK_SPEED_MASTERY.saveKey] = Mastery.ATTACK_SPEED_MASTERY.maxLevel
    }

    @Test fun workshopMaxesAtL200With50PerSecond() {
        for (c in FireRateCurve.entries) {
            FireRateCurves.selected = c
            assertEquals(c.name, 50.0, u.value(200), 1e-12)
            assertEquals(c.name, 50.0, u.value(5000), 1e-12)
            assertEquals(c.name, 50.0, Upgrade.MAX_WORKSHOP_FIRE_RATE, 1e-12)
            assertEquals(c.name, 12.0, u.value(125), 1e-12)
            for (l in 0..125) assertEquals(0.75 + 0.09 * l, u.value(l), 1e-12)
        }
        assertEquals(200, u.maxLevel)
        assertEquals(200, WorkshopLabs.effectiveMax(u, SaveData()))
        assertFalse(WorkshopLabs.isUncapped(u))
        assertEquals(100, ResearchProject.ATTACK_SPEED_EXT.maxLevel)
        val old = SaveData().apply { workshop[u.saveKey] = 7500 }
        SaveMigrations.clampWorkshop(old)
        assertEquals(200, old.level(u))
        assertEquals(50.0, TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 50_000 }).fireRate, 1e-12)
    }

    @Test fun workshopLevelsAllRiseAndLookDifferent() {
        for (c in FireRateCurve.entries) {
            FireRateCurves.selected = c
            for (l in 0 until 200) {
                assertTrue(c.name + " L" + l, u.value(l + 1) > u.value(l))
                assertFalse(c.name + " L" + l + " looks like L" + (l + 1), u.format(l) == u.format(l + 1))
            }
        }
    }

    @Test fun researchMultipliersCombineToExactly2() {
        val ext = WorkshopLabs.uncappedResearchMultiplier(Upgrade.ATTACK_SPEED, 100)
        val breech = ResearchProject.LAB_ATTACK_SPEED.effect(30)
        val vel = StrikeRate.velocityToRate(10)
        val mast = 1 + Mastery.ATTACK_SPEED_MASTERY.effect(30)
        assertEquals(1.01, ext, 1e-12)
        assertEquals(2.0, ext * breech * vel * mast, 1e-12)
        println("Research multipliers: Strike Rate Research x" + ext + ", Rapid Breech x" + breech +
            ", Projectile Velocity x" + vel + ", Strike Rate Mastery x" + mast)
    }

    @Test fun maxedWorkshopPlusFullResearchIs100AndOverdriveMakes125() {
        for (c in FireRateCurve.entries) {
            FireRateCurves.selected = c
            assertEquals(c.name, 100.0, TowerStats.resolve(maxedResearch()).fireRate, 1e-9)
            assertEquals(c.name, 125.0, TowerStats.resolve(maxedResearch(overdrive = 1000)).fireRate, 1e-9)
        }
    }

    @Test fun sustainedCapIs198() {
        assertEquals(198.0, StrikeRate.SUSTAINED_CAP, 0.0)
        assertEquals(198.0, StrikeRate.clampSustained(500.0), 0.0)
        assertEquals(125.0, StrikeRate.clampSustained(125.0), 0.0)
        assertTrue(TowerStats.resolve(maxedResearch(overdrive = 1000)).fireRate < 198.0)
    }

    @Test fun everyResearchLevelRaisesStrikeRate() {
        val lines = listOf(
            ResearchProject.ATTACK_SPEED_EXT to 100,
            ResearchProject.LAB_ATTACK_SPEED to 30,
            ResearchProject.PROJECTILE_VELOCITY to 10,
        )
        for ((p, max) in lines) for (l in 0 until max) {
            val a = maxedResearch().apply { research[p.saveKey] = l }
            val b = maxedResearch().apply { research[p.saveKey] = l + 1 }
            assertTrue(p.name + " L" + l, TowerStats.resolve(b).fireRate > TowerStats.resolve(a).fireRate)
        }
        for (l in 0 until 30) {
            val a = maxedResearch().apply { masteries[Mastery.ATTACK_SPEED_MASTERY.saveKey] = l }
            val b = maxedResearch().apply { masteries[Mastery.ATTACK_SPEED_MASTERY.saveKey] = l + 1 }
            assertTrue("Mastery L" + l, TowerStats.resolve(b).fireRate > TowerStats.resolve(a).fireRate)
        }
        for (l in 0 until 1000) {
            assertTrue("Overdrive L" + l, StrikeRate.overdrive(l + 1) > StrikeRate.overdrive(l))
            val a = maxedResearch(overdrive = l)
            val b = maxedResearch(overdrive = l + 1)
            assertTrue("Overdrive L" + l, TowerStats.resolve(b).fireRate > TowerStats.resolve(a).fireRate)
        }
        assertEquals(1.0, StrikeRate.overdrive(0), 0.0)
        assertEquals(1.25, StrikeRate.overdrive(1000), 1e-12)
        assertEquals(100.0, ResearchProject.OD_DAMAGE.effect(1000), 1e-9)
    }

    private fun firestormSave(firestorm: Int, chance: Int, chanceResearch: Int = 0, maxedRate: Boolean = false) =
        (if (maxedRate) maxedResearch(overdrive = 1000) else SaveData()).apply {
            workshop[Upgrade.FIRESTORM.saveKey] = firestorm
            research[ResearchProject.FIRESTORM_EXT.saveKey] = ResearchProject.FIRESTORM_EXT.maxLevel
            workshop[Upgrade.RAPID_FIRE.saveKey] = chance
            research[ResearchProject.RAPID_FIRE_EXT.saveKey] = chanceResearch
        }

    @Test fun firestormChanceReaches28PercentAtL85() {
        assertEquals(0.0, Upgrade.firestormChance(0), 0.0)
        assertEquals(0.28, Upgrade.firestormChance(85), 1e-12)
        for (l in 0 until 85) assertTrue(Upgrade.firestormChance(l + 1) > Upgrade.firestormChance(l))
        assertEquals(0.28, TowerStats.resolve(firestormSave(0, 85)).rapidChance, 1e-12)
        assertEquals(0.28, TowerStats.resolve(firestormSave(0, 85, chanceResearch = 200)).rapidChance, 1e-12)
        // research still helps below the 28% cap
        val low = TowerStats.resolve(firestormSave(0, 20)).rapidChance
        val lowR = TowerStats.resolve(firestormSave(0, 20, chanceResearch = 200)).rapidChance
        assertTrue(lowR > low)
    }

    @Test fun firestormBurstIsAlwaysTimes4AndLasts2To5Point55Seconds() {
        for (l in 0..85) assertEquals(4.0, TowerStats.resolve(firestormSave(l, 85)).rapidMult, 0.0)
        assertEquals(2.0, Upgrade.FIRESTORM.value(0), 1e-12)
        assertEquals(5.55, Upgrade.FIRESTORM.value(85), 1e-12)
        assertEquals(5.55, TowerStats.resolve(firestormSave(85, 85)).rapidDuration.toDouble(), 1e-6)
        for (l in 0 until 85) assertTrue("duration L" + l, Upgrade.FIRESTORM.value(l + 1) > Upgrade.FIRESTORM.value(l))
    }

    @Test fun firestormBurstsAboveThe198SustainedCap() {
        val e = GameEngine(firestormSave(85, 85, maxedRate = true), UltimateLoadout.NONE, 1.0, seed = 2, godMode = true)
        assertEquals(125.0, e.stats.fireRate, 1e-9)
        assertEquals(125.0, e.effectiveFireRate, 1e-9)
        var burstRate = 0.0
        var bursts = 0
        var wasActive = false
        repeat(60 * 120) {
            e.step()
            if (e.rapidActive) {
                burstRate = maxOf(burstRate, e.effectiveFireRate)
                if (!wasActive) bursts++
            }
            assertTrue(e.effectiveFireRate <= 125.0 * 4.0 + 1e-9)
            wasActive = e.rapidActive
        }
        assertEquals(500.0, burstRate, 1e-9)
        assertTrue("burst above 198/s", burstRate > 198.0)
        assertTrue("bursts happened: " + bursts, bursts >= 1)
    }

    @Test fun firestormDoesNotRestartWhileRunning() {
        // chance 100% is impossible, so use 28% and check that no burst lasts longer than its duration
        val e = GameEngine(firestormSave(85, 85), UltimateLoadout.NONE, 1.0, seed = 4, godMode = true)
        val duration = e.stats.rapidDuration
        assertEquals(5.55, duration.toDouble(), 1e-6)
        var active = 0f
        var longest = 0f
        var bursts = 0
        var wasActive = false
        val dt = 1f / 60f
        repeat(60 * 600) {
            e.step()
            if (e.rapidActive) {
                active += dt
                if (!wasActive) bursts++
                longest = maxOf(longest, active)
            } else active = 0f
            wasActive = e.rapidActive
        }
        println("bursts " + bursts + " longest " + longest)
        assertTrue("bursts happened: " + bursts, bursts >= 2)
        assertTrue("longest burst " + longest + " vs duration " + duration, longest <= duration + 2 * dt)
    }
}
