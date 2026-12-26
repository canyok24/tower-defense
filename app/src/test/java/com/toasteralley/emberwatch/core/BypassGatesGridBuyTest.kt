package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Debug "Bypass progression gates": the Workshop tile grid shows a milestone-locked upgrade as open when the bypass
 * is on, so the grid quote and buy must honour the same bypass. Without the bypass the grid still quotes and buys nothing.
 */
class BypassGatesGridBuyTest {
    private fun fresh() = SaveData().apply { ember = 2_900_000.0 }

    @Test fun chainBarrageQuotesAndBuysOneLevelWithBypassOn() {
        val s = fresh()
        val u = Upgrade.CHAIN_BARRAGE
        assertEquals(0, s.level(u))
        assertFalse(StageUnlocks.isOpen(u, s))
        assertTrue(Workshop.stageOpen(u, s, true))
        val q = BulkBuy.workshopGridQuote(u, s, BulkTier.X1, bypass = true)
        assertEquals(1, q.levels)
        assertEquals(2_000.0, q.cost, 0.0)   // Dec 26, 2026: no early-game discount on Assault
        assertEquals(2_000.0, WorkshopGrid.tile(u, s, BulkTier.X1, bypass = true).quote.cost, 0.0)
        assertEquals(1, BulkBuy.buyWorkshopGrid(u, s, BulkTier.X1, bypass = true))
        assertEquals(1, s.level(u))
        assertEquals(2_900_000.0 - 2_000.0, s.ember, 0.0)
    }

    @Test fun everyMilestoneGatedUpgradeQuotesAndBuysWithBypassOn() {
        val gated = Upgrade.entries.filter { !it.retired && StageUnlocks.milestoneGate(it) != null }
        assertTrue(gated.isNotEmpty())
        for (u in gated) {
            val s = SaveData().apply { ember = 1e30 }
            assertFalse(u.label, StageUnlocks.isOpen(u, s))
            val shown = WorkshopGrid.tile(u, s, BulkTier.X1, bypass = true)
            assertTrue(u.label + " quote", shown.quote.any)
            assertEquals(u.label + " cost", u.emberCost(0), shown.quote.cost, 0.0)
            assertTrue(u.label + " affordable", shown.affordable)
            val before = s.ember
            assertEquals(u.label + " bought", 1, BulkBuy.buyWorkshopGrid(u, s, BulkTier.X1, bypass = true))
            assertEquals(u.label, 1, s.level(u))
            assertEquals(u.label, before - u.emberCost(0), s.ember, before * 1e-12)
        }
    }

    @Test fun withoutBypassMilestoneGatedUpgradesStillQuoteAndBuyNothing() {
        val gated = Upgrade.entries.filter { !it.retired && StageUnlocks.milestoneGate(it) != null }
        for (u in gated) {
            val s = SaveData().apply { ember = 1e30 }
            assertFalse(u.label, BulkBuy.workshopGridQuote(u, s, BulkTier.X1).any)
            assertFalse(u.label, BulkBuy.workshopGridQuote(u, s, BulkTier.X1, bypass = false).any)
            assertFalse(u.label, WorkshopGrid.tile(u, s, BulkTier.X1).quote.any)
            assertEquals(u.label, 0, BulkBuy.buyWorkshopGrid(u, s, BulkTier.X1))
            assertEquals(u.label, 0, s.level(u))
            assertEquals(u.label, 1e30, s.ember, 0.0)
        }
    }

    @Test fun bypassIsInertInReleaseBuilds() {
        val s = SaveData().apply { debugBypassGates = true }
        assertFalse(DebugGate.bypassGates(false, s))
        assertTrue(DebugGate.bypassGates(true, s))
    }
}
