package com.toasteralley.emberwatch.core

import kotlin.math.pow
import kotlin.math.round
import kotlin.random.Random

/**
 * Chrono Leap and Rift Odds research (1.3.12; tier rework Dec 22, 2026).
 *
 * A leap only triggers when both lines are at least rank 1, after a wave is actually played and
 * cleared (jumped waves do not roll again). One roll decides the outcome, and the outcomes are exclusive.
 *
 * Rift Odds is the total chance a rift opens: [CHANCE_PER_LEVEL] per rank, 23/30 (about 76.7%) at rank 100
 * (odds update Dec 22, 2026; was 0.25% per rank, 25% at rank 100).
 * When a rift opens at full Chrono Leap the tiers split 15 : 5 : 3, so at max Rift Odds:
 * common 1 in 2 = 50% (skips 15–25 waves), rare 1 in 6 (about 16.7%, 45–65), lucky 1 in 10 = 10% (125–150),
 * no leap about 23.3%.
 * Sizes inside a tier are equally likely. Sizes 1–14, 26–44 and 66–124 are never rolled.
 * Skip sizes updated Dec 22, 2026 (were 5–15, 35–45, 50–150).
 *
 * Chrono Leap is the *maximum* jump: its maximum runs through the valid sizes only, L1 = 15 to
 * L100 = 150. There are 58 valid sizes for 99 rank steps, so it never falls but some neighbouring
 * ranks share a maximum (it cannot rise strictly every rank). Rare first possible at L20, lucky at L56.
 * Rolls never exceed the current maximum. A tier the
 * maximum has not reached yet gives its share to common; a partly reached tier rolls evenly
 * across its reached sizes.
 *
 * Destination is min(completed + 1 + k, stage fullRewardWave). Boss waves
 * in the jumped range are skipped: no boss is spawned or killed, and no boss
 * bounty / boss diamonds are paid for them. Those waves still grant ordinary
 * (non-boss) wave Ember, cash, interest, recovery, the +1 Ember every 5
 * waves, the Mithril stone on every 100th wave, and the ordinary non-boss
 * mob-kill Ember and Cash of the mobs that wave would have spawned ([ordinaryMobKillUnits]). If the landing wave
 * itself is a boss wave, the player arrives there and must fight that boss;
 * its clear rewards wait until it is actually cleared. A single leap never jumps over
 * the stage's [StageDefinitions.fullRewardWave] final milestone (wave 20,000), so that milestone is always
 * played. The run itself does not end there: after it, waves continue endlessly and leaps work normally
 * again (no further cap).
 */
object RiftLeap {
    const val MAX = 100
    const val GATE_WAVE = 20
    /** Maximum leap size at rank 100. */
    const val MAX_LEAP = 150
    /** Total rift chance per Rift Odds rank (23/30, about 76.7%, at rank 100). */
    const val CHANCE_PER_LEVEL = 23.0 / 3000.0

    const val COMMON_MIN = 15
    const val COMMON_MAX = 25
    const val RARE_MIN = 45
    const val RARE_MAX = 65
    const val LUCKY_MIN = 125
    const val LUCKY_MAX = 150

    /** Tier split of an opened rift at full Chrono Leap: common : rare : lucky = 15 : 5 : 3. */
    const val COMMON_SHARE = 15.0 / 23.0
    const val RARE_SHARE = 5.0 / 23.0
    const val LUCKY_SHARE = 3.0 / 23.0

    const val FIRST_EMBER = 750_000.0
    const val LAST_EMBER = 6_000_000_000.0
    const val FIRST_MS = 3_600_000L
    /** 100 days in milliseconds. */
    const val LAST_MS = 100L * 24 * 60 * 60 * 1000
    private const val DURATION_RATIO = 2_400.0
    private const val EMBER_RATIO = 8_000.0

    enum class Tier { COMMON, RARE, LUCKY }

