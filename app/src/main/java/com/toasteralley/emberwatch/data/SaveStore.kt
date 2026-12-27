package com.toasteralley.emberwatch.data

import android.content.Context
import android.util.Log
import com.toasteralley.emberwatch.core.ActiveResearch
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.ActiveMastery
import com.toasteralley.emberwatch.core.Mastery
import com.toasteralley.emberwatch.core.LegacyFields
import com.toasteralley.emberwatch.core.LifetimeStats
import com.toasteralley.emberwatch.core.SaveMigrations
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single persistence point for game progress: one JSON blob in SharedPreferences
 * with a "version" field for future migrations. Store entitlements are kept
 * separately (billing.EntitlementStore) and are never touched by this class.
 */
class SaveStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("emberwatch_save", Context.MODE_PRIVATE)

    fun load(): SaveData {
        val raw = prefs.getString(KEY, null)
        val d = if (raw == null) SaveData() else try { fromJson(JSONObject(raw)) } catch (e: Throwable) {   // Throwable: even an Error must not brick startup
            Log.e("SaveStore", "Corrupt save, keeping backup and starting fresh", e)
            prefs.edit().putString("$KEY.corrupt", raw).apply()
            SaveData()
        }
        // Start Date: stamp once for a brand-new save, or for an older save that has none yet, and persist it now.
        if (d.lifetime.ensureGameStarted()) save(d)
        return d
    }

    fun save(d: SaveData) {
        d.lifetime.ensureGameStarted()
        prefs.edit().putString(KEY, toJson(d).toString()).apply()
    }

    companion object {
        private const val KEY = "save"

        fun toJson(d: SaveData) = JSONObject().apply {
            put("version", SaveData.CURRENT_VERSION)
            put("ember", d.ember); put("diamonds", d.diamonds)
            put("bestWave", d.bestWave); put("totalRuns", d.totalRuns)
            put("selectedStage", d.selectedStage); put("legacyUnlockedStage", d.legacyUnlockedStage)
            put("stageBestWave", JSONObject(d.stageBestWave.mapKeys { it.key.toString() } as Map<*, *>))
            put("stageMilestonesClaimed", JSONObject(d.stageMilestonesClaimed.mapKeys { it.key.toString() } as Map<*, *>))
            put("workshop", JSONObject(d.workshop as Map<*, *>))
            put("perks", JSONObject(d.perks as Map<*, *>))
            put("mithril", d.mithril)
            put("uwUnlockOrder", JSONArray(d.uwUnlockOrder))
            put("uwStats", JSONObject(d.uwStats as Map<*, *>))
            put("uwPlus", JSONArray(d.uwPlus.toList()))
            put("awardedEvents", JSONArray(d.awardedEvents.toList()))
            put("processedStoneTokens", JSONArray(d.processedStoneTokens))
            put("research", JSONObject(d.research as Map<*, *>))
            put("enhancement", d.enhancement)
            put("researchSlotsUnlocked", d.researchSlotsUnlocked)
            put("researchAutoSlots", JSONArray(d.researchAutoSlots.sorted()))
            put("activeResearch", JSONArray().apply {
                d.activeResearch.forEach {
                    put(JSONObject().put("p", it.project.saveKey).put("lvl", it.targetLevel).put("start", it.startMs).put("end", it.endMs).put("slot", it.slot))
                }
            })
            put("masteries", JSONObject(d.masteries as Map<*, *>))
            put("activeMastery", JSONArray().apply {
                d.activeMastery.forEach {
                    put(JSONObject().put("m", it.mastery.saveKey).put("lvl", it.targetLevel).put("start", it.startMs).put("end", it.endMs))
                }
            })
            put("debugResearchTabUnlocked", d.debugResearchTabUnlocked)
            // Pre-v9 keys kept so old JSON still round-trips; migrate() zeroes them.
            put("boostUntilMs", d.boostUntilMs); put("runsSinceInterstitial", d.runsSinceInterstitial)
            put("soundOn", d.soundOn)
            put("debugGodMode", d.debugGodMode); put("debugBypassGates", d.debugBypassGates)
            put("debugStartWave", d.debugStartWave)
            put("speedIndex", d.speedIndex); put("runPanelCollapsed", d.runPanelCollapsed)
            // Statistics (additive within save v11: missing keys load as zeros / defaults).
            put("lifetimeStats", d.lifetime.toJson())
            put("liveStats", d.liveStats)
            put("autoRestart", d.autoRestart)
            put("backgroundPlay", d.backgroundPlay)
            put("bulkTiers", JSONObject(d.bulkTiers as Map<*, *>))
            d.pendingLifetime?.let { put("pendingLifetime", it) }
            // Heirlooms (additive: missing key loads as none, then re-evaluated from milestones on load).
            put("forgeHeirlooms", JSONArray(d.forgeHeirlooms.sorted()))
            // Workshop Ember unlocks (additive).
            put("workshopEmberUnlocks", JSONArray(d.workshopEmberUnlocks.sorted()))
            put("workshopUnlocksSeeded", d.workshopUnlocksSeeded)
            put("emberplateStarterCarried", d.emberplateStarterCarried)
            put("leanStartersCarried", d.leanStartersCarried)
            put("emberTokens", d.emberTokens)
            put("vaultLegacyOpen", d.vaultLegacyOpen)
            // Runes (additive keys; missing = no runes, 4 slots).
            put("runeCopies", JSONObject(d.runeCopies as Map<*, *>))
            put("runeEquipped", JSONArray(d.runeEquipped))
            put("runeSlotsUnlocked", d.runeSlotsUnlocked)
            put("runeProficient", JSONArray(d.runeProficient.toList()))
            put("runePresets", JSONArray(d.runePresets))
            put("runeActivePreset", d.runeActivePreset)
            put("blessingBans", org.json.JSONArray(d.blessingBans))
            put("blessingAutoPick", d.blessingAutoPick)
            put("guildState", d.guildState.toJson())
            put("festivalState", d.festivalState.toJson())
            put("rerollShards", d.rerollShards)
            d.pausedRunSnapshot?.let { put("pausedRunSnapshot", it) }
        }

        private fun JSONObject.intMap(key: String, into: MutableMap<String, Int>) {
            val o = optJSONObject(key) ?: return
            o.keys().forEach { into[it] = o.optInt(it) }
        }

        private fun JSONObject.stageMap(key: String, into: MutableMap<Int, Int>) {
            val o = optJSONObject(key) ?: return
            o.keys().forEach { k -> k.toIntOrNull()?.let { into[it] = o.optInt(k) } }
        }

        fun fromJson(j: JSONObject): SaveData {
            val unknownActive = mutableListOf<com.toasteralley.emberwatch.core.LegacyActiveResearch>()
            val d = readFields(j, unknownActive)
            val from = j.optInt("version", 1)
            val loaded = if (from < SaveData.CURRENT_VERSION) SaveMigrations.migrate(d, from,
                LegacyFields(unlockedTier = j.optInt("unlockedTier", 1), selectedTier = j.optInt("selectedTier", 1),
                    coins = if (j.has("coins")) j.optDouble("coins", 0.0).takeUnless { it.isNaN() } else null,
                    oldAncients = mutableMapOf<String, Int>().also { j.intMap("ultimates", it) },
                    oldActiveResearch = unknownActive))
            else SaveMigrations.normalize(d)
            // Saves written before Workshop Ember unlocks: keep every upgrade the old Stage milestones had opened.
            if (!loaded.workshopUnlocksSeeded) com.toasteralley.emberwatch.core.WorkshopUnlocks.seedLegacyUnlocks(loaded)
            // Saves written while Emberplate was a Shield starter keep it open.
            if (!loaded.emberplateStarterCarried) com.toasteralley.emberwatch.core.WorkshopUnlocks.carryEmberplateStarter(loaded)
            // Saves written while Strike Distance and Tribute were starters keep them open.
            if (!loaded.leanStartersCarried) com.toasteralley.emberwatch.core.WorkshopUnlocks.carryLeanStarters(loaded)
            return loaded
        }

        private fun readFields(j: JSONObject, unknownActive: MutableList<com.toasteralley.emberwatch.core.LegacyActiveResearch> = mutableListOf()): SaveData = SaveData().apply {
            version = j.optInt("version", 1)
            ember = SaveMigrations.emberFromJson(j).let { if (it.isNaN()) 0.0 else it }   // pre-v10 bounty/cores and pre-v5 coins
            diamonds = SaveMigrations.diamondsFromJson(j)
            bestWave = j.optInt("bestWave"); totalRuns = j.optInt("totalRuns")
            selectedStage = j.optInt("selectedStage", 1); legacyUnlockedStage = j.optInt("legacyUnlockedStage", 1)
            j.stageMap("stageBestWave", stageBestWave); j.stageMap("stageMilestonesClaimed", stageMilestonesClaimed)
            j.intMap("workshop", workshop); j.intMap("perks", perks)
            j.intMap("research", research)
            ResearchProject.migrateLegacyBlessingKeys(research)
            ResearchProject.migrateLegacyForgeKeys(research)
            ResearchProject.migrateLegacyHealKeys(research)
            SaveMigrations.migrateLegacyHealthHealKeys(workshop, masteries, workshopEmberUnlocks)
            mithril = SaveMigrations.mithrilFromJson(j)
            fun strings(key: String): List<String> = j.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            uwUnlockOrder += strings("uwUnlockOrder").map { com.toasteralley.emberwatch.core.AncientSaveKeys.canonicalName(it) }.filter { n -> com.toasteralley.emberwatch.core.Ancient.entries.any { it.name == n } }.distinct()
            j.intMap("uwStats", uwStats)
            uwPlus += strings("uwPlus"); awardedEvents += strings("awardedEvents"); processedStoneTokens += strings("processedStoneTokens")
            enhancement = j.optInt("enhancement")
            researchSlotsUnlocked = j.optInt("researchSlotsUnlocked", 4)
            j.optJSONArray("researchAutoSlots")?.let { a -> for (i in 0 until a.length()) researchAutoSlots += a.optInt(i, -1) }
            j.optJSONArray("activeResearch")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val raw = o.getString("p").let { if (it == "COIN_BONUS") "BOUNTY_BONUS" else it }
                    val p = runCatching { ResearchProject.fromSaveKey(raw) ?: ResearchProject.valueOf(raw) }.getOrNull()
                    if (p == null) {
                        // Keep pre-v8 GAME_SPEED_2X…15X timers for the v8 migration.
                        unknownActive += com.toasteralley.emberwatch.core.LegacyActiveResearch(raw, o.getInt("lvl"), o.getLong("start"), o.getLong("end"))
                        continue
                    }
                    activeResearch += ActiveResearch(p, o.getInt("lvl"), o.getLong("start"), o.getLong("end"), o.optInt("slot", -1))
                }
            }
            j.intMap("masteries", masteries)
            j.optJSONArray("activeMastery")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val m = runCatching { o.getString("m").let { raw -> Mastery.fromSaveKey(raw) ?: Mastery.valueOf(raw) } }.getOrNull() ?: continue
                    activeMastery += ActiveMastery(m, o.getInt("lvl"), o.getLong("start"), o.getLong("end"))
                }
            }
            debugResearchTabUnlocked = j.optBoolean("debugResearchTabUnlocked")
            boostUntilMs = j.optLong("boostUntilMs"); runsSinceInterstitial = j.optInt("runsSinceInterstitial")
            soundOn = j.optBoolean("soundOn", true)
            debugGodMode = j.optBoolean("debugGodMode"); debugBypassGates = j.optBoolean("debugBypassGates")
            debugStartWave = j.optInt("debugStartWave", 1)
            speedIndex = j.optInt("speedIndex", 0); runPanelCollapsed = j.optBoolean("runPanelCollapsed", false)
            lifetime = runCatching { LifetimeStats.fromJson(j.optJSONObject("lifetimeStats")) }.getOrElse { LifetimeStats() }
            liveStats = j.optBoolean("liveStats", true)
            autoRestart = j.optBoolean("autoRestart", true)
            backgroundPlay = j.optBoolean("backgroundPlay", true)
            j.optJSONObject("bulkTiers")?.let { o -> o.keys().forEach { k -> bulkTiers[k] = BulkTier.parse(o.optString(k)).name } }
            pendingLifetime = j.optString("pendingLifetime", "").takeIf { it.isNotEmpty() }
            j.optJSONArray("forgeHeirlooms")?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotEmpty() }?.let { forgeHeirlooms += it } }
            j.optJSONArray("workshopEmberUnlocks")?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotEmpty() }?.let { workshopEmberUnlocks += it } }
            workshopUnlocksSeeded = j.optBoolean("workshopUnlocksSeeded", false)
            emberplateStarterCarried = j.optBoolean("emberplateStarterCarried", false)
            leanStartersCarried = j.optBoolean("leanStartersCarried", false)
            emberTokens = j.optLong("emberTokens", 0L).coerceAtLeast(0L)
            // Saves written before the lean launch keep the Vault open.
            vaultLegacyOpen = j.optBoolean("vaultLegacyOpen", true)
            j.intMap("runeCopies", runeCopies)
            j.optJSONArray("runeEquipped")?.let { arr -> for (i in 0 until arr.length()) runeEquipped += arr.getString(i) }
            runeSlotsUnlocked = j.optInt("runeSlotsUnlocked", 4)
            // Rune Proficiency: saves written before the rename stored this list under "runeTempered".
            (j.optJSONArray("runeProficient") ?: j.optJSONArray("runeTempered"))?.let { arr -> for (i in 0 until arr.length()) runeProficient += arr.getString(i) }
            j.optJSONArray("runePresets")?.let { arr -> for (i in 0 until arr.length()) runePresets += arr.getString(i) }
            runeActivePreset = j.optInt("runeActivePreset", 0)
            (j.optJSONArray("blessingBans") ?: j.optJSONArray("crucibleBans"))?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotEmpty() }?.let { blessingBans += it } }
            blessingAutoPick = if (j.has("blessingAutoPick")) j.optBoolean("blessingAutoPick", true) else j.optBoolean("crucibleAutoPick", true)
            // Guilds: saves written before the rename stored this object under "warbandState".
            guildState = com.toasteralley.emberwatch.core.GuildState.fromJson(j.optJSONObject("guildState") ?: j.optJSONObject("warbandState"))
            festivalState = com.toasteralley.emberwatch.core.FestivalState.fromJson(j.optJSONObject("festivalState"))
            rerollShards = j.optLong("rerollShards", 0).coerceAtLeast(0)
            pausedRunSnapshot = j.optString("pausedRunSnapshot", "").takeIf { it.isNotEmpty() }
        }
    }
}
