package com.toasteralley.emberwatch.core

/**
 * Bulk-buy tiers shown as a segmented toggle at the top of every upgrade panel.
 * [count] is the most levels one tap may buy ([MAX] = as many as affordable).
 */
enum class BulkTier(val label: String, val count: Int) {
    X1("x1", 1), X10("x10", 10), X25("x25", 25), X50("x50", 50), X100("x100", 100), MAX("Max", Int.MAX_VALUE);

    companion object {
        fun parse(name: String?): BulkTier = entries.firstOrNull { it.name == name } ?: X1
    }
}

/** Panels that remember their own bulk tier ([SaveData.bulkTiers] keys). */
enum class BulkPanel { ASSAULT, SHIELD, LEDGER, ULTIMATES, ENHANCEMENTS, RESEARCH }

/**
 * Bulk-buy math. A quote walks the levels one at a time (a loop capped by the tier, the line's
 * cap and affordability), summing each level's own cost. That is exact for every curve in the
 * game (Workshop, Enhancement and Research are all geometric-with-knee, Ultimates are tables) and
 * cannot freeze: the loop never runs more than [MAX_STEPS] iterations, and at the game's caps
 * (<= ~1,000 levels per line) a Max quote is a few thousand double additions.
 * Costs and totals are Doubles that are checked finite before they are added, so nothing overflows.
 */
object BulkBuy {
    /** Hard bound on loop iterations for any single quote, whatever the cap or budget. */
    const val MAX_STEPS = 100_000

    data class Quote(val levels: Int, val cost: Double) {
        val any get() = levels > 0
        companion object { val NONE = Quote(0, 0.0) }
    }

    /**
     * How many levels starting at [from] can be bought with [budget]: at most [tier].count, never past
     * [cap], and stopping at the first level that no longer fits. [costAt] is the cost of level -> level + 1.
     */
    fun quote(from: Int, cap: Int, budget: Double, tier: BulkTier, costAt: (Int) -> Double): Quote {
        if (budget.isNaN() || budget <= 0.0) return Quote.NONE
        val room = cap.toLong() - from.toLong()
        if (room <= 0) return Quote.NONE
        val limit = minOf(tier.count.toLong(), room, MAX_STEPS.toLong()).toInt()
        var total = 0.0
        var n = 0
        while (n < limit) {
            val c = costAt(from + n)
            if (c.isNaN() || c.isInfinite() || c < 0.0) break
            val next = total + c
            if (next.isInfinite() || next > budget) break
            total = next; n++
        }
        return Quote(n, total)
    }

    /**
     * Closed-form variant for a pure geometric run (cost(L) = first x ratio^(L - from)): the number of levels
     * affordable is floor(log_r(1 + budget (r-1) / first)), then clamped to [limit]. Used to cross-check
     * the loop in tests and available for very large caps. Returns the level count only.
     */
    fun geometricLevels(first: Double, ratio: Double, budget: Double, limit: Int): Int {
        if (first <= 0.0 || budget < first || limit <= 0) return 0
        if (ratio <= 1.0 + 1e-12) return minOf(limit.toLong(), (budget / first).toLong()).toInt()
        val n = Math.floor(Math.log(1.0 + budget * (ratio - 1.0) / first) / Math.log(ratio))
        return n.coerceIn(0.0, limit.toDouble()).toInt()
    }

    // ---- Workshop (Ember) ----
    fun workshopQuote(u: Upgrade, save: SaveData, bypass: Boolean, tier: BulkTier): Quote {
        if (u.retired || !Workshop.stageOpen(u, save, bypass)) return Quote.NONE
        return quote(save.level(u), WorkshopLabs.effectiveMax(u, save), save.ember, tier) { u.emberCost(it) }
    }

    /** Buys up to [tier] levels of [u]; returns how many were bought. */
    fun buyWorkshop(u: Upgrade, save: SaveData, bypass: Boolean, tier: BulkTier): Int {
        val q = workshopQuote(u, save, bypass, tier)
        if (!q.any) return 0
        save.ember -= q.cost
        save.workshop[u.saveKey] = save.level(u) + q.levels
        save.lifetime.spendEmber(EmberSpend.WORKSHOP, q.cost, u)
        save.lifetime.workshopLevelsBought[u.tab.ordinal] += q.levels
        LiveProgress.upgradesBought(save, q.levels)
        return q.levels
    }

