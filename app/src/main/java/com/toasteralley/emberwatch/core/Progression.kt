package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

// =====================================================================  Enhancement
/**
 * Enhancement window (The Forge): one global multiplier applied on top of every other
 * window's output (damage, health, regen, plating, perks, ultimates, cash and Ember income).
 * Dec 20, 2026: The Forge multiplies output stats only; percentage and chance stats are never multiplied.
 *
 * Formula (L = level):
 *   base(L) = 1 + 0.1*L                    for L <= 10   (1.1, 1.2 ... 2.0 at L10)
 *   base(L) = 2 * (L/10)^P                 for L >  10   (continuous at L10)
 *   milestone(L) = 1.05 ^ floor(L/50)      (+5% compounding bonus every 50 levels)
 *   multiplier(L) = base(L) * milestone(L)
 * P is solved so multiplier(1000) == 100 exactly:
 *   2 * 100^P * 1.05^20 = 100  =>  P = ln(50 / 1.05^20) / ln(100) ~= 0.6376
 * Sample values: L10 = 2.00, L20 = 3.11, L50 = 5.86, L100 = 9.57, L500 = 39.5, L1000 = 100.
 */
object Enhancement {
    /**
     * Current max level. Staged releases raise this constant only:
     * 1000 (now) -> 2000 -> 3000 -> ... toward 100,000 via periodic updates.
     * The formula is defined for any level, so raising
     * the cap needs no migration.
     */
    const val ENHANCEMENT_CAP = 1000
    const val MILESTONE_EVERY = 50
    const val MILESTONE_FACTOR = 1.05
    val EXPONENT: Double = ln(50.0 / MILESTONE_FACTOR.pow(20)) / ln(100.0)

    fun base(level: Int): Double =
        if (level <= 10) 1.0 + 0.1 * level else 2.0 * (level / 10.0).pow(EXPONENT)

    fun milestoneBonus(level: Int): Double = MILESTONE_FACTOR.pow(level / MILESTONE_EVERY)

    fun multiplier(level: Int): Double = base(level) * milestoneBonus(level)

    /** Live The Forge factor, including Research Bay lines that boost it. */
    fun multiplier(save: SaveData): Double = multiplier(save.enhancement) * ForgeLabs.multiplierBonus(save)

    /** Fully researched The Forge factor: cap level times every research line of The Forge at max. */
    fun maxMultiplier(): Double = multiplier(ENHANCEMENT_CAP) * ForgeLabs.maxMultiplierBonus()

    /**
     * Ember to buy level [level] + 1. Endgame gating: steep, strictly increasing, and finite.
     * The multiplier curve above is unchanged; only the Ember price is rebalanced (Dec 26, 2026)
     * so The Forge never outpaces the locked progression pace.
     *   L <  10:        5e9 x 5.75^L                                   (entry L0 -> L1 = 5.00B)
     *   10 <= L < 70:   cost(9) x 1.285^(L - 9)
     *   L >= 70:        cost(70) x 1.016^(L - 70)                      (L999 ~ 3.83e29)
     * Cumulative Ember: to L10 ~ 41.6aa (quadrillion), to L70 ~ 530ac (sextillion),
     * to L1,000 ~ 2.43af (nonillion). Past the cap the 1.016 growth continues and stays a finite Double.
     */
    fun cost(level: Int): Double {
        val l = level.coerceAtLeast(0)
        val atEarlyKnee = ENTRY_COST * EARLY_RATIO.pow(EARLY_KNEE - 1)   // cost(9)
        return when {
            l < EARLY_KNEE -> ENTRY_COST * EARLY_RATIO.pow(l)
            l < LATE_KNEE -> atEarlyKnee * MID_RATIO.pow(l - (EARLY_KNEE - 1))
            else -> atEarlyKnee * MID_RATIO.pow(LATE_KNEE - (EARLY_KNEE - 1)) * LATE_RATIO.pow(l - LATE_KNEE)
        }
    }
    const val ENTRY_COST = 5_000_000_000.0
    const val EARLY_RATIO = 5.75
    const val MID_RATIO = 1.285
    const val LATE_RATIO = 1.016
    const val EARLY_KNEE = 10
    const val LATE_KNEE = 70

    /** Total Ember spent to raise The Forge from level 0 to [level]. */
    fun cumulativeCost(level: Int): Double = (0 until level.coerceAtLeast(0)).sumOf { cost(it) }
}

