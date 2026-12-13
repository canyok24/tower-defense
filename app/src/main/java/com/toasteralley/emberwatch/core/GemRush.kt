package com.toasteralley.emberwatch.core

import kotlin.math.ceil
import kotlin.math.pow

/**
 * "Finish Now": the Gem price to complete a running Research Bay timer immediately. Gems are the pay-to-win currency
 * (earned slowly in runs, or bought in the Store as [GemPacks]).
 *
 * Price = ceil(18,000 x (hours / 2,880) ^ 0.83) Gems, at least 1, and 0 once nothing is left (1.3.41: the 120-day
 * Wave Tempo L150 capstone is anchored at exactly 18,000 Gems, since Gems can be picked up for free in-run). A pure, strictly increasing function of the
 * REMAINING time, so the price falls smoothly as a timer ticks down. It is a power law: every doubling of the remaining
 * time costs about 1.78x more Gems (never more than double), so short timers are cheap and a 120-day timer costs 18,000 Gems.
 */
object GemRush {
    /** Anchor: 120 days (2,880 hours) of remaining time costs exactly this many Gems. */
    const val ANCHOR_GEMS = 18_000.0
    const val ANCHOR_HOURS = 2_880.0
    /** Sub-linear exponent: cost grows slower than the time, so long timers are not punishing. */
    const val EXPONENT = 0.83
    private const val HOUR_MS = 3_600_000.0

    /** Gems to finish a timer with [remainingMs] left; 0 when nothing remains. */
    fun cost(remainingMs: Long): Long {
        if (remainingMs <= 0) return 0
        val hours = remainingMs / HOUR_MS
        val c = ceil(ANCHOR_GEMS * (hours / ANCHOR_HOURS).pow(EXPONENT))
        return if (c >= Long.MAX_VALUE.toDouble()) Long.MAX_VALUE else c.toLong().coerceAtLeast(1)
    }

    fun costSeconds(remainingSeconds: Long): Long = cost(if (remainingSeconds > Long.MAX_VALUE / 1000) Long.MAX_VALUE else remainingSeconds * 1000)
}

/** A Gem Store pack. Consumable: buy as often as you like. */
data class GemPack(val id: String, val title: String, val gems: Long, val usd: Int, val featured: Boolean = false) {
    /** Fallback price text until Play reports the localized one. */
    val listPrice: String get() = "$" + usd + ".00"
}

/** Consumable Gem packs (Play Billing, consumed via consumeAsync after granting). */
object GemPacks {
    val SPARK = GemPack("gems_300", "Spark of Gems", 300, 5)
    val POUCH = GemPack("gems_750", "Pouch of Gems", 750, 15)
    val SATCHEL = GemPack("gems_2100", "Satchel of Gems", 2_100, 30)
    val CHEST = GemPack("gems_4000", "Chest of Gems", 4_000, 50)
    /** The default / best-value pack. */
    val VAULT = GemPack("gems_7500", "Vault of Gems", 7_500, 100, featured = true)
    val ALL = listOf(SPARK, POUCH, SATCHEL, CHEST, VAULT)
    val IDS = ALL.map { it.id }
    val DEFAULT = ALL.first { it.featured }
    fun byId(id: String) = ALL.firstOrNull { it.id == id }

    /**
     * Credits the Gems for one purchase token exactly once (idempotent, shares the processed-token list with the Mithril
     * packs so the save format is unchanged). Returns the Gems granted; 0 when the token was already processed.
     */
    fun grant(save: SaveData, purchaseToken: String, productIds: List<String>): Long {
        if (purchaseToken.isEmpty() || purchaseToken in save.processedStoneTokens) return 0
        val amount = productIds.sumOf { byId(it)?.gems ?: 0L }
        if (amount <= 0) return 0
        save.processedStoneTokens += purchaseToken
        while (save.processedStoneTokens.size > StonePacks.MAX_TOKENS) save.processedStoneTokens.removeAt(0)
        save.gems += amount
        save.lifetime.storePurchases++; save.lifetime.gemsBought += amount
        return amount
    }
}
