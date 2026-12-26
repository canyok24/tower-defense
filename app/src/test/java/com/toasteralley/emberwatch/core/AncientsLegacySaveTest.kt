package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Saves written before the Ancients rename stored the earlier internal enum names and the earlier
 * "ULTIMATES" bulk-buy panel key. They must still load with every unlocked Ancient, stat level,
 * Plus ability, bulk-buy tier, paused-run cooldown and level-history entry intact.
 */
class AncientsLegacySaveTest {

    private val legacySeven = listOf(
        "GOLDEN_TOWER", "BLACK_HOLE", "DEATH_WAVE", "SPOTLIGHT", "CHRONO_FIELD", "CHAIN_LIGHTNING", "POISON_SWAMP",
    )
    private val currentSeven = listOf(
        "EMBER_TOWER", "EMBER_VORTEX", "INFERNO_RING", "LIGHTHOUSE", "ASHFALL", "FIRECHAIN", "MAGMA_POOL",
    )

    @Test fun legacyEnumNamesMapToCurrentNames() {
        for ((old, new) in legacySeven.zip(currentSeven)) {
            assertEquals(new, AncientSaveKeys.canonicalName(old))
            assertEquals(new, AncientSaveKeys.fromSavedName(old)?.name)
        }
        for (n in currentSeven + listOf("REQUISITION", "HIVE")) assertEquals(n, AncientSaveKeys.canonicalName(n))
        assertEquals("Watchfire", Ancient.LIGHTHOUSE.label)
    }

    @Test fun legacySaveKeepsUnlockedAncientsStatLevelsAndPlus() {
        val old = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("mithril", 4321)
            .put("uwUnlockOrder", JSONArray(legacySeven + listOf("REQUISITION")))
            .put(
                "uwStats",
                JSONObject().put("GOLDEN_TOWER.0", 12).put("POISON_SWAMP.2", 7).put("SPOTLIGHT.2", 3)
                    .put("CHRONO_FIELD.3", 5).put("CHAIN_LIGHTNING.1", 2).put("BLACK_HOLE.1", 4).put("DEATH_WAVE.0", 9)
                    .put("REQUISITION.0", 6),
            )
            .put("uwPlus", JSONArray(listOf("GOLDEN_TOWER", "POISON_SWAMP", "SPOTLIGHT")))
        val s = SaveStore.fromJson(old)
        assertEquals(4321L, s.mithril)
        assertEquals(currentSeven + listOf("REQUISITION"), s.uwUnlockOrder)
        assertEquals(8, Ancients.unlockedCount(s))
        for (u in Ancient.active) assertTrue(u.name, Ancients.isUnlocked(s, u) || u == Ancient.HIVE)
        assertEquals(12, Ancients.level(s, Ancient.EMBER_TOWER, 0))
        assertEquals(7, Ancients.level(s, Ancient.MAGMA_POOL, 2))
        assertEquals(4, Ancients.lights(s))
        assertEquals(5, Ancients.level(s, Ancient.ASHFALL, 3))
        assertEquals(2, Ancients.level(s, Ancient.FIRECHAIN, 1))
        assertEquals(4, Ancients.level(s, Ancient.EMBER_VORTEX, 1))
        assertEquals(9, Ancients.level(s, Ancient.INFERNO_RING, 0))
        assertEquals(6, Ancients.level(s, Ancient.REQUISITION, 0))
        assertTrue(s.uwStats.keys.none { k -> AncientSaveKeys.LEGACY_NAMES.keys.any { k.startsWith(it) } })
        assertEquals(3, Ancients.plusCount(s))
        assertTrue(Ancients.hasPlus(s, Ancient.EMBER_TOWER))
        assertTrue(Ancients.hasPlus(s, Ancient.MAGMA_POOL))
        assertTrue(Ancients.hasPlus(s, Ancient.LIGHTHOUSE))

        // Re-saving writes only the current names, and loading again changes nothing.
        val written = SaveStore.toJson(s)
        val round = SaveStore.fromJson(written)
        assertEquals(s.uwUnlockOrder, round.uwUnlockOrder)
        assertEquals(s.uwStats, round.uwStats)
        assertEquals(s.uwPlus, round.uwPlus)
        val loadout = AncientLoadout.from(round)
        assertEquals(8, loadout.unlocked.size)
    }

