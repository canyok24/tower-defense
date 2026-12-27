package com.toasteralley.emberwatch.core

/**
 * BELLOWS DRAW research line (1.3.50): the in-run bulk-buy multipliers are researched instead of being free.
 *
 * Level 0 (every new and every old save) leaves only **x1** usable in a run. Each level unlocks the next tier of the
 * in-run buy-amount chips:
 *
 * | Level | Unlocks   | Research time | Ember cost |
 * |-------|-----------|---------------|------------|
 * | 1     | x10       | 30 min        | 5,000      |
 * | 2     | x25       | 4 h           | 50,000     |
 * | 3     | x50       | 1 day         | 250,000    |
 * | 4     | x100, Max | 3 days        | 1,000,000  |
 *
 * Only the in-run (Cash) upgrade bar is gated. The out-of-run Workshop, The Forge and Ancients buy amounts are not.
 * A locked chip is drawn dimmed with a small lock glyph and ignores taps. If a tab's remembered buy amount (shared with
 * the Workshop through [SaveData.bulkTiers]) is a locked tier, the run uses x1 instead; the remembered value is not changed.
 * Finish Now with Diamonds works like every other line ([DiamondRush]).
 */
object BellowsDraw {
    const val MAX_LEVEL = 4
    /** Open from a fresh save, like Game Speed. */
    const val GATE_WAVE = 0
    val PROJECT: ResearchProject get() = ResearchProject.BELLOWS_DRAW

    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    /** Research time of level [k] -> [k] + 1 (0-based k), before Mind of the Flame. */
    private val TIMES_MS = longArrayOf(30 * MIN, 4 * HOUR, DAY, 3 * DAY)
    /** Ember cost of level [k] -> [k] + 1 (0-based k), before Research Discount. */
    private val EMBER = doubleArrayOf(5_000.0, 50_000.0, 250_000.0, 1_000_000.0)

    fun level(save: SaveData) = save.level(PROJECT).coerceIn(0, MAX_LEVEL)

    /** Bellows Draw level needed before [tier] can be used in a run. */
    fun requiredLevel(tier: BulkTier): Int = when (tier) {
        BulkTier.X1 -> 0
        BulkTier.X10 -> 1
        BulkTier.X25 -> 2
        BulkTier.X50 -> 3
        BulkTier.X100, BulkTier.MAX -> 4
    }

    fun isUnlocked(level: Int, tier: BulkTier): Boolean = level >= requiredLevel(tier)
    fun isUnlocked(save: SaveData, tier: BulkTier): Boolean = isUnlocked(level(save), tier)

    /** Tiers usable in a run at Bellows Draw [level], in chip order. */
    fun unlockedTiers(level: Int): List<BulkTier> = BulkTier.entries.filter { isUnlocked(level, it) }

    /** The buy amount the in-run bar really uses for [panel]: the remembered tier if researched, otherwise x1. */
    fun runTier(save: SaveData, panel: BulkPanel): BulkTier {
        val t = save.bulkTier(panel)
        return if (isUnlocked(save, t)) t else BulkTier.X1
    }

    /** In-run chip tap: remembers [tier] for [panel] only if it is researched. Returns true when it was selected. */
    fun selectRunTier(save: SaveData, panel: BulkPanel, tier: BulkTier): Boolean {
        if (!isUnlocked(save, tier)) return false
        save.setBulkTier(panel, tier)
        return true
    }

    fun emberCost(level: Int): Double = EMBER[level.coerceIn(0, MAX_LEVEL - 1)]
    fun durationMs(level: Int): Long = TIMES_MS[level.coerceIn(0, MAX_LEVEL - 1)]

    /** What level [level] has unlocked, for the Research Bay tile. */
    fun unlockedText(level: Int): String = when (level.coerceIn(0, MAX_LEVEL)) {
        0 -> "Runs: x1 only"
        1 -> "Runs: x1, x10"
        2 -> "Runs: x1 to x25"
        3 -> "Runs: x1 to x50"
        else -> "Runs: x1 to Max"
    }

    fun rowDescription(save: SaveData): String = unlockedText(level(save))
}
