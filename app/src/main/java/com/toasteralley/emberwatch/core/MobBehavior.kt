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
    val radius: Float = 0.032f,  // fraction of playfield width (1.3.44 compact sizes, see MobSize)
    val eliteTier: EliteTier = EliteTier.NONE, // Repulse negation tier (Dec 22, 2026)
)

/**
 * Elite tier of a mob: the chance it shrugs off a Repulse push, rolled once per Repulse push event.
 * Plain mobs and the boss are NONE (the boss keeps its existing push distance x0.2 and nothing else changes).
 */
enum class EliteTier(val repulseNegateChance: Double) {
    NONE(0.0),
    LOW(0.05),
    MID(0.15),
    HIGH(0.30);

    companion object {
        /** Low tier: the wave-500 dangerous group plus the four earlier ability mobs (shield, ranged, splits, piercing). */
        const val LOW_NEGATE = 0.05   // = LOW.repulseNegateChance
        /** Mid tier: the wave-750 boss-level group. */
        const val MID_NEGATE = 0.15
        /** High tier: the Double octagon elite (and Hollow Eye later). */
        const val HIGH_NEGATE = 0.30
    }
}

object MobProfiles {
    fun of(shape: MobShape): MobProfile = when (shape) {
        MobShape.ELLIPSE -> MobProfile(1.0, 1.0, 0.085f, Movement.STRAIGHT, radius = MobSize.radius(MobShape.ELLIPSE))   // Trooper
        MobShape.ROUNDED_RECT -> MobProfile(1.8, 1.0, 0.065f, Movement.STRAIGHT, bounty = 1.3, radius = MobSize.radius(MobShape.ROUNDED_RECT))
        MobShape.PARALLELOGRAM -> MobProfile(0.8, 0.8, 0.11f, Movement.STRAIGHT, radius = MobSize.radius(MobShape.PARALLELOGRAM))
        MobShape.PENTAGON -> MobProfile(2.2, 1.4, 0.085f, Movement.STRAIGHT, bounty = 1.6, radius = MobSize.radius(MobShape.PENTAGON))
        MobShape.HEXAGON -> MobProfile(2.5, 1.4, 0.07f, Movement.STRAIGHT, shield = 0.6, bounty = 1.8, radius = MobSize.radius(MobShape.HEXAGON), eliteTier = EliteTier.LOW)
        MobShape.TRAPEZOID -> MobProfile(3.2, 1.2, 0.065f, Movement.STRAIGHT, bounty = 1.8, radius = MobSize.radius(MobShape.TRAPEZOID), eliteTier = EliteTier.LOW)   // Suppressor: Suppressing Beam
        MobShape.RING -> MobProfile(3.6, 1.2, 0.075f, Movement.STRAIGHT, bounty = 1.7, radius = MobSize.radius(MobShape.RING), eliteTier = EliteTier.LOW)   // Detonator: close-range burst
        MobShape.CRESCENT -> MobProfile(3.0, 2.0, 0.10f, Movement.STRAIGHT, DamageType.PIERCING, bounty = 1.6, radius = MobSize.radius(MobShape.CRESCENT), eliteTier = EliteTier.LOW)   // Sniper: edge laser charge shot
        MobShape.HEPTAGON -> MobProfile(0.7, 0.8, 0.16f, Movement.STRAIGHT, radius = MobSize.radius(MobShape.HEPTAGON), eliteTier = EliteTier.LOW)   // Scout: small and fast
        MobShape.OCTAGON -> MobProfile(6.0, 2.0, 0.05f, Movement.STRAIGHT, bounty = 3.0, radius = MobSize.radius(MobShape.OCTAGON), eliteTier = EliteTier.LOW)   // Crusher: big, slow, high HP
        MobShape.CHEVRON -> MobProfile(2.6, 2.4, 0.07f, Movement.STRAIGHT, DamageType.RANGED, ranged = true, bounty = 2.6, radius = MobSize.radius(MobShape.CHEVRON), eliteTier = EliteTier.LOW)   // Archer: ranged
        MobShape.ARROWHEAD -> MobProfile(2.2, 1.2, 0.07f, Movement.STRAIGHT, bounty = 2.6, radius = MobSize.radius(MobShape.ARROWHEAD), eliteTier = EliteTier.LOW)   // Cleric: heal aura
        MobShape.CROSS -> MobProfile(3.6, 1.6, 0.07f, Movement.STRAIGHT, DamageType.RANGED, ranged = true, bounty = 2.8, radius = MobSize.radius(MobShape.CROSS), eliteTier = EliteTier.LOW)
        MobShape.NONAGON -> MobProfile(12.0, 4.0, 0.055f, Movement.STRAIGHT, shield = 1.0, bounty = 5.0, radius = MobSize.radius(MobShape.NONAGON), eliteTier = EliteTier.MID)   // Shatterer
        MobShape.DECAGON -> MobProfile(10.0, 3.5, 0.06f, Movement.STRAIGHT, bounty = 5.0, radius = MobSize.radius(MobShape.DECAGON), eliteTier = EliteTier.MID)   // Sovereign Warlord: Haste-Core
        MobShape.STAR -> MobProfile(14.0, 4.0, 0.06f, Movement.STRAIGHT, bounty = 5.0, radius = MobSize.radius(MobShape.STAR), eliteTier = EliteTier.MID)   // Centurion: Unstoppable March
        MobShape.CLOVER -> MobProfile(8.0, 3.0, 0.08f, Movement.DASH_PAUSE, splits = true, bounty = 5.0, radius = MobSize.radius(MobShape.CLOVER), eliteTier = EliteTier.MID)
        MobShape.HEART -> MobProfile(9.0, 3.0, 0.07f, Movement.STRAIGHT, regen = 0.04, bounty = 5.0, radius = MobSize.radius(MobShape.HEART), eliteTier = EliteTier.MID)
        MobShape.YIN_YANG -> MobProfile(25.0, 6.0, 0.08f, Movement.STRAIGHT, DamageType.PIERCING, shield = 1.5, regen = 0.02, bounty = 12.0, radius = MobSize.radius(MobShape.YIN_YANG), eliteTier = EliteTier.HIGH)
        MobShape.SPIRAL -> MobProfile(30.0, 25.0, 0.025f, Movement.STRAIGHT, shield = 0.5, bounty = 0.0, radius = MobSize.radius(MobShape.SPIRAL))
        // Hollow Eye: elite-level health (Double octagon is x25 with a x1.5 shield), x8 damage per beam, hovers at range.
        MobShape.HOLLOW_EYE -> MobProfile(HollowEye.HP_MULT, HollowEye.DAMAGE_MULT, 0.06f, Movement.STRAIGHT, DamageType.RANGED,
            ranged = true, bounty = 12.0, radius = MobSize.radius(MobShape.HOLLOW_EYE), eliteTier = EliteTier.HIGH)
    }
}

