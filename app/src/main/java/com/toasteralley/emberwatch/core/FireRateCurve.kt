package com.toasteralley.emberwatch.core

import kotlin.math.ln
import kotlin.math.pow

/**
 * The two Fire Rate curves. Since 1.3.57 the game uses [BLAZE]; [STEADY] stays available behind the
 * debug-menu curve switch. Both share the early climb 0.75 + 0.09 L up to L125,
 * where both reach exactly 12 shots/s, and both are uncapped and strictly increasing forever.
 *  - [STEADY]: past L125 a slow logarithmic tail, 12 + 4 ln(1 + (L - 125) / 50): L1000 ~23.7/s.
 *  - [BLAZE]:  past L125 a power curve, 12 (L / 125)^p with p = ln(12.5) / ln(8): L1000 = 150/s.
 *
 * Dialed back from the 1.3.52 climb 1 + 0.152 L (20/s at L125, Blaze 250/s at L1000): the base rate
 * drops from 1/s to 0.75/s and each early level adds 0.09/s instead of 0.152/s, so Blaze sits at about
 * 60-66% of its old value from L10 on and at exactly 60% past L125.
 */
enum class FireRateCurve(val label: String) {
    STEADY("Steady"),
    BLAZE("Blaze");

    /** Workshop Fire Rate (shots/s) at total level [l] on this curve. */
    fun at(l: Int): Double {
        val level = l.coerceAtLeast(0)
        if (level <= KNEE) return BASE + PER_LEVEL * level
        return when (this) {
            STEADY -> AT_KNEE + STEADY_TAIL_A * ln(1.0 + (level - KNEE) / STEADY_TAIL_B)
            BLAZE -> AT_KNEE * (level.toDouble() / KNEE).pow(BLAZE_EXPONENT)
        }
    }

    /** Decimals used to show a value of this curve at [l], so neighbouring levels look different. */
    fun decimals(l: Int): Int = when (this) {
        // Steady gains shrink to ~0.001/level near L4,000 and ~0.0001/level near L40,000.
        STEADY -> when { l <= KNEE -> 2; l <= 4_000 -> 3; else -> 4 }
        // Blaze gains past L125 stay above ~0.1/level for a very long time.
        BLAZE -> 2
    }

    /** Player-facing one-line description of the Fire Rate upgrade on this curve (never names the curve). */
    val upgradeDescription: String get() = when (this) {
        STEADY -> "Shots per second (0.75/s at L0, 12/s at L125, about 23.7/s at L1000, then keeps growing slowly with no max level)"
        BLAZE -> "Shots per second (0.75/s at L0, 12/s at L125, 150/s at L1000, then keeps growing with no max level)"
    }

    companion object {
        /** Level where the shared early climb reaches 12/s: 0.75 + 0.09 x 125 = 12. */
        const val KNEE = 125
        /** Shots/s at L0 (was 1.0 before the dial-back). */
        const val BASE = 0.75
        const val PER_LEVEL = 0.09
        const val AT_KNEE = 12.0
        const val STEADY_TAIL_A = 4.0
        const val STEADY_TAIL_B = 50.0
        /** p = ln(12.5) / ln(8), so 12 x (1000 / 125)^p = 150 exactly. */
        val BLAZE_EXPONENT = ln(12.5) / ln(8.0)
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
