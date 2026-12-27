package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionResetTest {
    @Test fun resetClearsShopResearchAndTogglesButKeepsCurrenciesStagesPerksAndMastery() {
        val s = SaveData().apply {
            ember = 12_345.0
            diamonds = 77
            mithril = 19
            bestWave = 400
            selectedStage = 3
            stageBestWave[1] = 400
            stageBestWave[2] = 80
            stageMilestonesClaimed[1] = 6
            legacyUnlockedStage = 3
            enhancement = 25
            researchSlotsUnlocked = 3
            autoRestart = false
            backgroundPlay = false
            speedIndex = 4
            soundOn = false
            liveStats = false
            debugGodMode = true
            debugBypassGates = true
            debugStartWave = 50
            debugResearchTabUnlocked = true
            pendingLifetime = "keep-me"
            totalRuns = 9
        }
        for (u in Upgrade.entries) s.workshop[u.saveKey] = 7
        s.uwUnlockOrder += Ancient.entries.first().name
        s.uwStats["${Ancient.entries.first().name}.0"] = 4
        s.uwPlus += Ancient.entries.first().name
        for (p in ResearchProject.entries) s.research[p.saveKey] = p.maxLevel.coerceAtLeast(1).coerceAtMost(3)
        s.activeResearch += ActiveResearch(ResearchProject.entries.first(), 2, 0L, 10_000L, 0)
        s.researchAutoSlots += 0
        s.perks[DiamondPerk.entries.first().name] = 2
        s.masteries[Mastery.entries.first().saveKey] = 2
        s.bulkTiers["ASSAULT"] = "X10"

        ProgressionReset.resetPermanentProgression(s)

        for (u in Upgrade.entries) assertEquals(u.name, 0, s.level(u))
        assertTrue(s.workshop.isEmpty())
        assertTrue(s.uwUnlockOrder.isEmpty())
        assertTrue(s.uwStats.isEmpty())
        assertTrue(s.uwPlus.isEmpty())
        assertEquals(0, s.enhancement)
        for (p in ResearchProject.entries) assertEquals(p.name, 0, s.level(p))
        assertTrue(s.activeResearch.isEmpty())
        assertTrue(s.researchAutoSlots.isEmpty())
        assertTrue(s.autoRestart)
        assertTrue(s.backgroundPlay)
        assertEquals(0, s.speedIndex)

        assertEquals(12_345.0, s.ember, 0.0)
        assertEquals(77L, s.diamonds)
        assertEquals(19L, s.mithril)
        assertEquals(400, s.bestWave)
        assertEquals(3, s.selectedStage)
        assertEquals(400, s.stageBestWave[1])
        assertEquals(80, s.stageBestWave[2])
        assertEquals(6, s.stageMilestonesClaimed[1])
        assertEquals(3, s.legacyUnlockedStage)
        assertEquals(3, s.researchSlotsUnlocked)
        assertEquals(2, s.level(DiamondPerk.entries.first()))
        assertEquals(2, s.level(Mastery.entries.first()))
        assertEquals("X10", s.bulkTiers["ASSAULT"])
        assertEquals(false, s.soundOn)
        assertEquals(false, s.liveStats)
        assertTrue(s.debugGodMode)
        assertTrue(s.debugBypassGates)
        assertEquals(50, s.debugStartWave)
        assertTrue(s.debugResearchTabUnlocked)
        assertEquals("keep-me", s.pendingLifetime)
        assertEquals(9, s.totalRuns)
    }
}