/**
 * 1.3.44 compact mob sizes. Every mob is drawn and hit-tested with its profile radius, so shrinking the radius here
 * shrinks the outline, the hit / collision radius, targeting reach and splash reach together.
 *
 * Baseline: every mob is 42% of its pre-1.3.44 radius (the compact sizing option 3 shown earlier), which puts a
 * medium common mob at about 0.19x the tower radius and the boss at about 0.66x. The larger, higher-rank
 * regulars that used to be drawn bigger (six-point star 0.038, nested pentagons / hexagons 0.042, nonagon / decagon
 * 0.045, the elite 0.05) shrink more the bigger they were, so the size spread between ranks is compressed and no regular mob,
 * even at the LARGE size tier (1.25x), is bigger than about 0.30x the tower radius. Sizes only: HP, damage, speed
 * and rewards are untouched.
 */
object MobSize {
    /** Uniform baseline shrink applied to every mob (42% of the old size). */
    const val BASELINE = 0.42f
    /**
     * Multiplier from the pre-1.3.44 radius to the current one, by the shape's old size: the bigger the old mob, the
     * more it shrinks (0.032 -> 42%, 0.038 -> 40%, 0.042 -> 38%, 0.045 -> 35%, elite 0.05 -> 32%). The boss keeps the
     * 42% baseline (about 0.66x the tower).
     */
    /** Radius before 1.3.44 (fraction of playfield width), kept for tests and comparison. */
    fun legacyRadius(shape: MobShape): Float = when (shape) {
        MobShape.OCTAGON -> 0.038f
        MobShape.NONAGON, MobShape.DECAGON -> 0.045f
        MobShape.CLOVER, MobShape.HEART -> 0.042f
        MobShape.YIN_YANG -> 0.05f
        MobShape.SPIRAL -> 0.11f
        MobShape.HOLLOW_EYE -> 0.05f
        else -> 0.032f
    }

