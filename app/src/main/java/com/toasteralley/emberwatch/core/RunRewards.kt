package com.toasteralley.emberwatch.core

/** Meta rewards applied when a run ends (bounty are banked live by the engine host). */
object RunRewards {
    /**
     * Updates the global best wave (used by menu / research gates) and the stage's
     * best cleared wave, paying any newly reached stage milestones.
     * @param waveReached the wave the run was on when it ended (that wave is not cleared)
     */
    fun applyRunEnd(save: SaveData, waveReached: Int, stage: Int): StageReward {
        val oldBest = save.bestWave
        save.totalRuns++
        LiveProgress.runFinished(save, waveReached)
        if (waveReached > save.bestWave) save.bestWave = waveReached
        val wasComplete = Stages.isComplete(save, stage)
        val r = Stages.recordWave(save, stage, (waveReached - 1).coerceAtLeast(0))
        // Stone events: best-wave milestones, stage clear, achievements; Mithril stage table is separate.
        val events = ArrayList<GameEvent>()
        events += GameEvent.BestWave(oldBest, save.bestWave)
        if (!wasComplete && Stages.isComplete(save, stage)) events += GameEvent.StageClear(stage)
        events += GameEvents.checkAchievements(save)
        val stageMithril = StageMithril.grantReached(save, stage)
        save.lifetime.stageMithrilEarned += stageMithril
        val stones = GameEvents.handleAll(save, events) + stageMithril
        return r.copy(stones = stones)
    }
}
