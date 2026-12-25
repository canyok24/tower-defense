package com.toasteralley.emberwatch.core

/**
 * The single hook point between play and the Warbands / Hearth Festivals systems: gameplay and purchases report
 * here, and Festival Missions plus weekly Warband Contracts move forward. It also pays shop purchases into the
 * player's balances.
 */
object LiveProgress {
    /** Weekly Warband contribution points per action. */
    const val POINTS_PER_WAVE = 1
    const val POINTS_PER_BOSS = 5
    const val POINTS_PER_RUN = 10

    private fun now() = System.currentTimeMillis()

    /** One played wave was cleared and the run is now on [reached]. Waves jumped by Rift Leap are not counted. */
    fun waveCleared(save: SaveData, reached: Int, nowMs: Long = now()) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.WAVES_CLEARED, 1, nowMs)
        bestWave(save, reached, nowMs)
        Warbands.recordContractProgress(save.warbandState, WarbandContractKind.TOTAL_WAVES_CLEARED, 1, nowMs)
        Warbands.contribute(save.warbandState, POINTS_PER_WAVE, nowMs)
    }

    fun bossFelled(save: SaveData, nowMs: Long = now()) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.BOSSES_FELLED, 1, nowMs)
        Warbands.recordContractProgress(save.warbandState, WarbandContractKind.SHARED_BOSS_KILLS, 1, nowMs)
        Warbands.contribute(save.warbandState, POINTS_PER_BOSS, nowMs)
    }

    fun mobsDefeated(save: SaveData, count: Int, nowMs: Long = now()) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.MOBS_DEFEATED, count.toLong(), nowMs)
    }

    /** A run ended on [waveReached]. */
    fun runFinished(save: SaveData, waveReached: Int, nowMs: Long = now()) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.RUNS_FINISHED, 1, nowMs)
        bestWave(save, waveReached, nowMs)
        Warbands.recordContractProgress(save.warbandState, WarbandContractKind.RUN_MILESTONES, 1, nowMs)
        Warbands.contribute(save.warbandState, POINTS_PER_RUN, nowMs)
    }

    private fun bestWave(save: SaveData, wave: Int, nowMs: Long) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.BEST_WAVE, wave.toLong(), nowMs)
    }

    /** Workshop, in-run Workshop, Ultimate and Emberforge levels bought. */
    fun upgradesBought(save: SaveData, levels: Int, nowMs: Long = now()) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.UPGRADES_BOUGHT, levels.toLong(), nowMs)
    }

    fun gemsSpent(save: SaveData, gems: Long, nowMs: Long = now()) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.GEMS_SPENT, gems, nowMs)
    }

    fun researchCompleted(save: SaveData, levels: Int, nowMs: Long = now()) {
        HearthFestivals.recordProgress(save.festivalState, FestivalMissionKind.RESEARCH_COMPLETED, levels.toLong(), nowMs)
    }

    /** Pays every pending Festival Shop and Guild Shop reward into the save's balances. Returns true when anything was paid. */
    fun drainRewards(save: SaveData): Boolean {
        val f = save.festivalState.pendingRewards
        val g = save.warbandState.pendingRewards
        if (f.isEmpty && g.isEmpty) return false
        save.gems += f.gems + g.gems
        save.mithril += f.mithril + g.mithril
        save.ember += (f.embers + g.embers).toDouble()
        save.rerollShards += f.rerollShards
        f.gems = 0; f.mithril = 0; f.rerollShards = 0; f.embers = 0
        g.gems = 0; g.mithril = 0; g.embers = 0
        return true
    }
}