    fun scale(shape: MobShape): Float {
        if (shape == MobShape.SPIRAL) return BASELINE
        return when (legacyRadius(shape)) {
            0.038f -> 0.40f
            0.042f -> 0.38f
            0.045f -> 0.35f
            0.05f -> 0.32f
            else -> BASELINE
        }
    }

    /** Current radius (fraction of playfield width) before the size-tier multiplier. */
    fun radius(shape: MobShape): Float {
        val boss = legacyRadius(MobShape.SPIRAL) * BASELINE
        return when (shape) {
            // Size ladder (Dec 26, 2026): Boss biggest; Legendaries a little smaller than the Boss (87.5%);
            // Elites a little smaller than the Legendaries (72.5% of the Boss), still well above Crusher.
            // Nonagon, decagon, nested octagons, nested hexagons and double octagon share one uniform big-mob radius (the Boss radius).
            MobShape.NONAGON, MobShape.DECAGON, MobShape.STAR, MobShape.HEART, MobShape.YIN_YANG, MobShape.SPIRAL -> boss * BIG_SHAPE_OF_BOSS
            MobShape.CRESCENT, MobShape.TRAPEZOID, MobShape.RING -> boss * ELITE_OF_BOSS
            // Common / Advanced regulars are bumped up a little so the uniform thin outline leaves an open interior.
            MobShape.ELLIPSE -> legacyRadius(shape) * scale(shape) * SMALL_MOB_BUMP
            // Scout, Archer, Cleric: about 17% bigger than the shared small-mob bump (preview about 19.7 px, still below Crusher).
            MobShape.HEPTAGON, MobShape.CHEVRON, MobShape.ARROWHEAD -> legacyRadius(shape) * scale(shape) * SMALL_MOB_BUMP * SCOUT_ARCHER_CLERIC_BUMP
            MobShape.OCTAGON -> legacyRadius(shape) * scale(shape) * CRUSHER_BUMP
            else -> legacyRadius(shape) * scale(shape)
        }
    }

    const val LEGENDARY_OF_BOSS = 0.875f
    const val BIG_SHAPE_OF_BOSS = 1.0f
    const val ELITE_OF_BOSS = 0.725f
    const val SMALL_MOB_BUMP = 1.45f
    const val CRUSHER_BUMP = 1.15f
    const val SCOUT_ARCHER_CLERIC_BUMP = 1.17f

    /** Elite and Legendary roster mobs keep one fixed size so the ladder holds at every spawn. */
    fun fixedTier(shape: MobShape): Boolean = shape in setOf(
        MobShape.NONAGON, MobShape.DECAGON, MobShape.STAR, MobShape.HEART, MobShape.YIN_YANG,
        MobShape.CRESCENT, MobShape.TRAPEZOID, MobShape.RING,
    )
}

/** Wave composition and scaling. Waves are endless; formulas stay finite in Double. */
object WaveRules {
    const val BOSS_EVERY = 10
    /** Base bounty value of a Boss before the wave scale. */
    const val BOSS_BASE_REWARD = 50.0

    fun isBossWave(wave: Int, interval: Int = BOSS_EVERY) =
        wave > 0 && interval > 0 && wave % interval == 0

    fun bossInterval(save: SaveData): Int = BossFrequency.interval(save)


    /** Boss reward = base reward x (wave / 10). */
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

    /** Wave exponent of enemy HP (w^1.6087). */
    const val HP_WAVE_EXPONENT = 1.6087
    /** Wave exponent of enemy damage (w^0.8946). */
    const val DAMAGE_WAVE_EXPONENT = 0.8946
    /** Mild per-wave exponential on HP, so endless play past wave 20,000 keeps climbing. */
    const val HP_GROWTH = 1.0015147
    /** Mild per-wave exponential on mob damage, so endless play past wave 20,000 keeps climbing. */
    const val DAMAGE_GROWTH = 1.0005916
    /** Boss HP = hpScale x 30 (Spiral profile) x (1 + w/100): about x6,000 at wave 20,000. */
    const val BOSS_HP_WAVE_DIVISOR = 100.0

