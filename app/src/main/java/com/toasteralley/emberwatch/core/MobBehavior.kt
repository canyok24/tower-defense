package com.toasteralley.emberwatch.core

import kotlin.math.pow

/** How a mob moves while descending. */
/**
 * Every mob travels the straight line from its spawn point to the tower (no lateral motion).
 * DASH_PAUSE only varies speed along that line.
 */
enum class Movement { STRAIGHT, DASH_PAUSE }

/** How a mob hurts the tower. PIERCING ignores half of the tower's defense. */
enum class DamageType { CONTACT, RANGED, PIERCING }

/**
 * Behaviour profile per shape. Difficulty lives here, not in the visuals.
 * Multipliers are relative to the wave's baseline HP/damage/speed.
 */
data class MobProfile(
    val hp: Double,
    val damage: Double,
    val speed: Float,            // fraction of playfield height per second
    val movement: Movement,
    val damageType: DamageType = DamageType.CONTACT,
    val shield: Double = 0.0,    // extra shield pool as a fraction of HP (absorbs first)
    val splits: Boolean = false, // spawns 2 smaller children on death
    val ranged: Boolean = false, // stops at a standoff line and shoots
    val regen: Double = 0.0,     // fraction of max HP regenerated per second
    val bounty: Double = 1.0,      // bounty reward multiplier
    val radius: Float = 0.032f,  // fraction of playfield width
)

object MobProfiles {
    fun of(shape: MobShape): MobProfile = when (shape) {
        MobShape.ELLIPSE -> MobProfile(1.0, 1.0, 0.085f, Movement.STRAIGHT)
        MobShape.ROUNDED_RECT -> MobProfile(1.8, 1.0, 0.065f, Movement.STRAIGHT, bounty = 1.3)
        MobShape.PARALLELOGRAM -> MobProfile(0.8, 0.8, 0.11f, Movement.STRAIGHT)
        MobShape.PENTAGON -> MobProfile(2.2, 1.4, 0.085f, Movement.STRAIGHT, bounty = 1.6)
        MobShape.HEXAGON -> MobProfile(2.5, 1.4, 0.07f, Movement.STRAIGHT, shield = 0.6, bounty = 1.8)
        MobShape.TRAPEZOID -> MobProfile(2.0, 0.9, 0.07f, Movement.STRAIGHT, DamageType.RANGED, ranged = true, bounty = 1.8)
        MobShape.RING -> MobProfile(2.4, 1.2, 0.08f, Movement.STRAIGHT, splits = true, bounty = 1.7)
        MobShape.CRESCENT -> MobProfile(1.6, 1.6, 0.12f, Movement.STRAIGHT, DamageType.PIERCING, bounty = 1.6)
        MobShape.HEPTAGON -> MobProfile(4.0, 2.2, 0.09f, Movement.DASH_PAUSE, bounty = 2.6)
        MobShape.OCTAGON -> MobProfile(6.0, 2.0, 0.06f, Movement.STRAIGHT, shield = 1.0, bounty = 3.0, radius = 0.038f)
        MobShape.CHEVRON -> MobProfile(2.6, 2.4, 0.15f, Movement.DASH_PAUSE, DamageType.PIERCING, bounty = 2.6)
        MobShape.ARROWHEAD -> MobProfile(2.2, 3.0, 0.17f, Movement.STRAIGHT, DamageType.PIERCING, bounty = 2.6)
        MobShape.CROSS -> MobProfile(3.6, 1.6, 0.07f, Movement.STRAIGHT, DamageType.RANGED, ranged = true, bounty = 2.8)
        MobShape.NONAGON -> MobProfile(12.0, 4.0, 0.055f, Movement.STRAIGHT, shield = 1.0, regen = 0.01, bounty = 5.0, radius = 0.045f)
        MobShape.DECAGON -> MobProfile(10.0, 3.5, 0.06f, Movement.STRAIGHT, splits = true, bounty = 5.0, radius = 0.045f)
        MobShape.STAR -> MobProfile(6.0, 2.5, 0.1f, Movement.STRAIGHT, DamageType.RANGED, ranged = true, bounty = 5.0)
        MobShape.CLOVER -> MobProfile(8.0, 3.0, 0.08f, Movement.DASH_PAUSE, splits = true, bounty = 5.0, radius = 0.042f)
        MobShape.HEART -> MobProfile(9.0, 3.0, 0.07f, Movement.STRAIGHT, regen = 0.04, bounty = 5.0, radius = 0.042f)
        MobShape.YIN_YANG -> MobProfile(25.0, 6.0, 0.08f, Movement.STRAIGHT, DamageType.PIERCING, shield = 1.5, regen = 0.02, bounty = 12.0, radius = 0.05f)
        MobShape.SPIRAL -> MobProfile(30.0, 25.0, 0.025f, Movement.STRAIGHT, shield = 0.5, bounty = 0.0, radius = 0.11f)
    }
}

