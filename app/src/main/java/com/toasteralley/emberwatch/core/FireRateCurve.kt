package com.toasteralley.emberwatch.core

import kotlin.math.ln
import kotlin.math.pow

/**
 * The two Strike Rate curves. Since 1.3.57 the game uses [BLAZE]; [STEADY] stays available behind the
 * debug-menu curve switch. Both share the early climb 0.75 + 0.09 L up to L125,
 * where both reach exactly 12 shots/s. Since Dec 23, 2026 Workshop Strike Rate has a max level,
 * L1000, where both curves reach exactly 160 shots/s, and later levels stay at 160.
 *  - [STEADY]: past L125 a quadratic in x = (L - 125) / 875, 12 + 78.75 x + 69.25 x^2, whose slope at L125
 *    matches the early climb (0.09/s per level) and which reaches 160/s at L1000.
 *  - [BLAZE]:  past L125 a power curve, 12 (L / 125)^q with q = ln(160 / 12) / ln(8): L1000 = 160/s.
 *
 * Before the ceiling, Blaze reached 150/s at L1000 and kept growing without a max level.
 */
enum class FireRateCurve(val label: String) {
    STEADY("Steady"),
    BLAZE("Blaze");

    /** Workshop Fire Rate (shots/s) at total level [l] on this curve. */
    fun at(l: Int): Double {
        val level = l.coerceAtLeast(0)
        if (level <= KNEE) return BASE + PER_LEVEL * level
        if (level >= MAX_LEVEL) return AT_MAX
        return when (this) {
            STEADY -> {
                val x = (level - KNEE) / (MAX_LEVEL - KNEE).toDouble()
                AT_KNEE + STEADY_LINEAR * x + STEADY_QUAD * x * x
            }
            BLAZE -> AT_KNEE * (level.toDouble() / KNEE).pow(BLAZE_EXPONENT)
        }
    }

    /** Decimals used to show a value of this curve at [l], so neighbouring levels look different. */
    fun decimals(l: Int): Int = when (this) {
        // Steady gains shrink to ~0.001/level near L4,000 and ~0.0001/level near L40,000.
        STEADY -> 2
        // Blaze gains past L125 stay above ~0.09/level up to the max level.
        BLAZE -> 2
    }

    /** Player-facing one-line description of the Fire Rate upgrade on this curve (never names the curve). */
    val upgradeDescription: String get() = when (this) {
        STEADY -> "Shots per second (0.75/s at L0, 12/s at L125, 160/s at the max level L1000). Research raises it further; the tower never fires faster than 473/s"
        BLAZE -> "Shots per second (0.75/s at L0, 12/s at L125, 160/s at the max level L1000). Research raises it further; the tower never fires faster than 473/s"
    }

    companion object {
        /** Level where the shared early climb reaches 12/s: 0.75 + 0.09 x 125 = 12. */
        const val KNEE = 125
        /** Shots/s at L0 (was 1.0 before the dial-back). */
        const val BASE = 0.75
        const val PER_LEVEL = 0.09
        const val AT_KNEE = 12.0
        /** Workshop Strike Rate max level (Dec 23, 2026). */
        const val MAX_LEVEL = StrikeRate.WORKSHOP_MAX_LEVEL
        /** Shots/s at the max level on both curves. */
        const val AT_MAX = StrikeRate.WORKSHOP_MAX
        /** 0.09/s per level over the 875 levels from L125 to L1000: the Steady slope stays continuous at L125. */
        const val STEADY_LINEAR = PER_LEVEL * (MAX_LEVEL - KNEE)
        /** Remainder so Steady reaches exactly 160/s at L1000: 160 - 12 - 78.75 = 69.25. */
        const val STEADY_QUAD = AT_MAX - AT_KNEE - STEADY_LINEAR
        /** q = ln(160 / 12) / ln(8), so 12 x (1000 / 125)^q = 160 exactly. */
        val BLAZE_EXPONENT = ln(AT_MAX / AT_KNEE) / ln(MAX_LEVEL.toDouble() / KNEE)
    }
}

/**
 * The single switch choosing the Fire Rate curve. Default [FireRateCurve.BLAZE] (1.3.57); only debug builds can
 * change it (developer menu), and the choice is not saved.
 */
object FireRateCurves {
    val DEFAULT = FireRateCurve.BLAZE
    @Volatile var selected: FireRateCurve = DEFAULT
}