    /**
     * Baseline HP for a Trooper at [wave] (stage multipliers are applied by StageDefinitions).
     * Dec 26, 2026: waves 1-[TOWER_FOLLOW_UNTIL] follow The Tower's Tier 1 enemy health curve x [TOWER_EASE]
     * (1% easier than The Tower): wave 1 ~ 2.33, wave 100 ~ 4,321, wave 1,000 ~ 735 million.
     * From wave [TOWER_FOLLOW_UNTIL] to wave 20,000 the previous curve's shape carries the value up to the
     * unchanged Stage 1 Wave 20,000 anchor ~ 697 quintillion (6.97e20); see [towerEasedCurve].
     * (the stage ladder multiplies on top, see StageDefinitions). Past wave 20,000 Hell scaling keeps
     * climbing and is clamped at [Double.MAX_VALUE] (never Infinity or NaN) so endless runs stay stable.
     */
    fun hpScale(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        if (w > HELL_START_WAVE) return hellScale(hpScale(HELL_START_WAVE), w)
        return finite(towerEasedCurve(w, hp = true))
    }

    /**
     * Baseline contact damage for a Trooper at [wave]; clamped finite.
     * Dec 26, 2026: waves 1-[TOWER_FOLLOW_UNTIL] follow The Tower's Tier 1 enemy attack curve x [TOWER_EASE]
     * (1% easier than The Tower): wave 1 ~ 1.16, wave 100 ~ 399, wave 1,000 ~ 478K.
     * From wave [TOWER_FOLLOW_UNTIL] to wave 20,000 the previous curve's shape carries the value up to the
     * unchanged Stage 1 Wave 20,000 anchor ~ 3.86 billion (Boss x25 ~ 96.5 billion); see [towerEasedCurve].
     */
    fun damageScale(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        if (w > HELL_START_WAVE) return hellScale(damageScale(HELL_START_WAVE), w)
        return finite(towerEasedCurve(w, hp = false))
    }

    /** Emberwatch enemy stats are The Tower's Tier 1 curve made 1% easier (Dec 26, 2026). */
    const val TOWER_EASE = 0.99
    /** Last wave that follows The Tower's curve exactly (x [TOWER_EASE]); after it the curve bends to the wave-20,000 anchor. */
    const val TOWER_FOLLOW_UNTIL = 1_000

    /** Previous Emberwatch HP curve (before Dec 26, 2026): 6 x w^1.6087 x 1.0015147^(w-1). Kept for the late-wave anchor and tail shape. */
    fun legacyHpScale(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        return finite(6.0 * w.toDouble().pow(HP_WAVE_EXPONENT) * HP_GROWTH.pow(w - 1.0))
    }

    /** Previous Emberwatch damage curve (before Dec 26, 2026): 4 x w^0.8946 x 1.0005916^(w-1). Kept for the late-wave anchor and tail shape. */
    fun legacyDamageScale(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        return finite(4.0 * w.toDouble().pow(DAMAGE_WAVE_EXPONENT) * DAMAGE_GROWTH.pow(w - 1.0))
    }

    private fun fl(w: Int, d: Int): Double = (w / d).toDouble()

    /** The Tower's Tier 1 per-wave enemy health multiplier (Towerstats enemy stats formula). */
    fun towerHealthWaveMult(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        var n = 1 + .04 * fl(w, 5) + .05 * fl(w, 10) + .06 * fl(w, 25) + .08 * fl(w, 50) + .12 * fl(w, 100) +
            .15 * fl(w, 200) + .35 * fl(w, 900) + .1 * fl(w, 60) + .18 * fl(w, 72) + .2 * fl(w, 83) +
            .21 * fl(w, 94) + .1 * fl(w, 107)
        n *= 1.035.pow(fl(w, 30))
        n *= 1.02.pow(fl(w, 60))
        n *= 1.025.pow(fl(w, 72))
        n *= 1.03.pow(fl(w, 83))
        n *= 1.03.pow(fl(w, 94))
        n *= 1.02.pow(fl(w, 100))
        n *= 1.02.pow(fl(w, 107))
        n *= 1.03.pow(fl(w, 200))
        n *= 1.06.pow(fl(w, 400))
        n *= 1.15.pow(fl(w, 900))
        n *= 1.15.pow(fl(w, 1024))
        n *= 1.11.pow(fl(w, 139))
        n *= 1.11.pow(fl(w, 182))
        n *= 1.13.pow(fl(w, 241))
        n *= 1.13.pow(fl(w, 332))
        return n
    }

