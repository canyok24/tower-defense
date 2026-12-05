package com.toasteralley.emberwatch.core

/**
 * Developer "Reset All": wipe permanent shop / research progression back to
 * starting levels, keeping currencies, stage unlocks, history, settings, and
 * gem-bought research slots.
 */
object ProgressionReset {

    /**
     * Clears workshop (all ASSAULT / SHIELD / LEDGER rows), Ultimates (locks,
     * stats, Plus including upgrades), Enhancement, Research Bay lines, any
     * in-progress research, and Auto-research queues. Auto Restart, Chrono Leap,
     * Rift Odds, and Ghost Garrison toggles return to their defaults
     * (`autoRestart` and `backgroundPlay` default true). Game Speed is 0 so
     * [SaveData.speedIndex] is also reset to 0.
     *
     * In-progress research is cancelled without an Ember refund.
     *
     * Kept: Ember, Gems, Mithril, stage unlocks and best waves, stats/history,
     * settings such as [SaveData.bulkTiers], gem perks, Mastery, paid
     * [SaveData.researchSlotsUnlocked] (no refund), debug flags, and IAP tokens.
     */
    fun resetPermanentProgression(save: SaveData) {
        save.workshop.clear()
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
}
