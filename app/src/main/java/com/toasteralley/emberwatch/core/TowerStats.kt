package com.toasteralley.emberwatch.core

import kotlin.math.pow

/** Fully resolved tower stats (permanent + in-run workshop levels, perks, research, enhancement). */
data class TowerStats(
    val maxHealth: Double,
    val damage: Double,
    val defense: Double,          // 0..0.9 damage reduction
    val defenseAbs: Double,       // flat reduction after defense %
    val fireRate: Double,         // shots/s
    val critChance: Double,       // may exceed 1 (guaranteed crit)
    val critFactor: Double,
    val superCritChance: Double,  // Gem Perk and Workshop combined: 1-(1-a)(1-b)
    val superCritFactor: Double,  // Gem Perk factor x Workshop factor
    val projectileSpeed: Double,  // playfield heights per second
    val lightSpeed: Boolean,
    val startingCash: Double,
    val enhancement: Double,
    // Assault extras
    val range: Double,
    val damagePerMeter: Double,
    val multishotChance: Double, val multishotTargets: Int,
    val rapidChance: Double, val rapidMult: Double, val rapidDuration: Float,
    val bounceChance: Double, val bounces: Int, val bounceRange: Float,
    val rendPerHit: Double, val rendMax: Double,
    val splashChance: Double, val splashPortion: Double, val splashRadius: Float,
    val trueDamage: Double,
    val burnDps: Double, val burnDuration: Float,
    // Shield extras
    val regenPerSec: Double,      // flat HP per second (Core Repair, scaled like max health), before the ceiling
    val thorns: Double,
    val lifesteal: Double,
    val knockbackChance: Double, val knockbackForce: Double,
    val orbs: Int, val orbDamage: Double, val orbSpeed: Float,
    val shockPeriod: Double, val shockDamage: Double, val shockRadius: Float,
    val deathDefy: Double,
    val wallMaxHp: Double, val wallRebuildSec: Double, val wallRegenPerSec: Double,
    val mineInterval: Double, val mineDamage: Double, val mineRadius: Float, val chargeDropChance: Double,
    // Ledger
    val emberGain: Double, val tribute: Double, val interest: Double,
    val waveStipend: Double, val waveEmber: Double,
    val freeChance: Map<WorkshopTab, Double>,
    val degradeChance: Double, val degradeMaxWaves: Int,
    val forceSkip: Double, val bulkSkip: Double,
    val recoveryAmount: Double, val maxRecovery: Double,
    val parcelChance: Double, val bossParcelChance: Double,
    /** Interest is capped at this many times the wave's base cash (Interest Mastery raises it). */
    val interestCapWaveCash: Double = Upgrade.INTEREST_CAP_WAVE_CASH,
) {
    /** Core Repair after its ceiling: min(flat HP/s, 2.8% of [maxHp] per second). */
    fun effectiveRegen(maxHp: Double = maxHealth) = minOf(regenPerSec, Upgrade.CORE_REPAIR_MAX_FRACTION * maxHp)

    companion object {
        const val BASE_PROJECTILE_SPEED = 1.1
        /** Range Overdrive stops growing here: the field's diagonal is about 2.3, so this already covers all of it. */
        const val MAX_RANGE = 4.0
        const val RAPID_FIRE_SECONDS = 2f
        /** Former tower fire-rate ceiling (1500/s); no longer applied, Fire Rate has no cap. Kept for reference. */
        const val MAX_FIRE_RATE = 1500.0
        /**
         * 1.3.24 crit tuning (Emberforge no longer scales crit factors). Fully researched:
         * crit = (1.5 + 0.15 x 50) x 1.026^40 x 2 (Mastery) ~ x50; super crit = 1 + (2.75 x 2 - 1) x 2 = x10.
         * Retired legacy crit levels are clamped to the same ceilings.
         */
        const val ADV_CRIT_FACTOR_STEP = 1.026
        const val SUPER_CRIT_PERK_STEP = 0.035
        const val MAX_CRIT_FACTOR = 50.0
        const val MAX_SUPER_CRIT_FACTOR = 10.0

        /**
         * Resolution: workshop level = permanent + [runLevels] (in-run, indexed by
         * Upgrade.ordinal). Then perks -> research -> enhancement.
         *
         * Enhancement is a global multiplier:
         *  - magnitude stats (flat HP, damage, regen, plating, thorns, cash/Ember
         *    amounts, interest cap, …) are multiplied by [enh]
         *  - percent / chance bonuses are multiplied by [enh] then clamped to their
         *    existing caps
         *  - factors that start at 1 (Ember Gain, Tribute, Rapid Fire multiplier) scale the
         *    bonus part: 1 + (v − 1) × enh. Crit and super-crit factors are NOT scaled (1.3.24).
         *  - counts and geometry (orb/bounce/target counts, radii, range, periods,
         *    projectile speed, fire-rate cap, knockback distance) stay unscaled
         *
         * Damage-derived values (orb / shock / mine / wall HP, ultimate damage) inherit
         * enhancement from [damage] / [maxHealth] and are not multiplied again.
         */
        fun resolve(save: SaveData, runLevels: IntArray? = null, worldH: Float = GameEngine.DEFAULT_WORLD_H): TowerStats {
            fun lv(u: Upgrade) = (save.level(u) + (runLevels?.get(u.ordinal) ?: 0)).coerceAtMost(WorkshopLabs.effectiveMax(u, save))
            val enh = Enhancement.multiplier(save)
            val p = { d: DiamondPerk -> save.level(d) }
            val r = { rp: ResearchProject -> save.level(rp) }
            val m = { ms: Mastery -> ms.effect(save.level(ms)) }   // Research tab (Mastery)
            /** "Increases how much each level adds": base value + (value(l) - value(0)) x (1 + mastery). */
            fun mastered(u: Upgrade, l: Int, mastery: Mastery) = u.value(0) + (WorkshopLabs.extendedValue(u, l) - u.value(0)) * (1 + m(mastery))
            /** Flat / magnitude: full multiplier. */
            fun mag(x: Double) = x * enh
            /** 0-based percent or chance, then clamp to the existing cap. */
            fun chance(x: Double, cap: Double) = (x * enh).coerceAtMost(cap)
            /** Multiplier that starts at 1: scale the bonus part only. */
            fun factor(x: Double) = 1.0 + (x - 1.0) * enh

            // Same multipliers for Hull Integrity and Core Repair (research, perk, enhancement).
            val healthMult = 1.08.pow(p(DiamondPerk.MULT_HEALTH)) *
                ResearchProject.LAB_HEALTH.effect(r(ResearchProject.LAB_HEALTH)) * enh
            // Overdrive research (completed levels only): 100^(L/1000) per line, existing caps still clamp below.
            fun od(rp: ResearchProject) = Overdrive.of(save, rp)
            val health = mastered(Upgrade.HULL_INTEGRITY, lv(Upgrade.HULL_INTEGRITY), Mastery.HULL_INTEGRITY_MASTERY) * healthMult *
                od(ResearchProject.OD_HULL)
            val dmg = mastered(Upgrade.DAMAGE, lv(Upgrade.DAMAGE), Mastery.DAMAGE_MASTERY) *
                1.08.pow(p(DiamondPerk.MULT_DAMAGE)) *
                ResearchProject.LAB_DAMAGE.effect(r(ResearchProject.LAB_DAMAGE)) * enh * od(ResearchProject.OD_DAMAGE)
            val rawCritChance = Upgrade.CRIT_CHANCE.value(lv(Upgrade.CRIT_CHANCE)) *
                (1 + 0.04 * p(DiamondPerk.MULT_CRIT_RATE)) + 0.005 * p(DiamondPerk.ADV_CRIT_RATE) +
                m(Mastery.CRIT_CHANCE_MASTERY)
            val rawCritFactor = (Upgrade.CRIT_FACTOR.value(lv(Upgrade.CRIT_FACTOR)) +
                0.15 * p(DiamondPerk.CRIT_FACTOR)) * ADV_CRIT_FACTOR_STEP.pow(p(DiamondPerk.ADV_CRIT_FACTOR)) *
                (1 + m(Mastery.CRIT_FACTOR_MASTERY))
            val sc = p(DiamondPerk.SUPER_CRITS)
            val perkSuperChance = chance((0.01 * sc).coerceAtMost(EnhancementCaps.SUPER_CRIT_PERK_CHANCE), EnhancementCaps.SUPER_CRIT_PERK_CHANCE)
            // 1.3.24: Emberforge no longer multiplies crit or super-crit factors.
            val perkSuperFactor = 1.0 + SUPER_CRIT_PERK_STEP * sc
            fun v(u: Upgrade) = WorkshopLabs.extendedValue(u, lv(u))
            fun s2(u: Upgrade) = WorkshopLabs.extendedSecondary(u, lv(u))
            fun mx(a: Double, b: Double) = kotlin.math.max(a, b)
            val wsl = lv(Upgrade.SUPER_CRIT)
            val wsSuperChance = chance(WorkshopLabs.extendedValue(Upgrade.SUPER_CRIT, wsl), EnhancementCaps.SUPER_CRIT_CHANCE)
            val legacySurge = if (wsl > 0) WorkshopLabs.extendedSecondary(Upgrade.SUPER_CRIT, wsl) else 1.0
            val critSurge = WorkshopLabs.extendedValue(Upgrade.CRIT_SURGE, lv(Upgrade.CRIT_SURGE))
            val wsSuperFactor = mx(legacySurge, critSurge)
            val lightSpeed = r(ResearchProject.LIGHT_SPEED_SHOTS) > 0
            val velocityLvl = r(ResearchProject.PROJECTILE_VELOCITY)
            val velocityToRate = if (lightSpeed) 1 + 0.03 * velocityLvl else 1.0
            val fireRate = WorkshopLabs.extendedValue(Upgrade.ATTACK_SPEED, lv(Upgrade.ATTACK_SPEED)) *
                ResearchProject.LAB_ATTACK_SPEED.effect(r(ResearchProject.LAB_ATTACK_SPEED)) * velocityToRate *
                (1 + m(Mastery.ATTACK_SPEED_MASTERY)) * od(ResearchProject.OD_FIRE_RATE)
            val odRange = od(ResearchProject.OD_RANGE)
            val baseRange = GameEngine.rangeRadius(lv(Upgrade.RANGE), worldH)
            val cover = GameEngine.fieldCoverRange(worldH)
            val range = if (odRange == 1.0) baseRange else (baseRange * odRange).coerceAtMost(maxOf(baseRange, cover))
            return TowerStats(
                maxHealth = health,
                damage = dmg,
                defense = chance(v(Upgrade.BARRIER) * od(ResearchProject.OD_BARRIER) + m(Mastery.BARRIER_MASTERY), EnhancementCaps.BARRIER),
                defenseAbs = mag(v(Upgrade.PLATING) * (1 + m(Mastery.PLATING_MASTERY))),
                fireRate = fireRate,   // no tower fire-rate ceiling: Fire Rate upgrades forever
                critChance = mag(rawCritChance),
                critFactor = rawCritFactor.coerceIn(1.0, MAX_CRIT_FACTOR),
                superCritChance = 1 - (1 - perkSuperChance) * (1 - wsSuperChance),
                superCritFactor = (1 + (perkSuperFactor * wsSuperFactor - 1) * (1 + m(Mastery.SUPER_CRIT_MASTERY))).coerceIn(1.0, MAX_SUPER_CRIT_FACTOR),
                projectileSpeed = if (lightSpeed) Double.POSITIVE_INFINITY
                    else BASE_PROJECTILE_SPEED * ResearchProject.PROJECTILE_VELOCITY.effect(velocityLvl),
                lightSpeed = lightSpeed,
                startingCash = mag(ResearchProject.STARTING_CASH.effect(r(ResearchProject.STARTING_CASH))),
                enhancement = enh,
                range = range,
                damagePerMeter = mag(v(Upgrade.FIRESTRIKE)),
                // 1.3.58: Chain Barrage / Firestorm / Ricochet / Echo Reach / Slagmelt carry their own trigger
                // (chance or per-hit) so they work on a fresh save. Retired legacy lines stay compatible and are
                // combined so that every new level still adds: chances combine independently, amounts add.
                // 1.3.64: Chain Barrage extra shots are guaranteed: extra shots = level (L0 none, +1 per level).
                // No chance roll, and the retired legacy extra-target line no longer adds chance or targets.
                multishotChance = if (v(Upgrade.CHAIN_BARRAGE) > 0.0) 1.0 else 0.0,
                multishotTargets = v(Upgrade.CHAIN_BARRAGE).toInt().coerceAtLeast(0),
                // 1.3.59: Firestorm Chance (the former retired burst-chance line) alone sets the trigger chance:
                // 0% at L0, 5% at L1 up to 50% at L85 (1.3.63), plus +0.1% per Firestorm Chance Extension research level (up to +20%), capped at 50%.
                rapidChance = (chance(v(Upgrade.RAPID_FIRE), EnhancementCaps.RAPID_CHANCE) +
                    Upgrade.FIRESTORM_CHANCE_RESEARCH_PER_LEVEL *
                    r(ResearchProject.RAPID_FIRE_EXT).coerceIn(0, Upgrade.FIRESTORM_CHANCE_RESEARCH_LEVELS))
                    .let { combined -> if (combined > Upgrade.FIRESTORM_CHANCE_BASE_MAX) maxOf(Upgrade.FIRESTORM_CHANCE_BASE_MAX, chance(v(Upgrade.RAPID_FIRE), EnhancementCaps.RAPID_CHANCE)) else combined },
                rapidMult = Upgrade.firestormSpeed(lv(Upgrade.FIRESTORM)),
                rapidDuration = v(Upgrade.FIRESTORM).toFloat(),
                bounceChance = Upgrade.combineChances(
                    Upgrade.combineChances(chance(v(Upgrade.BOUNCE_SHOT), EnhancementCaps.BOUNCE_CHANCE), chance(s2(Upgrade.RICOCHET), 1.0)),
                    chance(s2(Upgrade.ECHO_REACH), 1.0)),
                bounces = (s2(Upgrade.BOUNCE_SHOT) + lv(Upgrade.RICOCHET)).toInt(),
                bounceRange = v(Upgrade.ECHO_REACH).toFloat(),
                rendPerHit = chance(v(Upgrade.REND_ARMOR), EnhancementCaps.REND_PER_HIT) + mag(s2(Upgrade.SHRED_ARMOR)),
                rendMax = mag(s2(Upgrade.REND_ARMOR) + v(Upgrade.SHRED_ARMOR)),
                splashChance = mag(v(Upgrade.SPLASH)),
                splashPortion = mag(s2(Upgrade.SPLASH)),
                splashRadius = (0.12 + 0.002 * lv(Upgrade.SPLASH)).toFloat(),
                trueDamage = (v(Upgrade.TRUE_DAMAGE) * Upgrade.trueDamageEmberforgeFactor(enh)).coerceAtMost(EnhancementCaps.TRUE_DAMAGE),
                burnDps = v(Upgrade.BURN), burnDuration = s2(Upgrade.BURN).toFloat(),
                regenPerSec = v(Upgrade.CORE_REPAIR) * healthMult * (1 + m(Mastery.CORE_REPAIR_MASTERY)) * od(ResearchProject.OD_REPAIR),
                thorns = mag(v(Upgrade.COUNTERFIRE)),
                lifesteal = chance(v(Upgrade.DRAIN), EnhancementCaps.LIFESTEAL),
                knockbackChance = chance(v(Upgrade.REPULSE), EnhancementCaps.KNOCKBACK_CHANCE),
                knockbackForce = mx(s2(Upgrade.REPULSE), v(Upgrade.IMPACT)),
                orbs = v(Upgrade.SATELLITES).toInt(), orbDamage = dmg * s2(Upgrade.SATELLITES),
                orbSpeed = v(Upgrade.SATELLITE_SPIN).toFloat(),
                shockPeriod = v(Upgrade.PULSE), shockDamage = dmg * s2(Upgrade.PULSE),
                shockRadius = v(Upgrade.PULSE_REACH).toFloat(),
                deathDefy = chance(v(Upgrade.LAST_STAND), EnhancementCaps.DEATH_DEFY),
                wallMaxHp = health * v(Upgrade.FORTIFICATION),
                wallRebuildSec = v(Upgrade.RECONSTRUCTION), wallRegenPerSec = s2(Upgrade.RECONSTRUCTION),
                mineInterval = v(Upgrade.CHARGES),
                mineDamage = dmg * mx(s2(Upgrade.CHARGES), v(Upgrade.CHARGE_YIELD)),
                mineRadius = v(Upgrade.CHARGE_BLAST).toFloat(),
                chargeDropChance = chance(v(Upgrade.CHARGE_DROP), EnhancementCaps.PARCEL),
                emberGain = factor(v(Upgrade.BOUNTY_GAIN) * od(ResearchProject.OD_EMBER) * (1 + m(Mastery.BOUNTY_GAIN_MASTERY))),
                tribute = factor(v(Upgrade.TRIBUTE) * od(ResearchProject.OD_TRIBUTE) * (1 + m(Mastery.TRIBUTE_MASTERY))),
                interest = chance(v(Upgrade.INTEREST) * od(ResearchProject.OD_INTEREST), EnhancementCaps.INTEREST) + m(Mastery.INTEREST_MASTERY),
                waveStipend = mag(v(Upgrade.WAVE_STIPEND)),
                waveEmber = mag(v(Upgrade.WAVE_BOUNTY)),
                interestCapWaveCash = mag(v(Upgrade.INTEREST_CAP) * (1 + 0.05 * save.level(Mastery.INTEREST_MASTERY))),
                freeChance = WorkshopTab.entries.associateWith {
                    val u = Upgrade.freeUpgradeFor(it)
                    val raw = v(u).coerceAtMost(WorkshopLabs.FREE_CHANCE_WORKSHOP_CAP) + WorkshopLabs.freeChanceResearchBonus(u, save)
                    chance(raw, EnhancementCaps.FREE_CHANCE)
                },

                degradeChance = chance(v(Upgrade.D_WAVE), EnhancementCaps.DEGRADE_CHANCE),
                degradeMaxWaves = s2(Upgrade.D_WAVE).toInt() + m(Mastery.D_WAVE_MASTERY).toInt(),
                forceSkip = chance(v(Upgrade.ENEMY_FORCE_SKIP), EnhancementCaps.SKIP),
                bulkSkip = chance(v(Upgrade.ENEMY_BULK_SKIP), EnhancementCaps.SKIP),
                recoveryAmount = chance(v(Upgrade.RECOVERY_AMOUNT), EnhancementCaps.RECOVERY_AMOUNT),
                maxRecovery = chance(v(Upgrade.MAX_RECOVERY), EnhancementCaps.MAX_RECOVERY),
                parcelChance = chance(v(Upgrade.PARCEL_CHANCE), EnhancementCaps.PARCEL),
                bossParcelChance = chance(v(Upgrade.BOSS_PARCEL), EnhancementCaps.PARCEL),
            )
        }
    }
}

/** Existing hard caps applied after Enhancement scales a percent or chance bonus. */
object EnhancementCaps {
    const val BARRIER = 0.9
    const val LIFESTEAL = 0.05
    const val DEATH_DEFY = 0.3
    const val KNOCKBACK_CHANCE = 0.5
    const val INTEREST = 0.10
    const val FREE_CHANCE = 0.95
    const val DEGRADE_CHANCE = 0.5
    const val RECOVERY_AMOUNT = 0.5
    const val MAX_RECOVERY = 1.0
    const val MULTISHOT_CHANCE = 0.5
    /** Firestorm Chance ceiling (1.3.59: was 0.25); combined base + research max is 0.50. */
    const val RAPID_CHANCE = 1.0
    const val BOUNCE_CHANCE = 0.5
    const val TRUE_DAMAGE = 1.0
    const val REND_PER_HIT = 0.2
    const val REND_MAX = 2.0
    const val SKIP = 1.0
    const val PARCEL = 1.0
    const val SUPER_CRIT_CHANCE = 0.4
    const val SUPER_CRIT_PERK_CHANCE = 0.5
    const val CRIT_CHANCE = 0.90
}
