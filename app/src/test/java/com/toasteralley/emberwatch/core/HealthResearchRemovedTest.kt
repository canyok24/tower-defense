package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Health has no level cap, so its Research Bay cap-raiser line was removed. */
class HealthResearchRemovedTest {

    @Test fun hullIntegrityHasNoResearchBayLineButHullIntegrityResearchLabStays() {
        assertFalse(ResearchProject.entries.any { it.name == "HULL_INTEGRITY_EXT" })
        assertNull(WorkshopLabs.PROJECTS[Upgrade.HEALTH])
        assertEquals("Health Research", ResearchProject.LAB_HEALTH.label)
        assertFalse(ResearchProject.LAB_HEALTH.isRetired)
        // Every other Workshop upgrade keeps its Research Bay line.
        for (u in Upgrade.entries.filter { it != Upgrade.HEALTH && it != Upgrade.PULSE && !it.retired }) {   // Pulse Rate has no Research line
            assertTrue("${u.name} keeps its Research Bay line", u in WorkshopLabs.PROJECTS)
        }
    }

    @Test fun hullIntegrityStaysUncappedWithoutItsResearchLine() {
        val s = SaveData().apply { research["HULL_INTEGRITY_EXT"] = 100 }
        assertEquals(Int.MAX_VALUE, WorkshopLabs.effectiveMax(Upgrade.HEALTH, s))
        assertEquals(0, WorkshopLabs.extraLevels(Upgrade.HEALTH, s))
    }

    @Test fun currentSaveWithRemovedHullIntegrityLineLoadsCleanly() {
        val json = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("workshop", JSONObject().put(Upgrade.HEALTH.saveKey, 12_345).put(Upgrade.HEAL.saveKey, 40))
            .put("research", JSONObject().put("HULL_INTEGRITY_EXT", 100).put("LAB_HEALTH", 7).put(ResearchProject.HEAL_EXT.saveKey, 3))
            .put("researchSlotsUnlocked", 4)
            .put("activeResearch", JSONArray()
                .put(JSONObject().put("p", "HULL_INTEGRITY_EXT").put("lvl", 50).put("start", 1L).put("end", 2L).put("slot", 0))
                .put(JSONObject().put("p", ResearchProject.HEAL_EXT.saveKey).put("lvl", 4).put("start", 1L).put("end", 2L).put("slot", 1)))
        val s = SaveStore.fromJson(json)
        assertEquals(12_345, s.level(Upgrade.HEALTH))
        assertEquals(40, s.level(Upgrade.HEAL))
        assertEquals(7, s.level(ResearchProject.LAB_HEALTH))
        assertEquals(3, s.level(ResearchProject.HEAL_EXT))
        // The removed line's running timer is dropped; the other running line stays.
        assertEquals(listOf(ResearchProject.HEAL_EXT), s.activeResearch.map { it.project })
        assertTrue(TowerStats.resolve(s).maxHealth.isFinite())
        // Saving again keeps the rest of the save intact.
        val again = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(12_345, again.level(Upgrade.HEALTH))
        assertEquals(7, again.level(ResearchProject.LAB_HEALTH))
    }

    @Test fun olderSaveWithRemovedHullIntegrityLineMigratesCleanly() {
        for (v in listOf(10, 11, 12)) {
            val json = JSONObject()
                .put("version", v)
                .put("workshop", JSONObject().put(Upgrade.HEALTH.saveKey, 900))
                .put("research", JSONObject().put("HULL_INTEGRITY_EXT", 10).put("LAB_HEALTH", 5))
                .put("activeResearch", JSONArray()
                    .put(JSONObject().put("p", "HULL_INTEGRITY_EXT").put("lvl", 6).put("start", 1L).put("end", 2L).put("slot", 0)))
            val s = SaveStore.fromJson(json)
            assertEquals("v$v", 900, s.level(Upgrade.HEALTH))
            assertEquals("v$v", 5, s.level(ResearchProject.LAB_HEALTH))
            assertTrue("v$v", s.activeResearch.none { it.project.name == "HULL_INTEGRITY_EXT" })
        }
    }
}
