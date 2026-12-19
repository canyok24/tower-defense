package com.toasteralley.emberwatch.core

import java.util.Locale

/** Reward granted the first time a stage's best wave reaches a milestone. */
data class StageReward(
    val diamonds: Long,
    val ember: Long,
    /** Permanent Ember bonus as a fraction (0.02 = x1.02), stacked multiplicatively. */
    val bountyBonus: Double,
    /** Mithril awarded by GameEvents with this reward (run end). */
    val stones: Long = 0,
)

data class StageMilestone(val wave: Int, val reward: StageReward)

/**
 * One of the stages (5 in the initial build; 25 are planned, released over time).
 * @param unlockWave wave that must be cleared in the PREVIOUS stage to unlock this one (0 for Stage 1)
 * @param fullRewardWave waves cleared at which every reward of this stage has been earned
 */
data class StageDef(
    val number: Int,
    val unlockWave: Int,
    val fullRewardWave: Int,
    val hpMult: Double,
    val damageMult: Double,
    val speedMult: Double,
    val bountyMult: Double,
    val milestones: List<StageMilestone>,
)

/**
 * THE stage table. All stage tuning lives here.
 *
 *  unlockWave(n)     = waveToUnlockNext(n-1): 100 on stages 1-10, 200 on 11-15, 300 on 16-20, 1,000 on 21-25
 *  fullRewardWave(n) = 20,000 for every stage (the FINAL MILESTONE; waves continue endlessly after it)
 *  hpMult(n), damageMult(n) = product of continuity steps (see STAGE_CONTINUITY): wave 1 of stage N+1 is 85% of
 *                      stage N at its unlock wave, so every stage starts clearly harder than the last.
 *  Anchor: the stage 25 wave-20,000 boss (~4.1e18 HP + 50% shield) takes a fully researched tower
 *  (~2.1e14 damage per shot, before crits and Ultimate Weapons) about 30,000 hits (~20 s at 1,500/s).
 *  speedMult(n)      = 1 + 0.03 x (n-1)                      (stage 5: x1.12)
 *  bountyMult(n)       = REWARD_MULTIPLIER[n-1]                 (1.6, 2.9, 4.1, 5.8, 7.9)
 *
 * Milestones: 11 per stage at these fractions of fullRewardWave
 *   (10, 25, 50, 100, 250, 500, 1000, 2500, 5000, 7500, 10000) / 10,000
 * i.e. every stage pays at waves 20, 50, 100, 200, 500, 1000, 2000, 5000, 10,000, 15,000, 20,000; the last
 * one completes the stage's rewards. Play continues past it with no wave limit.
 * Rewards scale by (1 + 0.5 x (n-1)) per stage; bounty bonuses are the same each stage
 * (+14.4% per fully completed stage, ~x1.96 across all 5).
 */
object StageDefinitions {
    /**
     * Ember reward multiplier for each stage (index 0 = Stage 1). Multiplies Ember
     * earned on that stage, on top of shop multipliers (Ember Gain including the
     * in-run cash purchase, packs, research, Enhancement, and milestone bonuses).
     *
     * 1.3.15 replaced the previous 2.2^(n-1) curve
     * (×1.0, ×2.2, ×4.84, ×10.648, ×23.4256).
     */
    val REWARD_MULTIPLIER: DoubleArray = doubleArrayOf(1.6, 2.9, 4.1, 5.8, 7.9)

    fun rewardMultiplier(n: Int): Double =
        REWARD_MULTIPLIER[(n - 1).coerceIn(0, REWARD_MULTIPLIER.lastIndex)]

    fun rewardMultiplierLabel(n: Int): String =
        "Reward multiplier ×${"%.1f".format(Locale.US, rewardMultiplier(n))}"

    /**
     * Initial build ships 5 stages. 25 stages are planned, released over time: raising this constant is
     * all that is needed (same formulas); saves keep per-stage progress for stages above the count.
     */
    const val STAGE_COUNT = 5
    /** Planned stage count (documentation only). */
    const val PLANNED_STAGE_COUNT = 25
    /** Final milestone wave of EVERY stage. Waves continue endlessly after it. */
    const val FINAL_MILESTONE_WAVE = 20_000
    /**
     * Continuity ratio: wave 1 of stage N+1 is this fraction of stage N at its unlock wave, for both
     * mob health and mob damage ("slightly easier than the wave that unlocked it"). It fixes every stage step:
     *   hpMult(N+1)     = hpMult(N)     x 0.85 x hpScale(unlockWave(N)) / hpScale(1)
     *   damageMult(N+1) = damageMult(N) x 0.85 x damageScale(unlockWave(N)) / damageScale(1)
     * With the steeper in-stage curves (health w^1.6087 x 1.0015147^(w-1), damage w^0.8946 x 1.0005916^(w-1);
     * Stage 1 Wave 20,000 ~ 697 quintillion HP and ~ 3.86 billion damage), the health step is about x1,629 on
     * stages 1-10, x5,780 on 11-15, x12,909 on 16-20 and x258,339 on 21-24, and the damage step is about x55.5 on
     * stages 1-10, x109.4 on 11-15, x166.8 on 16-20 and x741.0 on 21-24.
     */
    const val STAGE_CONTINUITY = 0.85

