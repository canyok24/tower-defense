package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage-gated unlocks across Assault, Shield, Vault and the Research Bay.
 * Updated for the Stage 1-5 milestone unlock curve: non-starter Workshop upgrades (and their Research Bay lines)
 * open at their Stage milestone instead of at a stage boundary.
 */
class StageGatedUnlocksTest {
    private fun fresh() = SaveData().apply { ember = 1e30; bestWave = 100_000 }
    private fun atStage(n: Int) = fresh().apply { legacyUnlockedStage = n }
    /** All stages unlocked, Stage 5 milestones completed: every Workshop upgrade open. */
    private fun allOpen() = atStage(5).apply { stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE }
    private fun active(t: WorkshopTab) = Upgrade.ofTab(t)
    private fun engine(s: SaveData) = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 5, godMode = true).also {
        GameEngine::class.java.getDeclaredField("cash").apply { isAccessible = true }.setDouble(it, 1e30)
    }
    private fun bay(s: SaveData) = ResearchBay(s) { 1_000L }
    private val lines = ResearchProject.entries.filter { !it.isRetired }

    @Test fun freshStage1SaveHasOnlyTheStartersOpen() {
        val s = fresh()
        assertEquals(1, Stages.highestUnlocked(s))
        assertEquals(listOf("Strike", "Strike Rate", "Strike Distance"), active(WorkshopTab.ASSAULT).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Hull Integrity", "Core Repair", "Emberplate"), active(WorkshopTab.SHIELD).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Tribute"), active(WorkshopTab.LEDGER).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
    }

    @Test fun everyUpgradeAndResearchLineHasAStageBetween1And5() {
        for (t in WorkshopTab.entries) for (u in active(t)) assertTrue(u.label, StageUnlocks.gateStage(u) in 1..StageDefinitions.STAGE_COUNT)
        for (p in lines) assertTrue(p.label, StageUnlocks.gateStage(p) in 1..StageDefinitions.STAGE_COUNT)
        // Workshop research lines inherit their upgrade's stage.
        for (p in lines.filter { it.isWorkshopLine }) WorkshopLabs.upgradeOf(p)?.let { assertEquals(p.label, StageUnlocks.gateStage(it), StageUnlocks.gateStage(p)) }
        // Milestone curve: every non-starter upgrade maps to a real milestone; every stage carries unlocks.
        for (t in WorkshopTab.entries) for (u in active(t).filter { it !in StageUnlocks.STARTERS })
            assertTrue(u.label, StageUnlocks.milestoneGate(u) != null)
        for (n in 1..5) assertTrue("stage $n", active(WorkshopTab.ASSAULT).plus(active(WorkshopTab.SHIELD)).plus(active(WorkshopTab.LEDGER))
            .any { StageUnlocks.milestoneGate(it)?.stage == n })
        assertEquals(1, StageUnlocks.gateStage(ResearchProject.GAME_SPEED))
        assertEquals(1, StageUnlocks.gateStage(ResearchProject.RESEARCH_SPEED))
    }

    @Test fun lockedUpgradesAreBlockedOnStage1AndOpenExactlyAtTheirMilestone() {
        for (t in WorkshopTab.entries) for (u in active(t)) {
            val g = StageUnlocks.milestoneGate(u)
            if (g != null) {
                val before = SaveData().apply { ember = 1e30; bestWave = 100_000; stageBestWave[g.stage] = g.wave - 1 }
                assertFalse("${u.label} before ${g.label}", StageUnlocks.isOpen(u, before))
            }
            for ((n, s0) in listOf(1 to fresh(), 5 to allOpen())) {
                val s = s0
                val want = n == 5 || u in StageUnlocks.STARTERS
                assertEquals("${u.label} fresh=$n", want, StageUnlocks.isOpen(u, s))
                // Workshop (Ember) buy
                val before = s.ember
                val bought = BulkBuy.buyWorkshopGrid(u, s, BulkTier.X1)
                assertEquals("${u.label} Ember buy", want, bought > 0)
                if (!want) assertEquals(before, s.ember, 0.0)
                assertEquals("${u.label} Workshop.buy", want, Workshop.canBuy(u, if (n == 5) allOpen() else fresh(), false))
                // In-run Cash buy
                val e = engine(if (n == 5) allOpen() else fresh())
                assertEquals("${u.label} in-run open", want, e.isRunUpgradeOpen(u))
                val r = e.buyRunUpgrade(u)
                if (want) assertTrue("${u.label} in-run buy: $r", r == BuyResult.BOUGHT || r == BuyResult.FREE)
                else {
                    assertEquals("${u.label} in-run buy", BuyResult.LOCKED, r)
                    assertEquals(StageUnlocks.shortLabel(u), RunShop.cell(e, u).button)
                    assertFalse(RunShop.cell(e, u).tappable)
                }
            }
            if (g != null) {
                val at = SaveData().apply { ember = 1e30; bestWave = 100_000; stageBestWave[g.stage] = g.wave }
                assertTrue("${u.label} at ${g.label}", StageUnlocks.isOpen(u, at))
                assertTrue("${u.label} Ember buy at ${g.label}", BulkBuy.buyWorkshopGrid(u, at, BulkTier.X1) > 0)
            }
        }
    }

    @Test fun lockedResearchIsBlockedOnStage1AndStartsAtItsStage() {
        for (p in lines) {
            val u = WorkshopLabs.upgradeOf(p)
            val g = StageUnlocks.gateStage(p)
            if (u != null && u !in StageUnlocks.STARTERS) {
                // Workshop lines follow their upgrade's milestone, even on a save with every stage unlocked.
                val mg = StageUnlocks.milestoneGate(u)!!
                val s = atStage(5).apply { researchSlotsUnlocked = 7; stageBestWave[mg.stage] = mg.wave - 1 }
                if (!StageUnlocks.isOpen(u, s)) {
                    assertFalse("${p.label} before ${mg.label}", bay(s).gateOpen(p, false))
                    val r = bay(s).start(p)
                    assertTrue("${p.label} start: $r", r is ResearchBay.StartResult.Blocked)
                    assertEquals("Unlock at ${mg.label}", (r as ResearchBay.StartResult.Blocked).reason)
                }
                val open = atStage(5).apply { researchSlotsUnlocked = 7; stageBestWave[mg.stage] = mg.wave }
                assertTrue("${p.label} opens at ${mg.label}", StageUnlocks.isOpen(p, open))
                continue
            }
            StageUnlocks.milestoneGate(p)?.let { mg ->
                // Meta lines gated on a stage wave milestone (Wave Tempo: Stage 1 Wave 100).
                val s = atStage(5).apply { researchSlotsUnlocked = 7; stageBestWave[mg.stage] = mg.wave - 1 }
                assertFalse(p.label + " before " + mg.label, bay(s).gateOpen(p, false))
                val r = bay(s).start(p)
                assertTrue(p.label + " start: " + r, r is ResearchBay.StartResult.Blocked)
                assertEquals("Unlock at " + mg.label, (r as ResearchBay.StartResult.Blocked).reason)
                val open = atStage(1).apply { researchSlotsUnlocked = 7; stageBestWave[mg.stage] = mg.wave }
                assertTrue(p.label + " opens at " + mg.label, StageUnlocks.isOpen(p, open))
            }
            if (StageUnlocks.milestoneGate(p) != null) continue
            for (n in 1..StageDefinitions.STAGE_COUNT) {
                val s = atStage(n).apply { researchSlotsUnlocked = 7 }
                val b = bay(s)
                if (n >= g) continue   // wave gates may still apply
                assertFalse("${p.label} at stage $n", b.gateOpen(p, false))
                val r = b.start(p)
                assertTrue("${p.label} start at stage $n: $r", r is ResearchBay.StartResult.Blocked)
                assertEquals("Unlock at Stage $g", (r as ResearchBay.StartResult.Blocked).reason)
                assertEquals(1e30, s.ember, 0.0)
            }
            val open = atStage(g).apply { researchSlotsUnlocked = 7 }
            assertTrue("${p.label} stage-open at its stage $g", StageUnlocks.isOpen(p, open))
        }
        // Stage 1 research starters can start right away.
        for (p in listOf(ResearchProject.GAME_SPEED, ResearchProject.RESEARCH_SPEED, ResearchProject.STARTING_CASH))
            assertEquals(p.label, ResearchBay.StartResult.Ok, bay(fresh()).start(p))
        // A milestone-locked workshop line opens together with its upgrade.
        val fs = WorkshopLabs.project(Upgrade.FIRESTORM)
        val fg = StageUnlocks.milestoneGate(Upgrade.FIRESTORM)!!
        assertTrue(bay(fresh().apply { researchSlotsUnlocked = 7; stageBestWave[fg.stage] = fg.wave - 1 }).start(fs) is ResearchBay.StartResult.Blocked)
        assertEquals(ResearchBay.StartResult.Ok, bay(fresh().apply { researchSlotsUnlocked = 7; stageBestWave[fg.stage] = fg.wave }).start(fs))
    }

    @Test fun existingSavesKeepOwnedLinesUsable() {
        val s = fresh()
        s.workshop[Upgrade.CRIT_SURGE.saveKey] = 3
        s.workshop[Upgrade.D_WAVE.saveKey] = 1
        s.research[ResearchProject.BOSS_FREQUENCY.saveKey] = 2
        assertTrue(StageUnlocks.isOpen(Upgrade.CRIT_SURGE, s))
        assertTrue(StageUnlocks.isOpen(Upgrade.D_WAVE, s))
        assertTrue(BulkBuy.buyWorkshopGrid(Upgrade.CRIT_SURGE, s, BulkTier.X1) > 0)
        assertTrue(engine(s).isRunUpgradeOpen(Upgrade.D_WAVE))
        assertTrue(bay(s).gateOpen(ResearchProject.BOSS_FREQUENCY, false))
        // Owning the upgrade keeps its Research Bay line usable.
        assertTrue(bay(s).gateOpen(WorkshopLabs.project(Upgrade.CRIT_SURGE), false))
        // Unowned lines on the same save stay locked.
        assertFalse(StageUnlocks.isOpen(Upgrade.CHAIN_BARRAGE, s))
        assertEquals(0, BulkBuy.buyWorkshopGrid(Upgrade.CHAIN_BARRAGE, s, BulkTier.X1))
        assertFalse(bay(s).gateOpen(ResearchProject.AUTO_RESTART, false))
    }

    @Test fun stagesUnlockThroughNormalStageProgress() {
        val s = fresh()
        s.stageBestWave[1] = 100   // clears the Stage 2 unlock wave
        assertEquals(2, Stages.highestUnlocked(s))
        // Milestone curve: Stage 2 opening no longer opens Firestrike; the Stage 1 wave-200 milestone does.
        assertFalse(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, s))
        s.stageBestWave[1] = 200
        assertTrue(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, s))
        assertFalse(StageUnlocks.isOpen(Upgrade.CHAIN_BARRAGE, s))
    }
}
