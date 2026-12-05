package com.toasteralley.emberwatch.core

/**
 * One-time Mithril milestones per stage, paid the first time that stage's best
 * *cleared* wave reaches the listed wave. These replace the old flat
 * [GameEvents.STAGE_MILESTONE_STONES_PER_STAGE] × stage award; Gems, Ember and
 * the permanent Ember bonus on the original 11 fraction-based milestones are unchanged.
 *
 * Keys: `mithril:stage:S:wW`. Settlement on load grants (new-table amount already
 * reached) minus (old milestone Mithril already paid), floored at 0, then marks
 * the reached keys so nothing is paid twice.
 */
object StageMithril {
    val WAVES = intArrayOf(10, 25, 50, 150, 300, 500, 1_500, 2_000, 4_000, 6_000, 8_000, 10_000)

    /** Amounts[stage-1][waveIndex], verbatim. Totals: 573, 765, 1,146, 1,527, 1,911. */
    val AMOUNTS = arrayOf(
        longArrayOf(2, 5, 7, 10, 14, 20, 35, 45, 70, 95, 120, 150),
        longArrayOf(3, 7, 9, 13, 19, 27, 47, 60, 93, 127, 160, 200),
        longArrayOf(4, 10, 14, 20, 28, 40, 70, 90, 140, 190, 240, 300),
        longArrayOf(5, 13, 19, 27, 37, 53, 93, 120, 187, 253, 320, 400),
        longArrayOf(7, 17, 23, 33, 47, 67, 117, 150, 233, 317, 400, 500),
    )

    fun key(stage: Int, wave: Int) = "mithril:stage:$stage:w$wave"

    fun amount(stage: Int, index: Int): Long = AMOUNTS.getOrNull(stage - 1)?.getOrNull(index) ?: 0L

    fun total(stage: Int): Long = AMOUNTS.getOrNull(stage - 1)?.sum() ?: 0L

    fun entries(stage: Int): List<Pair<Int, Long>> {
        val row = AMOUNTS.getOrNull(stage - 1) ?: return emptyList()
        return WAVES.indices.map { WAVES[it] to row[it] }
    }

    fun isClaimed(save: SaveData, stage: Int, wave: Int) = key(stage, wave) in save.awardedEvents

    /** Unpaid rows whose wave is at most [bestCleared]. */
    fun due(stage: Int, bestCleared: Int, awarded: Set<String>): List<Pair<Int, Long>> =
        entries(stage).filter { (w, _) -> w <= bestCleared && key(stage, w) !in awarded }

    /**
     * Old flat award already in [SaveData.awardedEvents] under `stage:S:mI`
     * (5 × stage each). Used only for the one-time settlement.
     */
    fun oldMilestoneMithrilPaid(save: SaveData, stage: Int): Long {
        val prefix = "stage:$stage:m"
        val n = save.awardedEvents.count { it.startsWith(prefix) && it.removePrefix(prefix).all(Char::isDigit) }
        return n * GameEvents.STAGE_MILESTONE_STONES_PER_STAGE * stage.coerceAtLeast(1)
    }

    /**
     * Retroactive grant for existing saves. Per stage: new-table total already
     * reached, minus old milestone Mithril already paid, floor 0. Marks every
     * reached key so a later [grantReached] or a second settle cannot double-pay.
     * Returns Mithril added now.
     */
    fun settle(save: SaveData): Long {
        var granted = 0L
        for (def in StageDefinitions.ALL) {
            val stage = def.number
            val reached = due(stage, Stages.best(save, stage), save.awardedEvents)
            if (reached.isEmpty()) continue
            val net = (reached.sumOf { it.second } - oldMilestoneMithrilPaid(save, stage)).coerceAtLeast(0L)
            reached.forEach { (w, _) -> save.awardedEvents += key(stage, w) }
            save.mithril += net
            granted += net
        }
        return granted
    }

    /**
     * Pays any newly reached rows at their full table amount (used at run end
     * and when a debug override raises a stage's best wave). Keys already marked
     * by [settle] are skipped.
     */
    fun grantReached(save: SaveData, stage: Int): Long {
        var granted = 0L
        for ((w, amt) in due(stage, Stages.best(save, stage), save.awardedEvents)) {
            save.awardedEvents += key(stage, w)
            save.mithril += amt
            granted += amt
        }
        return granted
    }
}
