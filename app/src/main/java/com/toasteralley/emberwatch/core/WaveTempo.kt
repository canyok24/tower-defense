package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/**
 * Wave Tempo research: a 25-level Core line that shortens the continuous wave timer.
 *
 * Waves run continuously with no wait period between waves:
 * - Level 0 (no research): each wave lasts 4.00 s at 1x game speed.
 * - Levels 1..25: exactly -0.08 s per level, down to 2.00 s per wave at level 25.
 * - Mobs walk at 4 / waveSeconds times their normal speed (1x at 4.00 s, 2x at 2.00 s); see [walkSpeedMultiplier].
 * - The screen holds more live mobs as waves get shorter; see [liveMobCapacity].
 * - Mobs spawn continuously across each wave; waves advance strictly on the timer even when mobs are alive.
 * - Every 10 seconds of run time (10 s, 20 s, 30 s, ...), top-edge mob spawning pauses for 0.5 s of game time
 *   while living mobs continue moving at full speed. That 0.5 s pause is tied to the 10-second run clock, not to
 *   wave-counter increments.
 *
 * Time (before Mind of the Flame): all 25 levels together take exactly 7 days, rising geometrically.
 * Ember: strictly rising, 500,000 for level 1 up to 2,204,272 for level 25 (see [emberCost]). Saves from the earlier 150-level line keep their level, capped at 25.
 */
object WaveTempo {
    const val MAX_LEVEL = 25
    const val GATE_WAVE = 10

    const val BASE_WAVE_SECONDS = 4f
    const val MIN_WAVE_SECONDS = 2f
    const val SPAWN_PAUSE_INTERVAL_SECONDS = 10f
    const val SPAWN_PAUSE_DURATION_SECONDS = 0.5f

    const val BASE_SPAWN = BASE_WAVE_SECONDS
    const val BASE_OVERTIME = 0f

    /** All 25 levels together: 7 days, before Mind of the Flame. */
    const val TOTAL_SECONDS = 7 * 86_400.0
    /** Geometric growth of research time per level. */
    private const val TIME_RATIO = 1.15

    val PROJECT: ResearchProject get() = ResearchProject.WAVE_TEMPO

    fun level(save: SaveData): Int = save.level(PROJECT).coerceIn(0, MAX_LEVEL)

    /** Fixed continuous wave duration in seconds at 1x speed, at research [level] (4.00 s at L0 down to 2.00 s at L25). */
    fun waveSeconds(level: Int): Float {
        val l = level.coerceIn(0, MAX_LEVEL)
        return (400 - 8 * l) / 100f
    }

    /**
     * Walking-speed multiplier for mobs at the given wave length: 4 / waveSeconds, i.e. 1x at 4.00 s and
     * 2x at 2.00 s, so shorter waves keep about the same crowd on screen. Walking only: it never
     * touches attack cooldowns or Repulse push distance. Remove this (return 1) to go back to fixed walking speed.
     */
    fun walkSpeedMultiplier(waveSeconds: Float): Float =
        if (waveSeconds < BASE_WAVE_SECONDS) BASE_WAVE_SECONDS / waveSeconds.coerceAtLeast(MIN_WAVE_SECONDS) else 1f

    /**
     * Live-mob limit for a wave length. Sized from the measured crossing time of the slowest regular mob
     * ([SLOWEST_CROSSING_AT_4S_SECONDS] at 4.00 s, halved at 2.00 s by the walking-speed multiplier): mobs from
     * floor(crossing / waveSeconds) + 1 waves can be on screen together, each wave up to 100 mobs, plus room for a
     * boss. Never below 100 and never above [LIVE_MOB_CEILING]. At the limit, spawns that find no room wait for a
     * free slot until their wave ends; whatever is still owed then is dropped.
     */
    fun liveMobCapacity(waveSeconds: Float): Int {
        val crossing = SLOWEST_CROSSING_AT_4S_SECONDS / walkSpeedMultiplier(waveSeconds)
        val wavesTogether = Math.floor(crossing / waveSeconds.toDouble() + 1e-6).toInt() + 1
        val need = wavesTogether * WaveRules.MOB_COUNT_MAX + BOSS_ROOM
        return need.coerceIn(WaveRules.MOB_COUNT_MAX, LIVE_MOB_CEILING)
    }

