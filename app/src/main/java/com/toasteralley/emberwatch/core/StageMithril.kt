package com.toasteralley.emberwatch.core

/**
 * One-time Mithril milestones per stage, paid the first time that stage's best
 * *cleared* wave reaches the listed wave. These replace the old flat
 * [GameEvents.STAGE_MILESTONE_STONES_PER_STAGE] × stage award.
 *
 * The 24 waves are the same as the Gem/Ember milestones ([StageDefinitions.MILESTONE_WAVES]):
 * 20 front-loaded waves from 10 to 10,000, then 12,500 / 15,000 / 17,500 / 20,000.
 * Stage 1: no Mithril before wave 50; wave 50 = 50, wave 100 = 150 (cumulative 200), wave 75 = 0 so the
 * wave-100 cumulative stays exactly 200. Cumulative reaches exactly 500 at wave 500 (Ultimate Weapon #1)
 * and exactly 1,500 at wave 10,000 (Ultimate Weapon #2: 500 + 1,000). After that:
 * 12,500 = x2 of wave 10,000, 15,000 = x2 of 12,500, 17,500 = x2 of 15,000, 20,000 = x3 of 17,500.
 * Other stages scale by (1 + 0.5 × (stage − 1)), the same ratio as the Gem/Ember rewards, for all
 * 25 planned stages.
 *
 * Keys: `mithril:stage:S:wW`. Settlement on load grants (new-table amount already
 * reached) minus (old milestone Mithril already paid), floored at 0, then marks
 * the reached keys so nothing is paid twice.
 */
object StageMithril {
    val WAVES: IntArray = StageDefinitions.MILESTONE_WAVES

    /** Stage 1 amounts, verbatim. Cumulative: wave 100 = 200, wave 500 = 500, wave 10,000 = 1,500; full stage = 6,022. */
    val BASE_AMOUNTS = longArrayOf(
        0, 0, 0, 50, 0, 150, 69, 74, 77, 80, 83, 87, 90, 94, 97, 101, 105, 110, 114, 119,
        238, 476, 952, 2_856,
    )

    /** Pre-v14 12-wave Mithril table, kept only so the v14 migration can credit what it already paid. */
    val LEGACY_WAVES = intArrayOf(10, 25, 50, 150, 300, 500, 1_500, 2_000, 4_000, 6_000, 8_000, 10_000)
    private val LEGACY_AMOUNTS = arrayOf(
        longArrayOf(2, 5, 7, 10, 14, 20, 35, 45, 70, 95, 120, 150),
        longArrayOf(3, 7, 9, 13, 19, 27, 47, 60, 93, 127, 160, 200),
        longArrayOf(4, 10, 14, 20, 28, 40, 70, 90, 140, 190, 240, 300),
        longArrayOf(5, 13, 19, 27, 37, 53, 93, 120, 187, 253, 320, 400),
        longArrayOf(7, 17, 23, 33, 47, 67, 117, 150, 233, 317, 400, 500),
    )

    fun legacyAmount(stage: Int, index: Int): Long = LEGACY_AMOUNTS.getOrNull(stage - 1)?.getOrNull(index) ?: 0L

    private fun valid(stage: Int) = stage in 1..StageDefinitions.PLANNED_STAGE_COUNT

    fun amount(stage: Int, index: Int): Long {
        if (!valid(stage)) return 0L
        val base = BASE_AMOUNTS.getOrNull(index) ?: return 0L
        return (base * (1 + 0.5 * (stage - 1))).toLong()
    }

    fun total(stage: Int): Long = WAVES.indices.sumOf { amount(stage, it) }

    fun entries(stage: Int): List<Pair<Int, Long>> {
        if (!valid(stage)) return emptyList()
        return WAVES.indices.map { WAVES[it] to amount(stage, it) }
    }

    fun key(stage: Int, wave: Int) = "mithril:stage:$stage:w$wave"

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

    /** Marker written by the v14 ladder migration; once present, [settle] never runs again for this save. */
    const val LADDER_V14_KEY = "migration:milestoneLadderV14"

    /**
     * v13 -> v14: the 12-wave Mithril table (waves up to 10,000) became the 24-wave ladder.
     * Per stage, credit what the old table already paid (its marked `mithril:stage:S:wW` keys), then
     * grant max(0, new-ladder total already reached − already paid) and mark every reached new key.
     * Saves that never went through the 12-wave table (no old Mithril keys) still subtract the old
     * flat 5 × stage awards, like [settle]. Writes [LADDER_V14_KEY]; returns Mithril added now.
     */
    fun migrateLadderV14(save: SaveData): Long {
        if (LADDER_V14_KEY in save.awardedEvents) return 0L
        var granted = 0L
        val stages = (StageDefinitions.ALL.map { it.number } + save.stageBestWave.keys).distinct().sorted()
        for (stage in stages) {
            val best = Stages.best(save, stage)
            val legacyKeys = LEGACY_WAVES.filter { key(stage, it) in save.awardedEvents }
            val alreadyPaid = if (legacyKeys.isNotEmpty()) {
                legacyKeys.sumOf { w -> legacyAmount(stage, LEGACY_WAVES.indexOf(w)) }
            } else oldMilestoneMithrilPaid(save, stage)
            val reached = entries(stage).filter { (w, _) -> w <= best }
            if (reached.isEmpty()) continue
            val newTotal = reached.sumOf { it.second }
            val net = (newTotal - alreadyPaid).coerceAtLeast(0L)
            reached.forEach { (w, _) -> save.awardedEvents += key(stage, w) }
            save.mithril += net
            granted += net
        }
        save.awardedEvents += LADDER_V14_KEY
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
