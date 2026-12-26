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
    /** All stages unlocked and every Workshop upgrade unlocked with Ember. */
    private fun allOpen() = atStage(5).apply { stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE; WorkshopUnlocks.unlockAll(this) }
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

    @Test fun researchLinesKeepTheirStageScheduleAndWorkshopUpgradesAreEmberUnlocks() {
        for (t in WorkshopTab.entries) for (u in active(t)) assertTrue(u.label, StageUnlocks.gateStage(u) in 1..StageDefinitions.STAGE_COUNT)
        for (p in lines) assertTrue(p.label, StageUnlocks.gateStage(p) in 1..StageDefinitions.STAGE_COUNT)
        // Dec 26, 2026: no Workshop upgrade has a live Stage milestone gate; non-starters are Ember unlocks.
        for (t in WorkshopTab.entries) for (u in active(t)) {
            assertTrue(u.label, StageUnlocks.milestoneGate(u) == null)
            assertEquals(u.label, u !in StageUnlocks.STARTERS, WorkshopUnlocks.needsUnlock(u))
        }
        assertEquals(1, StageUnlocks.gateStage(ResearchProject.GAME_SPEED))
        assertEquals(1, StageUnlocks.gateStage(ResearchProject.RESEARCH_SPEED))
    }

    @Test fun lockedUpgradesAreBlockedUntilUnlockedWithEmber() {
        for (t in WorkshopTab.entries) for (u in active(t)) {
            val want = u in StageUnlocks.STARTERS
            for (s in listOf(fresh(), atStage(5).apply { stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE })) {
                assertEquals("${u.label} locked before its Ember unlock", want, StageUnlocks.isOpen(u, s))
                val before = s.ember
                val bought = BulkBuy.buyWorkshopGrid(u, s, BulkTier.X1)
                assertEquals("${u.label} Ember buy", want, bought > 0)
                if (!want) assertEquals(before, s.ember, 0.0)
            }
            assertEquals("${u.label} Workshop.buy", want, Workshop.canBuy(u, fresh(), false))
            val e = engine(fresh())
            assertEquals("${u.label} in-run open", want, e.isRunUpgradeOpen(u))
            val r = e.buyRunUpgrade(u)
            if (want) assertTrue("${u.label} in-run buy: $r", r == BuyResult.BOUGHT || r == BuyResult.FREE)
            else {
                assertEquals("${u.label} in-run buy", BuyResult.LOCKED, r)
                assertEquals(StageUnlocks.shortLabel(u), RunShop.cell(e, u).button)
                assertFalse(RunShop.cell(e, u).tappable)
            }
            if (!want) {
                // Paying the Ember unlock price opens it in the Workshop and in-run, whatever the stage progress.
                val s = fresh()
                val cost = WorkshopUnlocks.unlockCost(u)
                assertTrue("${u.label} unlock", WorkshopUnlocks.unlock(u, s))
                assertEquals("${u.label} unlock cost", 1e30 - cost.toDouble(), s.ember, 0.0)
                assertTrue(StageUnlocks.isOpen(u, s))
                assertTrue("${u.label} Ember buy after unlock", BulkBuy.buyWorkshopGrid(u, s, BulkTier.X1) > 0)
                assertTrue(engine(s).isRunUpgradeOpen(u))
            }
        }
    }

    @Test fun lockedResearchIsBlockedOnStage1AndStartsAtItsStage() {
        for (p in lines) {
            val u = WorkshopLabs.upgradeOf(p)
            val g = StageUnlocks.gateStage(p)
            if (u != null && u !in StageUnlocks.STARTERS) {
                // Workshop lines follow their upgrade's Ember unlock, even on a save with every stage unlocked.
                val s = atStage(5).apply { researchSlotsUnlocked = 7; stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE }
                assertFalse("${p.label} before ${u.label} is unlocked", bay(s).gateOpen(p, false))
                val r = bay(s).start(p)
                assertTrue("${p.label} start: $r", r is ResearchBay.StartResult.Blocked)
                val open = atStage(5).apply { researchSlotsUnlocked = 7; workshopEmberUnlocks += u.saveKey }
                assertTrue("${p.label} opens with ${u.label}", StageUnlocks.isOpen(p, open))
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
        // An Ember-locked workshop line opens together with its upgrade.
        val fs = WorkshopLabs.project(Upgrade.FIRESTORM)
        assertTrue(bay(fresh().apply { researchSlotsUnlocked = 7 }).start(fs) is ResearchBay.StartResult.Blocked)
        assertEquals(ResearchBay.StartResult.Ok, bay(fresh().apply { researchSlotsUnlocked = 7; workshopEmberUnlocks += Upgrade.FIRESTORM.saveKey }).start(fs))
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
        // Dec 26, 2026: milestones no longer open Firestrike; its Ember unlock does.
        assertFalse(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, s))
        s.ember = 1e30
        assertTrue(WorkshopUnlocks.unlock(Upgrade.FIRESTRIKE, s))
        assertTrue(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, s))
        assertFalse(StageUnlocks.isOpen(Upgrade.CHAIN_BARRAGE, s))
    }
}
