package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Strike Distance scale: 0% = tower centre, 100% = top edge (towerY = worldH - TOWER_Y_OFFSET).
 * L0 = 25%, Workshop L200 = 85% (+0.30% per level), max Strike Distance Research (L280) = 95%.
 * The total effective Strike Distance, Strike Distance Overdrive included, hard-caps at 95% of towerY.
 */
class StrikeDistanceCapTest {
    private val worldHs = listOf(0.8f, 0.93f, 1.4f, 2.1f, 3.0f)
    private val rangeResearch = WorkshopLabs.project(Upgrade.RANGE)

    private fun maxResearchSave() = SaveData().apply {
        research[rangeResearch.saveKey] = WorkshopLabs.lineLevels(Upgrade.RANGE)
    }

    @Test fun researchMaxLevelIs280() {
        assertEquals(280, WorkshopLabs.effectiveMax(Upgrade.RANGE, maxResearchSave()))
        assertEquals(280, GameEngine.RANGE_RESEARCH_MAX_LEVEL)
    }

    @Test fun l0Is25PercentWorkshopL200Is85PercentMaxResearchIs95Percent() {
        for (wh in worldHs) {
            val towerY = (wh - GameEngine.TOWER_Y_OFFSET).toDouble()
            assertEquals("worldH=$wh L0", 0.25 * towerY, GameEngine.rangeRadius(0, wh), 1e-9)
            assertEquals("worldH=$wh L1 step +0.30%", 0.253 * towerY, GameEngine.rangeRadius(1, wh), 1e-9)
            assertEquals("worldH=$wh L100", 0.55 * towerY, GameEngine.rangeRadius(100, wh), 1e-9)
            assertEquals("worldH=$wh L200", 0.85 * towerY, GameEngine.rangeRadius(200, wh), 1e-9)
            assertEquals("worldH=$wh L240", 0.90 * towerY, GameEngine.rangeRadius(240, wh), 1e-9)
            assertEquals("worldH=$wh L280", 0.95 * towerY, GameEngine.rangeRadius(280, wh), 1e-9)
            assertEquals("worldH=$wh L1000", 0.95 * towerY, GameEngine.rangeRadius(1000, wh), 1e-9)
            for (l in 1..400) assertTrue("worldH=$wh L$l <= 95%", GameEngine.rangeRadius(l, wh) <= 0.95 * towerY + 1e-12)
            for (l in 1..280) assertTrue("worldH=$wh L$l grows", GameEngine.rangeRadius(l, wh) > GameEngine.rangeRadius(l - 1, wh))
        }
        assertEquals(0.25 * (GameEngine.DEFAULT_WORLD_H - GameEngine.TOWER_Y_OFFSET), Upgrade.RANGE.value(0), 1e-12)
        assertEquals(0.85 * (GameEngine.DEFAULT_WORLD_H - GameEngine.TOWER_Y_OFFSET), Upgrade.RANGE.value(200), 1e-12)
        assertEquals(0.95 * (GameEngine.DEFAULT_WORLD_H - GameEngine.TOWER_Y_OFFSET), WorkshopLabs.researchValue(Upgrade.RANGE, 280), 1e-12)
    }

    @Test fun maxResearchBayGivesEngine95Percent() {
        for (wh in worldHs) {
            val s = maxResearchSave().apply { workshop[Upgrade.RANGE.saveKey] = 280 }
            val t = TowerStats.resolve(s, worldH = wh)
            assertEquals("worldH=$wh", 0.95 * (wh - GameEngine.TOWER_Y_OFFSET), t.range, 1e-9)
        }
    }

    @Test fun overdriveIsHardCappedAt95Percent() {
        for (wh in worldHs) {
            val cap = 0.95 * (wh - GameEngine.TOWER_Y_OFFSET)
            for (lvl in listOf(0, 50, 200, 240)) {
                val s = maxResearchSave().apply {
                    workshop[Upgrade.RANGE.saveKey] = lvl
                    research[ResearchProject.OD_RANGE.saveKey] = 1000
                }
                val t = TowerStats.resolve(s, worldH = wh)
                assertEquals("worldH=$wh L$lvl with OD L1000", cap, t.range, 1e-9)
            }
            val full = maxResearchSave().apply {
                workshop[Upgrade.RANGE.saveKey] = 280
                research[ResearchProject.OD_RANGE.saveKey] = 1000
            }
            assertEquals(cap, TowerStats.resolve(full, worldH = wh).range, 1e-9)
            // Small Overdrive still multiplies below the ceiling.
            val small = SaveData().apply { research[ResearchProject.OD_RANGE.saveKey] = 1 }
            val smallRange = TowerStats.resolve(small, worldH = wh).range
            assertTrue(smallRange > GameEngine.rangeRadius(0, wh))
            assertTrue(smallRange <= cap + 1e-12)
            // Engine attack range uses the same capped value.
            val e = GameEngine(full, UltimateLoadout.NONE, 1.0, seed = 3).also { it.worldH = wh }
            assertEquals(cap, e.attackRange, 1e-6)
        }
    }
}
