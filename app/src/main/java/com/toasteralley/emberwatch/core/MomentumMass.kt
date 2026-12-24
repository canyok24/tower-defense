package com.toasteralley.emberwatch.core

import kotlin.math.ln
import kotlin.math.pow

/**
 * Momentum + Emberwatch-native mass scaling (Dec 23, 2026).
 *
 * Momentum (per mob, from the wave it spawned on):
 *   wavesAlive = (currentWave - spawnWave).coerceAtLeast(0)
 *   Repulse push factor = 0.96 ^ wavesAlive           (4% compounding cut per wave alive)
 *   forward speed factor = min(3.0, 1 + 0.03 * wavesAlive)  (+3% per wave alive, capped at 3x)
 *
 * Mass (divides the Repulse push distance):
 *   archetype base mass: light/fast 0.85-0.9, standard 1.0-1.2, armored/heavy 1.6-2.5,
 *     dangerous specials 1.3-2.5, boss-level 2.5-3.0, endgame elites 3.5, boss 5.0
 *   wave mass: 1.0 through wave 200; 1 + 3 * t^p up to 4.0 at wave 20,000 (2.0 at wave 5,000);
 *     past wave 20,000 (Hell Mode) it doubles every 10,000 waves: 32 at 50,000, 1,024 at 100,000.
 *
 * Repulse push = base push x boss resistance (x0.2) x momentum push factor / (archetype mass x wave mass).
 * Only the Repulse upgrade's pushes are scaled; Pulse and other knockBack callers are unchanged.
 */
object MomentumMass {
    /** Momentum keeps 96% of the Repulse push distance per wave the mob stays alive. */
    const val PUSH_KEEP_PER_WAVE = 0.96
    /** Momentum adds 3% forward speed per wave the mob stays alive. */
    const val SPEED_PER_WAVE_ALIVE = 0.03
    /** Momentum forward speed never exceeds this multiple of the mob's base speed. */
    const val SPEED_CAP = 3.0
    /** Wave mass stays 1.0 through this wave, so early-game pacing is unchanged. */
    const val EARLY_FLAT_UNTIL_WAVE = 200
    /** Wave mass reaches [WAVE_MASS_AT_HELL_START] here; past it, Hell Mode doubling begins. */
    const val HELL_START_WAVE = 20_000
    const val WAVE_MASS_AT_HELL_START = 4.0
    /** Past [HELL_START_WAVE], wave mass doubles every this many waves. */
    const val HELL_MASS_DOUBLE_EVERY_WAVES = 10_000.0
    /** Exponent that puts wave mass at exactly 2.0 at wave 5,000. */
    private val MID_EXPONENT = ln(1.0 / 3.0) / ln((5_000 - EARLY_FLAT_UNTIL_WAVE).toDouble() / (HELL_START_WAVE - EARLY_FLAT_UNTIL_WAVE))

    /** Waves a mob has stayed alive; 0 when [spawnWave] is unset (<= 0) or later than [currentWave]. */
    fun wavesAlive(currentWave: Int, spawnWave: Int): Int {
        if (spawnWave <= 0) return 0
        return (currentWave.toLong() - spawnWave.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    /** 0.96 ^ wavesAlive, in [0, 1]; never NaN. */
    fun momentumPushFactor(wavesAlive: Int): Double {
        if (wavesAlive <= 0) return 1.0
        val f = PUSH_KEEP_PER_WAVE.pow(wavesAlive.toDouble())
        return if (f.isNaN() || f < 0.0) 0.0 else f.coerceAtMost(1.0)
    }

    /** min(3.0, 1 + 0.03 * wavesAlive). */
    fun momentumSpeedFactor(wavesAlive: Int): Double {
        if (wavesAlive <= 0) return 1.0
        return (1.0 + SPEED_PER_WAVE_ALIVE * wavesAlive.toDouble()).coerceAtMost(SPEED_CAP)
    }

    /** Base mass of a mob kind. */
    fun archetypeMass(shape: MobShape, isBoss: Boolean = false): Double {
        if (isBoss || shape == MobShape.SPIRAL) return 5.0
        return when (shape) {
            // light / fast
            MobShape.PARALLELOGRAM -> 0.85
            MobShape.CRESCENT -> 0.90
            // standard
            MobShape.ELLIPSE -> 1.0
            MobShape.ROUNDED_RECT -> 1.2
            MobShape.PENTAGON -> 1.2
            // armored / heavy mid mobs
            MobShape.TRAPEZOID -> 1.6
            MobShape.RING -> 1.8
            MobShape.HEXAGON -> 2.0
            // dangerous specials
            MobShape.ARROWHEAD -> 1.3
            MobShape.CHEVRON -> 1.6
            MobShape.CROSS -> 2.0
            MobShape.HEPTAGON -> 2.2
            MobShape.OCTAGON -> 2.5
            // boss-level
            MobShape.STAR -> 2.5
            MobShape.CLOVER -> 2.7
            MobShape.HEART -> 2.8
            MobShape.DECAGON -> 2.8
            MobShape.NONAGON -> 3.0
            // endgame elites
            MobShape.YIN_YANG -> 3.5
            MobShape.HOLLOW_EYE -> 3.5
            MobShape.SPIRAL -> 5.0
        }
    }

    /** Wave-scaled base mass; finite at every wave (clamped to [Double.MAX_VALUE]). */
    fun waveMass(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        if (w <= EARLY_FLAT_UNTIL_WAVE) return 1.0
        if (w <= HELL_START_WAVE) {
            val t = (w - EARLY_FLAT_UNTIL_WAVE).toDouble() / (HELL_START_WAVE - EARLY_FLAT_UNTIL_WAVE)
            return 1.0 + (WAVE_MASS_AT_HELL_START - 1.0) * t.pow(MID_EXPONENT)
        }
        val doublings = (w - HELL_START_WAVE) / HELL_MASS_DOUBLE_EVERY_WAVES
        val log2Max = 1023.0
        if (doublings + 2.0 >= log2Max) return Double.MAX_VALUE
        val v = WAVE_MASS_AT_HELL_START * 2.0.pow(doublings)
        return if (v.isFinite()) v else Double.MAX_VALUE
    }

    /** Archetype mass x wave mass; finite, at least the archetype mass. */
    fun effectiveMass(shape: MobShape, isBoss: Boolean, wave: Int): Double {
        val m = archetypeMass(shape, isBoss) * waveMass(wave)
        return if (m.isFinite() && m > 0.0) m else Double.MAX_VALUE
    }

    /**
     * Multiplier applied to a Repulse push on [shape] at [currentWave] for a mob spawned on [spawnWave]:
     * momentumPushFactor / effectiveMass. In (0, 1/archetypeMass]; never NaN.
     */
    fun repulsePushScale(currentWave: Int, spawnWave: Int, shape: MobShape, isBoss: Boolean): Double {
        val s = momentumPushFactor(wavesAlive(currentWave, spawnWave)) / effectiveMass(shape, isBoss, currentWave)
        return if (s.isNaN() || s < 0.0) 0.0 else s
    }
}