    /** Every size a rift can roll, ascending: 15–25, 45–65, 125–150. */
    val VALID_SIZES: IntArray = ((COMMON_MIN..COMMON_MAX) + (RARE_MIN..RARE_MAX) + (LUCKY_MIN..LUCKY_MAX)).toIntArray()

    fun tierOf(k: Int): Tier = when {
        k >= LUCKY_MIN -> Tier.LUCKY
        k >= RARE_MIN -> Tier.RARE
        else -> Tier.COMMON
    }

    fun isValidSize(k: Int): Boolean = VALID_SIZES.contains(k)

    /** Maximum waves a rift can jump at this Chrono Leap rank. L0 = 0, L1 = 15, L100 = 150; valid sizes only, never falling. */
    fun maxWaves(level: Int): Int {
        val l = level.coerceIn(0, MAX)
        if (l <= 0) return 0
        val idx = round((VALID_SIZES.size - 1) * (l - 1) / 99.0).toInt()
        return VALID_SIZES[idx.coerceIn(0, VALID_SIZES.size - 1)]
    }

    /** Chance a rift opens after a cleared wave. L0 = 0, L1 about 0.77%, L50 about 38.3%, L100 = 23/30 (about 76.7%). */
    fun chance(level: Int): Double {
        val l = level.coerceIn(0, MAX)
        if (l <= 0) return 0.0
        return CHANCE_PER_LEVEL * l
    }

    fun unlocked(save: SaveData): Boolean =
        save.level(ResearchProject.CHRONO_LEAP) >= 1 && save.level(ResearchProject.RIFT_ODDS) >= 1

    /** Tier shares of an opened rift (sum 1) when the cap is [max]; unreached tiers give their share to common. */
    fun tierShares(max: Int): Map<Tier, Double> {
        if (max < COMMON_MIN) return mapOf(Tier.COMMON to 0.0, Tier.RARE to 0.0, Tier.LUCKY to 0.0)
        val rare = if (max >= RARE_MIN) RARE_SHARE else 0.0
        val lucky = if (max >= LUCKY_MIN) LUCKY_SHARE else 0.0
        return mapOf(Tier.COMMON to 1.0 - rare - lucky, Tier.RARE to rare, Tier.LUCKY to lucky)
    }

    private fun tierSizes(t: Tier, max: Int): IntRange = when (t) {
        Tier.COMMON -> COMMON_MIN..minOf(COMMON_MAX, max)
        Tier.RARE -> RARE_MIN..minOf(RARE_MAX, max)
        Tier.LUCKY -> LUCKY_MIN..minOf(LUCKY_MAX, max)
    }

    /** P(k) for a leap of exactly [k] waves when the cap is [max], given that a rift opened. */
    fun probability(k: Int, max: Int = MAX_LEAP): Double {
        if (max < COMMON_MIN || k > max || !isValidSize(k)) return 0.0
        val t = tierOf(k)
        val share = tierShares(max)[t] ?: 0.0
        if (share <= 0.0) return 0.0
        val sizes = tierSizes(t, max)
        if (k !in sizes) return 0.0
        return share / (sizes.last - sizes.first + 1)
    }

    /** P(k) for k = 1..[max]; index k-1. Invalid sizes are 0. */
    fun probabilities(max: Int = MAX_LEAP): DoubleArray {
        if (max < 1) return DoubleArray(0)
        return DoubleArray(max) { i -> probability(i + 1, max) }
    }

    /** Expected leap size of an opened rift at cap [max]. */
    fun expectedSize(max: Int = MAX_LEAP): Double {
        var e = 0.0
        for (k in 1..max) e += k * probability(k, max)
        return e
    }

    /** Expected waves gained per wave actually played (and cleared), including the Rift Odds roll. */
    fun expectedWavesGainedPerPlayed(oddsLevel: Int = MAX, chronoLevel: Int = MAX): Double =
        chance(oddsLevel) * expectedSize(maxWaves(chronoLevel))

