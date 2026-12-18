package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.64: stage-gated unlocks across Assault, Shield, Cinderbank and the Research Bay. */
class StageGatedUnlocksTest {
    private fun fresh() = SaveData().apply { ember = 1e30; bestWave = 100_000 }
    private fun atStage(n: Int) = fresh().apply { legacyUnlockedStage = n }
    private fun active(t: WorkshopTab) = Upgrade.ofTab(t)
    private fun engine(s: SaveData) = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 5, godMode = true).also {
        GameEngine::class.java.getDeclaredField("cash").apply { isAccessible = true }.setDouble(it, 1e30)
    }
    private fun bay(s: SaveData) = ResearchBay(s) { 1_000L }
    private val lines = ResearchProject.entries.filter { !it.isRetired }

    @Test fun freshStage1SaveHasOnlyTheStartersOpen() {
        val s = fresh()
        assertEquals(1, Stages.highestUnlocked(s))
        assertEquals(listOf("Strike", "Fire Rate", "Distance"), active(WorkshopTab.ASSAULT).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Hull Integrity", "Core Repair", "Emberplate"), active(WorkshopTab.SHIELD).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Tribute"), active(WorkshopTab.LEDGER).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
    }

    @Test fun everyUpgradeAndResearchLineHasAStageBetween1And5() {
        for (t in WorkshopTab.entries) for (u in active(t)) assertTrue(u.label, StageUnlocks.gateStage(u) in 1..StageDefinitions.STAGE_COUNT)
        for (p in lines) assertTrue(p.label, StageUnlocks.gateStage(p) in 1..StageDefinitions.STAGE_COUNT)
        // Workshop research lines inherit their upgrade's stage.
        for (p in lines.filter { it.isWorkshopLine }) WorkshopLabs.upgradeOf(p)?.let { assertEquals(p.label, StageUnlocks.gateStage(it), StageUnlocks.gateStage(p)) }
        // Every stage opens something new in each workshop tab.
        for (n in 2..5) for (t in WorkshopTab.entries) assertTrue("$t stage $n", active(t).any { StageUnlocks.gateStage(it) == n })
        assertEquals(1, StageUnlocks.gateStage(ResearchProject.GAME_SPEED))
        assertEquals(1, StageUnlocks.gateStage(ResearchProject.RESEARCH_SPEED))
    }

    @Test fun lockedUpgradesAreBlockedOnStage1AndOpenExactlyAtTheirStage() {
        for (t in WorkshopTab.entries) for (u in active(t)) {
            val g = StageUnlocks.gateStage(u)
            for (n in 1..StageDefinitions.STAGE_COUNT) {
                val s = atStage(n)
                val want = n >= g
                assertEquals("${u.label} at stage $n", want, StageUnlocks.isOpen(u, s))
                // Workshop (Ember) buy
                val before = s.ember
                val bought = BulkBuy.buyWorkshopGrid(u, s, BulkTier.X1)
                assertEquals("${u.label} Ember buy at stage $n", want, bought > 0)
                if (!want) assertEquals(before, s.ember, 0.0)
                assertEquals("${u.label} Workshop.buy at stage $n", want, Workshop.canBuy(u, atStage(n), false))
                // In-run Cash buy
                val e = engine(atStage(n))
                assertEquals("${u.label} in-run open at stage $n", want, e.isRunUpgradeOpen(u))
                val r = e.buyRunUpgrade(u)
                if (want) assertTrue("${u.label} in-run buy at stage $n: $r", r == BuyResult.BOUGHT || r == BuyResult.FREE)
                else {
                    assertEquals("${u.label} in-run buy at stage $n", BuyResult.LOCKED, r)
                    assertEquals(StageUnlocks.shortLabel(g), RunShop.cell(e, u).button)
                    assertFalse(RunShop.cell(e, u).tappable)
                }
            }
        }
    }

    @Test fun lockedResearchIsBlockedOnStage1AndStartsAtItsStage() {
        for (p in lines) {
            val g = StageUnlocks.gateStage(p)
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
        // A stage-locked workshop line opens together with its upgrade.
        val fs = ResearchProject.FIRESTORM_EXT
        assertTrue(bay(atStage(2)).start(fs) is ResearchBay.StartResult.Blocked)
        assertEquals(ResearchBay.StartResult.Ok, bay(atStage(3)).start(fs))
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
        // Owning the upgrade keeps its Extension research usable.
        assertTrue(bay(s).gateOpen(ResearchProject.CRIT_SURGE_EXT, false))
        // Unowned lines on the same save stay locked.
        assertFalse(StageUnlocks.isOpen(Upgrade.CHAIN_BARRAGE, s))
        assertEquals(0, BulkBuy.buyWorkshopGrid(Upgrade.CHAIN_BARRAGE, s, BulkTier.X1))
        assertFalse(bay(s).gateOpen(ResearchProject.AUTO_RESTART, false))
    }

    @Test fun stagesUnlockThroughNormalStageProgress() {
        val s = fresh()
        s.stageBestWave[1] = 100   // clears the Stage 2 unlock wave
        assertEquals(2, Stages.highestUnlocked(s))
        assertTrue(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, s))
        assertFalse(StageUnlocks.isOpen(Upgrade.CHAIN_BARRAGE, s))
    }
}
