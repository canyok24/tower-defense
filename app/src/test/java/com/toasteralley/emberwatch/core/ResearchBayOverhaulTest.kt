package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchBayOverhaulTest {
    private class FakeClock(var t: Long = 1_000_000L) : Clock { override fun now() = t }
    private val H = 3_600_000L
    private val DAY = 24 * H

    private fun rich() = SaveData().apply { ember = 1e300; gems = 1_000_000; bestWave = 100_000 }

    @Test fun deepLinesTotalThousandsOfLevels() {
        for (u in Upgrade.entries.filter { it in WorkshopLabs.PROJECTS }) {
            val p = WorkshopLabs.project(u)
            assertTrue(p.isWorkshopLine)
            assertEquals(WorkshopLabs.lineLevels(u), p.maxLevel)
            if (u == Upgrade.RAPID_FIRE) assertEquals("Firestorm Chance Research depth", 200, p.maxLevel)
            else if (u == Upgrade.REPULSE || u == Upgrade.DRAIN) assertEquals("${u.name} direct-bonus depth", 10, p.maxLevel)
            else if (u == Upgrade.PULSE_REACH) assertEquals("Pulse Distance Research depth (cut to 20, was 25)", 20, p.maxLevel)
            else assertTrue("${u.name} depth", p.maxLevel in 25..100)
            // Total extra workshop levels are the same as the old 10-level Research Bay lines.
            // Firestorm Chance, Repulse, and Drain Research add direct % bonuses, not Workshop levels.
            // Strike Rate Research is a direct multiplier too, and its depth stays 100 after the L200 Workshop max.
            if (u != Upgrade.RAPID_FIRE && u != Upgrade.REPULSE && u != Upgrade.DRAIN && u != Upgrade.PULSE_REACH && u != Upgrade.ATTACK_SPEED)
                assertEquals(u.name, 10 * WorkshopLabs.legacyExtrasPerLevel(u), p.maxLevel * WorkshopLabs.extrasPerLevel(u))
            var prev = 0.0
            for (l in 0 until p.maxLevel) {
                val c = p.emberCost(l)
                assertTrue(c.isFinite() && c > prev); prev = c
                val d = p.durationMs(l)
                assertTrue(d in 3 * 60_000L..7 * DAY)   // 1.3.64: workshop lines start at 3 min (L1)
            }
        }
        val total = ResearchBay(SaveData()).totalLevels()
        assertEquals(2_839 + 9 * 1000 + 100 - 270 - 30 + 25 + 4 + 1 + 200 - 100 + 44 + 25 - 40 - 30 - 5 + 44, total)   // +44: six Crucible Boons Research Bay lines (2 + 25 + 10 + 1 + 5 + 1)   // Dec 22, 2026: Wave Tempo 25 levels (was 150); -30 retired Impact Research, -5 Pulse Distance Research cut from 25 to 20 (Pulse Research 40 retired, Pulse Damage Research 40 added)   // -40: Repulse/Drain Research are 10-level direct % bonuses (was 30 each)   // +25: Magma Pool Cooldown (15) and Ashfall Coverage (10) Research   // +44: Requisition / Hive Duration (12 each) and Cooldown (10 each) Research   // -100: Hull Integrity Research Bay line removed   // +1: Game Speed L15 (16x); +200: Firestorm Chance Research (1.3.61)   // Ember Gain retired (-100); + Watchfire; + nine Overdrives; + Emberforge Research (100); -270 retired Workshop Research Bay lines; -30 True Damage Research; + Bellows Draw (4)
        assertEquals(2_310 - 30 + 200 - 40 - 5, Upgrade.entries.sumOf { WorkshopLabs.lineLevels(it) })   // -5: Pulse Distance Research cut to 20   // Firestorm Chance 200; Repulse/Drain 10 each
        val listed = ResearchProject.entries.filter { !it.isRetired }
        assertFalse(ResearchProject.BAY_EXPANSION in listed)
        assertFalse(ResearchProject.BOUNTY_GAIN_EXT in listed)
    }

    @Test fun gameSpeedFoldedInUnchanged() {
        val p = ResearchProject.GAME_SPEED
        assertEquals(15, p.maxLevel)   // 1.3.61: 15 levels, L15 unlocks 15x
        assertEquals(ResearchTab.CORE, p.tab)
        for (l in 0 until 15) {
            assertEquals(GameSpeeds.emberCost(l + 1), p.emberCost(l), 0.0)
            assertEquals(GameSpeeds.durationMs(l + 1), p.durationMs(l))
        }
        assertEquals(listOf(150.0, 1_500.0, 20_000.0, 100_000.0, 250_000.0, 1_000_000.0), (0 until 6).map { p.emberCost(it) })
        assertEquals(15f, GameSpeeds.speedAtLevel(15), 0f)
        assertEquals(1.5f, GameSpeeds.speedAtLevel(1), 0f)
        for (l in 0 until 15) {
            assertTrue("never above 15x", GameSpeeds.speedAtLevel(l) <= 15f)
        }
        assertEquals(ResearchTab.ASSAULT, WorkshopLabs.project(Upgrade.entries.first { it.tab == WorkshopTab.ASSAULT }).tab)
    }

    @Test fun slotsUnlockWithGemsInOrder() {
        val s = SaveData().apply { gems = 2_450 }
        val bay = ResearchBay(s, FakeClock())
        assertEquals(4, bay.slotsUnlocked)
        assertEquals(listOf(0L, 0L, 0L, 7_500L, 22_500L, 75_000L), (1..6).map { ResearchBay.SLOT_PRICES[it] })
        assertEquals(0L, ResearchBay.SLOT_PRICES[0])
        s.gems = 105_000
        for (expected in listOf(7_500L, 22_500L, 75_000L)) {
            assertEquals(expected, bay.nextSlotPrice())
            val before = s.gems
            assertTrue(bay.unlockNextSlot())
            assertEquals(before - expected, s.gems)
        }
        assertEquals(7, bay.slotsUnlocked)
        assertNull(bay.nextSlotPrice())
        assertFalse(bay.unlockNextSlot())
        assertEquals(0L, s.gems)
        val poor = ResearchBay(SaveData().apply { gems = 49 })
        assertFalse(poor.unlockNextSlot())
    }

    @Test fun oneProjectPerSlotAndPerLine() {
        val s = rich()
        val bay = ResearchBay(s, FakeClock())
        val a = WorkshopLabs.project(Upgrade.entries[0]); val b = WorkshopLabs.project(Upgrade.entries[1])
        assertEquals(ResearchBay.StartResult.Ok, bay.start(a))
        // Bays 1-4 are free: fill the remaining three, then a fifth line is blocked.
        val rest = WorkshopLabs.PROJECTS.values.filter { it != a && it != b && bay.check(it) == ResearchBay.StartResult.Ok }
        for (p in rest.take(3)) assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
        assertTrue(bay.check(b) is ResearchBay.StartResult.Blocked)   // all four free bays busy
        bay.unlockAllSlots()
        assertTrue(bay.check(a) is ResearchBay.StartResult.Blocked)   // same line busy
        assertTrue(bay.check(b, slot = 0) is ResearchBay.StartResult.Blocked)   // slot busy
        assertEquals(ResearchBay.StartResult.Ok, bay.start(b, slot = 5))
        assertEquals(b, bay.inSlot(5)!!.project)
    }

    @Test fun offlineCompletionAndProgress() {
        val clock = FakeClock()
        val s = rich()
        val bay = ResearchBay(s, clock)
        val p = WorkshopLabs.project(Upgrade.entries[0])
        bay.start(p)
        val a = bay.inSlot(0)!!
        val d = a.endMs - a.startMs
        assertEquals(0.0, bay.progress(a), 1e-9)
        clock.t += d / 2
        assertEquals(0.5, bay.progress(a), 1e-3)
        assertTrue(bay.tick().isEmpty())
        clock.t += 30 * DAY   // app closed for a month
        assertEquals(listOf(p), bay.tick())
        assertEquals(1, s.level(p))
    }

    @Test fun clockBackwardsAndOverflowAreSafe() {
        val clock = FakeClock(10 * DAY)
        val s = rich()
        val bay = ResearchBay(s, clock)
        val p = WorkshopLabs.project(Upgrade.entries[0])
        bay.start(p)
        val d = bay.inSlot(0)!!.let { it.endMs - it.startMs }
        clock.t -= 5 * DAY   // user winds the clock back
        assertEquals(d, bay.remainingMs(bay.inSlot(0)!!))
        bay.tick()
        val a = bay.inSlot(0)!!
        assertEquals(clock.t, a.startMs)
        assertEquals(d, a.endMs - a.startMs)
        clock.t += d
        bay.tick(); assertEquals(1, s.level(p))
        assertEquals(Long.MAX_VALUE, ResearchBay.satAdd(Long.MAX_VALUE - 5, 100))
        val huge = ActiveResearch(p, 2, Long.MAX_VALUE - 10, Long.MAX_VALUE, 0)
        assertTrue(bay.remainingMs(huge) >= 0)
        assertTrue(bay.progress(huge) in 0.0..1.0)
    }

    @Test fun rushPricingAndFullFinish() {
        assertEquals(0L, ResearchBay.rushPrice(0))
        assertEquals(1L, ResearchBay.rushPrice(1))
        assertEquals(25L, ResearchBay.rushPrice(H))
        assertEquals(339L, ResearchBay.rushPrice(DAY))
        assertEquals(1_703L, ResearchBay.rushPrice(7 * DAY))
        assertEquals(18_000L, ResearchBay.rushPrice(120 * DAY))   // GemRush: no cap, scales on past 120 days
        var prev = 0L
        for (m in 1..(7 * 24 * 60) step 37) { val r = ResearchBay.rushPrice(m * 60_000L); assertTrue(r >= prev); prev = r }

        val clock = FakeClock()
        val s = rich().apply { gems = 1_000 }
        val bay = ResearchBay(s, clock)
        val p = WorkshopLabs.project(Upgrade.entries[0])
        bay.start(p)
        val price = bay.rushPrice(0)
        assertEquals(ResearchBay.rushPrice(bay.remainingMs(bay.inSlot(0)!!)), price)
        assertTrue(bay.rush(0))
        assertEquals(1_000 - price, s.gems)
        assertEquals(1, s.level(p))
        assertNull(bay.inSlot(0))
        assertFalse(bay.rush(0))
        val broke = rich().apply { gems = 0 }
        val b2 = ResearchBay(broke, clock); b2.start(p)
        assertFalse(b2.rush(0)); assertEquals(0, broke.level(p))
    }

    @Test fun autoResearchChainsOfflineAndStopsWhenUnaffordable() {
        val clock = FakeClock()
        val p = WorkshopLabs.project(Upgrade.entries[0])
        val s = SaveData().apply { bestWave = 100_000 }
        val bay = ResearchBay(s, clock)
        // Afford exactly the first three levels.
        s.ember = (0..2).sumOf { bay.cost(p, it) }
        bay.setAuto(0, true)
        assertTrue(bay.isAuto(0))
        bay.start(p)
        clock.t += 365 * DAY
        bay.tick()
        assertEquals(3, s.level(p))
        assertNull(bay.inSlot(0))
        // Auto off: no requeue.
        val s2 = rich(); val b2 = ResearchBay(s2, clock)
        b2.start(p); clock.t += 365 * DAY; b2.tick()
        assertEquals(1, s2.level(p)); assertNull(b2.inSlot(0))
        // Auto on with rush: next level queued straight away.
        val s3 = rich(); val b3 = ResearchBay(s3, clock); b3.setAuto(0, true)
        b3.start(p); assertTrue(b3.rush(0))
        assertEquals(2, b3.inSlot(0)!!.targetLevel)
    }

    @Test fun metaLabsMath() {
        val sp = ResearchProject.RESEARCH_SPEED; val dc = ResearchProject.RESEARCH_DISCOUNT
        assertEquals(99, sp.maxLevel); assertEquals(99, dc.maxLevel)
        assertEquals(ResearchTab.CORE, sp.tab); assertEquals(ResearchTab.CORE, dc.tab)
        assertEquals(2.98, sp.effect(99), 1e-9)
        assertEquals(0.703, dc.effect(99), 1e-9)
        val s = SaveData().apply { research[sp.saveKey] = 99; research[dc.saveKey] = 99 }
        val bay = ResearchBay(s)
        val line = WorkshopLabs.project(Upgrade.entries[0])
        assertEquals((line.durationMs(5) / 2.98).toLong(), bay.duration(line, 5))
        assertEquals(kotlin.math.floor(line.emberCost(5) * 0.703), bay.cost(line, 5), 0.0)
        // Neither discounts or speeds up itself.
        assertEquals(sp.durationMs(50), bay.duration(sp, 50))
        assertEquals(dc.emberCost(50), bay.cost(dc, 50), 0.0)
        assertTrue(bay.cost(sp, 50) < sp.emberCost(50))
        assertTrue(bay.duration(dc, 50) < dc.durationMs(50))
    }

    @Test fun v10MigrationKeepsResearchProgressAndSlots() {
        for (old in 0..10) {
            val s = SaveData()
            for (u in Upgrade.entries) WorkshopLabs.PROJECTS[u]?.let { s.research[it.saveKey] = old }
            val before = Upgrade.entries.associateWith { u -> u.maxLevel + old * WorkshopLabs.legacyExtrasPerLevel(u) }
            SaveMigrations.migrateResearchV11(s)
            SaveMigrations.normalize(s)
            for (u in Upgrade.entries) {
                if (u == Upgrade.BOUNTY_GAIN) {
                    assertEquals("Ember Gain stays hard-capped at 1000", 1000, WorkshopLabs.effectiveMax(u, s))
                } else if (u == Upgrade.TRUE_DAMAGE) {
                    assertEquals("True Damage stays hard-capped at 50", 50, WorkshopLabs.effectiveMax(u, s))
                } else if (u == Upgrade.RAPID_FIRE) {
                    assertEquals("Firestorm Chance cap stays 85; its research adds chance", 85, WorkshopLabs.effectiveMax(u, s))
                } else if (u == Upgrade.REPULSE || u == Upgrade.DRAIN) {
                    assertEquals("${u.label} cap stays 50; its research adds direct %", 50, WorkshopLabs.effectiveMax(u, s))
                } else if (WorkshopLabs.isFreeChance(u)) {
                    assertEquals("${u.label} cap stays 85; its research adds direct %", 85, WorkshopLabs.effectiveMax(u, s))
                } else if (u == Upgrade.ATTACK_SPEED) {
                    // Dec 23, 2026 redesign: Workshop Strike Rate maxes at L200; Strike Rate Research is a direct multiplier.
                    assertEquals("Strike Rate cap stays 200", 200, WorkshopLabs.effectiveMax(u, s))
                } else if (u == Upgrade.PULSE) {
                    // Dec 22, 2026: Pulse Rate has no Research line; the old Pulse Research now raises Pulse Damage.
                    assertEquals("Pulse Rate cap stays 80", 80, WorkshopLabs.effectiveMax(u, s))
                    assertTrue("Pulse Damage L$old", WorkshopLabs.effectiveMax(Upgrade.PULSE_DAMAGE, s) >= 80 + old * 8)
                } else if (u == Upgrade.PULSE_REACH) {
                    // Pulse Distance Research is 20 levels: reach up to L75.
                    assertTrue("Pulse Distance L$old", WorkshopLabs.effectiveMax(u, s) >= minOf(before.getValue(u), 75))
                } else {
                    assertTrue("${u.name} L$old", WorkshopLabs.effectiveMax(u, s) >= before.getValue(u))
                }
            }
            if (old == 10) for (u in Upgrade.entries.filter { it in WorkshopLabs.PROJECTS }) {
                // 1.3.59: the old full Firestorm Chance Research (30 deep levels) carries over as 30 of 200 bonus levels.
                if (u == Upgrade.RAPID_FIRE) assertEquals(WorkshopLabs.migrateLegacyLevel(u, 10), s.level(WorkshopLabs.project(u)))
                else assertEquals(WorkshopLabs.lineLevels(u), s.level(WorkshopLabs.project(u)))
            }
        }
        val dmg = WorkshopLabs.project(Upgrade.DAMAGE)
        val s = SaveData().apply {
            research[dmg.saveKey] = 5
            research[ResearchProject.BAY_EXPANSION.saveKey] = 1
            research[ResearchProject.GAME_SPEED.saveKey] = 7
            ember = 0.0
            activeResearch += ActiveResearch(ResearchProject.GAME_SPEED, 8, 10, 20)
            activeResearch += ActiveResearch(ResearchProject.BAY_EXPANSION, 2, 10, 20)
            activeResearch += ActiveResearch(WorkshopLabs.project(Upgrade.CORE_REPAIR), 4, 10, 30)
        }
        SaveMigrations.migrateResearchV11(s); SaveMigrations.normalize(s)
        assertEquals(WorkshopLabs.migrateLegacyLevel(Upgrade.DAMAGE, 5), s.level(dmg))
        assertEquals(4, s.researchSlotsUnlocked)   // 2 base + 1 Bay Expansion, raised to the 4 free bays
        assertEquals(7, s.level(ResearchProject.GAME_SPEED))
        assertEquals(ResearchProject.BAY_EXPANSION.emberCost(1), s.ember, 0.0)   // in-flight Bay Expansion refunded
        assertEquals(listOf(ResearchProject.GAME_SPEED, WorkshopLabs.project(Upgrade.CORE_REPAIR)), s.activeResearch.map { it.project })
        assertEquals(listOf(0, 1), s.activeResearch.map { it.slot })
        assertEquals(8, s.activeResearch[0].targetLevel)
        assertEquals(WorkshopLabs.migrateLegacyLevel(Upgrade.CORE_REPAIR, 4), s.activeResearch[1].targetLevel)
        assertEquals(15, SaveData.CURRENT_VERSION)
    }

    /** Every Assault, Shield, Ledger, and Emberforge upgrade has exactly one research line in the matching Bay group. */
    @Test fun everyWorkshopAndEmberforgeUpgradeMapsToExactlyOneResearchGroup() {
        val assigned = mutableMapOf<Upgrade, ResearchTab>()
        for (u in Upgrade.entries.filter { it != Upgrade.HULL_INTEGRITY && it != Upgrade.PULSE }) {   // Pulse Rate has no Research line (Impact keeps its retired line)
            val p = WorkshopLabs.PROJECTS[u]
            assertNotNull("${u.name} (${u.label}, ${u.tab}) has a research counterpart", p)
            val group = p!!.tab
            assertEquals("${u.name} follows its workshop tab ${u.tab}", ResearchTab.valueOf(u.tab.name), group)
            assertNull("${u.name} mapped twice", assigned.put(u, group))
        }
        assertEquals(Upgrade.entries.size - 2, assigned.size)   // Hull Integrity and Pulse Rate have no Research Bay line
        val projects = WorkshopLabs.PROJECTS.values
        assertEquals("one research line per workshop upgrade", Upgrade.entries.size - 2, projects.toSet().size)   // except Hull Integrity
        for (p in projects) {
            assertEquals("${p.name} belongs to exactly one group", 1, ResearchTab.entries.count { it == p.tab })
        }
        // Live workshop rows (not retired) have a live Bay tile in that group, except Ember Gain,
        // whose Research Bay line was retired when the workshop cap became a hard 1,000.
        for (u in Upgrade.entries.filter { !it.retired && it in WorkshopLabs.PROJECTS }) {
            val p = WorkshopLabs.project(u)
            if (p.isRetired) {
                assertTrue(
                    "only Ember Gain and True Damage Research lines are retired from the Bay: ${u.name}",
                    u == Upgrade.BOUNTY_GAIN || u == Upgrade.TRUE_DAMAGE,
                )
                continue
            }
            assertEquals(ResearchTab.valueOf(u.tab.name), p.tab)
        }

        val forgeAssigned = mutableMapOf<EmberforgeUpgrade, ResearchTab>()
        for (u in EmberforgeUpgrade.entries) {
            val p = EmberforgeLabs.PROJECTS[u]
            assertNotNull("${u.name} (${u.label}) has a research counterpart", p)
            assertEquals("${u.name} belongs in the Emberforge group", ResearchTab.EMBERFORGE, p!!.tab)
            assertNull("${u.name} mapped twice", forgeAssigned.put(u, p.tab))
            assertFalse("${p.name} should be listed in the Bay", p.isRetired)
        }
        assertEquals(EmberforgeUpgrade.entries.size, forgeAssigned.size)
        assertEquals("one research line per Emberforge upgrade", EmberforgeUpgrade.entries.size, EmberforgeLabs.PROJECTS.values.toSet().size)
    }
}