    /** Draw a size for an opened rift at cap [max]. Returns 0 if [max] < 5. */
    fun rollSize(max: Int, rng: Random): Int {
        val m = max.coerceAtMost(MAX_LEAP)
        if (m < COMMON_MIN) return 0
        val shares = tierShares(m)
        val u = rng.nextDouble()
        val common = shares[Tier.COMMON] ?: 0.0
        val rare = shares[Tier.RARE] ?: 0.0
        val tier = when {
            u < common -> Tier.COMMON
            u < common + rare -> Tier.RARE
            else -> Tier.LUCKY
        }
        val sizes = tierSizes(tier, m)
        val n = sizes.last - sizes.first + 1
        return (sizes.first + (rng.nextDouble() * n).toInt()).coerceAtMost(sizes.last)
    }

    /**
     * Expected ordinary (non-boss) mob-kill bounty units of wave [w]: the wave's mob count times the
     * average bounty multiplier of the shapes that wave spawns (wave tier mix; special tiers
     * unlock by wave), counting the two children (30% each) of splitting mobs. Multiplied by the wave's
     * bounty scale for Ember and its cash scale for Cash, this is what those mobs pay when killed.
     */
    fun ordinaryMobKillUnits(w: Int): Double {
        // Dec 26, 2026: the locked 12-mob roster and its base Ember drop table (expected value; Trooper 1 x 20%).
        val allowed = EnemyPool.allowedRosterTiers(w)
        val weights = WaveRules.rosterTierWeights(w).filter { (t, v) -> v > 0 && t in allowed }
            .ifEmpty { mapOf(RosterTier.COMMON to 1.0) }
        val total = weights.values.sum()
        var avg = 0.0
        for ((tier, weight) in weights) {
            val pool = RosterMob.pool(tier)
            if (pool.isEmpty()) continue
            var tierAvg = 0.0
            for (mob in pool) {
                val prof = WaveRules.veteran(MobProfiles.of(mob.shape), w)
                tierAvg += mob.baseEmber * mob.dropChance * (if (prof.splits) 1.6 else 1.0)
            }
            avg += weight / total * tierAvg / pool.size
        }
        return WaveRules.mobCount(w) * avg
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

    /** Toast for [jumped] waves actually jumped; the tier comes from the size [rolled]. */
    fun toast(jumped: Int, rolled: Int = jumped): String = when (tierOf(rolled)) {
        Tier.LUCKY -> "LUCKY RIFT LEAP +$jumped"
        Tier.RARE -> "RARE RIFT LEAP +$jumped"
        Tier.COMMON -> "RIFT LEAP +$jumped"
    }

    fun rowDescription(project: ResearchProject, level: Int): String = when (project) {
        ResearchProject.CHRONO_LEAP -> {
            val n = maxWaves(level)
            val tiers = "An opened rift is common (skips 15–25 waves), rare (45–65) or lucky (125–150); sizes a tier has not reached yet are never rolled, and an unreached tier's share goes to common."
            val current = if (level <= 0) {
                "The maximum waves a rift can jump when it opens. Rank 1 allows 15 waves; rank 100 allows 150. $tiers"
            } else {
                "A rift can jump up to $n waves (rank 100 allows 150). $tiers"
            }
            current + unlockNote()
        }
        ResearchProject.RIFT_ODDS -> {
            val current = if (level <= 0) {
                "Chance, after a wave is cleared, that a Chrono Leap rift opens. Rank 100 reaches 76.7%: 1 in 2 (50%) common, 1 in 6 (about 16.7%) rare and 1 in 10 (10%) lucky leaps at max Chrono Leap."
            } else {
                "${percent(chance(level))} chance after a wave is cleared that a Chrono Leap rift opens (76.7% at rank 100: 1 in 2 (50%) common, 1 in 6 (about 16.7%) rare and 1 in 10 (10%) lucky leaps at max Chrono Leap)."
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