    /**
     * Seconds for the slowest regular mob (the nonagon, 0.055 field heights per second) to walk from the top edge
     * to the tower on Stage 1 from wave 200 on, at 4.00 s waves: measured 9.48 s in the engine (worldH 2.1).
     */
    const val SLOWEST_CROSSING_AT_4S_SECONDS = 9.483334
    /** One extra slot so a boss never costs a wave one of its mobs. */
    const val BOSS_ROOM = 1
    /** Safe ceiling on live mobs, so a tower that cannot kill cannot pile mobs up forever. */
    const val LIVE_MOB_CEILING = 500

    /** Seconds over which a wave spawns its mobs at 1x, equal to [waveSeconds] in continuous mode. */
    fun spawnSeconds(level: Int): Float = waveSeconds(level)

    /** Wait period after spawning before advancing to the next wave: always 0 s (continuous waves). */
    fun overtimeSeconds(@Suppress("UNUSED_PARAMETER") level: Int): Float = 0f

    /** Total wave length at 1x speed. */
    fun maxWaveSeconds(level: Int): Float = waveSeconds(level)

    /** Formatted continuous wave length at 1x, e.g. "4.00s" or "2.00s". */
    fun waveText(level: Int): String = "%.2fs".format(waveSeconds(level))

    /**
     * Base Ember cost of researching level [level] -> [level] + 1 (0-based), before Research Discount:
     * the first 25 levels of the earlier 150-level curve, 500,000 x 10,000^(level / 149), so level 1 costs
     * 500,000 and level 25 costs 2,204,272; all 25 together cost 28,931,722.
     */
    fun emberCost(level: Int): Double =
        floor(FIRST_EMBER * EMBER_RATIO.pow(level.coerceIn(0, MAX_LEVEL - 1) / (COST_CURVE_LEVELS - 1).toDouble()))

    private const val FIRST_EMBER = 500_000.0
    private const val EMBER_RATIO = 10_000.0
    /** Denominator of the Ember cost curve, kept from the earlier 150-level line. */
    private const val COST_CURVE_LEVELS = 150

    private val TIME_WEIGHTS = DoubleArray(MAX_LEVEL) { i -> TIME_RATIO.pow(i) }
    private val TIME_WEIGHT_SUM = TIME_WEIGHTS.sum()

    /** Base seconds to research target level [target] (1..25), before Mind of the Flame. */
    fun targetSeconds(target: Int): Double {
        val t = target.coerceIn(1, MAX_LEVEL)
        return TOTAL_SECONDS * TIME_WEIGHTS[t - 1] / TIME_WEIGHT_SUM
    }

    /** Base duration of researching [level] -> [level] + 1 (0-based), before Mind of the Flame. */
    fun durationMs(level: Int): Long {
        val l = level.coerceIn(0, MAX_LEVEL - 1)
        // Rounded cumulative times, so the 25 levels add up to exactly 7 days despite millisecond rounding.
        return Math.round(cumulativeSeconds(l + 1) * 1000.0) - Math.round(cumulativeSeconds(l) * 1000.0)
    }

    private fun cumulativeSeconds(levels: Int): Double = TOTAL_SECONDS * (0 until levels).sumOf { TIME_WEIGHTS[it] } / TIME_WEIGHT_SUM

    /**
     * Research Bay tile text: the continuous wave length now and after the next level, then [progress]
     * (the running timer, the next level's time or "Complete").
     */
    fun tileStatus(save: SaveData, progress: String): String {
        val l = level(save)
        val timing = if (l >= MAX_LEVEL) waveText(l) + " / wave" else waveText(l) + " → " + waveText(l + 1)
        val flow = "Continuous · no wait"
        return listOf(timing, flow, progress).filter { it.isNotBlank() }.joinToString("\n")
    }

    /** Research Bay row text: the current continuous wave length and the target at max level. */
    fun rowDescription(save: SaveData): String {
        val l = level(save)
        val now = waveText(l)
        return if (l >= MAX_LEVEL) {
            "Wave Tempo — continuous waves advance every " + now + " at 1x with no wait between waves (complete)."
        } else {
            "Wave Tempo — continuous waves advance every " + now + " at 1x (next: " + waveText(l + 1) + "); no wait between waves, down to " + waveText(MAX_LEVEL) + " at L" + MAX_LEVEL + "."
        }
    }
}
