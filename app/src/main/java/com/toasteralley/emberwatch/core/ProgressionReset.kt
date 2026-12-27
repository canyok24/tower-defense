package com.toasteralley.emberwatch.core

/**
 * Developer "Reset All".
 *
 * [resetPermanentProgression] is the older partial reset (shop / research only; currencies, stages, history,
 * perks, Mastery and research slots kept). It stays for callers and tests that rely on it.
 *
 * [resetAll] (1.3.58) is the debug menu's Reset All: a true full wipe back to a brand-new [SaveData].
 */
object ProgressionReset {

    /**
     * Clears workshop (all ASSAULT / SHIELD / LEDGER rows), Ancients (locks,
     * stats, Plus including upgrades), Enhancement, Research Bay lines, any
     * in-progress research, and Auto-research queues. Auto Restart, Chrono Leap,
     * Rift Odds, and Ghost Garrison toggles return to their defaults
     * (`autoRestart` and `backgroundPlay` default true). Game Speed is 0 so
     * [SaveData.speedIndex] is also reset to 0.
     *
     * In-progress research is cancelled without an Ember refund.
     *
     * Kept: Ember, Diamonds, Mithril, stage unlocks and best waves, stats/history,
     * settings such as [SaveData.bulkTiers], diamond perks, Mastery, paid
     * [SaveData.researchSlotsUnlocked] (no refund), debug flags, and IAP tokens.
     */
    fun resetPermanentProgression(save: SaveData) {
        save.workshop.clear(); save.workshopEmberUnlocks.clear()
        save.uwUnlockOrder.clear()
        save.uwStats.clear()
        save.uwPlus.clear()
        save.enhancement = 0
        save.research.clear()
        save.activeResearch.clear()
        save.researchAutoSlots.clear()
        save.autoRestart = true
        save.backgroundPlay = true
        save.speedIndex = 0
    }

    /**
     * Full wipe: every field of [save] is set to the value of a brand-new [SaveData].
     * The same [SaveData] instance is kept, so every live reference (activities, a running engine) sees the wipe.
     *
     * Cleared: currencies (Ember, Diamonds, Mithril), workshop, Ancients (+ Mithril event awards and processed
     * purchase tokens), The Forge, Research Bay levels / active research / auto-research / paid slots,
     * Mastery, Diamond Perks, stages (selected, legacy unlock, best waves, claimed milestones), best wave,
     * total runs, lifetime stats (+ pending snapshot), bulk-buy tiers, speed, sound / panel / live-stats
     * settings, toggles (defaults), interstitial counter, legacy boost expiry, and every debug flag.
     *
     * Store entitlements live outside [SaveData]; the debug menu clears them through BillingManager.
     */
    fun resetAll(save: SaveData) {
        val fresh = SaveData()
        save.version = fresh.version
        save.ember = fresh.ember
        save.diamonds = fresh.diamonds
        save.mithril = fresh.mithril
        save.bestWave = fresh.bestWave
        save.totalRuns = fresh.totalRuns
        save.selectedStage = fresh.selectedStage
        save.legacyUnlockedStage = fresh.legacyUnlockedStage
        save.stageBestWave.clear()
        save.stageMilestonesClaimed.clear()
        save.workshop.clear(); save.workshopEmberUnlocks.clear()
        save.perks.clear()
        save.uwUnlockOrder.clear()
        save.uwStats.clear()
        save.uwPlus.clear()
        save.awardedEvents.clear()
        save.processedStoneTokens.clear()
        save.enhancement = fresh.enhancement
        save.research.clear()
        save.activeResearch.clear()
        save.researchSlotsUnlocked = fresh.researchSlotsUnlocked
        save.researchAutoSlots.clear()
        save.masteries.clear()
        save.activeMastery.clear()
        save.boostUntilMs = fresh.boostUntilMs
        save.runsSinceInterstitial = fresh.runsSinceInterstitial
        save.soundOn = fresh.soundOn
        save.speedIndex = fresh.speedIndex
        save.runPanelCollapsed = fresh.runPanelCollapsed
        // Start Date is when the player first started the game; a wipe keeps it.
        val started = save.lifetime.gameStartedAtMs
        save.lifetime = LifetimeStats().also { it.markPlayed(); if (started > 0L) it.gameStartedAtMs = started }
        save.autoRestart = fresh.autoRestart
        save.backgroundPlay = fresh.backgroundPlay
        save.bulkTiers.clear()
        save.runeCopies.clear()
        save.runeEquipped.clear()
        save.runeSlotsUnlocked = fresh.runeSlotsUnlocked
        save.runeProficient.clear()
        save.runePresets.clear()
        save.runeActivePreset = 0
        save.liveStats = fresh.liveStats
        save.pendingLifetime = fresh.pendingLifetime
        save.debugGodMode = fresh.debugGodMode
        save.debugBypassGates = fresh.debugBypassGates
        save.debugStartWave = fresh.debugStartWave
        save.debugResearchTabUnlocked = fresh.debugResearchTabUnlocked
        save.forgeHeirlooms.clear()
        save.guildState = GuildState()
        save.festivalState = FestivalState()
        save.rerollShards = 0
        save.blessingBans.clear()
        save.blessingAutoPick = fresh.blessingAutoPick
        save.pausedRunSnapshot = fresh.pausedRunSnapshot
        PausedRunManager.clear(save)
    }

    /**
     * Re-reads a live run's cached stats / ember multiplier from the (possibly reset) save, so a run that is
     * still alive never keeps a stale multiplier such as x582.
     */
    fun refreshLiveRuns(emberMultiplier: Double) {
        val parked = RunRegistry.host?.engine
        parked?.let { synchronized(it) { it.refreshFromSave(emberMultiplier) } }
        RunRegistry.liveEngine?.takeIf { it !== parked }?.let { synchronized(it) { it.refreshFromSave(emberMultiplier) } }
    }
}
