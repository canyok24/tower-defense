package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** 1.3.16 Overdrive research: nine always-open lines, 1,000 levels, x100 at the top, applied only on completion. */
class OverdriveTest {
    private val lines = ResearchProject.entries.filter { it.isOverdrive }
    private class FakeClock(var t: Long = 1_000_000L) : Clock { override fun now() = t }

    @Test fun nineLinesThreePerTabAllUngated() {
        assertEquals(9, lines.size)
        assertEquals(listOf(ResearchProject.OD_DAMAGE, ResearchProject.OD_FIRE_RATE, ResearchProject.OD_RANGE), lines.filter { it.tab == ResearchTab.ASSAULT })
        assertEquals(listOf(ResearchProject.OD_HULL, ResearchProject.OD_REPAIR, ResearchProject.OD_BARRIER), lines.filter { it.tab == ResearchTab.SHIELD })
        assertEquals(listOf(ResearchProject.OD_EMBER, ResearchProject.OD_TRIBUTE, ResearchProject.OD_INTEREST), lines.filter { it.tab == ResearchTab.LEDGER })
        for (p in lines) { assertEquals(p.name, 0, p.gateWave); assertEquals(1000, p.maxLevel); assertFalse(p.isRetired) }
    }

    @Test fun freshSaveCanStartAllNineWithEmber() {
        val save = SaveData().apply { ember = 1e6; researchSlotsUnlocked = 5; legacyUnlockedStage = 5 }
        assertEquals(0, save.bestWave)
        val bay = ResearchBay(save, FakeClock())
        for (p in lines) assertEquals(p.name, ResearchBay.StartResult.Ok, bay.check(p))
        for (p in lines.take(5)) assertEquals(p.name, ResearchBay.StartResult.Ok, bay.start(p))
        assertEquals("5 slots, 5 lines running", 5, save.activeResearch.size)
        assertEquals(ResearchBay.StartResult.Blocked("All slots busy"), bay.check(lines[5]))
    }

    @Test fun curveIsGeometricAndExactlyX100AtLevel1000() {
        assertEquals(1.0, Overdrive.mult(0), 0.0)
        assertEquals(100.0, Overdrive.mult(1000), 1e-9)
        assertEquals(100.0, ResearchProject.OD_DAMAGE.effect(1000), 1e-9)
        val table = mapOf(1 to 1.0046, 100 to 1.5849, 250 to 3.1623, 500 to 10.0, 750 to 31.623, 1000 to 100.0)
        for ((l, v) in table) assertEquals("L$l", v, Overdrive.mult(l), v * 0.001)
        var prev = 0.0
        for (l in 0..1000) { val m = Overdrive.mult(l); assertTrue(m > prev); prev = m; assertEquals(100.0.pow(l / 1000.0), m, 1e-12) }
        assertEquals(100.0, Overdrive.mult(5000), 1e-9)   // never beyond x100
    }

    @Test fun timePerLevelIsExactlyTheSpec() {
        for (p in lines) {
            var early = 0L; var late = 0L
            for (l in 0 until 100) { assertEquals(864_000L, p.durationMs(l)); early += p.durationMs(l) }
            for (l in 100 until 1000) { assertEquals(9_600_000L, p.durationMs(l)); late += p.durationMs(l) }
            assertEquals("${p.name} L1..100 = 24 h", 86_400L, early / 1000)
            assertEquals("${p.name} L101..1000 = 100 d", 8_640_000L, late / 1000)
        }
        assertEquals(14 * 60 + 24, ResearchProject.OD_DAMAGE.durationMs(0) / 1000)
        assertEquals(2 * 3600 + 40 * 60, ResearchProject.OD_DAMAGE.durationMs(100) / 1000)
        // bulk research sums the per-level times
        val save = SaveData().apply { ember = 1e30 }
        val q = ResearchBay(save, FakeClock()).quote(ResearchProject.OD_DAMAGE, BulkTier.X100)
        assertEquals(100, q.levels); assertEquals(86_400_000L, q.durationMs)
        val bay = ResearchBay(save.apply { research[ResearchProject.OD_DAMAGE.saveKey] = 90 }, FakeClock())
        assertEquals(10 * 864_000L + 90 * 9_600_000L, bay.quote(ResearchProject.OD_DAMAGE, BulkTier.X100).durationMs)
    }