    /** The Tower's Tier 1 per-wave enemy attack multiplier (Towerstats enemy stats formula). */
    fun towerAttackWaveMult(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        var r = 1 + .02 * fl(w, 5) + .025 * fl(w, 10) + .012 * fl(w, 25) + .017 * fl(w, 50) + .02 * fl(w, 100) +
            .025 * fl(w, 200) + .02 * fl(w, 900)
        r *= 1.005.pow(fl(w, 30))
        r *= 1.01.pow(fl(w, 72))
        r *= 1.01.pow(fl(w, 83))
        r *= 1.01.pow(fl(w, 94))
        r *= 1.01.pow(fl(w, 107))
        r *= 1.02.pow(fl(w, 200))
        r *= 1.02.pow(fl(w, 400))
        r *= 1.035.pow(fl(w, 900))
        r *= 1.05.pow(fl(w, 1024))
        r *= 1.03.pow(fl(w, 241))
        r *= 1.03.pow(fl(w, 332))
        return r
    }

    /** The Tower Tier 1 basic enemy health at [wave]: (0.05 w^2.13 + 0.8 w + 1.5) x health wave multiplier. Wave 1 = 2.35. */
    fun towerHealth(wave: Int): Double {
        val w = wave.coerceAtLeast(1).toDouble()
        return (.05 * w.pow(2.13) + .8 * w + 1.5) * towerHealthWaveMult(wave)
    }

    /** The Tower Tier 1 basic enemy attack at [wave]: (0.021 w^2.007 + 0.16 w + 1.07) x attack wave multiplier x 0.94. Wave 1 ~ 1.176. */
    fun towerAttack(wave: Int): Double {
        val w = wave.coerceAtLeast(1).toDouble()
        return (.021 * w.pow(2.007) + .16 * w + 1.07) * towerAttackWaveMult(wave) * .94
    }

    /**
     * Dec 26, 2026 wave curve (waves 1..20,000):
     *  - waves 1..[TOWER_FOLLOW_UNTIL]: The Tower's Tier 1 value x [TOWER_EASE];
     *  - waves [TOWER_FOLLOW_UNTIL]..20,000: join value x (legacy(w) / legacy(join)) ^ a, where a is chosen so
     *    wave 20,000 lands exactly on the previous curve's wave-20,000 value (HP ~ 6.97e20, damage ~ 3.86e9).
     *    The tail keeps the previous curve's shape, stays strictly increasing, and meets the anchor exactly.
     */
    fun towerEasedCurve(wave: Int, hp: Boolean): Double {
        val w = wave.coerceAtLeast(1)
        val tower: (Int) -> Double = if (hp) ::towerHealth else ::towerAttack
        val legacy: (Int) -> Double = if (hp) ::legacyHpScale else ::legacyDamageScale
        if (w <= TOWER_FOLLOW_UNTIL) return TOWER_EASE * tower(w)
        val join = TOWER_EASE * tower(TOWER_FOLLOW_UNTIL)
        val anchor = legacy(HELL_START_WAVE)
        if (w >= HELL_START_WAVE) return anchor
        val a = kotlin.math.ln(anchor / join) / kotlin.math.ln(legacy(HELL_START_WAVE) / legacy(TOWER_FOLLOW_UNTIL))
        return join * (legacy(w) / legacy(TOWER_FOLLOW_UNTIL)).pow(a)
    }

    /** Past this wave, enemy health and damage double every [HELL_DOUBLE_EVERY_WAVES] waves (smooth per wave). */
    const val HELL_START_WAVE = 20_000
    /** Waves per doubling of enemy health and damage after [HELL_START_WAVE]. */
    const val HELL_DOUBLE_EVERY_WAVES = 50.0

    /**
     * [base] (the wave-20,000 value) x 2^((w - 20,000) / 50), computed in log space so a huge wave gives
     * [Double.MAX_VALUE] instead of Infinity, and never NaN.
     */
    fun hellScale(base: Double, wave: Int): Double {
        if (!base.isFinite()) return finite(base)
        val doublings = (wave - HELL_START_WAVE) / HELL_DOUBLE_EVERY_WAVES
        val log10v = kotlin.math.log10(base) + doublings * kotlin.math.log10(2.0)
        if (log10v >= kotlin.math.log10(Double.MAX_VALUE)) return Double.MAX_VALUE
        return finite(base * 2.0.pow(doublings))
    }