// =====================================================================  Gem perks
enum class DiamondPerk(val label: String, val description: String, val maxLevel: Int) {
    MULT_DAMAGE("Strike Multiplier", "x1.08 Strike damage per level (compounding)", 60),
    MULT_HEALTH("Hull Integrity Multiplier", "x1.08 hull integrity (max health) per level (compounding)", 60),
    MULT_CRIT_RATE("Crit Rate Multiplier", "+4% of crit chance per level", 25),
    CRIT_FACTOR("Critical Factor", "+0.15 crit factor per level", 50),
    ADV_CRIT_RATE("Advanced Crit Rate", "+0.5% flat crit chance per level", 40),
    ADV_CRIT_FACTOR("Advanced Crit Factor", "x1.026 crit factor per level (compounding)", 40),
    SUPER_CRITS("Super Crits", "Crit-on-crit: +1% chance & +0.035 super factor per level", 50);

    /** Gems to buy level [level] + 1. */
    fun cost(level: Int): Long = (5 + 3 * level + 0.15 * level * level).toLong()
}

// =====================================================================  Ultimate weapons
/* Ultimate Weapons moved to core/Ultimates.kt (Mithril). The four Diamond UWs were removed in 1.3.0;
 * SaveMigrations v6 refunds the Gems (formerly Diamonds) spent on them. */

// =====================================================================  Gates
object Gates {
    const val CRIT_WAVE = 5
    const val PERKS_WAVE = 15
    const val ULTIMATES_WAVE = 20
    const val ENHANCEMENT_WAVE = 30
    fun open(requiredWave: Int, save: SaveData, bypass: Boolean) = bypass || save.bestWave >= requiredWave
}

// =====================================================================  Ember multipliers
object EmberMultipliers {
    /** Product multipliers from owned packs, stacked multiplicatively. */
    fun packs(owned: Set<String>): Double =
        Products.ALL.filter { it.id in owned }.fold(1.0) { acc, p -> acc * p.emberMultiplier }

    /**
     * Everything that multiplies Ember income except Ember Gain (applied by the engine):
     * packs x Ember Ledger research x Ember Siphon x enhancement x selected-stage multiplier x stage milestone bonuses.
     * (The rewarded-ad 1.5x boost was removed in 1.3.5; v9 migration drops boostUntilMs.)
     */
    fun total(save: SaveData, owned: Set<String>, nowMs: Long): Double =
        packs(owned) *
            ResearchProject.BOUNTY_BONUS.effect(save.level(ResearchProject.BOUNTY_BONUS)) *
            ResearchProject.CORE_YIELD.effect(save.level(ResearchProject.CORE_YIELD)) *
            Enhancement.multiplier(save) *
            StageDefinitions.get(save.selectedStage).bountyMult *
            Stages.bountyBonus(save)
}

// =====================================================================  Number format
object NumberFormat {
    private val named = listOf("", "K", "M", "B", "T")

    /** Suffix for 1000^[group]: "", K, M, B, T, then aa, ab, ... az, ba, ... zz (1000^5 .. 1000^680). */
    fun suffix(group: Int): String {
        if (group < named.size) return named[group]
        val i = group - named.size
        if (i >= 26 * 26) return "e${group * 3}"
        return "${'a' + i / 26}${'a' + i % 26}"
    }

    /** 999 -> "999", 1.2e6 -> "1.20M", 3.4e15 -> "3.40aa". Handles any finite Double. */
    fun compact(v: Double): String {
        if (v.isNaN()) return "0"
        if (v.isInfinite()) return if (v > 0) "inf" else "-inf"
        if (v < 0) return "-" + compact(-v)
        if (v < 999.5) return if (v < 10 && v != floor(v)) "%.1f".format(v) else "%.0f".format(v)
        var group = floor(log10(v) / 3).toInt()
        var x = v / 10.0.pow(group * 3)
        if (x >= 999.5) { x /= 1000; group++ }   // "%.0f" would otherwise print "1000"
        return (if (x >= 100) "%.0f" else if (x >= 10) "%.1f" else "%.2f").format(x) + suffix(group)
    }
    fun duration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val d = s / 86_400; val h = s / 3600; val hr = (s % 86_400) / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return when {
            d > 0 -> if (hr > 0) "${d}d ${hr}h" else "${d}d"
            h > 0 -> "${h}h ${m}m"; m > 0 -> "${m}m ${sec}s"; else -> "${sec}s"
        }
    }
}
