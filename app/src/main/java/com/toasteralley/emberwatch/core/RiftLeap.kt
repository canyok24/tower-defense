package com.toasteralley.emberwatch.core

import kotlin.math.pow
import kotlin.math.round
import kotlin.random.Random

/**
 * Chrono Leap and Rift Odds research (1.3.12).
 *
 * A leap only triggers when both lines are at least rank 1 and the Rift Odds
 * roll succeeds after a wave is actually played and cleared (jumped waves do
 * not roll again). Chrono Leap is the *maximum* jump: L1 allows 1 wave, L100
 * allows 50. Each trigger rolls a size k in 1..max from a power-law
 * distribution P(k) ∝ k^{-α} with α = [ALPHA], so 1–3 wave leaps are the
 * norm and long leaps are rare. Every integer k in 1..max has a strictly
 * positive probability and is reachable by [rollSize].
 *
 * Destination is `min(completed + 1 + k, stage fullRewardWave)`. Boss waves
 * in the jumped range are skipped: no boss is spawned or killed, and no boss
 * bounty / boss gems are paid for them. Those waves still grant ordinary
 * (non-boss) wave Ember, cash, interest, recovery, the +1 Ember every 5
 * waves, and the Mithril stone on every 100th wave. If the landing wave
 * itself is a boss wave, the player arrives there and must fight that boss;
 * its clear rewards wait until it is actually cleared. A single leap never jumps over
 * the stage's [StageDefinitions.fullRewardWave] final milestone (wave 20,000), so that milestone is always
 * played. The run itself does not end there: after it, waves continue endlessly and leaps work normally
 * again (no further cap).
 *
 * α was tuned so that at max ranks (80% Rift Odds, cap 50) the expected
 * number of exact-50 leaps is about 10 per 10,000 played waves
 * (10,000 × 0.80 × P(k = 50) ≈ 10).
 */
object RiftLeap {
    const val MAX = 100
    const val GATE_WAVE = 20
    const val ALPHA = 1.49
    /** Maximum leap size at rank 100 (and the default distribution cap). */
    const val MAX_LEAP = 50
    const val FIRST_EMBER = 750_000.0
    const val LAST_EMBER = 6_000_000_000.0
    const val FIRST_MS = 3_600_000L
    /** 100 days in milliseconds. */
    const val LAST_MS = 100L * 24 * 60 * 60 * 1000
    private const val DURATION_RATIO = 2_400.0
    private const val EMBER_RATIO = 8_000.0

    /** CDF of P(k) for max = index, k = 1..max; empty at 0. */
    private val cdfByMax: Array<DoubleArray> = Array(MAX + 1) { m -> cdf(m) }

    private fun weight(k: Int): Double = k.toDouble().pow(-ALPHA)

    private fun zeta(max: Int): Double {
        var z = 0.0
        for (k in 1..max) z += weight(k)
        return z
    }

    private fun cdf(max: Int): DoubleArray {
        if (max <= 0) return DoubleArray(0)
        val z = zeta(max)
        val c = DoubleArray(max)
        var acc = 0.0
        for (i in 0 until max) {
            acc += weight(i + 1) / z
            c[i] = acc
        }
        c[max - 1] = 1.0
        return c
    }

    /** Maximum waves a rift can jump at this Chrono Leap rank. L0 = 0, L1 = 1, L50 = 25, L100 = 50. */
    fun maxWaves(level: Int): Int {
        val l = level.coerceIn(0, MAX)
        if (l <= 0) return 0
        return round(1.0 + 49.0 * (l - 1) / 99.0).toInt()
    }

    /** Chance a rift opens after a cleared wave. L0 = 0, L1 = 0.8%, L50 = 40%, L100 = 80%. */
    fun chance(level: Int): Double {
        val l = level.coerceIn(0, MAX)
        if (l <= 0) return 0.0
        return 0.008 * l
    }

    fun unlocked(save: SaveData): Boolean =
        save.level(ResearchProject.CHRONO_LEAP) >= 1 && save.level(ResearchProject.RIFT_ODDS) >= 1

    /** P(k) for a leap of exactly [k] waves when the cap is [max]. */
    fun probability(k: Int, max: Int = MAX_LEAP): Double {
        if (k < 1 || max < 1 || k > max) return 0.0
        return weight(k) / zeta(max)
    }