    /** Stage HP multiplier: product of the continuity steps below [n]. */
    fun hpMultFor(n: Int): Double {
        var m = 1.0
        for (k in 1 until n) m = WaveRules.finite(m * STAGE_CONTINUITY * WaveRules.hpScale(waveToUnlockNext(k)) / WaveRules.hpScale(1))
        return WaveRules.finite(m)
    }

    /** Stage damage multiplier: product of the continuity steps below [n]. */
    fun damageMultFor(n: Int): Double {
        var m = 1.0
        for (k in 1 until n) m = WaveRules.finite(m * STAGE_CONTINUITY * WaveRules.damageScale(waveToUnlockNext(k)) / WaveRules.damageScale(1))
        return WaveRules.finite(m)
    }

    /**
     * Best cleared wave needed on stage n to open stage n+1 (n = 1..25; stage 25 is the last):
     * stages 1-10: 100, stages 11-15: 200, stages 16-20: 300, stages 21-25: 1,000.
     */
    fun waveToUnlockNext(stage: Int): Int = when {
        stage <= 10 -> 100
        stage <= 15 -> 200
        stage <= 20 -> 300
        else -> 1_000
    }

    private val MILESTONE_FRACTIONS = intArrayOf(10, 25, 50, 100, 250, 500, 1000, 2500, 5000, 7500, 10000)
    private val BASE_DIAMONDS = longArrayOf(10, 15, 25, 40, 60, 100, 150, 250, 400, 500, 1000)
    private val BASE_EMBER = longArrayOf(2, 4, 6, 10, 20, 35, 50, 80, 120, 160, 300)
    private val BOUNTY_BONUS = doubleArrayOf(0.0, 0.0, 0.0, 0.01, 0.01, 0.01, 0.02, 0.02, 0.02, 0.02, 0.03)

    /** Stage data for any of the [PLANNED_STAGE_COUNT] planned stages (only [STAGE_COUNT] are released). */
    fun planned(n: Int): StageDef = build(n.coerceIn(1, PLANNED_STAGE_COUNT))

    val ALL: List<StageDef> = (1..STAGE_COUNT).map { build(it) }

    private fun build(n: Int): StageDef = run {
        val full = FINAL_MILESTONE_WAVE
        val scale = 1 + 0.5 * (n - 1)
        StageDef(
            number = n,
            unlockWave = if (n == 1) 0 else waveToUnlockNext(n - 1),
            fullRewardWave = full,
            hpMult = hpMultFor(n),
            damageMult = damageMultFor(n),
            speedMult = 1 + 0.03 * (n - 1),
            bountyMult = rewardMultiplier(n),
            milestones = MILESTONE_FRACTIONS.indices.map { i ->
                StageMilestone(
                    wave = (full.toLong() * MILESTONE_FRACTIONS[i] / 10_000).toInt(),
                    reward = StageReward((BASE_DIAMONDS[i] * scale).toLong(), (BASE_EMBER[i] * scale).toLong(), BOUNTY_BONUS[i]),
                )
            },
        )
    }

    fun get(n: Int): StageDef = ALL[(n - 1).coerceIn(0, STAGE_COUNT - 1)]
}

/** Stage progress over a [SaveData]. */
object Stages {
    fun best(save: SaveData, n: Int) = save.stageBestWave[n] ?: 0

    fun isUnlocked(save: SaveData, n: Int, bypass: Boolean = false): Boolean = when {
        n < 1 || n > StageDefinitions.STAGE_COUNT -> false
        n == 1 || bypass || n <= save.legacyUnlockedStage -> true
        else -> best(save, n - 1) >= StageDefinitions.get(n).unlockWave
    }

    /** Stages unlock in order; returns the last unlocked one. */
    fun highestUnlocked(save: SaveData, bypass: Boolean = false): Int {
        var h = 1
        while (h < StageDefinitions.STAGE_COUNT && isUnlocked(save, h + 1, bypass)) h++
        return h
    }

    fun claimed(save: SaveData, n: Int) = save.stageMilestonesClaimed[n] ?: 0
    fun isComplete(save: SaveData, n: Int) = claimed(save, n) >= StageDefinitions.get(n).milestones.size
    fun nextMilestone(save: SaveData, n: Int): StageMilestone? = StageDefinitions.get(n).milestones.getOrNull(claimed(save, n))

    /** Product of every claimed milestone bounty bonus across all stages. */
    fun bountyBonus(save: SaveData): Double {
        var m = 1.0
        for (def in StageDefinitions.ALL) for (i in 0 until claimed(save, def.number)) m *= 1 + def.milestones[i].reward.bountyBonus
        return m
    }

    /**
     * Records [wavesCleared] on stage [n] (a wave counts once it is completed) and
     * pays every newly reached milestone. Returns the total reward paid now.
     */
    fun recordWave(save: SaveData, n: Int, wavesCleared: Int): StageReward {
        if (wavesCleared > best(save, n)) save.stageBestWave[n] = wavesCleared
        val def = StageDefinitions.get(n)
        var d = 0L; var c = 0L; var bonus = 1.0
        var idx = claimed(save, n)
        while (idx < def.milestones.size && def.milestones[idx].wave <= best(save, n)) {
            val r = def.milestones[idx].reward
            d += r.diamonds; c += r.ember; bonus *= 1 + r.bountyBonus
            idx++
        }
        save.stageMilestonesClaimed[n] = idx
        save.gems += d; save.ember += c
        return StageReward(d, c, bonus - 1)
    }
}
