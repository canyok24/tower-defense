package com.toasteralley.emberwatch.core

/** One running research project. Times are wall-clock epoch millis (survive app close). */
/** [slot] is the 0-based Research Bay slot (0..4). */
data class ActiveResearch(val project: ResearchProject, val targetLevel: Int, val startMs: Long, val endMs: Long, val slot: Int = -1)

/**
 * The whole persistent game state except store entitlements (those live in
 * EntitlementStore and are never wiped). Serialized by data.SaveStore.
 * Maps are keyed by enum name so reordering enums never corrupts saves.
 */
class SaveData {
    var version: Int = CURRENT_VERSION
    /** Main stored currency (was Bounty; also absorbs pre-v10 Cores 1:1). */
    var ember: Double = 0.0
    /** Premium currency: Diamonds (legacy saves stored it under the "gems" key). Spent on Diamond Perks. */
    var diamonds: Long = 0
    var bestWave: Int = 0
    var totalRuns: Int = 0
    /** Stage chosen on the main menu (1..StageDefinitions.STAGE_COUNT = 5). */
    var selectedStage: Int = 1
    /** Best waves CLEARED per stage (key = stage number). */
    val stageBestWave: MutableMap<Int, Int> = mutableMapOf()
    /** Number of milestones already paid per stage (they are paid in order). */
    val stageMilestonesClaimed: MutableMap<Int, Int> = mutableMapOf()
    /** v1 -> v2 migration: stages 1..N stay unlocked for players who had unlocked old tiers. */
    var legacyUnlockedStage: Int = 1
    val workshop: MutableMap<String, Int> = mutableMapOf()
    val perks: MutableMap<String, Int> = mutableMapOf()
    /** Mithril (was Stones): premium + event currency for Ancients. */
    var mithril: Long = 0
    /** Ancient names in the order they were unlocked (slot order sets the unlock price). */
    val uwUnlockOrder: MutableList<String> = mutableListOf()
    /** Ancient stat levels keyed "ANCIENT.statIndex". */
    val uwStats: MutableMap<String, Int> = mutableMapOf()
    val uwPlus: MutableSet<String> = mutableSetOf()
    /** Once-only Stone event keys already paid (GameEvents). */
    val awardedEvents: MutableSet<String> = mutableSetOf()
    /** Consumable Stone purchase tokens already granted (idempotency). */
    val processedStoneTokens: MutableList<String> = mutableListOf()
    var enhancement: Int = 0
    val research: MutableMap<String, Int> = mutableMapOf()
    val activeResearch: MutableList<ActiveResearch> = mutableListOf()
    /** Research Bay slots unlocked (1..5). Slot 1 is free; 2–5 are bought with Diamonds. */
    var researchSlotsUnlocked: Int = 4
    /** Slots (0-based) with auto-research on. */
    val researchAutoSlots: MutableSet<Int> = mutableSetOf()
    /** Research tab (Mastery) levels and running timers. */
    val masteries: MutableMap<String, Int> = mutableMapOf()
    val activeMastery: MutableList<ActiveMastery> = mutableListOf()
    /** Pre-v9 rewarded-ad boost expiry; ignored after v9 (field kept so old JSON still loads). */
    var boostUntilMs: Long = 0
    var runsSinceInterstitial: Int = 0
    var soundOn: Boolean = true
    /** Index into [GameSpeeds.SPEEDS] of the last chosen run speed; clamped to a researched speed on load. */
    var speedIndex: Int = 0
    /** In-run upgrade bar starts expanded; remembered across runs. */
    var runPanelCollapsed: Boolean = false
    /** Lifetime statistics (additive JSON key "lifetimeStats"; older saves load as zeros). */
    var lifetime: LifetimeStats = LifetimeStats()
    /** Auto Restart on/off (only matters once the AUTO_RESTART research is level 1+). Default ON. Additive key "autoRestart". */
    var autoRestart: Boolean = true
    /** Ghost Garrison on/off (only matters once the GHOST_GARRISON research is level 1+). Default ON. Additive key "backgroundPlay". */
    var backgroundPlay: Boolean = true
    /** Bulk-buy tier per panel ([BulkPanel] name -> [BulkTier] name). Additive key "bulkTiers"; missing = x1. */
    val bulkTiers: MutableMap<String, String> = mutableMapOf()
    /**
     * Heirlooms: ids of permanently unlocked heirlooms (see [ForgeHeirlooms]). Additive key
     * "forgeHeirlooms"; older saves load with none and are re-evaluated from career milestones on load.
     */
    val forgeHeirlooms: MutableSet<String> = mutableSetOf()
    /**
     * Dec 26, 2026: save keys of Workshop upgrades unlocked with Ember ([WorkshopUnlocks]). Additive key
     * "workshopEmberUnlocks". A save written before Ember unlocks lacks "workshopUnlocksSeeded" and is carried
     * over on load: upgrades its old Stage milestone progress had opened stay open.
     */
    val workshopEmberUnlocks: MutableSet<String> = mutableSetOf()
    var workshopUnlocksSeeded: Boolean = true
    /**
     * Dec 26, 2026: Emberplate moved from Shield starter to Ember unlock. New saves start true. A save written before
     * the change lacks "emberplateStarterCarried" and is carried over on load: Emberplate stays open on it.
     */
    var emberplateStarterCarried: Boolean = true
    /**
     * Lean v1.0 launch (Dec 26, 2026): Strike Distance and Tribute stopped being starters and became Ember unlocks.
     * New saves start true. A save written before the change lacks "leanStartersCarried" and is carried over on load:
     * Strike Distance and Tribute stay open on it.
     */
    var leanStartersCarried: Boolean = true
    /**
     * Lean v1.0 launch (Dec 26, 2026): Ember Tokens dropped by mobs and saved (banked together with Ember). The Vault
     * opens once at least one is saved. Additive key "emberTokens".
     */
    var emberTokens: Long = 0
    /**
     * Lean v1.0 launch (Dec 26, 2026): saves written before the Vault needed Ember Tokens keep the Vault open.
     * New saves start false; a save lacking "vaultLegacyOpen" is carried over on load with the Vault open.
     */
    var vaultLegacyOpen: Boolean = false
    // ------------------------------------------------------------------ Runes (additive keys; older saves load empty)
    /** Copies drawn per Rune (rune id -> copies, 0..80). */
    val runeCopies: MutableMap<String, Int> = mutableMapOf()
    /** Equipped Rune ids, in slot order. */
    val runeEquipped: MutableList<String> = mutableListOf()
    /** Unlocked Rune loadout slots (4..16). */
    var runeSlotsUnlocked: Int = 4
    /** Rune ids with Rune Proficiency unlocked. Additive key "runeProficient"; older saves stored it as "runeTempered". */
    val runeProficient: MutableSet<String> = mutableSetOf()
    /** Saved loadout presets (comma-joined rune ids), up to 3. */
    val runePresets: MutableList<String> = mutableListOf()
    /** Preset (0..2) the Runes loadout currently shows; equips auto-save into it. */
    var runeActivePreset: Int = 0
    fun bulkTier(p: BulkPanel): BulkTier = BulkTier.parse(bulkTiers[p.name])
    fun setBulkTier(p: BulkPanel, t: BulkTier) { bulkTiers[p.name] = t.name }
    /** Settings → Live stats. ON (default): the run keeps going behind the Stats panel and while backgrounded. */
    var liveStats: Boolean = true
    /**
     * Snapshot written on onStop while a run is in progress: [lifetime] with the current run folded in.
     * If the process dies before the run ends, the next app start adopts it so the run is not lost.
     * Cleared when the run ends normally. Null when no run is in progress.
     */
    var pendingLifetime: String? = null
    /** Blessings: banned blessing names (enum names of [Blessing]). Additive key "blessingBans". */
    val blessingBans: MutableList<String> = mutableListOf()
    /**
     * Mid-run pause-to-hub: explicit JSON snapshot of the run paused with the in-run "Emberwatch" button,
     * or null when no run is paused. Additive key "pausedRunSnapshot".
     */
    var pausedRunSnapshot: String? = null
    /** Guilds progress. Additive key "guildState"; older saves stored it as "warbandState", and load with a fresh state when neither is present. */
    var guildState: GuildState = GuildState()
    /** Hearth Festivals progress, including owned Trophies. Additive key "festivalState". */
    var festivalState: FestivalState = FestivalState()
    /** Owned Trophies: stored inside [festivalState], so there is one copy in the save. */
    val trophyCollection: TrophyCollection get() = festivalState.trophies
    /** Reroll Shards balance (Festival Shop). Additive key "rerollShards". */
    var rerollShards: Long = 0
    /** Blessings: Auto-Pick toggle (only matters once Auto-Pick Blessings is researched). Additive key "blessingAutoPick". */
    var blessingAutoPick: Boolean = true