    /** Product of finite or overflowing factors, clamped to [Double.MAX_VALUE]; NaN becomes MAX_VALUE. */
    /**
     * Dec 22, 2026 Repulse erosion (mob side only): share of the Workshop part of the Repulse chance that still
     * applies at [wave]. 1.0 through wave 10,000, falling linearly to 0.2 at wave 50,000, flat after that.
     */
    fun repulseWorkshopShare(wave: Int): Double = when {
        wave <= 10_000 -> 1.0
        wave >= 50_000 -> 0.2
        else -> 1.0 - 0.8 * (wave - 10_000) / 40_000.0
    }

    fun finiteProduct(vararg factors: Double): Double {
        var p = 1.0
        for (f in factors) {
            p *= f
            // An intermediate overflow would swallow a later factor below 1 (Infinity x 0.12 stays Infinity).
            if (!p.isFinite()) return logProduct(factors)
        }
        return finite(p)
    }

    /** Product in log space, for when the plain product overflows; clamped to [Double.MAX_VALUE], never NaN. */
    private fun logProduct(factors: DoubleArray): Double {
        var lg = 0.0
        var neg = false
        for (f in factors) {
            if (f.isNaN()) return Double.MAX_VALUE
            if (f == 0.0) return 0.0
            if (f < 0) neg = !neg
            lg += kotlin.math.log10(kotlin.math.abs(f))
        }
        val v = if (lg >= kotlin.math.log10(Double.MAX_VALUE)) Double.MAX_VALUE else 10.0.pow(lg)
        return finite(if (neg) -v else v)
    }

    /** Sum clamped to [Double.MAX_VALUE] (two clamped values can add up past it). */
    fun finiteSum(a: Double, b: Double): Double = finite(a + b)

    /** Boss health at [wave] on a stage with HP multiplier [stageHpMult] (Boss profile x (1 + w/100)); finite. */
    fun bossHealth(wave: Int, stageHpMult: Double): Double =
        finiteProduct(hpScale(wave), MobProfiles.of(MobShape.SPIRAL).hp, stageHpMult, 1 + wave / BOSS_HP_WAVE_DIVISOR)

    /** Boss contact damage at [wave] on a stage with damage multiplier [stageDamageMult]; finite. */
    fun bossDamage(wave: Int, stageDamageMult: Double, enemyDamageScale: Double): Double =
        finiteProduct(damageScale(wave), MobProfiles.of(MobShape.SPIRAL).damage, stageDamageMult, enemyDamageScale)

    /** Clamp to a finite double: NaN -> MAX_VALUE, +/-Infinity -> +/-MAX_VALUE. */
    fun finite(v: Double): Double = when {
        v.isNaN() -> Double.MAX_VALUE
        v > Double.MAX_VALUE -> Double.MAX_VALUE
        v < -Double.MAX_VALUE -> -Double.MAX_VALUE
        else -> v
    }

    /**
     * Veteran traits: common and mid-tier mobs pick up behaviours as waves climb so late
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

    /** Cash adjustment so Emberwatch is not a direct copy of The Tower and lines up with the 1%-easier waves (Dec 26, 2026). */
    const val TOWER_CASH_ADJUST = 1.01

    /**
     * The Tower's base in-run Cash value of an enemy spawned on [wave] (fandom Currency/Cash table):
     * $1 on waves 1-9, +$1 every 10 waves up to $20 on waves 190-219, then +$1 every 20 waves
     * (wave 300 = 25, 500 = 35, 1,000 = 60, 2,000 = 110, 5,000 = 260). Endless: keeps stepping forever.
     */
    fun towerCashBase(wave: Int): Double {
        val w = wave.coerceAtLeast(1)
        if (w < 190) return 1.0 + w / 10
        if (w < 220) return 20.0
        return 20.0 + (w - 220) / 20 + 1
    }

    /**
     * In-run cash per Trooper kill: The Tower's base enemy cash value x [TOWER_CASH_ADJUST] (1% above The Tower).
     * Wave-end cash (x3), boss cash (x25) and skipped-wave loot all read this, so they follow the same curve.
     * Before Dec 26, 2026 this was 2.0 + wave x 0.25.
     */
    fun cashScale(wave: Int): Double = towerCashBase(wave) * TOWER_CASH_ADJUST