    @Test fun costIsEscalatingAndFinite() {
        var prev = 0.0
        for (l in 0 until 1000) { val c = ResearchProject.OD_DAMAGE.emberCost(l); assertTrue(c.isFinite() && c >= prev); prev = c }
        assertEquals(500.0, ResearchProject.OD_DAMAGE.emberCost(0), 0.0)
        assertEquals(5e16, ResearchProject.OD_DAMAGE.emberCost(999), 5e16 * 1e-9)
    }

    @Test fun statChangesOnlyWhenTheLevelCompletes() {
        val clock = FakeClock()
        val save = SaveData().apply { ember = 1e9; workshop[Upgrade.DAMAGE.saveKey] = 10; legacyUnlockedStage = 5 }
        val bay = ResearchBay(save, clock)
        val base = TowerStats.resolve(save).damage
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.OD_DAMAGE))
        clock.t += 863_999L                       // 1 ms short of 864 s
        assertTrue(bay.tick().isEmpty())
        assertEquals("not before completion", base, TowerStats.resolve(save).damage, 0.0)
        clock.t += 1L
        assertEquals(listOf(ResearchProject.OD_DAMAGE), bay.tick())
        assertEquals(base * Overdrive.mult(1), TowerStats.resolve(save).damage, base * 1e-12)
    }

    @Test fun levelThousandGivesExactlyX100OnDamageAndStacksWithWorkshopAndRunLevels() {
        val save = SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = 25 }
        val run = IntArray(Upgrade.entries.size).also { it[Upgrade.DAMAGE.ordinal] = 7 }
        val before = TowerStats.resolve(save, run).damage
        save.research[ResearchProject.OD_DAMAGE.saveKey] = 1000
        assertEquals(before * 100.0, TowerStats.resolve(save, run).damage, before * 1e-9)
        val noRun = TowerStats.resolve(save).damage
        assertTrue("run levels still stack on top", TowerStats.resolve(save, run).damage > noRun)
    }

    @Test fun everyLineMultipliesItsStatAndCapsHold() {
        fun fresh() = SaveData().apply {
            workshop[Upgrade.ATTACK_SPEED.saveKey] = 3; workshop[Upgrade.RANGE.saveKey] = 2; workshop[Upgrade.HULL_INTEGRITY.saveKey] = 5
            workshop[Upgrade.CORE_REPAIR.saveKey] = 3; workshop[Upgrade.BARRIER.saveKey] = 20; workshop[Upgrade.INTEREST.saveKey] = 5
            workshop[Upgrade.BOUNTY_GAIN.saveKey] = 4; workshop[Upgrade.TRIBUTE.saveKey] = 4
        }
        val base = TowerStats.resolve(fresh())
        val s = fresh().apply { for (p in lines) research[p.saveKey] = 1000 }
        val x = TowerStats.resolve(s)
        // uncapped stats: exactly x100
        assertEquals(base.damage * 100, x.damage, base.damage * 1e-9)
        assertEquals(base.maxHealth * 100, x.maxHealth, base.maxHealth * 1e-9)
        assertEquals(base.fireRate * 1.25, x.fireRate, base.fireRate * 1e-9)        // Strike Rate Overdrive x1.25 at L1000 (Dec 23, 2026)
        assertEquals(Upgrade.BOUNTY_GAIN.value(4) * 100, x.emberGain, 1e-9)
        assertEquals(Upgrade.TRIBUTE.value(4) * 100, x.tribute, 1e-9)
        // capped stats clamp at their existing caps
        assertEquals(EnhancementCaps.BARRIER, x.defense, 1e-12)
        assertTrue(base.defense > 0 && x.defense <= EnhancementCaps.BARRIER)
        assertEquals(EnhancementCaps.INTEREST, x.interest, 1e-12)
        // 1.3.63: past the ceiling the rate may exceed 2.8% slightly (slow logarithmic growth).
        assertTrue(x.effectiveRegen() >= minOf(x.regenPerSec, Upgrade.CORE_REPAIR_MAX_FRACTION * x.maxHealth) - 1e-9)
        assertEquals("Core Repair x100 on the stat", base.regenPerSec * 100, x.regenPerSec, base.regenPerSec * 1e-9)
        // only Repair Overdrive (hull unchanged): the raw value passes the 2.8% ceiling and is clamped to it
        val only = fresh().apply { workshop[Upgrade.CORE_REPAIR.saveKey] = 400; research[ResearchProject.OD_REPAIR.saveKey] = 1000 }
        val o = TowerStats.resolve(only)
        assertTrue(o.regenPerSec > Upgrade.CORE_REPAIR_MAX_FRACTION * o.maxHealth)
        // 1.3.63: past the ceiling the effective rate keeps rising slowly instead of being clamped flat.
        val oCeil = Upgrade.CORE_REPAIR_MAX_FRACTION * o.maxHealth
        assertEquals(oCeil * (1.0 + TowerStats.CORE_REPAIR_OVER_CEILING_GAIN * Math.log(o.regenPerSec / oCeil)), o.effectiveRegen(), 1e-6)
        assertTrue(o.effectiveRegen() > oCeil)
        assertEquals("Strike Distance Overdrive stops at the 95% ceiling", GameEngine.strikeDistanceCap(GameEngine.DEFAULT_WORLD_H), x.range, 1e-12)
        assertTrue(x.range > base.range)
        // Dec 23, 2026 redesign: Strike Rate Overdrive is x1.25 at L1000 on the L200 Workshop rate (50/s): 62.5/s
        val hi = fresh().apply { workshop[Upgrade.ATTACK_SPEED.saveKey] = 200; research[ResearchProject.OD_FIRE_RATE.saveKey] = 1000 }
        assertEquals(Upgrade.fireRateAt(1000) * 1.25, TowerStats.resolve(hi).fireRate, 1e-6)
        assertEquals(100.0, Overdrive.mult(1000), 1e-9)
    }

    @Test fun addLevelsExtendsARunningBatchAndPaysUpFront() {
        val clock = FakeClock()
        val save = SaveData().apply { ember = 1e12; legacyUnlockedStage = 5 }
        val bay = ResearchBay(save, clock)
        val p = ResearchProject.OD_DAMAGE
        assertEquals(ResearchBay.StartResult.Ok, bay.addLevels(p, BulkTier.X1))
        val a0 = save.activeResearch.single(); val ember0 = save.ember
        assertEquals(1, a0.targetLevel)
        assertEquals(ResearchBay.StartResult.Ok, bay.addLevels(p, BulkTier.X10))
        val a1 = save.activeResearch.single()                 // still ONE timer in ONE slot
        assertEquals(11, a1.targetLevel)
        assertEquals(a0.endMs + 10 * 864_000L, a1.endMs)
        assertEquals(ember0 - (1..10).sumOf { p.emberCost(it) }, save.ember, 1.0)
        // out of Ember: blocked, nothing taken
        save.ember = 0.0
        assertEquals(ResearchBay.StartResult.Blocked("Need Ember"), bay.addLevels(p, BulkTier.X1))
        assertEquals(11, save.activeResearch.single().targetLevel)
        // completes as one batch
        save.ember = 1e12
        clock.t = a1.endMs + 1
        bay.tick()
        assertEquals(11, save.level(p)); assertTrue(save.activeResearch.isEmpty())
        // the cap: a batch can never pass the line's max
        save.ember = 1e30; save.research[p.saveKey] = 995; assertEquals(ResearchBay.StartResult.Ok, bay.addLevels(p, BulkTier.X100))
        assertEquals(1000, save.activeResearch.single().targetLevel)
        assertEquals(ResearchBay.StartResult.Blocked("Maxed"), bay.addLevels(p, BulkTier.X1))
    }
}
