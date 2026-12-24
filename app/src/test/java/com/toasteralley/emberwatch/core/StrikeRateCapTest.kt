package com.toasteralley.emberwatch.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 23, 2026 Strike Rate ceiling: Workshop max L1000 = 160/s; all Research Bay Strike Rate multipliers
 * together x1.5625 (160 -> 250/s); Strike Rate Overdrive up to x1.25 (was x100); hard cap 473/s everywhere.
 */
class StrikeRateCapTest {
    private val u = Upgrade.ATTACK_SPEED

    @After fun resetCurve() { FireRateCurves.selected = FireRateCurves.DEFAULT }

    private fun maxedResearch(overdrive: Int = 0, wsLevel: Int = 1000) = SaveData().apply {
        workshop[u.saveKey] = wsLevel
        research[ResearchProject.ATTACK_SPEED_EXT.saveKey] = ResearchProject.ATTACK_SPEED_EXT.maxLevel
        research[ResearchProject.LAB_ATTACK_SPEED.saveKey] = ResearchProject.LAB_ATTACK_SPEED.maxLevel
        research[ResearchProject.PROJECTILE_VELOCITY.saveKey] = ResearchProject.PROJECTILE_VELOCITY.maxLevel
        research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
        research[ResearchProject.OD_FIRE_RATE.saveKey] = overdrive
        masteries[Mastery.ATTACK_SPEED_MASTERY.saveKey] = Mastery.ATTACK_SPEED_MASTERY.maxLevel
    }

    @Test fun workshopMaxesAtL1000With160PerSecond() {
        for (c in FireRateCurve.entries) {
            FireRateCurves.selected = c
            assertEquals(c.name, 160.0, u.value(1000), 1e-12)
            assertEquals(c.name, 160.0, u.value(5000), 1e-12)
            assertEquals(c.name, 160.0, Upgrade.MAX_WORKSHOP_FIRE_RATE, 1e-12)
            // early game unchanged: 0.75/s at L0, 12/s at L125
            for (l in 0..125) assertEquals(0.75 + 0.09 * l, u.value(l), 1e-12)
        }
        assertEquals(1000, WorkshopLabs.effectiveMax(u, SaveData()))
        assertFalse(WorkshopLabs.isUncapped(u))
        val old = SaveData().apply { workshop[u.saveKey] = 7500 }
        SaveMigrations.clampWorkshop(old)
        assertEquals(1000, old.level(u))
        assertEquals(160.0, TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 50_000 }).fireRate, 1e-12)
    }

    @Test fun workshopLevelsAllRiseAndLookDifferent() {
        for (c in FireRateCurve.entries) {
            FireRateCurves.selected = c
            for (l in 0 until 1000) {
                assertTrue(c.name + " L" + l, u.value(l + 1) > u.value(l))
                assertFalse(c.name + " L" + l + " looks like L" + (l + 1), u.format(l) == u.format(l + 1))
            }
        }
    }

    @Test fun researchMultipliersCombineToExactly1Point5625() {
        val ext = WorkshopLabs.uncappedResearchMultiplier(Upgrade.ATTACK_SPEED, 100)
        val breech = ResearchProject.LAB_ATTACK_SPEED.effect(30)
        val vel = StrikeRate.velocityToRate(10)
        val mast = 1 + Mastery.ATTACK_SPEED_MASTERY.effect(30)
        assertEquals(1.01, ext, 1e-12)
        assertEquals(1.5625, ext * breech * vel * mast, 1e-12)
        println("Research multipliers: Strike Rate Research x" + ext + ", Rapid Breech x" + breech +
            ", Projectile Velocity x" + vel + ", Strike Rate Mastery x" + mast)
        // without Instant Ember, Projectile Velocity does not raise Strike Rate
        val noInstant = maxedResearch().apply { research.remove(ResearchProject.LIGHT_SPEED_SHOTS.saveKey) }
        assertTrue(TowerStats.resolve(noInstant).fireRate < 250.0)
    }

    @Test fun maxedWorkshopPlusFullResearchIs250() {
        for (c in FireRateCurve.entries) {
            FireRateCurves.selected = c
            assertEquals(c.name, 250.0, TowerStats.resolve(maxedResearch()).fireRate, 1e-9)
        }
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
        assertEquals(1.25, ResearchProject.OD_FIRE_RATE.effect(1000), 1e-12)
        // other Overdrives keep x100
        assertEquals(100.0, ResearchProject.OD_DAMAGE.effect(1000), 1e-9)
    }

    @Test fun maxedSustainedAndBurstRespectTheHardCap() {
        val s = maxedResearch(overdrive = 1000)
        val t = TowerStats.resolve(s)
        assertEquals(312.5, t.fireRate, 1e-9)
        val burst = t.fireRate * t.rapidMult
        println("maxed sustained " + t.fireRate + ", Firestorm x" + t.rapidMult + " burst " + burst)
        val maxed = maxedResearch(overdrive = 1000).apply {
            workshop[Upgrade.FIRESTORM.saveKey] = 85
            research[ResearchProject.FIRESTORM_EXT.saveKey] = ResearchProject.FIRESTORM_EXT.maxLevel
        }
        val tm = TowerStats.resolve(maxed)
        assertEquals(3.7, tm.rapidMult, 1e-12)
        assertTrue(tm.fireRate * tm.rapidMult > StrikeRate.HARD_CAP)
        assertEquals(473.0, StrikeRate.clamp(tm.fireRate * tm.rapidMult), 0.0)
    }

    @Test fun engineNeverFiresFasterThan473() {
        val s = maxedResearch(overdrive = 1000).apply {
            workshop[Upgrade.FIRESTORM.saveKey] = 85
            research[ResearchProject.FIRESTORM_EXT.saveKey] = ResearchProject.FIRESTORM_EXT.maxLevel
            workshop[Upgrade.RAPID_FIRE.saveKey] = 85
        }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 2, godMode = true)
        assertTrue(e.stats.fireRate <= 473.0)
        var sawBurst = false
        repeat(3000) {
            e.step()
            assertTrue("effective " + e.effectiveFireRate, e.effectiveFireRate <= 473.0)
            if (e.rapidActive) sawBurst = true
        }
        assertTrue("a Firestorm burst happened", sawBurst)
        assertEquals(473.0, StrikeRate.HARD_CAP, 0.0)
    }

    @Test fun firestormBurstRaisesTheRateUntilTheCap() {
        // mid game: Workshop L500 with no research, Firestorm L0 burst x2 stays under the cap and doubles the rate
        val mid = TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 500; workshop[Upgrade.FIRESTORM.saveKey] = 0 })
        assertTrue(mid.fireRate * mid.rapidMult < 473.0)
        assertEquals(2.0, mid.rapidMult, 1e-12)
        // every Firestorm level still raises burst speed and duration
        for (l in 0 until 85) {
            assertTrue(Upgrade.firestormSpeed(l + 1) > Upgrade.firestormSpeed(l))
            assertTrue(Upgrade.FIRESTORM.value(l + 1) > Upgrade.FIRESTORM.value(l))
        }
    }
}