/** Wave composition and scaling. Waves are endless; formulas stay finite in Double. */
object WaveRules {
    const val BOSS_EVERY = 10
    /** Base bounty value of a Spiral Boss before the wave scale. */
    const val BOSS_BASE_REWARD = 50.0

    fun isBossWave(wave: Int, interval: Int = BOSS_EVERY) =
        wave > 0 && interval > 0 && wave % interval == 0

    fun bossInterval(save: SaveData): Int = BossFrequency.interval(save)


    /** Spiral Boss reward = base reward x (wave / 10). */
    fun bossReward(wave: Int): Double = BOSS_BASE_REWARD * (wave / 10.0)

    /** Wave at which the live-mob ceiling is reached. */
    const val MOB_COUNT_CAP_WAVE = 500
    /** Mobs spawned on wave 1. */
    const val MOB_COUNT_FIRST = 6
    /** Most mobs a wave spawns (and the most that are ever alive at once). */
    const val MOB_COUNT_MAX = 100

    /**
     * Mobs per wave: 6 on wave 1, rising smoothly (fast early, gentler later) to 100 at wave 500 and beyond.
     * Roughly: wave 10 = 11, 25 = 16, 50 = 22, 100 = 34, 200 = 53, 350 = 78, 500+ = 100.
     */
    fun mobCount(wave: Int): Int {
        val t = (wave.coerceIn(1, MOB_COUNT_CAP_WAVE) - 1) / (MOB_COUNT_CAP_WAVE - 1).toDouble()
        val n = MOB_COUNT_FIRST + (MOB_COUNT_MAX - MOB_COUNT_FIRST) * t.pow(0.75)
        return Math.round(n).toInt().coerceIn(MOB_COUNT_FIRST, MOB_COUNT_MAX)
    }

    /** Wave exponent of enemy HP (w^0.2577). */
    const val HP_WAVE_EXPONENT = 0.2577
    /** Wave exponent of enemy damage (w^0.2224). */
    const val DAMAGE_WAVE_EXPONENT = 0.2224
    /** Mild per-wave exponential on both, so endless play past wave 20,000 keeps climbing. */
    const val HP_GROWTH = 1.00002
    const val DAMAGE_GROWTH = 1.00002
    /** Boss HP = hpScale x 30 (Spiral profile) x (1 + w/100): about x6,000 at wave 20,000. */
    const val BOSS_HP_WAVE_DIVISOR = 100.0

    /**
     * Baseline HP for an "ellipse" at [wave] (stage multipliers are applied by StageDefinitions):
     *   6 x w^0.2577 x 1.00002^(w-1)
     * Wave 1 = 6 (same as before); wave 100 ~ 20; wave 1,000 ~ 36; wave 20,000 ~ 115 (the stage ladder
     * carries most of the growth, see StageDefinitions). There is no cap: the formula keeps
     * going past a stage's wave-20,000 final milestone and is clamped at [Double.MAX_VALUE] (never Infinity
     * or NaN) so endless runs stay stable.
     */
    fun hpScale(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        return finite(6.0 * w.toDouble().pow(HP_WAVE_EXPONENT) * HP_GROWTH.pow(w - 1.0))
    }

    /** Baseline contact damage for an "ellipse" at [wave]: 4 x w^0.2224 x 1.00002^(w-1); clamped finite. */
    fun damageScale(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        return finite(4.0 * w.toDouble().pow(DAMAGE_WAVE_EXPONENT) * DAMAGE_GROWTH.pow(w - 1.0))
    }

    /** Boss health at [wave] on a stage with HP multiplier [stageHpMult] (Spiral Boss profile x (1 + w/100)); finite. */
    fun bossHealth(wave: Int, stageHpMult: Double): Double =
        finite(hpScale(wave) * MobProfiles.of(MobShape.SPIRAL).hp * stageHpMult * (1 + wave / BOSS_HP_WAVE_DIVISOR))

    /** Boss contact damage at [wave] on a stage with damage multiplier [stageDamageMult]; finite. */
    fun bossDamage(wave: Int, stageDamageMult: Double, enemyDamageScale: Double): Double =
        finite(damageScale(wave) * MobProfiles.of(MobShape.SPIRAL).damage * stageDamageMult * enemyDamageScale)

    /** Clamp to a finite double: NaN -> MAX_VALUE, +/-Infinity -> +/-MAX_VALUE. */
    fun finite(v: Double): Double = when {
        v.isNaN() -> Double.MAX_VALUE
        v > Double.MAX_VALUE -> Double.MAX_VALUE
        v < -Double.MAX_VALUE -> -Double.MAX_VALUE
        else -> v
    }