    @Test fun legacySaveWithBothOldAndNewStatKeysKeepsTheHigherLevel() {
        val old = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("uwUnlockOrder", JSONArray(listOf("GOLDEN_TOWER", "EMBER_TOWER")))
            .put("uwStats", JSONObject().put("GOLDEN_TOWER.0", 3).put("EMBER_TOWER.0", 8))
        val s = SaveStore.fromJson(old)
        assertEquals(listOf("EMBER_TOWER"), s.uwUnlockOrder)
        assertEquals(8, Ancients.level(s, Ancient.EMBER_TOWER, 0))
    }

    @Test fun legacyBulkBuyPanelKeyKeepsTheAncientsTier() {
        val old = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("bulkTiers", JSONObject().put("ULTIMATES", BulkTier.X10.name).put("ASSAULT", BulkTier.X25.name))
        val s = SaveStore.fromJson(old)
        assertEquals(BulkTier.X10, s.bulkTier(BulkPanel.ANCIENTS))
        assertEquals(BulkTier.X25, s.bulkTier(BulkPanel.ASSAULT))
        assertFalse("ULTIMATES" in s.bulkTiers)

        // A current key wins over the earlier one when both are present.
        val both = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("bulkTiers", JSONObject().put("ULTIMATES", BulkTier.X10.name).put("ANCIENTS", BulkTier.MAX.name))
        assertEquals(BulkTier.MAX, SaveStore.fromJson(both).bulkTier(BulkPanel.ANCIENTS))
    }

    @Test fun legacyPausedRunCooldownsRestore() {
        val save = SaveData().apply {
            uwUnlockOrder += listOf("EMBER_TOWER", "EMBER_VORTEX", "INFERNO_RING", "ASHFALL", "MAGMA_POOL")
        }
        val raw = JSONObject()
            .put("v", 1).put("stage", 1).put("wave", 30)
            .put(
                "uw",
                JSONObject().put("GOLDEN_TOWER", 12.5).put("BLACK_HOLE", 7.0).put("DEATH_WAVE", 3.25)
                    .put("CHRONO_FIELD", 9.0).put("POISON_SWAMP", 4.5),
            )
            .toString()
        val snap = PausedRunSnapshot.fromJson(raw)!!
        val e = GameEngine(save, AncientLoadout.from(save), 1.0, seed = 1)
        e.restorePausedSnapshot(snap)
        assertEquals(12.5f, e.uwCooldown[Ancient.EMBER_TOWER] ?: -1f, 1e-4f)
        assertEquals(7.0f, e.uwCooldown[Ancient.EMBER_VORTEX] ?: -1f, 1e-4f)
        assertEquals(3.25f, e.uwCooldown[Ancient.INFERNO_RING] ?: -1f, 1e-4f)
        assertEquals(9.0f, e.uwCooldown[Ancient.ASHFALL] ?: -1f, 1e-4f)
        assertEquals(4.5f, e.uwCooldown[Ancient.MAGMA_POOL] ?: -1f, 1e-4f)
    }

    @Test fun legacyLevelHistoryNamesAreMapped() {
        val history = JSONArray()
            .put(JSONObject().put("d", "2026-12-01").put("u", "CHAIN_LIGHTNING").put("s", 1).put("l", 3))
            .put(JSONObject().put("d", "2026-12-02").put("u", "SPOTLIGHT").put("s", 2).put("l", 1))
            .put(JSONObject().put("d", "2026-12-03").put("u", "HIVE").put("s", 0).put("l", 2))
        val old = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("lifetimeStats", JSONObject().put("uwLevelHistory", history))
        val s = SaveStore.fromJson(old)
        assertEquals(listOf("FIRECHAIN", "LIGHTHOUSE", "HIVE"), s.lifetime.uwLevelHistory.map { it.uw })
        assertEquals(listOf(3, 1, 2), s.lifetime.uwLevelHistory.map { it.level })
    }

    @Test fun legacyV11SaveStillRefundsRetiredEntriesAndMapsNames() {
        val s = SaveData().apply {
            version = 11
            mithril = 0
            uwUnlockOrder += listOf("GOLDEN_TOWER", "SMART_MISSILES", "BLACK_HOLE", "INNER_LAND_MINES", "DEATH_WAVE")
            uwPlus += "SPOTLIGHT"
        }
        val m = SaveMigrations.migrate(s, 11, LegacyFields())
        assertEquals(listOf("EMBER_TOWER", "EMBER_VORTEX", "INFERNO_RING"), m.uwUnlockOrder)
        assertTrue("LIGHTHOUSE" in m.uwPlus)
        // Retired slots 2 and 4 on the pre-1.3.20 table: 50 + 300.
        assertEquals(350L, m.mithril)
    }
}