    /**
     * Workshop tile-grid quote (1.3.43): what the selected buy amount costs, shown on the tile whether or not it is
     * affordable. x1..x100 are the full block (cut only by the cap); Max is as many levels as the balance funds, or
     * the next single level when none is affordable. [NONE] when the line is at its cap.
     */
    fun gridQuote(from: Int, cap: Int, budget: Double, tier: BulkTier, costAt: (Int) -> Double): Quote {
        val room = cap.toLong() - from.toLong()
        if (room <= 0) return Quote.NONE
        if (tier == BulkTier.MAX) {
            val q = quote(from, cap, budget, tier, costAt)
            if (q.any) return q
            val c = costAt(from)
            return Quote(1, if (c.isNaN() || c < 0.0) Double.POSITIVE_INFINITY else c)
        }
        val n = minOf(tier.count.toLong(), room, MAX_STEPS.toLong()).toInt()
        var total = 0.0
        for (i in 0 until n) {
            val c = costAt(from + i)
            total += if (c.isNaN() || c < 0.0) Double.POSITIVE_INFINITY else c
        }
        return Quote(n, total)
    }

    /** True when [q] is a real block that [budget] can pay for in full. */
    fun affordable(q: Quote, budget: Double): Boolean = q.any && q.cost.isFinite() && q.cost <= budget

    /**
     * Stage-locked upgrades (1.3.64) quote nothing, so no tile, pop-up or hold can buy them. [bypass] is the debug
     * gate bypass (always false in release builds), the same flag the tile uses to decide whether it looks locked.
     */
    fun workshopGridQuote(u: Upgrade, save: SaveData, tier: BulkTier, bypass: Boolean = false): Quote {
        if (u.retired || !Workshop.stageOpen(u, save, bypass)) return Quote.NONE
        return gridQuote(save.level(u), WorkshopLabs.effectiveMax(u, save), save.ember, tier) { u.emberCost(it) }
    }

    /** Tile-grid buy: the whole shown block or nothing (Max = what the balance funds). Returns levels bought. */
    fun buyWorkshopGrid(u: Upgrade, save: SaveData, tier: BulkTier, bypass: Boolean = false): Int {
        val q = workshopGridQuote(u, save, tier, bypass)
        if (!affordable(q, save.ember)) return 0
        save.ember -= q.cost
        save.workshop[u.saveKey] = save.level(u) + q.levels
        save.lifetime.spendEmber(EmberSpend.WORKSHOP, q.cost, u)
        save.lifetime.workshopLevelsBought[u.tab.ordinal] += q.levels
        LiveProgress.upgradesBought(save, q.levels)
        return q.levels
    }

    // ---- Ultimate Weapon stats (Mithril) ----
    fun ultimateQuote(save: SaveData, u: Ultimate, stat: Int, tier: BulkTier): Quote {
        if (!Ultimates.isUnlocked(save, u)) return Quote.NONE
        val st = u.stat(stat)
        return quote(Ultimates.level(save, u, stat), st.maxLevel, save.mithril.toDouble(), tier) { st.cost(it).toDouble() }
    }

    fun buyUltimate(save: SaveData, u: Ultimate, stat: Int, tier: BulkTier): Int {
        val q = ultimateQuote(save, u, stat, tier)
        if (!q.any) return 0
        val from = Ultimates.level(save, u, stat)
        val price = q.cost.toLong()
        save.mithril -= price
        save.uwStats["${u.name}.$stat"] = from + q.levels
        save.lifetime.uwStatUpgrades += q.levels
        LiveProgress.upgradesBought(save, q.levels)
        save.lifetime.spendMithril(u, price)
        save.lifetime.recordUwLevel(u.name, stat, from + q.levels)
        return q.levels
    }

    // ---- Enhancement (Ember) ----
    fun enhancementQuote(save: SaveData, tier: BulkTier): Quote =
        quote(save.enhancement, Enhancement.ENHANCEMENT_CAP, save.ember, tier) { Enhancement.cost(it) }

    fun buyEnhancement(save: SaveData, tier: BulkTier): Int {
        val q = enhancementQuote(save, tier)
        if (!q.any) return 0
        save.ember -= q.cost
        save.enhancement += q.levels
        save.lifetime.spendEmber(EmberSpend.ENHANCEMENT, q.cost)
        save.lifetime.enhancementLevelsBought += q.levels
        LiveProgress.upgradesBought(save, q.levels)
        return q.levels
    }
}