    /** Relative spawn weights by roster tier; the mix shifts toward harder tiers as waves climb. */
    fun rosterTierWeights(wave: Int): Map<RosterTier, Double> = mapOf(
        RosterTier.COMMON to (100.0 - wave * 0.6).coerceAtLeast(20.0),
        RosterTier.ADVANCED to if (wave >= EnemyPool.ADVANCED_UNLOCK_WAVE) ((wave - EnemyPool.ADVANCED_UNLOCK_WAVE + 1) * 1.2).coerceAtMost(45.0) else 0.0,
        RosterTier.ELITE to if (wave >= EnemyPool.ELITE_UNLOCK_WAVE) ((wave - EnemyPool.ELITE_UNLOCK_WAVE + 1) * 0.6).coerceAtMost(30.0) else 0.0,
        RosterTier.LEGENDARY to if (wave >= EnemyPool.LEGENDARY_UNLOCK_WAVE) ((wave - EnemyPool.LEGENDARY_UNLOCK_WAVE + 1) * 0.3).coerceAtMost(15.0) else 0.0,
    )

    /** Relative spawn weights by tier; mix shifts toward harder tiers as waves climb. */
    fun tierWeights(wave: Int): Map<MobTier, Double> = mapOf(
        MobTier.COMMON to (100.0 - wave * 1.2).coerceAtLeast(8.0),
        MobTier.MID to if (wave >= 3) (wave * 2.0).coerceAtMost(60.0) else 0.0,
        MobTier.DANGEROUS to if (wave >= 12) ((wave - 11) * 1.5).coerceAtMost(50.0) else 0.0,
        MobTier.BOSS_LEVEL to if (wave >= 30) ((wave - 29) * 0.8).coerceAtMost(35.0) else 0.0,
        MobTier.ENDGAME to if (wave >= 75) ((wave - 74) * 0.1).coerceAtMost(6.0) else 0.0,
    )

    /** Picks a shape: the wave sets both the tier mix and which tiers may appear ([EnemyPool]). */
    fun pickShape(wave: Int, rng: kotlin.random.Random): MobShape {
        val tiers = EnemyPool.allowedRosterTiers(wave)
        val w = rosterTierWeights(wave).filter { (t, v) -> v > 0 && t in tiers }
            .ifEmpty { mapOf(RosterTier.COMMON to 1.0) }
        var roll = rng.nextDouble() * w.values.sum()
        var tier = RosterTier.COMMON
        for ((t, weight) in w) { roll -= weight; if (roll <= 0) { tier = t; break } }
        val pool = RosterMob.pool(tier)
        return pool[rng.nextInt(pool.size)].shape
    }
}

/**
 * Which roster tiers can spawn as regular wave mobs, unlocked by wave (the same on every stage):
 *   wave < 25        : Common (Trooper, Scout, Crusher)
 *   wave >= 25       : + Advanced (Archer, Cleric)
 *   wave >= 60       : + Elite (Sniper, Suppressor, Detonator)
 *   wave >= 100      : + Legendary (Shatterer, Sovereign Warlord, Centurion)
 * The Boss (Advanced) is never in the pool: it only appears as the wave boss every [BossFrequency] interval.
 * Retired shapes and the Hollow Eye are never in the pool either.
 */
object EnemyPool {
    const val ADVANCED_UNLOCK_WAVE = 25
    const val ELITE_UNLOCK_WAVE = 60
    const val LEGENDARY_UNLOCK_WAVE = 100

    fun allowedRosterTiers(wave: Int): Set<RosterTier> = buildSet {
        add(RosterTier.COMMON)
        if (wave >= ADVANCED_UNLOCK_WAVE) add(RosterTier.ADVANCED)
        if (wave >= ELITE_UNLOCK_WAVE) add(RosterTier.ELITE)
        if (wave >= LEGENDARY_UNLOCK_WAVE) add(RosterTier.LEGENDARY)
    }

    fun allowedShapes(wave: Int): Set<MobShape> =
        allowedRosterTiers(wave).flatMap { RosterMob.pool(it) }.map { it.shape }.toSet()

    /** Legacy view of the old shape tiers still present in the allowed roster shapes (kept for older callers). */
    fun allowedTiers(wave: Int): Set<MobTier> = allowedShapes(wave).map { it.tier }.toSet()
}