    // Management override (honoured only when BuildConfig.DEBUG — see DebugGate).
    var debugGodMode: Boolean = false
    var debugBypassGates: Boolean = false
    var debugStartWave: Int = 1
    var debugResearchTabUnlocked: Boolean = false

    fun level(u: Upgrade) = workshop[u.saveKey] ?: 0
    fun level(p: DiamondPerk) = perks[p.name] ?: 0
    fun level(r: ResearchProject) = research[r.saveKey] ?: 0
    fun level(m: Mastery) = masteries[m.saveKey] ?: 0

    companion object {
        /**
         * v1: 10 difficulty tiers. v2: 24 stages with per-stage best wave + milestone rewards.
         * v3: Workshop split into ASSAULT / SHIELD / LEDGER (old six stats renamed).
         */
        const val CURRENT_VERSION = 15  // v15: Pulse split into Pulse Rate / Pulse Damage / Pulse Distance. v14:  // v14: 24-milestone stage ladder (realigns stageMilestonesClaimed, credits the new Mithril ladder). v13: speed index shifted for 1.5x (1.3.63). v12: refund Mithril spent on retired Smart Missiles / Inner Land Mines. v11: deep Research Bay lines, Diamond slots (replaces Bay Expansion). v10: Bounty+Cores→Ember, premium currency stays Diamonds (legacy "gems" key still loads), Stones→Mithril (old JSON keys still load)
    }
}
