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
 *  (~2.1e14 damage per shot, before crits and Ancients) about 30,000 hits (~20 s at 1,500/s).
 *  speedMult(n)      = 1 + 0.03 x (n-1)                      (stage 5: x1.12)
 *  bountyMult(n)       = REWARD_MULTIPLIER[n-1]                 (1.6, 2.9, 4.1, 5.8, 7.9)
 *
 * Milestones: 24 per stage, the same waves for Diamonds/Ember/bonus and for the Mithril table (StageMithril).
 *  20 front-loaded milestones, waves 10, 20, 35, 50, 75, 100, 150, 200, 300, 500, 750, 1,000, 1,500, 2,000,
 *  3,000, 4,000, 5,000, 6,500, 8,000 and 10,000, then every 2,500 waves: 12,500, 15,000, 17,500 and 20,000.
 *  After wave 10,000, Ember and Mithril escalate x2, x2, x2, x3 of wave 10,000; Stage 1 Diamonds go
 *  4,000 -> 6,000 -> 8,000 -> 10,000 -> 20,000. The last one completes the stage's rewards.
 *  Every Workshop unlock gate wave (20 ... 20,000) is one of these 24 waves.
 *  Stage 1 Diamonds: 50 at wave 10, 250 at wave 100, 4,000 at wave 10,000, 20,000 at wave 20,000.
 *  Stage 1 Ember anchors: wave 10 = 20,000, wave 20 = 40,000, wave 50 = 100,000, wave 100 = 250,000.
 *  Ember follows 2,000 x wave up to wave 50 and 100,000 x (wave / 50)^1.3219 after it
 *  (Stage 1 wave 10,000 = 110,102,000 Ember), then the post-10,000 escalation.
 * Rewards scale by (1 + 0.5 x (n-1)) per stage; bounty bonuses are the same each stage and sit on the same
 * waves as before (+14.9% per fully completed stage, ~x2.00 across all 5), so the extra milestones add no bonus.
 * Save v14 realigns stageMilestonesClaimed (an index into this list) from the old 11-milestone ladder.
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
        for (k in 1 until n) m = WaveRules.finite(m * STAGE_CONTINUITY * WaveRules.legacyHpScale(waveToUnlockNext(k)) / WaveRules.legacyHpScale(1))
        return WaveRules.finite(m)
    }

    /** Stage damage multiplier: product of the continuity steps below [n]. */
    fun damageMultFor(n: Int): Double {
        var m = 1.0
        for (k in 1 until n) m = WaveRules.finite(m * STAGE_CONTINUITY * WaveRules.legacyDamageScale(waveToUnlockNext(k)) / WaveRules.legacyDamageScale(1))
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

    /** The 24 milestone waves of every stage (shared with [StageMithril]). */
    val MILESTONE_WAVES = intArrayOf(
        10, 20, 35, 50, 75, 100, 150, 200, 300, 500, 750, 1_000, 1_500, 2_000, 3_000, 4_000, 5_000, 6_500, 8_000, 10_000,
        12_500, 15_000, 17_500, 20_000,
    )
    const val MILESTONES_PER_STAGE = 24
    /** Stage 1 Diamonds, verbatim: 50 at wave 10 up to 4,000 at wave 10,000, then 6,000 / 8,000 / 10,000 / 20,000. */
    private val BASE_DIAMONDS = longArrayOf(
        50, 100, 125, 150, 200, 250, 325, 400, 500, 600, 800, 1_000, 1_250, 1_500, 1_800, 2_150, 2_500, 3_000, 3_500, 4_000,
        6_000, 8_000, 10_000, 20_000,
    )
    /** Stage 1 Ember: anchors 20,000 / 40,000 / 100,000 / 250,000 at waves 10 / 20 / 50 / 100, then the same growth to wave 10,000, then x2, x2, x2, x3. */
    private val BASE_EMBER = longArrayOf(
        20_000, 40_000, 70_000, 100_000, 171_000, 250_000, 427_000, 625_000, 1_068_000, 2_099_000,
        3_587_000, 5_246_000, 8_967_000, 13_116_000, 22_418_000, 32_791_000, 44_041_000, 62_299_000, 81_976_000, 110_102_000,
        220_204_000, 440_408_000, 880_816_000, 2_642_448_000,
    )
    /** Permanent Ember bonus per milestone: same waves and values as the old ladder, 0 on every added wave. */
    private val BOUNTY_BONUS = DoubleArray(MILESTONES_PER_STAGE) { i ->
        when (MILESTONE_WAVES[i]) {
            200, 500, 1_000 -> 0.01
            2_000, 5_000, 10_000, 15_000 -> 0.02
            20_000 -> 0.03
            else -> 0.0
        }
    }

    /** The 11 milestone waves of the pre-v14 ladder (index = old stageMilestonesClaimed position). */
    val LEGACY_MILESTONE_WAVES = intArrayOf(20, 50, 100, 200, 500, 1_000, 2_000, 5_000, 10_000, 15_000, 20_000)

    /** Stage data for any of the [PLANNED_STAGE_COUNT] planned stages (only [STAGE_COUNT] are released). */
    fun planned(n: Int): StageDef = build(n.coerceIn(1, PLANNED_STAGE_COUNT))

    val ALL: List<StageDef> = (1..STAGE_COUNT).map { build(it) }

    private fun build(n: Int): StageDef = run {
        val scale = 1 + 0.5 * (n - 1)
        StageDef(
            number = n,
            unlockWave = if (n == 1) 0 else waveToUnlockNext(n - 1),
            fullRewardWave = FINAL_MILESTONE_WAVE,
            hpMult = hpMultFor(n),
            damageMult = damageMultFor(n),
            speedMult = 1 + 0.03 * (n - 1),
            bountyMult = rewardMultiplier(n),
            milestones = MILESTONE_WAVES.indices.map { i ->
                StageMilestone(
                    wave = MILESTONE_WAVES[i],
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
        save.diamonds += d; save.ember += c
        return StageReward(d, c, bonus - 1)
    }
}
