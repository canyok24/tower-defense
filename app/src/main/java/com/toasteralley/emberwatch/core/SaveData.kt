package com.toasteralley.emberwatch.core

/** One running research project. Times are wall-clock epoch millis (survive app close). */
data class ActiveResearch(val project: ResearchProject, val targetLevel: Int, val startMs: Long, val endMs: Long)

/**
 * The whole persistent game state except store entitlements (those live in
 * EntitlementStore and are never wiped). Serialized by data.SaveStore.
 * Maps are keyed by enum name so reordering enums never corrupts saves.
 */
class SaveData {
    var version: Int = CURRENT_VERSION
    /** Main stored currency (was Bounty; also absorbs pre-v10 Cores 1:1). */
    var ember: Double = 0.0
    /** Was Diamonds. Spent on Gem Perks. */
    var gems: Long = 0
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
    /** Mithril (was Stones): premium + event currency for Ultimate Weapons. */
    var mithril: Long = 0
    /** UW names in the order they were unlocked (slot order sets the unlock price). */
    val uwUnlockOrder: MutableList<String> = mutableListOf()
    /** UW stat levels keyed "ULTIMATE.statIndex". */
    val uwStats: MutableMap<String, Int> = mutableMapOf()
    val uwPlus: MutableSet<String> = mutableSetOf()
    /** Once-only Stone event keys already paid (GameEvents). */
    val awardedEvents: MutableSet<String> = mutableSetOf()
    /** Consumable Stone purchase tokens already granted (idempotency). */
    val processedStoneTokens: MutableList<String> = mutableListOf()
    var enhancement: Int = 0
    val research: MutableMap<String, Int> = mutableMapOf()
    val activeResearch: MutableList<ActiveResearch> = mutableListOf()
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

    // Management override (honoured only when BuildConfig.DEBUG — see DebugGate).
    var debugGodMode: Boolean = false
    var debugBypassGates: Boolean = false
    var debugStartWave: Int = 1
    var debugResearchTabUnlocked: Boolean = false

    fun level(u: Upgrade) = workshop[u.name] ?: 0
    fun level(p: DiamondPerk) = perks[p.name] ?: 0
    fun level(r: ResearchProject) = research[r.name] ?: 0
    fun level(m: Mastery) = masteries[m.name] ?: 0

    companion object {
        /**
         * v1: 10 difficulty tiers. v2: 24 stages with per-stage best wave + milestone rewards.
         * v3: Workshop split into ASSAULT / SHIELD / LEDGER (old six stats renamed).
         */
        const val CURRENT_VERSION = 10  // v10: Bounty+Cores→Ember, Diamonds→Gems, Stones→Mithril (old JSON keys still load)
    }
}
