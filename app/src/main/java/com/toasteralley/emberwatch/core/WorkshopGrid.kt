package com.toasteralley.emberwatch.core

/**
 * Pure model behind the 1.3.43 Workshop tile grid (ASSAULT / SHIELD / LEDGER). Reuses the existing upgrade data,
 * Ember cost curves, value formulas and save keys; only what a tile shows is decided here.
 *
 * Levels are shown as "Lv 47" only, never with a max denominator. A line that still has a cap and has reached it
 * is [Tile.maxed]: the tile renders gold with "MAXED" and no cost.
 */
object WorkshopGrid {
    /** "Lv 47": the level number only, no "/ max". */
    fun levelLabel(level: Int): String = "Lv $level"

    const val MAXED_LABEL = "MAXED"

    /** The buy-amount button cycles through the saved tiers in order and wraps: x1, x10, x25, x50, x100, Max, x1... */
    fun nextTier(t: BulkTier): BulkTier = BulkTier.entries[(t.ordinal + 1) % BulkTier.entries.size]

    /** Button / popup text for a tier: "x1", "x10", ... "MAX". */
    fun tierLabel(t: BulkTier): String = if (t == BulkTier.MAX) "MAX" else t.label

    /** Uncapped lines (Strike, Hull Integrity, Fire Rate, Absolute Defense) never max out, so their tiles never turn gold. */
    fun isMaxed(u: Upgrade, save: SaveData): Boolean =
        !WorkshopLabs.isUncapped(u) && save.level(u) >= WorkshopLabs.effectiveMax(u, save)

    /** Ember cost text; never "inf" on a tile. */
    fun costText(cost: Double): String = if (cost.isFinite()) NumberFormat.compact(cost) else "—"

    class Tile(
        val upgrade: Upgrade,
        val level: Int,
        val levelText: String,
        /** Current output stat after Emberforge (the same compact text the old rows showed). */
        val value: String,
        /** Output after the quoted block is bought; null when maxed. */
        val nextValue: String?,
        val quote: BulkBuy.Quote,
        val maxed: Boolean,
        val affordable: Boolean,
    ) {
        val costText: String? get() = if (maxed) null else costText(quote.cost)
    }

    fun tile(u: Upgrade, save: SaveData, tier: BulkTier, bypass: Boolean = false): Tile {
        val lvl = if (WorkshopLabs.isUncapped(u)) save.level(u) else save.level(u).coerceAtMost(WorkshopLabs.effectiveMax(u, save))
        val enh = Enhancement.multiplier(save)
        val maxed = isMaxed(u, save)
        val q = if (maxed) BulkBuy.Quote.NONE else BulkBuy.workshopGridQuote(u, save, tier, bypass)
        return Tile(
            upgrade = u, level = lvl, levelText = levelLabel(lvl),
            value = u.formatEnhanced(lvl, enh, showBase = false),
            nextValue = if (maxed || !q.any) null else u.formatEnhanced(lvl + q.levels, enh, showBase = false),
            quote = q, maxed = maxed, affordable = !maxed && BulkBuy.affordable(q, save.ember),
        )
    }
}