    /**
     * Veteran traits: because dangerous / boss-level shapes stay locked until high
     * Enhancement, common and mid-tier mobs pick up behaviours as waves climb so late
     * waves stay hard regardless of the pool:
     *   wave >= 40  : +shield (grows to +100% HP by wave 440)
         *   wave >= 200 : regeneration +1%/s (+2%/s from wave 600)
     *   wave >= 300 : contact damage becomes piercing (ignores half of defense)
     *   wave >= 500 : non-ranged mobs split on death
     *   speed       : +0.4%/wave, capped at x1.8 (see speedScale)
     * Profiles that already have a trait keep the stronger value.
     */
    fun veteran(p: MobProfile, wave: Int): MobProfile {
        if (wave < 40) return p
        val shield = (0.25 + (wave - 40) / 400.0 * 0.75).coerceAtMost(1.0)
        return p.copy(
            shield = maxOf(p.shield, shield),
            regen = if (wave >= 600) maxOf(p.regen, 0.02) else if (wave >= 200) maxOf(p.regen, 0.01) else p.regen,
            damageType = if (wave >= 300 && p.damageType == DamageType.CONTACT) DamageType.PIERCING else p.damageType,
            splits = p.splits || (wave >= 500 && !p.ranged),
        )
    }

    fun speedScale(wave: Int): Float = (1f + wave * 0.004f).coerceAtMost(1.8f)

    /** Ember value of a regular ellipse kill, before multipliers. */
    fun bountyScale(wave: Int): Double = 1.0 + wave * 0.08

    /** In-run cash per ellipse kill. */
    fun cashScale(wave: Int): Double = 2.0 + wave * 0.25

    /** Relative spawn weights by tier; mix shifts toward harder tiers as waves climb. */
    fun tierWeights(wave: Int): Map<MobTier, Double> = mapOf(
        MobTier.COMMON to (100.0 - wave * 1.2).coerceAtLeast(8.0),
        MobTier.MID to if (wave >= 3) (wave * 2.0).coerceAtMost(60.0) else 0.0,
        MobTier.DANGEROUS to if (wave >= 12) ((wave - 11) * 1.5).coerceAtMost(50.0) else 0.0,
        MobTier.BOSS_LEVEL to if (wave >= 30) ((wave - 29) * 0.8).coerceAtMost(35.0) else 0.0,
        MobTier.ENDGAME to if (wave >= 75) ((wave - 74) * 0.1).coerceAtMost(6.0) else 0.0,
    )

    /** Picks a shape: wave sets the tier mix, Enhancement level ([EnemyPool]) sets which tiers may appear. */
    fun pickShape(wave: Int, rng: kotlin.random.Random, enhancementLevel: Int = Int.MAX_VALUE): MobShape {
        val allowed = EnemyPool.allowedTiers(enhancementLevel)
        val w = tierWeights(wave).filter { (t, v) -> v > 0 && t in allowed }
            .ifEmpty { mapOf(MobTier.COMMON to 1.0) }
        var roll = rng.nextDouble() * w.values.sum()
        var tier = MobTier.COMMON
        for ((t, weight) in w) { roll -= weight; if (roll <= 0) { tier = t; break } }
        val pool = MobShape.ofTier(tier)
        return pool[rng.nextInt(pool.size)]
    }
}

/**
 * Which normal-mob tiers can spawn, unlocked by Enhancement level (not by wave).
 * Thresholds are constants so they keep working when ENHANCEMENT_CAP rises past 1000.
 *   level 0..1000    : common + mid
 *   level 1001..5000 : + dangerous
 *   level 5001+      : + boss-level + endgame (yin-yang)
 * The Spiral is never in the pool: it only appears as the boss every [BossFrequency]
 * interval waves (10 at research level 0, down to 5 at level 5).
 */
object EnemyPool {
    const val DANGEROUS_UNLOCK_LEVEL = 1001
    const val ALL_UNLOCK_LEVEL = 5001

    fun allowedTiers(enhancementLevel: Int): Set<MobTier> = buildSet {
        add(MobTier.COMMON); add(MobTier.MID)
        if (enhancementLevel >= DANGEROUS_UNLOCK_LEVEL) add(MobTier.DANGEROUS)
        if (enhancementLevel >= ALL_UNLOCK_LEVEL) { add(MobTier.BOSS_LEVEL); add(MobTier.ENDGAME) }
    }

    fun allowedShapes(enhancementLevel: Int): Set<MobShape> =
        allowedTiers(enhancementLevel).flatMap { MobShape.ofTier(it) }.toSet()
}
