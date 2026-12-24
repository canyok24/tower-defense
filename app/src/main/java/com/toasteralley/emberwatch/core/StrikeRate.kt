package com.toasteralley.emberwatch.core

import kotlin.math.ln
import kotlin.math.pow

/**
 * Strike Rate ceiling (Dec 23, 2026). The tower never fires faster than [HARD_CAP] shots/s,
 * with or without a Firestorm burst.
 *
 * Progression toward the cap:
 *  - Workshop Strike Rate: max level [WORKSHOP_MAX_LEVEL], exactly [WORKSHOP_MAX]/s there.
 *  - Research Bay Strike Rate multipliers together: exactly x[RESEARCH_MULT] at full research,
 *    so maxed Workshop + full Research = [WORKSHOP_RESEARCH_MAX]/s.
 *  - Strike Rate Overdrive: up to x[OVERDRIVE_MAX] at L1000 (was x100), a modest tier past 250/s.
 *  - The headroom from there to [HARD_CAP] stays open for Firestorm bursts and future Relics and
 *    Evolution cards; anything above the cap is clamped.
 */
object StrikeRate {
    /** Hard cap on shots per second, sustained or during a Firestorm burst. */
    const val HARD_CAP = 473.0
    /** Workshop Strike Rate max level. */
    const val WORKSHOP_MAX_LEVEL = 1000
    /** Workshop Strike Rate at [WORKSHOP_MAX_LEVEL]. */
    const val WORKSHOP_MAX = 160.0
    /** Maxed Workshop with every Research Bay Strike Rate multiplier maxed. */
    const val WORKSHOP_RESEARCH_MAX = 250.0
    /** Combined Research Bay Strike Rate multiplier at full research: 250 / 160 = 1.5625. */
    const val RESEARCH_MULT = WORKSHOP_RESEARCH_MAX / WORKSHOP_MAX

    /** Strike Rate Research keeps +0.01% per level (x1.01 at L100). */
    const val RESEARCH_LINE_MAX = 1.01
    /**
     * The other three Research Bay multipliers keep their old relative weights (Rapid Breech x1.9,
     * Projectile Velocity with Instant Ember x1.3, Strike Rate Mastery x1.3), compressed by one power so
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

    /** Strike Rate Overdrive multiplier at L1000 (was x100). */
    const val OVERDRIVE_MAX = 1.25
    /** Strike Rate Overdrive multiplier at [level]: OVERDRIVE_MAX^(L/1000), x1 at L0. */
    fun overdrive(level: Int): Double = OVERDRIVE_MAX.pow(level.coerceIn(0, Overdrive.MAX_LEVEL) / Overdrive.MAX_LEVEL.toDouble())

    /** Percent text with up to two decimals and no trailing zeros, for descriptions. */
    fun pctText(fraction: Double): String = ("%.2f".format(fraction * 100)).trimEnd('0').trimEnd('.') + "%"
    /** Multiplier text with up to three decimals and no trailing zeros, for descriptions. */
    fun multText(mult: Double): String = ("%.3f".format(mult)).trimEnd('0').trimEnd('.')

    /** Clamps a Strike Rate (shots/s) to [HARD_CAP]. */
    fun clamp(rate: Double): Double = if (rate > HARD_CAP) HARD_CAP else rate
}