    fun probabilities(max: Int = MAX_LEAP): DoubleArray {
        if (max < 1) return DoubleArray(0)
        val z = zeta(max)
        return DoubleArray(max) { i -> weight(i + 1) / z }
    }

    /**
     * Expected number of exact-[max]-wave leaps in [playedWaves] actually played
     * (and cleared) waves, at the given Rift Odds rank and Chrono Leap max.
     */
    fun expectedExactMaxPerPlayed(playedWaves: Int, oddsLevel: Int = MAX, chronoLevel: Int = MAX): Double {
        val max = maxWaves(chronoLevel)
        if (max < 1 || playedWaves <= 0) return 0.0
        return playedWaves * chance(oddsLevel) * probability(max, max)
    }

    /** Draw k in 1..[max] from the power-law. Every k in that range has P(k) > 0 and is reachable. Returns 0 if [max] < 1. */
    fun rollSize(max: Int, rng: Random): Int {
        val m = max.coerceAtMost(MAX)
        if (m < 1) return 0
        if (m == 1) return 1
        val u = rng.nextDouble()
        val cdf = if (m in 1..MAX) cdfByMax[m] else cdf(m)
        val i = cdf.binarySearch(u).let { if (it >= 0) it else it.inv() }
        return (i + 1).coerceIn(1, m)
    }

    /** Base Ember cost of researching [level] → [level]+1 (0-based). */
    fun emberCost(level: Int): Double = when {
        level <= 0 -> FIRST_EMBER
        level >= MAX - 1 -> LAST_EMBER
        else -> FIRST_EMBER * EMBER_RATIO.pow(level / 99.0)
    }

    /** Base duration of researching [level] → [level]+1 (0-based). L1 = 1 hour, L100 = 100 days exactly. */
    fun durationMs(level: Int): Long = when {
        level <= 0 -> FIRST_MS
        level >= MAX - 1 -> LAST_MS
        else -> round(FIRST_MS * DURATION_RATIO.pow(level / 99.0)).toLong()
    }

    /**
     * Wave the run should start after completing [completed], given a rolled
     * leap of [leap] waves and a stage cap of [cap] (`fullRewardWave`). Returns
     * [completed]+1 when the leap cannot move the run (zero leap or the cap is the very next wave).
     * A leap that starts before [cap] lands at most on [cap]; once [cap] is completed leaps are uncapped.
     */
    fun destination(completed: Int, leap: Int, cap: Int): Int {
        val next = completed + 1
        if (leap < 1 || completed < 1 || cap < 1) return next
        // Past the final milestone there is no cap: waves are endless, so leaps work normally.
        if (completed >= cap) return completed + 1 + leap
        val land = (completed + 1 + leap).coerceAtMost(cap)
        if (land <= next) return next
        return land
    }

    fun jumpedCount(completed: Int, land: Int): Int = (land - completed - 1).coerceAtLeast(0)

    fun toast(n: Int): String = "RIFT LEAP +$n"

    fun rowDescription(project: ResearchProject, level: Int): String = when (project) {
        ResearchProject.CHRONO_LEAP -> {
            val n = maxWaves(level)
            val current = if (level <= 0) {
                "The maximum waves a rift can jump when it opens. Rank 1 allows 1 wave; rank 100 allows 50. Each rift rolls a size up to that maximum; short jumps are much more common than long ones."
            } else {
                "A rift can jump up to $n wave${if (n == 1) "" else "s"} (rank 100 allows 50). Each rift rolls a size from 1 to that maximum; short jumps are much more common than long ones."
            }
            current + unlockNote()
        }
        ResearchProject.RIFT_ODDS -> {
            val current = if (level <= 0) {
                "Chance, after a wave is cleared, that a Chrono Leap rift opens. Rank 100 reaches 80%."
            } else {
                "${percent(chance(level))} chance after a wave is cleared that a Chrono Leap rift opens (80% at rank 100)."
            }
            current + unlockNote()
        }
        else -> project.description
    }

    private fun unlockNote(): String =
        " A rift only opens when Chrono Leap and Rift Odds are both at least rank 1."

    internal fun percent(chance: Double): String {
        val p = chance * 100.0
        return if (kotlin.math.abs(p - p.toLong()) < 1e-9) "${p.toLong()}%" else "%.1f%%".format(p)
    }
}
