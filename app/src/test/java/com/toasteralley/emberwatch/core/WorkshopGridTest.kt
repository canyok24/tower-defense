package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.43 Workshop tile grid: level label, buy-amount cost math, maxed state, the buy-amount cycle and Ledger names. */
class WorkshopGridTest {
    private fun rich() = SaveData().apply { ember = 1e300; bestWave = 1000 }

    @Test fun levelLabelHasNoMaxDenominator() {
        for (l in listOf(0, 1, 47, 999, 10_000, 123_456)) {
            val s = WorkshopGrid.levelLabel(l)
            assertEquals("Lv $l", s)
            assertFalse(s.contains("/")); assertFalse(s.contains("MAX"))
        }
        val save = SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = 47 }
        assertEquals("Lv 47", WorkshopGrid.tile(Upgrade.DAMAGE, save, BulkTier.X1).levelText)
        for (u in Upgrade.entries.filter { !it.retired }) {
            val t = WorkshopGrid.tile(u, SaveData(), BulkTier.X10)
            assertTrue(u.name, Regex("""Lv \d+""").matches(t.levelText))
        }
    }

    @Test fun buyAmountCostIsTheSumOfEachLevelsEmberCost() {
        val u = Upgrade.DAMAGE
        val save = SaveData().apply { workshop[u.saveKey] = 47; ember = 1.0 }   // broke: cost still shown for the full block
        for (tier in listOf(BulkTier.X1, BulkTier.X10, BulkTier.X25, BulkTier.X50, BulkTier.X100)) {
            val t = WorkshopGrid.tile(u, save, tier)
            val expected = (47 until 47 + tier.count).sumOf { u.emberCost(it) }
            assertEquals(tier.label, tier.count, t.quote.levels)
            assertEquals(tier.label, expected, t.quote.cost, expected * 1e-12)
            assertFalse("cannot afford", t.affordable)
            assertEquals(u.formatEnhanced(47 + tier.count, Enhancement.multiplier(save), showBase = false), t.nextValue)
        }
        // MAX: as many as the balance funds...
        save.ember = (47 until 60).sumOf { u.emberCost(it) } + 0.5
        val m = WorkshopGrid.tile(u, save, BulkTier.MAX)
        assertEquals(13, m.quote.levels); assertTrue(m.affordable)
        // ...or the next single level when none is affordable
        save.ember = 0.0
        val m0 = WorkshopGrid.tile(u, save, BulkTier.MAX)
        assertEquals(1, m0.quote.levels); assertEquals(u.emberCost(47), m0.quote.cost, 0.0); assertFalse(m0.affordable)
    }

    @Test fun gridBuyIsAllOrNothingAndChargesTheShownCost() {
        val u = Upgrade.HULL_INTEGRITY
        val ten = (0 until 10).sumOf { u.emberCost(it) }
        val save = SaveData().apply { ember = ten - 1 }
        assertEquals("one short of x10 buys nothing", 0, BulkBuy.buyWorkshopGrid(u, save, BulkTier.X10))
        assertEquals(0, save.level(u)); assertEquals(ten - 1, save.ember, 0.0)
        save.ember = ten + 5
        assertEquals(10, BulkBuy.buyWorkshopGrid(u, save, BulkTier.X10))
        assertEquals(10, save.level(u)); assertEquals(5.0, save.ember, 1e-6)
    }

    @Test fun buyAmountStopsAtTheCapAndMaxedTilesShowNoCost() {
        val u = Upgrade.RICOCHET
        val save = rich()
        val cap = WorkshopLabs.effectiveMax(u, save)
        save.workshop[u.saveKey] = cap - 3
        val near = WorkshopGrid.tile(u, save, BulkTier.X25)
        assertEquals("x25 is cut to the 3 levels left", 3, near.quote.levels)
        assertFalse(near.maxed)
        assertEquals(3, BulkBuy.buyWorkshopGrid(u, save, BulkTier.X25))
        val t = WorkshopGrid.tile(u, save, BulkTier.X25)
        assertTrue(t.maxed); assertFalse(t.affordable)
        assertNull("maxed: no cost", t.costText); assertNull("maxed: no next value", t.nextValue)
        assertEquals("Lv $cap", t.levelText)
        val before = save.ember
        assertEquals("maxed buys nothing", 0, BulkBuy.buyWorkshopGrid(u, save, BulkTier.MAX))
        assertEquals(before, save.ember, 0.0)
        assertEquals("MAXED", WorkshopGrid.MAXED_LABEL)
    }

    @Test fun buyAmountButtonCyclesAndWraps() {
        val seen = generateSequence(BulkTier.X1) { WorkshopGrid.nextTier(it) }.take(7).map { WorkshopGrid.tierLabel(it) }.toList()
        assertEquals(listOf("x1", "x10", "x25", "x50", "x100", "MAX", "x1"), seen)
    }

    @Test fun ledgerRenamesShowNewNamesAndKeepSaveKeys() {
        assertEquals("Rekindle", Upgrade.RECOVERY_AMOUNT.label)
        assertEquals("Rekindle Cap", Upgrade.MAX_RECOVERY.label)
        assertEquals("Smokescreen", Upgrade.ENEMY_FORCE_SKIP.label)
        assertEquals("Firebreak", Upgrade.ENEMY_BULK_SKIP.label)
        // save keys are the enum names, unchanged, so old saves keep their levels
        val save = SaveData().apply {
            workshop["RECOVERY_AMOUNT"] = 7; workshop["MAX_RECOVERY"] = 9; workshop["ENEMY_FORCE_SKIP"] = 3; workshop["ENEMY_BULK_SKIP"] = 4
        }
        assertEquals(7, save.level(Upgrade.RECOVERY_AMOUNT)); assertEquals(9, save.level(Upgrade.MAX_RECOVERY))
        assertEquals(3, save.level(Upgrade.ENEMY_FORCE_SKIP)); assertEquals(4, save.level(Upgrade.ENEMY_BULK_SKIP))
        val shown = Upgrade.ofTab(WorkshopTab.LEDGER).map { it.label }
        for (old in listOf("Recovery Amount", "Max Recovery", "Enemy Force Skip", "Enemy Bulk Skip")) assertFalse(old, old in shown)
        for (new in listOf("Rekindle", "Rekindle Cap", "Smokescreen", "Firebreak")) assertTrue(new, new in shown)
        assertEquals("Rekindle Research", ResearchProject.RECOVERY_AMOUNT_EXT.label)
        assertEquals("Firebreak Research", ResearchProject.ENEMY_BULK_SKIP_EXT.label)
    }

    @Test fun strikeAndDistanceAreTheDisplayNamesWithUnchangedSaveKeys() {
        assertEquals("Strike", Upgrade.DAMAGE.label)
        assertEquals("Strike Distance", Upgrade.RANGE.label)
        assertEquals("DAMAGE", Upgrade.DAMAGE.name); assertEquals("RANGE", Upgrade.RANGE.name)
        val save = SaveData().apply { workshop["DAMAGE"] = 12; workshop["RANGE"] = 5 }
        assertEquals(12, save.level(Upgrade.DAMAGE)); assertEquals(5, save.level(Upgrade.RANGE))
        val assault = Upgrade.ofTab(WorkshopTab.ASSAULT).map { it.label }
        assertTrue("Strike" in assault); assertTrue("Strike Distance" in assault)
        assertFalse("Damage" in assault); assertFalse("Range" in assault)
        assertTrue("compound names stay", "True Damage" in assault && "Echo Reach" in assault)
        assertEquals("Strike Research", ResearchProject.DAMAGE_EXT.label)
        assertEquals("Strike Distance Research", ResearchProject.RANGE_EXT.label)
        assertEquals("Strike Overdrive", ResearchProject.OD_DAMAGE.label)
        assertEquals("Strike Distance Overdrive", ResearchProject.OD_RANGE.label)
        assertEquals("Strike Multiplier", DiamondPerk.MULT_DAMAGE.label)
    }
}
