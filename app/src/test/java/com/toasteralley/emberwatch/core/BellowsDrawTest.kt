package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.pow

/** 1.3.50 Bellows Draw: in-run bulk-buy multipliers are researched one tier per level; runs start with x1 only. */
class BellowsDrawTest {
    private val min = 60_000L; private val hour = 60 * min; private val day = 24 * hour
    private val p = ResearchProject.BELLOWS_DRAW
    private fun save(level: Int) = SaveData().apply { research[p.name] = level }

    @Test fun trackIsInTheCoreGroupWithFourLevelsAndIsOpenFromTheStart() {
        assertEquals("Multi-Buy", p.label)
        assertTrue(p.description.startsWith("Unlock bigger buy multipliers during runs"))
        assertEquals(4, p.maxLevel)
        assertEquals(0, p.gateWave)
        assertEquals(ResearchTab.CORE, p.tab)
        assertFalse(p.isRetired)
    }

    @Test fun costsAndTimesMatchTheTable() {
        assertEquals(listOf(5_000.0, 50_000.0, 250_000.0, 1_000_000.0), (0 until 4).map { p.emberCost(it) })
        assertEquals(listOf(30 * min, 4 * hour, day, 3 * day), (0 until 4).map { p.durationMs(it) })
        val bay = ResearchBay(SaveData())
        for (l in 0 until 4) { assertEquals(p.emberCost(l), bay.cost(p, l), 0.0); assertEquals(p.durationMs(l), bay.duration(p, l)) }
    }

    @Test fun eachLevelUnlocksTheNextTier() {
        val expect = mapOf(
            0 to listOf(BulkTier.X1),
            1 to listOf(BulkTier.X1, BulkTier.X10),
            2 to listOf(BulkTier.X1, BulkTier.X10, BulkTier.X25),
            3 to listOf(BulkTier.X1, BulkTier.X10, BulkTier.X25, BulkTier.X50),
            4 to BulkTier.entries.toList(),
        )
        for ((lvl, tiers) in expect) assertEquals("level $lvl", tiers, BellowsDraw.unlockedTiers(lvl))
        assertEquals(4, BellowsDraw.requiredLevel(BulkTier.X100)); assertEquals(4, BellowsDraw.requiredLevel(BulkTier.MAX))
    }

    @Test fun freshSaveStartsRunsAtX1Only() {
        val s = SaveData()
        assertEquals(0, BellowsDraw.level(s))
        for (panel in listOf(BulkPanel.ASSAULT, BulkPanel.SHIELD, BulkPanel.LEDGER)) {
            assertEquals(BulkTier.X1, BellowsDraw.runTier(s, panel))
            for (t in BulkTier.entries - BulkTier.X1) {
                assertFalse("$t locked", BellowsDraw.selectRunTier(s, panel, t))
                assertEquals("locked tap changes nothing", BulkTier.X1, s.bulkTier(panel))
            }
        }
    }

    @Test fun rememberedWorkshopTierThatIsLockedFallsBackToX1InRunsWithoutChangingIt() {
        val s = save(2)
        s.setBulkTier(BulkPanel.ASSAULT, BulkTier.MAX)       // e.g. picked in the ungated Workshop
        assertEquals(BulkTier.X1, BellowsDraw.runTier(s, BulkPanel.ASSAULT))
        assertEquals("Workshop keeps its own choice", BulkTier.MAX, s.bulkTier(BulkPanel.ASSAULT))
        s.setBulkTier(BulkPanel.ASSAULT, BulkTier.X25)
        assertEquals(BulkTier.X25, BellowsDraw.runTier(s, BulkPanel.ASSAULT))
        assertTrue(BellowsDraw.selectRunTier(s, BulkPanel.LEDGER, BulkTier.X10))
        assertEquals(BulkTier.X10, BellowsDraw.runTier(s, BulkPanel.LEDGER))
        assertFalse(BellowsDraw.selectRunTier(s, BulkPanel.LEDGER, BulkTier.X50))
        assertEquals(BulkTier.X10, BellowsDraw.runTier(s, BulkPanel.LEDGER))
    }

    @Test fun researchCompletesLevelByLevelAndUnlocksMaxAtLevel4() {
        var now = 10_000_000L
        val s = SaveData().apply { ember = 10_000_000.0; legacyUnlockedStage = 5 }
        val bay = ResearchBay(s, Clock { now })
        for (k in 1..4) {
            val before = s.ember
            assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
            assertEquals(p.emberCost(k - 1), before - s.ember, 1e-6)
            now += p.durationMs(k - 1) - 1
            bay.tick(); assertEquals("not done early", k - 1, s.level(p))
            now += 1
            bay.tick(); assertEquals(k, s.level(p))
        }
        assertTrue(bay.start(p) is ResearchBay.StartResult.Blocked)
        assertTrue(BellowsDraw.isUnlocked(s, BulkTier.MAX))
    }

    @Test fun finishNowUsesTheSharedDiamondCurve() {
        for (l in 0 until 4) {
            val hours = p.durationMs(l) / 3_600_000.0
            val want = ceil(18_000.0 * (hours / 2880.0).pow(0.83)).toLong()
            assertEquals(want, ResearchBay.rushPrice(p.durationMs(l)))
        }
        var now = 5_000_000L
        val s = SaveData().apply { ember = 1e9; diamonds = 100_000; legacyUnlockedStage = 5 }
        val bay = ResearchBay(s, Clock { now })
        assertEquals(ResearchBay.StartResult.Ok, bay.start(p))
        val price = bay.finishNowPrice(p)!!
        assertEquals(ResearchBay.rushPrice(30 * min), price)
        val diamonds = s.diamonds
        assertTrue(bay.finishNow(p))
        assertEquals(diamonds - price, s.diamonds)
        assertEquals(1, s.level(p))
    }

    @Test fun oldSavesStartAtLevelZeroAndTheLevelSurvivesSaving() {
        val old = SaveStore.fromJson(SaveStore.toJson(SaveData().apply { research["GAME_SPEED"] = 3 }))
        assertEquals(0, old.level(p)); assertEquals(3, old.level(ResearchProject.GAME_SPEED))
        val s = save(3).apply { research["GAME_SPEED"] = 2 }
        val back = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(3, back.level(p)); assertEquals(2, back.level(ResearchProject.GAME_SPEED))
        assertEquals("BELLOWS_DRAW", p.name)
    }

    @Test fun tileStatusText() {
        assertEquals("Runs: x1 only", BellowsDraw.unlockedText(0))
        assertEquals("Runs: x1 to Max", BellowsDraw.rowDescription(save(4)))
    }
}
