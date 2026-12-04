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
        const val RAPID_FIRE_SECONDS = 2f
        /** Tower fire-rate ceiling after research (workshop alone reaches 40/s). */
        const val MAX_FIRE_RATE = 60.0

        /**
         * Resolution: workshop level = permanent + [runLevels] (in-run, indexed by
         * Upgrade.ordinal). Then perks -> research -> enhancement. Enhancement scales
         * health, damage (and everything derived from damage: orbs, shockwave, mines,
         * ultimates), the crit / super-crit bonus parts. Percent stats keep their caps.
         */
        fun resolve(save: SaveData, runLevels: IntArray? = null): TowerStats {
            fun lv(u: Upgrade) = (save.level(u) + (runLevels?.get(u.ordinal) ?: 0)).coerceAtMost(WorkshopLabs.effectiveMax(u, save))
            val enh = Enhancement.multiplier(save.enhancement)
            val p = { d: DiamondPerk -> save.level(d) }
            val r = { rp: ResearchProject -> save.level(rp) }
            val m = { ms: Mastery -> ms.effect(save.level(ms)) }   // Research tab (Mastery)
            /** "Increases how much each level adds": base value + (value(l) - value(0)) x (1 + mastery). */
            fun mastered(u: Upgrade, l: Int, mastery: Mastery) = u.value(0) + (WorkshopLabs.extendedValue(u, l) - u.value(0)) * (1 + m(mastery))

            // Same multipliers for Hull Integrity and Core Repair (research, perk, enhancement).
            val healthMult = 1.08.pow(p(DiamondPerk.MULT_HEALTH)) *
                ResearchProject.LAB_HEALTH.effect(r(ResearchProject.LAB_HEALTH)) * enh
            val health = mastered(Upgrade.HULL_INTEGRITY, lv(Upgrade.HULL_INTEGRITY), Mastery.HULL_INTEGRITY_MASTERY) * healthMult
            val dmg = mastered(Upgrade.DAMAGE, lv(Upgrade.DAMAGE), Mastery.DAMAGE_MASTERY) *
                1.08.pow(p(DiamondPerk.MULT_DAMAGE)) *
                ResearchProject.LAB_DAMAGE.effect(r(ResearchProject.LAB_DAMAGE)) * enh
            val critChance = Upgrade.CRIT_CHANCE.value(lv(Upgrade.CRIT_CHANCE)) *
                (1 + 0.04 * p(DiamondPerk.MULT_CRIT_RATE)) + 0.005 * p(DiamondPerk.ADV_CRIT_RATE) +
                m(Mastery.CRIT_CHANCE_MASTERY)
            val rawCritFactor = (Upgrade.CRIT_FACTOR.value(lv(Upgrade.CRIT_FACTOR)) +
                0.15 * p(DiamondPerk.CRIT_FACTOR)) * 1.05.pow(p(DiamondPerk.ADV_CRIT_FACTOR)) *
                (1 + m(Mastery.CRIT_FACTOR_MASTERY))
            val sc = p(DiamondPerk.SUPER_CRITS)
            val perkSuperChance = (0.01 * sc).coerceAtMost(0.5)
            val perkSuperFactor = if (sc > 0) 1 + (1.0 + 0.25 * sc) * enh else 1.0
            fun v(u: Upgrade) = WorkshopLabs.extendedValue(u, lv(u))
            fun s2(u: Upgrade) = WorkshopLabs.extendedSecondary(u, lv(u))
            fun mx(a: Double, b: Double) = kotlin.math.max(a, b)
            val wsl = lv(Upgrade.SUPER_CRIT)
            val wsSuperChance = WorkshopLabs.extendedValue(Upgrade.SUPER_CRIT, wsl)
            val legacySurge = if (wsl > 0) WorkshopLabs.extendedSecondary(Upgrade.SUPER_CRIT, wsl) else 1.0
            val critSurge = WorkshopLabs.extendedValue(Upgrade.CRIT_SURGE, lv(Upgrade.CRIT_SURGE))
            val wsSuperFactor = 1 + (mx(legacySurge, critSurge) - 1) * enh
            val lightSpeed = r(ResearchProject.LIGHT_SPEED_SHOTS) > 0
            val velocityLvl = r(ResearchProject.PROJECTILE_VELOCITY)
            val velocityToRate = if (lightSpeed) 1 + 0.03 * velocityLvl else 1.0
            val fireRate = WorkshopLabs.extendedValue(Upgrade.ATTACK_SPEED, lv(Upgrade.ATTACK_SPEED)) *
                ResearchProject.LAB_ATTACK_SPEED.effect(r(ResearchProject.LAB_ATTACK_SPEED)) * velocityToRate *
                (1 + m(Mastery.ATTACK_SPEED_MASTERY))
            return TowerStats(
                maxHealth = health,
                damage = dmg,
                defense = (v(Upgrade.BARRIER) + m(Mastery.BARRIER_MASTERY)).coerceAtMost(0.9),
                defenseAbs = v(Upgrade.PLATING) * (1 + m(Mastery.PLATING_MASTERY)),
                fireRate = fireRate.coerceAtMost(MAX_FIRE_RATE),
                critChance = critChance,
                critFactor = 1 + (rawCritFactor - 1) * enh,
                superCritChance = 1 - (1 - perkSuperChance) * (1 - wsSuperChance),
                superCritFactor = 1 + (perkSuperFactor * wsSuperFactor - 1) * (1 + m(Mastery.SUPER_CRIT_MASTERY)),
                projectileSpeed = if (lightSpeed) Double.POSITIVE_INFINITY
                    else BASE_PROJECTILE_SPEED * ResearchProject.PROJECTILE_VELOCITY.effect(velocityLvl),
                lightSpeed = lightSpeed,
                startingCash = ResearchProject.STARTING_CASH.effect(r(ResearchProject.STARTING_CASH)),
                enhancement = enh,
                range = v(Upgrade.RANGE),
                damagePerMeter = v(Upgrade.FIRESTRIKE),
                multishotChance = v(Upgrade.MULTISHOT),
                multishotTargets = mx(s2(Upgrade.MULTISHOT), v(Upgrade.CHAIN_BARRAGE)).toInt(),
                rapidChance = v(Upgrade.RAPID_FIRE), rapidMult = s2(Upgrade.RAPID_FIRE),
                rapidDuration = v(Upgrade.FIRESTORM).toFloat(),
                bounceChance = v(Upgrade.BOUNCE_SHOT),
                bounces = mx(s2(Upgrade.BOUNCE_SHOT), v(Upgrade.RICOCHET)).toInt(),
                bounceRange = v(Upgrade.ECHO_REACH).toFloat(),
                rendPerHit = v(Upgrade.REND_ARMOR),
                rendMax = mx(s2(Upgrade.REND_ARMOR), v(Upgrade.SHRED_ARMOR)),
                splashChance = v(Upgrade.SPLASH), splashPortion = s2(Upgrade.SPLASH),
                splashRadius = (0.12 + 0.002 * lv(Upgrade.SPLASH)).toFloat(),
                trueDamage = v(Upgrade.TRUE_DAMAGE),
                burnDps = v(Upgrade.BURN), burnDuration = s2(Upgrade.BURN).toFloat(),
                regenPerSec = v(Upgrade.CORE_REPAIR) * healthMult * (1 + m(Mastery.CORE_REPAIR_MASTERY)),
                thorns = v(Upgrade.COUNTERFIRE),
                lifesteal = v(Upgrade.DRAIN),
                knockbackChance = v(Upgrade.REPULSE), knockbackForce = mx(s2(Upgrade.REPULSE), v(Upgrade.IMPACT)),
                orbs = v(Upgrade.SATELLITES).toInt(), orbDamage = dmg * s2(Upgrade.SATELLITES),
                orbSpeed = v(Upgrade.SATELLITE_SPIN).toFloat(),
                shockPeriod = v(Upgrade.PULSE), shockDamage = dmg * s2(Upgrade.PULSE),
                shockRadius = v(Upgrade.PULSE_REACH).toFloat(),
                deathDefy = v(Upgrade.LAST_STAND),
                wallMaxHp = health * v(Upgrade.FORTIFICATION),
                wallRebuildSec = v(Upgrade.RECONSTRUCTION), wallRegenPerSec = s2(Upgrade.RECONSTRUCTION),
                mineInterval = v(Upgrade.CHARGES),
                mineDamage = dmg * mx(s2(Upgrade.CHARGES), v(Upgrade.CHARGE_YIELD)),
                mineRadius = v(Upgrade.CHARGE_BLAST).toFloat(),
                chargeDropChance = v(Upgrade.CHARGE_DROP),
                emberGain = v(Upgrade.BOUNTY_GAIN) * (1 + m(Mastery.BOUNTY_GAIN_MASTERY)),
                tribute = v(Upgrade.TRIBUTE) * (1 + m(Mastery.TRIBUTE_MASTERY)),
                interest = v(Upgrade.INTEREST) + m(Mastery.INTEREST_MASTERY),
                waveStipend = v(Upgrade.WAVE_STIPEND),
                waveEmber = v(Upgrade.WAVE_BOUNTY),
                interestCapWaveCash = v(Upgrade.INTEREST_CAP) * (1 + 0.05 * save.level(Mastery.INTEREST_MASTERY)),
                freeChance = WorkshopTab.entries.associateWith { v(Upgrade.freeUpgradeFor(it)) },
                degradeChance = v(Upgrade.ENEMY_DEGRADE), degradeMaxWaves = s2(Upgrade.ENEMY_DEGRADE).toInt() + m(Mastery.ENEMY_DEGRADE_MASTERY).toInt(),
                forceSkip = v(Upgrade.ENEMY_FORCE_SKIP), bulkSkip = v(Upgrade.ENEMY_BULK_SKIP),
                recoveryAmount = v(Upgrade.RECOVERY_AMOUNT), maxRecovery = v(Upgrade.MAX_RECOVERY),
                parcelChance = v(Upgrade.PARCEL_CHANCE), bossParcelChance = v(Upgrade.BOSS_PARCEL),
            )
        }
    }
}
