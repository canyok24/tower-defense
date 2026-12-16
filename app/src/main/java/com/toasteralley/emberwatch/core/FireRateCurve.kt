package com.toasteralley.emberwatch.core

import kotlin.math.ln
import kotlin.math.pow

/**
 * The two Fire Rate curves. Since 1.3.57 the game uses [BLAZE]; [STEADY] stays available behind the
 * debug-menu curve switch. Both share the early climb 1 + 0.152 L up to L125,
 * where both reach exactly 20 shots/s, and both are uncapped and strictly increasing forever.
 *  - [STEADY]: past L125 a slow logarithmic tail, 20 + 4 ln(1 + (L - 125) / 50): L1000 ~31.7/s.
 *  - [BLAZE]:  past L125 a power curve, 20 (L / 125)^p with p = ln(12.5) / ln(8): L1000 = 250/s.
 */
enum class FireRateCurve(val label: String) {
    STEADY("Steady"),
    BLAZE("Blaze");

    /** Workshop Fire Rate (shots/s) at total level [l] on this curve. */
    fun at(l: Int): Double {
        val level = l.coerceAtLeast(0)
        if (level <= KNEE) return 1.0 + PER_LEVEL * level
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
        STEADY -> "Shots per second (about 1/s at L1, 20/s at L125, about 31.7/s at L1000, then keeps growing slowly with no max level)"
        BLAZE -> "Shots per second (about 1/s at L1, 20/s at L125, 250/s at L1000, then keeps growing with no max level)"
    }

    companion object {
        /** Level where the shared early climb reaches 20/s: 1 + 0.152 x 125 = 20. */
        const val KNEE = 125
        const val PER_LEVEL = 0.152
        const val AT_KNEE = 20.0
        const val STEADY_TAIL_A = 4.0
        const val STEADY_TAIL_B = 50.0
        /** p = ln(12.5) / ln(8), so 20 x (1000 / 125)^p = 250 exactly. */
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
