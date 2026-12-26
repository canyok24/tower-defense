package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkBuyTest {
    private val geo = { l: Int -> 100.0 * Math.pow(1.5, l.toDouble()) }

    @Test fun tiersAreX1X10X25X50X100AndMaxInOrder() {
        assertEquals(listOf("x1", "x10", "x25", "x50", "x100", "Max"), BulkTier.entries.map { it.label })
        assertEquals(listOf(1, 10, 25, 50, 100, Int.MAX_VALUE), BulkTier.entries.map { it.count })
        assertEquals(BulkTier.X1, BulkTier.parse(null)); assertEquals(BulkTier.X1, BulkTier.parse("garbage"))
    }

    @Test fun x1X10X100BuyExactlyThatManyWhenAffordable() {
        val plain = { _: Int -> 10.0 }
        assertEquals(1, BulkBuy.quote(0, 1000, 1e9, BulkTier.X1, plain).levels)
        assertEquals(10, BulkBuy.quote(0, 1000, 1e9, BulkTier.X10, plain).levels)
        assertEquals(100, BulkBuy.quote(0, 1000, 1e9, BulkTier.X100, plain).levels)
        assertEquals(1000.0, BulkBuy.quote(0, 1000, 1e9, BulkTier.X100, plain).cost, 1e-9)
        assertEquals(25, BulkBuy.quote(0, 1000, 1e9, BulkTier.X25, plain).levels)
        assertEquals(50, BulkBuy.quote(0, 1000, 1e9, BulkTier.X50, plain).levels)
    }

    @Test fun stopsAtAffordabilityAndTotalIsTheSumOfEachLevel() {
        // levels 0..3 cost 100 + 150 + 225 + 337.5 = 812.5
        val q = BulkBuy.quote(0, 1000, 820.0, BulkTier.X100, geo)
        assertEquals(4, q.levels); assertEquals(812.5, q.cost, 1e-9)
        assertEquals(4, BulkBuy.quote(0, 1000, 820.0, BulkTier.MAX, geo).levels)
        assertEquals(3, BulkBuy.quote(0, 1000, 812.4, BulkTier.MAX, geo).levels)   // one coin short of level 4
        assertEquals(4, BulkBuy.quote(0, 1000, 812.5, BulkTier.MAX, geo).levels)   // exactly enough
        assertFalse(BulkBuy.quote(0, 1000, 99.9, BulkTier.MAX, geo).any)
        assertFalse(BulkBuy.quote(0, 1000, 0.0, BulkTier.MAX, geo).any)
        assertFalse(BulkBuy.quote(0, 1000, Double.NaN, BulkTier.MAX, geo).any)
    }

    @Test fun stopsAtTheCap() {
        val plain = { _: Int -> 1.0 }
        assertEquals(3, BulkBuy.quote(47, 50, 1e9, BulkTier.X10, plain).levels)
        assertEquals(3, BulkBuy.quote(47, 50, 1e9, BulkTier.MAX, plain).levels)
        assertFalse(BulkBuy.quote(50, 50, 1e9, BulkTier.MAX, plain).any)
        assertFalse(BulkBuy.quote(60, 50, 1e9, BulkTier.X10, plain).any)
    }

    @Test fun noOverflowAtHugeLevelsAndCosts() {
        // costs that overflow a Double after a few levels: the quote stops at the last finite total and never loops long
        val blowUp = { l: Int -> 1e150 * Math.pow(1e50, l.toDouble()) }
        val q = BulkBuy.quote(0, Int.MAX_VALUE, Double.MAX_VALUE, BulkTier.MAX, blowUp)
        assertTrue(q.cost.isFinite() && q.levels in 1..10)
        // a million levels deep with a Max tap and an effectively unbounded cap stays bounded by MAX_STEPS
        val t0 = System.nanoTime()
        val deep = BulkBuy.quote(1_000_000, Int.MAX_VALUE, 1e300, BulkTier.MAX) { 1.0 }
        assertEquals(BulkBuy.MAX_STEPS, deep.levels)
        assertTrue("took ${(System.nanoTime() - t0) / 1_000_000} ms", (System.nanoTime() - t0) < 2_000_000_000L)
        // int-range edge: from near Int.MAX does not wrap
        assertEquals(5, BulkBuy.quote(Int.MAX_VALUE - 5, Int.MAX_VALUE, 1e9, BulkTier.MAX) { 1.0 }.levels)
    }

    @Test fun loopMatchesTheGeometricClosedForm() {
        for (budget in listOf(100.0, 250.0, 812.5, 5_000.0, 1e6, 3e9)) {
            val loop = BulkBuy.quote(0, 100_000, budget, BulkTier.MAX, geo).levels
            val closed = BulkBuy.geometricLevels(100.0, 1.5, budget, 100_000)
            assertTrue("budget $budget: loop $loop vs closed $closed", Math.abs(loop - closed) <= 1)
        }
    }

    @Test fun workshopBulkBuyDeductsTheSumAndRecordsStats() {
        val save = SaveData().apply { ember = 1e15 }
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        val expected = (0 until 10).sumOf { u.emberCost(it) }
        assertEquals(10, BulkBuy.buyWorkshop(u, save, true, BulkTier.X10))
        assertEquals(10, save.level(u))
        assertEquals(1e15 - expected, save.ember, 1e-3)
        assertEquals(10L, save.lifetime.workshopLevelsBought[WorkshopTab.ASSAULT.ordinal])
        // Max stops at the line's cap
        BulkBuy.buyWorkshop(u, save, true, BulkTier.MAX)
        assertTrue(save.level(u) <= WorkshopLabs.effectiveMax(u, save))
        val cap = WorkshopLabs.effectiveMax(u, save)
        if (save.level(u) < cap) assertTrue("ran out of Ember before the cap", save.ember < u.emberCost(save.level(u)))
    }

    @Test fun workshopMaxStopsWhereEmberRunsOut() {
        val u = Upgrade.ofTab(WorkshopTab.SHIELD).first()
        val save = SaveData().apply { ember = (0 until 7).sumOf { u.emberCost(it) } + 0.5 }
        assertEquals(7, BulkBuy.buyWorkshop(u, save, true, BulkTier.MAX))
        assertEquals(0.5, save.ember, 1e-6)
        assertEquals(0, BulkBuy.buyWorkshop(u, save, true, BulkTier.MAX))
    }

    @Test fun enhancementBulkBuy() {
        val save = SaveData().apply { ember = 1e33 }   // The Forge endgame costs run past 1e30 by L1,000
        val expected = (0 until 100).sumOf { Enhancement.cost(it) }
        assertEquals(100, BulkBuy.buyEnhancement(save, BulkTier.X100))
        assertEquals(100, save.enhancement); assertEquals(1e33 - expected, save.ember, 1e18)
        assertEquals(100L, save.lifetime.enhancementLevelsBought)
        BulkBuy.buyEnhancement(save, BulkTier.MAX)
        assertEquals(Enhancement.ENHANCEMENT_CAP, save.enhancement)
        assertEquals(0, BulkBuy.buyEnhancement(save, BulkTier.MAX))
    }

    @Test fun ultimateStatBulkBuy() {
        val save = SaveData().apply { mithril = 1_000_000 }
        val u = Ultimate.GOLDEN_TOWER
        assertTrue(Ultimates.unlock(save, u))
        val m0 = save.mithril
        val expected = (0 until 10).sumOf { u.stat(0).cost(it) }
        assertEquals(10, BulkBuy.buyUltimate(save, u, 0, BulkTier.X10))
        assertEquals(10, Ultimates.level(save, u, 0)); assertEquals(m0 - expected, save.mithril)
        BulkBuy.buyUltimate(save, u, 0, BulkTier.MAX)
        assertEquals(u.stat(0).maxLevel, Ultimates.level(save, u, 0))
        assertEquals(0, BulkBuy.buyUltimate(save, u, 0, BulkTier.MAX))
        // locked weapon buys nothing
        assertEquals(0, BulkBuy.buyUltimate(save, Ultimate.LIGHTHOUSE, 0, BulkTier.MAX))
    }

    @Test fun researchBulkFundsOneTimerWithSummedCostAndTime() {
        val save = SaveData().apply { ember = 1e12; bestWave = 100; legacyUnlockedStage = 5 }
        val bay = ResearchBay(save, Clock { 1_000L })
        val p = ResearchProject.LAB_DAMAGE
        val q = bay.quote(p, BulkTier.X10)
        assertEquals(10, q.levels)
        assertEquals((0 until 10).sumOf { bay.cost(p, it) }, q.cost, 1e-6)
        assertEquals((0 until 10).sumOf { bay.duration(p, it) }, q.durationMs)
        assertEquals(ResearchBay.StartResult.Ok, bay.startBulk(p, BulkTier.X10))
        assertEquals(1, save.activeResearch.size)
        assertEquals(10, save.activeResearch[0].targetLevel)
        assertEquals(1e12 - q.cost, save.ember, 1e-3)
        assertEquals(1_000L + q.durationMs, save.activeResearch[0].endMs)
        // the same line cannot be started twice
        assertTrue(bay.startBulk(p, BulkTier.X10) is ResearchBay.StartResult.Blocked)
        // finishing lands all ten levels and counts them
        val later = ResearchBay(save, Clock { 1_000L + q.durationMs + 1 })
        later.tick()
        assertEquals(10, save.level(p)); assertEquals(10L, save.lifetime.researchLevels)
    }

    @Test fun researchMaxStopsAtCapAndAffordability() {
        val save = SaveData().apply { ember = 1e18; bestWave = 100 }
        val bay = ResearchBay(save)
        val p = ResearchProject.AUTO_RESTART
        assertEquals(10, bay.quote(p, BulkTier.MAX).levels)                 // capped at its 10 levels
        save.ember = (0 until 3).sumOf { bay.cost(p, it) } + 1
        assertEquals(3, bay.quote(p, BulkTier.MAX).levels)                  // affordability
        save.ember = 0.0
        assertEquals(0, bay.quote(p, BulkTier.MAX).levels)
        assertTrue(bay.startBulk(p, BulkTier.MAX) is ResearchBay.StartResult.Blocked)
    }

    @Test fun tierSelectionIsRememberedPerPanelAndSurvivesTheSave() {
        val s = SaveData()
        assertEquals(BulkTier.X1, s.bulkTier(BulkPanel.ASSAULT))
        s.setBulkTier(BulkPanel.ASSAULT, BulkTier.X100); s.setBulkTier(BulkPanel.RESEARCH, BulkTier.MAX); s.setBulkTier(BulkPanel.ENHANCEMENTS, BulkTier.X25)
        val back = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(BulkTier.X100, back.bulkTier(BulkPanel.ASSAULT)); assertEquals(BulkTier.MAX, back.bulkTier(BulkPanel.RESEARCH))
        assertEquals(BulkTier.X25, back.bulkTier(BulkPanel.ENHANCEMENTS))
        assertEquals(BulkTier.X1, back.bulkTier(BulkPanel.SHIELD)); assertEquals(BulkTier.X1, back.bulkTier(BulkPanel.ULTIMATES))
    }
}
