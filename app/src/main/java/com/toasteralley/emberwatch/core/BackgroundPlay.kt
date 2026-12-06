package com.toasteralley.emberwatch.core

import kotlin.math.pow

/**
 * GHOST GARRISON research line (1.3.13-dev): the run keeps playing after you leave the app.
 *
 * Level 0 = locked (leaving the app behaves as before). From level 1 on, and while the player has not
 * switched it off ([SaveData.backgroundPlay], default on), a run that is live when the app goes to the
 * background is handed to a foreground service that keeps stepping the same [GameEngine]. Each level raises
 * how long one trip away may last:
 *
 * | Level | Max time away | Research time | Ember |
 * |-------|---------------|---------------|-------|
 * | 1     | 30 min        | 1 h           | 1M    |
 * | 2     | 2 h           | 2 h 55 m      | 3M    |
 * | 3     | 6 h           | 8 h 29 m      | 9M    |
 * | 4     | 12 h          | 1 d 0 h 43 m  | 27M   |
 * | 5     | no limit      | 3 d           | 81M   |
 *
 * When the limit runs out the run pauses (nothing is lost; open the app and tap Resume).
 */
object BackgroundPlay {
    const val MAX_LEVEL = 5
    const val GATE_WAVE = 12
    val PROJECT: ResearchProject get() = ResearchProject.GHOST_GARRISON

    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN

    /** Longest background stretch by researched level 1..5 (index 0 = level 1); the last entry means no limit. */
    val LIMITS_MS: LongArray = longArrayOf(30 * MIN, 2 * HOUR, 6 * HOUR, 12 * HOUR, Long.MAX_VALUE)

    const val FIRST_LEVEL_MS = HOUR
    const val LAST_LEVEL_MS = 72 * HOUR
    const val FIRST_LEVEL_EMBER = 1_000_000.0
    const val EMBER_RATIO = 3.0

    fun level(save: SaveData) = save.level(PROJECT).coerceIn(0, MAX_LEVEL)
    fun isUnlocked(save: SaveData) = level(save) >= 1
    /** Unlocked AND not switched off by the player. */
    fun isActive(save: SaveData) = isUnlocked(save) && save.backgroundPlay

    /** Max time away for [level]; null at level 0 (locked); [Long.MAX_VALUE] = unlimited (level 5). */
    fun limitMs(level: Int): Long? = if (level <= 0) null else LIMITS_MS[level.coerceAtMost(MAX_LEVEL) - 1]
    fun limitMs(save: SaveData): Long? = limitMs(level(save))
    fun isUnlimited(level: Int) = limitMs(level) == Long.MAX_VALUE

    /**
     * Whether leaving the app pauses the run: yes unless Live stats is on (historical behaviour) or
     * Ghost Garrison is active.
     */
    fun pauseWhenBackgrounded(save: SaveData) = LiveStatsPolicy.pauseWhenBackgrounded(save.liveStats) && !isActive(save)

    /** Ember to research level [level] -> [level] + 1 (before Research Discount): 1M tripling to 81M. */
    fun emberCost(level: Int): Double = FIRST_LEVEL_EMBER * EMBER_RATIO.pow(level.coerceIn(0, MAX_LEVEL - 1))

    /** Research time of [level] -> [level] + 1 (before Mind of the Flame): geometric 1 h to exactly 3 days, rounded to the minute. */
    fun durationMs(level: Int): Long {
        val k = level.coerceIn(0, MAX_LEVEL - 1)
        if (k == MAX_LEVEL - 1) return LAST_LEVEL_MS
        val ms = FIRST_LEVEL_MS * (LAST_LEVEL_MS.toDouble() / FIRST_LEVEL_MS).pow(k.toDouble() / (MAX_LEVEL - 1))
        return Math.round(ms / MIN) * MIN
    }

    fun limitText(ms: Long): String = when {
        ms == Long.MAX_VALUE -> "no limit"
        ms % HOUR == 0L -> "${ms / HOUR} h"
        else -> "${ms / MIN} min"
    }

    fun rowDescription(save: SaveData): String {
        val lvl = level(save)
        val now = limitMs(lvl)?.let { "keeps playing up to ${limitText(it)} after you leave the app" } ?: "locked"
        if (lvl >= MAX_LEVEL) return "Ghost Garrison: $now (complete). Android shows a small \"Emberwatch is running\" notification while it does."
        return "Ghost Garrison: $now; next: ${limitText(limitMs(lvl + 1)!!)}. Android shows a small notification while it runs."
    }

    /** "1:05:09" / "12:03" countdown for the notification. */
    fun clock(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 999) / 1000
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}" else "$m:${sec.toString().padStart(2, '0')}"
    }
}
