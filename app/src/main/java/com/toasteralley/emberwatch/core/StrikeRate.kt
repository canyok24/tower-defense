package com.toasteralley.emberwatch.core

import kotlin.math.ln
import kotlin.math.pow

/**
 * Strike Rate curve and sustained cap (Dec 23, 2026 redesign).
 *
 *  - Workshop Strike Rate: max level [WORKSHOP_MAX_LEVEL] (L200), exactly [WORKSHOP_MAX]/s there.
 *  - The four Research Bay Strike Rate multipliers together: exactly x[RESEARCH_MULT] at full research,
 *    so maxed Workshop + full Research = [WORKSHOP_RESEARCH_MAX]/s (100/s).
 *  - Strike Rate Overdrive: up to x[OVERDRIVE_MAX] at L1000, so the current maxed sustained rate is
 *    [MAXED_SUSTAINED]/s (125/s).
 *  - Sustained Strike Rate is hard-capped at [SUSTAINED_CAP]/s (198/s). The headroom from 125/s to 198/s
 *    stays open for future Forge Heirlooms and Cinder Runes.
 *  - A Firestorm burst multiplies the sustained rate by [FIRESTORM_MULT] (x4) and is not clipped by the
 *    sustained cap.
 */
object StrikeRate {
    /** Hard cap on sustained shots per second (Firestorm bursts are not clipped by it). */
    const val SUSTAINED_CAP = 198.0
    /** Workshop Strike Rate max level. */
    const val WORKSHOP_MAX_LEVEL = 200
    /** Workshop Strike Rate at [WORKSHOP_MAX_LEVEL]. */
    const val WORKSHOP_MAX = 50.0
    /** Maxed Workshop with every Research Bay Strike Rate multiplier maxed. */
    const val WORKSHOP_RESEARCH_MAX = 100.0
    /** Combined Research Bay Strike Rate multiplier at full research: 100 / 50 = 2. */
    const val RESEARCH_MULT = WORKSHOP_RESEARCH_MAX / WORKSHOP_MAX

    /** Strike Rate Research keeps +0.01% per level (x1.01 at L100). */
    const val RESEARCH_LINE_MAX = 1.01
    /**
     * The other three Research Bay multipliers keep their old relative weights (Rapid Breech x1.9,
     * Projectile Velocity with Instant Ember x1.3, Strike Rate Mastery x1.3), scaled by one power so
     * that all four together give exactly [RESEARCH_MULT].
     */
    private val COMPRESS = ln(RESEARCH_MULT / RESEARCH_LINE_MAX) / ln(1.9 * 1.3 * 1.3)
    /** Rapid Breech at L30. */
    val BREECH_MAX: Double = 1.9.pow(COMPRESS)
    /** Projectile Velocity at L10 once Instant Ember turns shot speed into Strike Rate. */
    val VELOCITY_MAX: Double = 1.3.pow(COMPRESS)
    /** Strike Rate Mastery at L30. */
    val MASTERY_MAX: Double = 1.3.pow(COMPRESS)

    const val BREECH_LEVELS = 30
    const val VELOCITY_LEVELS = 10
    const val MASTERY_LEVELS = 30

    /** Rapid Breech multiplier at [level]: linear from x1 to [BREECH_MAX]. */
    fun breech(level: Int): Double = 1.0 + (BREECH_MAX - 1.0) * level.coerceIn(0, BREECH_LEVELS) / BREECH_LEVELS

    /** Projectile Velocity Strike Rate multiplier at [level] with Instant Ember: linear from x1 to [VELOCITY_MAX]. */
    fun velocityToRate(level: Int): Double = 1.0 + (VELOCITY_MAX - 1.0) * level.coerceIn(0, VELOCITY_LEVELS) / VELOCITY_LEVELS

    /** Strike Rate Mastery bonus fraction at [level] (multiplier is 1 + this). */
    fun masteryBonus(level: Int): Double = (MASTERY_MAX - 1.0) * level.coerceIn(0, MASTERY_LEVELS) / MASTERY_LEVELS

    /** Strike Rate Overdrive multiplier at L1000 (was x100 before Dec 23, 2026). */
    const val OVERDRIVE_MAX = 1.25
    /** Strike Rate Overdrive multiplier at [level]: OVERDRIVE_MAX^(L/1000), x1 at L0. */
    fun overdrive(level: Int): Double = OVERDRIVE_MAX.pow(level.coerceIn(0, Overdrive.MAX_LEVEL) / Overdrive.MAX_LEVEL.toDouble())

    /** Current maxed sustained Strike Rate: 50 x 2 x 1.25 = 125/s. */
    const val MAXED_SUSTAINED = WORKSHOP_RESEARCH_MAX * OVERDRIVE_MAX

    /** Firestorm burst multiplier while active: quadruples Strike Rate. */
    const val FIRESTORM_MULT = 4.0

    /** Percent text with up to two decimals and no trailing zeros, for descriptions. */
    fun pctText(fraction: Double): String = ("%.2f".format(fraction * 100)).trimEnd('0').trimEnd('.') + "%"
    /** Multiplier text with up to three decimals and no trailing zeros, for descriptions. */
    fun multText(mult: Double): String = ("%.3f".format(mult)).trimEnd('0').trimEnd('.')

    /** Clamps a sustained Strike Rate (shots/s) to [SUSTAINED_CAP]. */
    fun clampSustained(rate: Double): Double = if (rate > SUSTAINED_CAP) SUSTAINED_CAP else rate
}
