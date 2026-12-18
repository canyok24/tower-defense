package com.toasteralley.emberwatch.core

import kotlin.math.pow

/** A constant-rate segment: levels after the previous tier through [endLevel] use [ratePct] percent. */
data class WorkshopRateTier(val endLevel: Int, val ratePct: Double)

/**
 * Table-driven workshop growth. Retired from Hull Integrity in 1.3.20
 * (health is now 20× Damage through L9990, then last-ten jumps); kept as
 * a utility if another upgrade needs a tiered curve.
 *
 * - Levels 0..[earlyThrough] use [earlyAt] directly (not scaled).
 * - Then constant-rate [tiers], then a linear percent ramp through [rampTo], then
 *   last-N jumps of [lastStepPct], 2×[lastStepPct], … up to ([cap] − [rampTo]) × [lastStepPct].
 * - [scale] multiplies only the L([earlyThrough]+1)..[rampTo] rates and the post-cap
 *   continuation (the scaled end-of-ramp rate). The last-N jumps are never scaled,
 *   so retuning [scale] changes the mid-game climb without shrinking the finale.
 * - If [floorAt] is set, the live value is max(curve, floor) at every level.
 *
 * [value] is O(1): a lazily built array through [cap], then a single pow for Research Bay levels.
 */
class WorkshopGrowth(
    val earlyThrough: Int,
    private val earlyAt: (Int) -> Double,
    val tiers: List<WorkshopRateTier>,
    val rampTo: Int,
    val rampStartPct: Double,
    val rampEndPct: Double,
    val cap: Int,
    val lastStepPct: Double,
    val scale: Double,
    private val floorAt: ((Int) -> Double)? = null,
) {
    /** First level of the linear ramp (one after the last constant tier). */
    val rampFrom: Int get() = (tiers.lastOrNull()?.endLevel ?: earlyThrough) + 1

    /** Nominal (unscaled) percent gain when stepping to [l]. */
    fun nominalRatePct(l: Int): Double {
        if (l <= earlyThrough) return 0.0
        if (l > cap) return rampEndPct
        if (l > rampTo) return lastStepPct * (l - rampTo)
        if (l >= rampFrom) {
            // Matches 3% + 1% × (l − 8000) / 1990 for a 8001..9990, 3%→4% ramp.
            val startL = rampFrom - 1
            val t = (l - startL).toDouble() / (rampTo - startL).toDouble()
            return rampStartPct + (rampEndPct - rampStartPct) * t
        }
        for (tier in tiers) if (l <= tier.endLevel) return tier.ratePct
        return rampEndPct
    }

    /** Effective fractional gain used to step to [l], including [scale] where it applies. */
    fun gain(l: Int): Double {
        val frac = nominalRatePct(l) / 100.0
        val lastJump = l in (rampTo + 1)..cap
        return if (l > earlyThrough && !lastJump) frac * scale else frac
    }

    private val table: DoubleArray by lazy {
        val t = DoubleArray(cap + 1)
        for (l in 0..earlyThrough) t[l] = earlyAt(l)
        var acc = t[earlyThrough]
        for (l in (earlyThrough + 1)..cap) {
            acc *= 1.0 + gain(l)
            val floor = floorAt?.invoke(l)
            t[l] = if (floor != null) maxOf(acc, floor) else acc
        }
        t
    }

    fun value(l: Int): Double {
        val n = l.coerceAtLeast(0)
        if (n <= cap) return table[n]
        val pastCap = table[cap] * (1.0 + gain(cap + 1)).pow(n - cap)
        val floor = floorAt?.invoke(n)
        return if (floor != null) maxOf(pastCap, floor) else pastCap
    }
}
