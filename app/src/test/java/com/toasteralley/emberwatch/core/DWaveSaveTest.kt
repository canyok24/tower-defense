package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.46: Enemy Degrade Chance is displayed as D-Wave; identifiers renamed, legacy save keys kept. */
class DWaveSaveTest {
    @Test fun displayNamesAreDWave() {
        assertEquals("D-Wave", Upgrade.D_WAVE.label)
        assertEquals("D-Wave Extension", ResearchProject.D_WAVE_EXT.label)
        assertEquals("D-Wave Mastery", Mastery.D_WAVE_MASTERY.label)
    }

    @Test fun legacySaveKeysAreUnchanged() {
        assertEquals("ENEMY_DEGRADE", Upgrade.D_WAVE.saveKey)
        assertEquals("ENEMY_DEGRADE_EXT", ResearchProject.D_WAVE_EXT.saveKey)
        assertEquals("ENEMY_DEGRADE_MASTERY", Mastery.D_WAVE_MASTERY.saveKey)
        for (u in Upgrade.entries) if (u != Upgrade.D_WAVE) assertEquals(u.name, u.saveKey)
        for (p in ResearchProject.entries) if (p != ResearchProject.D_WAVE_EXT) assertEquals(p.name, p.saveKey)
        for (m in Mastery.entries) if (m != Mastery.D_WAVE_MASTERY) assertEquals(m.name, m.saveKey)
    }

    @Test fun oldSaveWithEnemyDegradeLevelsLoadsIntoDWave() {
        // A save written by 1.3.44 or earlier, using the old keys.
        val json = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("workshop", JSONObject().put("ENEMY_DEGRADE", 23))
            .put("research", JSONObject().put("ENEMY_DEGRADE_EXT", 4))
            .put("masteries", JSONObject().put("ENEMY_DEGRADE_MASTERY", 6))
            .put("activeResearch", org.json.JSONArray().put(JSONObject().put("p", "ENEMY_DEGRADE_EXT").put("lvl", 5).put("start", 1L).put("end", 2L).put("slot", 0)))
            .put("activeMastery", org.json.JSONArray().put(JSONObject().put("m", "ENEMY_DEGRADE_MASTERY").put("lvl", 7).put("start", 1L).put("end", 2L)))
        val s = SaveStore.fromJson(json)
        assertEquals(23, s.level(Upgrade.D_WAVE))
        assertEquals(4, s.level(ResearchProject.D_WAVE_EXT))
        assertEquals(6, s.level(Mastery.D_WAVE_MASTERY))
        assertEquals(ResearchProject.D_WAVE_EXT, s.activeResearch.single().project)
        assertEquals(Mastery.D_WAVE_MASTERY, s.activeMastery.single().mastery)

        // Saving again writes the same legacy keys, never the new identifier names.
        val out = SaveStore.toJson(s)
        assertEquals(23, out.getJSONObject("workshop").getInt("ENEMY_DEGRADE"))
        assertEquals(4, out.getJSONObject("research").getInt("ENEMY_DEGRADE_EXT"))
        assertEquals(6, out.getJSONObject("masteries").getInt("ENEMY_DEGRADE_MASTERY"))
        assertFalse(out.getJSONObject("workshop").has("D_WAVE"))
        assertEquals("ENEMY_DEGRADE_EXT", out.getJSONArray("activeResearch").getJSONObject(0).getString("p"))
        assertEquals("ENEMY_DEGRADE_MASTERY", out.getJSONArray("activeMastery").getJSONObject(0).getString("m"))
        val again = SaveStore.fromJson(out)
        assertEquals(23, again.level(Upgrade.D_WAVE))
        assertTrue(again.activeResearch.isNotEmpty())
    }
}
