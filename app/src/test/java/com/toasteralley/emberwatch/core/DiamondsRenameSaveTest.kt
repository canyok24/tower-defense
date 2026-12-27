package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gems -> Diamonds rename: new saves write "diamonds"; older saves under the legacy "gems" keys still load unchanged. */
class DiamondsRenameSaveTest {
    @Test fun newSavesWriteDiamondsAndRoundTrip() {
        val s = SaveData().apply { diamonds = 4_321L }
        val j = SaveStore.toJson(s)
        assertEquals(4_321L, j.getLong("diamonds"))
        assertFalse(j.has("gems"))
        assertEquals(4_321L, SaveStore.fromJson(j).diamonds)
    }

    @Test fun legacyGemsBalanceLoadsIntoDiamonds() {
        val legacy = JSONObject().put("version", SaveData.CURRENT_VERSION).put("gems", 1_234L)
        assertEquals(1_234L, SaveStore.fromJson(legacy).diamonds)
        assertEquals(1_234L, SaveMigrations.diamondsFromJson(legacy))
        // Once re-saved, the balance lives under "diamonds" with the same value.
        val rewritten = SaveStore.toJson(SaveStore.fromJson(legacy))
        assertEquals(1_234L, rewritten.getLong("diamonds"))
    }

    @Test fun preV10DiamondsKeyStillLoads() {
        assertEquals(50L, SaveMigrations.diamondsFromJson(JSONObject().put("diamonds", 50L)))
        assertEquals(77L, SaveStore.fromJson(JSONObject().put("version", 9).put("diamonds", 77L)).diamonds)
    }

    @Test fun diamondsKeyWinsWhenBothPresent() {
        assertEquals(9L, SaveMigrations.diamondsFromJson(JSONObject().put("diamonds", 9L).put("gems", 3L)))
    }

    @Test fun legacyLifetimeAndHistoryStatsKeysLoad() {
        val life = JSONObject()
            .put("gemsEarned", 120L).put("gemsSpentRush", 30L).put("gemsSpentSlots", 50L)
            .put("gemsBought", 300L).put("gemsSpentPerks", 40L)
            .put("history", org.json.JSONArray().put(JSONObject().put("gems", 7L)))
        val l = LifetimeStats.fromJson(life)
        assertEquals(120L, l.diamondsEarned)
        assertEquals(30L, l.diamondsSpentRush)
        assertEquals(50L, l.diamondsSpentSlots)
        assertEquals(300L, l.diamondsBought)
        assertEquals(40L, l.diamondsSpentPerks)
        assertEquals(7L, l.history.single().diamonds)
        val back = LifetimeStats.fromJson(l.toJson())
        assertEquals(120L, back.diamondsEarned)
        assertEquals(300L, back.diamondsBought)
        assertEquals(7L, back.history.single().diamonds)
        assertTrue(l.toJson().has("diamondsEarned"))
    }

    @Test fun legacyPausedRunKeysLoad() {
        val raw = JSONObject().put("v", 1).put("stage", 1).put("wave", 12).put("runGems", 9L)
            .put("stats", JSONObject().put("gemsEarned", 6L)).toString()
        val snap = PausedRunSnapshot.fromJson(raw)!!
        assertEquals(9L, snap.runDiamonds)
        val run = RunStats()
        PausedRunSnapshot.restoreStats(run, snap.stats)
        assertEquals(6L, run.diamondsEarned)
    }

    @Test fun legacyFestivalAndGuildPendingRewardsLoad() {
        val f = FestivalState.fromJson(JSONObject().put("pendingRewards", JSONObject().put("gems", 25L)))
        assertEquals(25L, f.pendingRewards.diamonds)
        val g = GuildState.fromJson(JSONObject().put("pendingRewards", JSONObject().put("gems", 20L)))
        assertEquals(20L, g.pendingRewards.diamonds)
    }
}
