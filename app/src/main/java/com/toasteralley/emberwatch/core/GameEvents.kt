package com.toasteralley.emberwatch.core

/**
 * Simple data-driven event system that awards Mithril.
 * Engine / run-end code emits [GameEvent]s; [GameEvents.handle] maps each to a [StoneAward] using the
 * tables below. Awards with a non-null [StoneAward.onceKey] are paid at most once per save
 * (persisted in SaveData.awardedEvents); repeatable awards (clearing a multiple of 100 waves) have no key.
 */
sealed interface GameEvent {
    /** Best wave (any stage) went from [oldBest] to [newBest]. */
    data class BestWave(val oldBest: Int, val newBest: Int) : GameEvent
    /** A Spiral Boss died on [stage] (used for the First Spiral Boss achievement; no Mithril). */
    data class BossKill(val stage: Int) : GameEvent
    /** Wave [wave] was cleared in a run (the run has reached wave + 1). Repeatable. */
    data class WaveCleared(val wave: Int) : GameEvent
    /** Milestone #[index] (0-based) of [stage] was paid. */
    data class StageMilestone(val stage: Int, val index: Int) : GameEvent
    /** All milestones of [stage] are complete. */
    data class StageClear(val stage: Int) : GameEvent
    data class Achievement(val achievement: GameAchievement) : GameEvent
}

enum class GameAchievement(val label: String, val stones: Long) {
    FIRST_RUN("First run", 5),
    FIRST_BOSS("First Spiral Boss", 10),
    WAVE_50("Reach wave 50", 15),
    STAGE_2("Unlock Stage 2", 25),
    FIRST_ULTIMATE("Unlock an Ultimate Weapon", 10),
    WORKSHOP_MAXED("Max every Workshop upgrade", 250),
}

data class StoneAward(val stones: Long, val reason: String, val onceKey: String?)

object GameEvents {
    /** Every [WAVE_MILESTONE_STEP] waves of best wave pays [WAVE_MILESTONE_STONES], once each. */
    const val WAVE_MILESTONE_STEP = 100
    const val WAVE_MILESTONE_STONES = 10L
    /**
     * Farmable Mithril: 1 each time a run clears a multiple of [FARM_WAVE_STEP] waves
     * (reaching wave 101, 201, …). Independent of stage and Boss Frequency.
     * Long-term rate: 50 Mithril per 5,000 waves.
     */
    const val FARM_WAVE_STEP = 100
    const val FARM_MITHRIL = 1L
    /** Retired: old flat Mithril per Gem/Ember milestone (5 × stage). Kept so settlement can subtract what was already paid. */
    const val STAGE_MILESTONE_STONES_PER_STAGE = 5L
    /** Stage clear (all milestones): 100 x stage, once per stage. */
    const val STAGE_CLEAR_STONES_PER_STAGE = 100L

    fun awardsFor(e: GameEvent): List<StoneAward> = when (e) {
        is GameEvent.BestWave -> ((e.oldBest / WAVE_MILESTONE_STEP + 1)..(e.newBest / WAVE_MILESTONE_STEP)).map { k ->
            StoneAward(WAVE_MILESTONE_STONES, "Best wave ${k * WAVE_MILESTONE_STEP}", "wave:${k * WAVE_MILESTONE_STEP}")
        }
        is GameEvent.BossKill -> emptyList()   // no longer pays Mithril (was 1 x stage per kill)
        is GameEvent.WaveCleared -> if (e.wave > 0 && e.wave % FARM_WAVE_STEP == 0)
            listOf(StoneAward(FARM_MITHRIL, "Wave ${e.wave}", null)) else emptyList()
        is GameEvent.StageMilestone -> emptyList()   // Mithril moved to StageMithril (per-wave table)
        is GameEvent.StageClear -> listOf(StoneAward(STAGE_CLEAR_STONES_PER_STAGE * e.stage, "Stage ${e.stage} cleared", "stageclear:${e.stage}"))
        is GameEvent.Achievement -> listOf(StoneAward(e.achievement.stones, e.achievement.label, "ach:${e.achievement.name}"))
    }

    /** Applies the awards for [e] to [save]; returns the Mithril actually granted (0 if already awarded). */
    fun handle(save: SaveData, e: GameEvent): Long {
        var total = 0L
        for (a in awardsFor(e)) {
            if (a.onceKey != null && a.onceKey in save.awardedEvents) continue
            a.onceKey?.let { save.awardedEvents += it }
            save.mithril += a.stones
            total += a.stones
        }
        return total
    }

    /** Achievement checks that only need the save. */
    fun checkAchievements(save: SaveData): List<GameEvent> = buildList {
        if (save.totalRuns >= 1) add(GameEvent.Achievement(GameAchievement.FIRST_RUN))
        if (save.bestWave >= 50) add(GameEvent.Achievement(GameAchievement.WAVE_50))
        if (Stages.isUnlocked(save, 2)) add(GameEvent.Achievement(GameAchievement.STAGE_2))
        if (save.uwUnlockOrder.isNotEmpty()) add(GameEvent.Achievement(GameAchievement.FIRST_ULTIMATE))
        if (MasteryLab.maxedWorkshopCount(save) == MasteryLab.TOTAL_WORKSHOP) add(GameEvent.Achievement(GameAchievement.WORKSHOP_MAXED))
    }

    fun handleAll(save: SaveData, events: List<GameEvent>): Long = events.sumOf { handle(save, it) }

    /** Farmable Mithril for clearing waves 1..[wavesCleared] in one run (no one-time awards). */
    fun farmableMithril(wavesCleared: Int): Long =
        if (wavesCleared <= 0) 0L else (wavesCleared / FARM_WAVE_STEP).toLong() * FARM_MITHRIL
}
