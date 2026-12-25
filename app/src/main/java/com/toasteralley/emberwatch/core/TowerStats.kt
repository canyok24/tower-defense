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
    /**
     * Dec 22, 2026 Repulse erosion: the Workshop part of [knockbackChance] (Workshop Repulse
     * chance), which erodes with the wave, and the Repulse Research bonus, which is added in full at every wave.
     */
    val knockbackWorkshopChance: Double = knockbackChance, val knockbackResearchBonus: Double = 0.0,
    val orbs: Int, val orbDamage: Double, val orbSpeed: Float,
    val shockPeriod: Double, val shockDamage: Double, val shockRadius: Float,
    val deathDefy: Double,
    val wallMaxHp: Double, val wallRebuildSec: Double, val wallRegenPerSec: Double,
    val mineInterval: Double, val mineDamage: Double, val mineRadius: Float, val chargeDropChance: Double,
    // Ledger
    val emberGain: Double, val tribute: Double, val interest: Double,
    val waveStipend: Double, val waveEmber: Double,
    val freeChance: Map<WorkshopTab, Double>,
    /** Overflow past the 85% Free Assault/Shield/Vault cap pays bonus wave-end cash (share of wave cash). */
    val freeOverflowCashBonus: Map<WorkshopTab, Double> = emptyMap(),
    val degradeChance: Double, val degradeMaxWaves: Int,
    val forceSkip: Double, val bulkSkip: Double,
    val recoveryAmount: Double, val maxRecovery: Double,
    val parcelChance: Double, val bossParcelChance: Double,
    /** Interest is capped at this many times the wave's base cash (Interest Mastery raises it). */
    val interestCapWaveCash: Double = Upgrade.INTEREST_CAP_WAVE_CASH,
    // ------------------------------------------------------------------ 1.3.63 dead-level fixes
    /** Ashdrop / Boss Ashdrop heal even with Rekindle at 0: at least this share of max health (Rekindle Cap L0 = 10%). */
    val parcelHealFloor: Double = 0.0,
    /** Boss Ashdrop past its 100% chance (L80): boss ashdrops heal this multiple of the normal ashdrop. */
    val bossParcelMult: Double = 1.0,
    /** Rekindle Cap past a 100% cap (L90): extra wave-end cash, as a share of the wave's base cash. */
    val rekindleCapOverflow: Double = 0.0,
    /**
     * Heirlooms: aggregate Super Crit / Ultimate Damage multiplier from unlocked heirlooms (already
     * folded into [superCritFactor]). GameEngine applies it to ultimate damage hits.
     */
    val heirloomUltimateMult: Double = 1.0,
) {
    /**
     * Core Repair after its ceiling. Up to 2.8% of [maxHp] per second it is the flat rate. Above the ceiling
     * (Core Repair far ahead of Hull Integrity) 1.3.63 keeps it growing slowly and without bound:
     * ceiling x (1 + CORE_REPAIR_OVER_CEILING_GAIN x ln(rate / ceiling)).
     */
    fun effectiveRegen(maxHp: Double = maxHealth): Double {
        val ceiling = Upgrade.CORE_REPAIR_MAX_FRACTION * maxHp
        if (regenPerSec <= ceiling || ceiling <= 0.0) return minOf(regenPerSec, ceiling)
        return ceiling * (1.0 + CORE_REPAIR_OVER_CEILING_GAIN * kotlin.math.ln(regenPerSec / ceiling))
    }

    companion object {
        /** 1.3.63: Core Repair growth past its 2.8% ceiling (logarithmic in how far past the ceiling the rate is). */
        const val CORE_REPAIR_OVER_CEILING_GAIN = 0.10
        /** 1.3.63: Distance past the level that covers the whole field adds this much tower damage per level. */
        const val RANGE_PAST_COVER_DAMAGE_PER_LEVEL = 0.0025
        /** 1.3.63: Rekindle / Rekindle Cap past a 100% heal: +2% of the wave's base cash per extra percent. */
        const val REKINDLE_OVERFLOW_CASH_PER_PERCENT = 0.02
        /** Boss Ashdrop reaches 100% at L80; later levels raise the heal instead. */
        const val BOSS_PARCEL_FULL_LEVEL = 80
        const val BASE_PROJECTILE_SPEED = 1.1
        const val RAPID_FIRE_SECONDS = 2f
        /** Former tower fire-rate ceiling (1500/s). Since the Dec 23, 2026 redesign the sustained Strike Rate cap is StrikeRate.SUSTAINED_CAP (198/s). */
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
         * Enhancement (Emberforge) multiplies output only (Dec 20, 2026):
         *  - output stats (damage, max HP, regen, plating, Firestrike, cash/Ember
         *    per wave, interest cap, starting cash) are multiplied by [enh]
         *  - percent / chance stats are NOT multiplied by Emberforge; they keep their
         *    existing caps
         *  - factors that start at 1 (Ember Gain, Tribute) scale the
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
            fun mastered(u: Upgrade, l: Int, mastery: Mastery) = u.value(0) + (WorkshopLabs.researchValue(u, l) - u.value(0)) * (1 + m(mastery))
            /** Flat / magnitude: full multiplier. */
            fun mag(x: Double) = x * enh
            /** 0-based percent or chance, clamped to the existing cap. Dec 20, 2026: never multiplied by Emberforge. */
            fun chance(x: Double, cap: Double) = x.coerceAtMost(cap)
            /**
             * 1.3.63: past the base max level, Research Bay levels keep adding their growth on top of
             * the capped value, so no Research Bay level is lost to the old cap.
             */
            fun pastCap(u: Upgrade, capped: Double, raw: Double): Double {
                val l = lv(u)
                if (l <= u.maxLevel) return capped
                return capped + (raw - WorkshopLabs.researchValue(u, u.maxLevel)).coerceAtLeast(0.0)
            }
            /** Multiplier that starts at 1: scale the bonus part only. */
            fun factor(x: Double) = 1.0 + (x - 1.0) * enh

            // Same multipliers for Hull Integrity and Core Repair (research, perk, enhancement).
            val healthMult = 1.08.pow(p(DiamondPerk.MULT_HEALTH)) *
                ResearchProject.LAB_HEALTH.effect(r(ResearchProject.LAB_HEALTH)) * enh
            // Overdrive research (completed levels only): 100^(L/1000) per line, existing caps still clamp below.
            fun od(rp: ResearchProject) = Overdrive.of(save, rp)
            val health = mastered(Upgrade.HULL_INTEGRITY, lv(Upgrade.HULL_INTEGRITY), Mastery.HULL_INTEGRITY_MASTERY) * healthMult *
                od(ResearchProject.OD_HULL)
            // 1.3.63: Distance past its Workshop cap (L200 since Dec 18, 2026; was L90), where the whole field is already
            // covered, adds +0.25% tower damage per level.
            val rangePastCover = (lv(Upgrade.RANGE) - Upgrade.RANGE.maxLevel).coerceAtLeast(0)
            val odRange = od(ResearchProject.OD_RANGE)
            val baseRange = GameEngine.rangeRadius(lv(Upgrade.RANGE), worldH)
            val rangeCap = GameEngine.strikeDistanceCap(worldH)
            val range = (baseRange * odRange).coerceAtMost(rangeCap)
            val odRangeOverflow = ((baseRange * odRange) / rangeCap - 1.0).coerceAtLeast(0.0)
            val dmg = mastered(Upgrade.DAMAGE, lv(Upgrade.DAMAGE), Mastery.DAMAGE_MASTERY) *
                (1.0 + RANGE_PAST_COVER_DAMAGE_PER_LEVEL * rangePastCover) *
                WorkshopLabs.uncappedResearchMultiplier(Upgrade.DAMAGE, save) *
                1.08.pow(p(DiamondPerk.MULT_DAMAGE)) *
                ResearchProject.LAB_DAMAGE.effect(r(ResearchProject.LAB_DAMAGE)) * enh * od(ResearchProject.OD_DAMAGE)
            val baseCritChance = Upgrade.CRIT_CHANCE.value(lv(Upgrade.CRIT_CHANCE))
            val multCritPerk = p(DiamondPerk.MULT_CRIT_RATE)
            val rawCritChance = baseCritChance +
                (if (multCritPerk == 0) 0.0 else maxOf(baseCritChance, 0.001) * 0.04 * multCritPerk) +
                0.005 * p(DiamondPerk.ADV_CRIT_RATE) + m(Mastery.CRIT_CHANCE_MASTERY)
            val rawCritFactor = (Upgrade.CRIT_FACTOR.value(lv(Upgrade.CRIT_FACTOR)) +
                0.15 * p(DiamondPerk.CRIT_FACTOR)) * ADV_CRIT_FACTOR_STEP.pow(p(DiamondPerk.ADV_CRIT_FACTOR)) *
                (1 + m(Mastery.CRIT_FACTOR_MASTERY))
            val sc = p(DiamondPerk.SUPER_CRITS)
            val perkSuperChance = chance((0.01 * sc).coerceAtMost(EnhancementCaps.SUPER_CRIT_PERK_CHANCE), EnhancementCaps.SUPER_CRIT_PERK_CHANCE)
            // 1.3.24: Emberforge no longer multiplies crit or super-crit factors.
            val perkSuperFactor = 1.0 + SUPER_CRIT_PERK_STEP * sc
            fun v(u: Upgrade) = WorkshopLabs.researchValue(u, lv(u))
            fun s2(u: Upgrade) = WorkshopLabs.researchSecondary(u, lv(u))
            fun mx(a: Double, b: Double) = kotlin.math.max(a, b)
            val wsl = lv(Upgrade.SUPER_CRIT)
            val wsSuperChance = chance(WorkshopLabs.researchValue(Upgrade.SUPER_CRIT, wsl), EnhancementCaps.SUPER_CRIT_CHANCE)
            // 1.3.63: Flashpoint carries its own super-crit chance (+0.25%/level) so it works on a fresh save
            // without the Super Crits Gem Perk or retired Super Crit levels.
            val flashChance = Upgrade.flashpointChance(lv(Upgrade.CRIT_SURGE))
            val legacySurge = if (wsl > 0) WorkshopLabs.researchSecondary(Upgrade.SUPER_CRIT, wsl) else 1.0
            val critSurge = WorkshopLabs.researchValue(Upgrade.CRIT_SURGE, lv(Upgrade.CRIT_SURGE))
            val wsSuperFactor = mx(legacySurge, critSurge)
            val lightSpeed = r(ResearchProject.LIGHT_SPEED_SHOTS) > 0
            val velocityLvl = r(ResearchProject.PROJECTILE_VELOCITY)
            val velocityToRate = if (lightSpeed) StrikeRate.velocityToRate(velocityLvl) else 1.0
            val fireRate = WorkshopLabs.researchValue(Upgrade.ATTACK_SPEED, lv(Upgrade.ATTACK_SPEED)) *
                WorkshopLabs.uncappedResearchMultiplier(Upgrade.ATTACK_SPEED, save) *
                ResearchProject.LAB_ATTACK_SPEED.effect(r(ResearchProject.LAB_ATTACK_SPEED)) * velocityToRate *
                (1 + m(Mastery.ATTACK_SPEED_MASTERY)) * od(ResearchProject.OD_FIRE_RATE)
            val barrierWithOd = v(Upgrade.BARRIER) * od(ResearchProject.OD_BARRIER) + m(Mastery.BARRIER_MASTERY)
            val barrierOdOverflow = (barrierWithOd - EnhancementCaps.BARRIER).coerceAtLeast(0.0)
            val interestWithOd = v(Upgrade.INTEREST) * od(ResearchProject.OD_INTEREST)
            val interestOdOverflow = (interestWithOd - EnhancementCaps.INTEREST).coerceAtLeast(0.0)
            val rapidCap = minOf(Upgrade.FIRESTORM_CHANCE_COMBINED_MAX, EnhancementCaps.RAPID_CHANCE)
            val rawRapidChance = v(Upgrade.RAPID_FIRE) +
                Upgrade.FIRESTORM_CHANCE_RESEARCH_PER_LEVEL *
                r(ResearchProject.RAPID_FIRE_EXT).coerceIn(0, Upgrade.FIRESTORM_CHANCE_RESEARCH_LEVELS)
            val rapidOverflow = (rawRapidChance - rapidCap).coerceAtLeast(0.0)
            val rawSuperCritFactor = 1 + (perkSuperFactor * wsSuperFactor - 1) * (1 + m(Mastery.SUPER_CRIT_MASTERY))
            val softCritFactor = if (rawCritFactor <= MAX_CRIT_FACTOR) rawCritFactor.coerceAtLeast(1.0)
                else MAX_CRIT_FACTOR + 0.01 * (rawCritFactor - MAX_CRIT_FACTOR)
            val softSuperCritFactor = if (rawSuperCritFactor <= MAX_SUPER_CRIT_FACTOR) rawSuperCritFactor.coerceAtLeast(1.0)
                else MAX_SUPER_CRIT_FACTOR + 0.01 * (rawSuperCritFactor - MAX_SUPER_CRIT_FACTOR)
            // Heirlooms: permanent passive collection; same-stat bonuses stack multiplicatively.
            val heirlooms = ForgeHeirlooms.bonuses(save)
            // Trophies and Watchwarden Cores: permanent multipliers. [warband] already folds the Trophies of its four stats in.
            val trophies = Trophies.bonuses(save.trophyCollection)
            val warband = Warbands.bonuses(save.warbandState, save.festivalState)
            val resolved = TowerStats(
                maxHealth = health * heirlooms.hull * warband.hull,
                damage = dmg * heirlooms.strike * warband.attackDamage,
                defense = pastCap(Upgrade.BARRIER, chance(barrierWithOd, EnhancementCaps.BARRIER),
                    v(Upgrade.BARRIER)),
                defenseAbs = mag(v(Upgrade.PLATING) * WorkshopLabs.uncappedResearchMultiplier(Upgrade.PLATING, save) *
                    (1 + m(Mastery.PLATING_MASTERY)) * (1.0 + 0.0001 * barrierOdOverflow) + barrierOdOverflow * 0.01) * heirlooms.emberplate * trophies.emberplate,
                // Heirlooms raise sustained Strike Rate, still under the 198/s sustained cap.
                fireRate = StrikeRate.clampSustained(fireRate * heirlooms.strikeRate * trophies.strikeSpeed),   // Dec 23, 2026: sustained Strike Rate hard cap 198/s
                critChance = rawCritChance,   // Dec 20, 2026: chance, not Emberforge-scaled
                critFactor = softCritFactor * heirlooms.critFactor * trophies.critFactor,
                superCritChance = 1 - (1 - perkSuperChance) * (1 - wsSuperChance) * (1 - flashChance),
                superCritFactor = softSuperCritFactor * heirlooms.superCrit,
                projectileSpeed = if (lightSpeed) Double.POSITIVE_INFINITY
                    else BASE_PROJECTILE_SPEED * ResearchProject.PROJECTILE_VELOCITY.effect(velocityLvl),
                lightSpeed = lightSpeed,
                startingCash = mag(ResearchProject.STARTING_CASH.effect(r(ResearchProject.STARTING_CASH))),
                enhancement = enh,
                range = range,
                damagePerMeter = mag(v(Upgrade.FIRESTRIKE) + odRangeOverflow * 0.01),
                // 1.3.58: Chain Barrage / Firestorm / Ricochet / Echo Reach / Slagmelt carry their own trigger
                // (chance or per-hit) so they work on a fresh save. Retired legacy lines stay compatible and are
                // combined so that every new level still adds: chances combine independently, amounts add.
                // 1.3.64: Chain Barrage extra shots are guaranteed: extra shots = level (L0 none, +1 per level).
                // No chance roll, and the retired legacy extra-target line no longer adds chance or targets.
                multishotChance = if (v(Upgrade.CHAIN_BARRAGE) > 0.0) 1.0 else 0.0,
                multishotTargets = v(Upgrade.CHAIN_BARRAGE).toInt().coerceAtLeast(0),
                // 1.3.59: Firestorm Chance (the former retired burst-chance line) alone sets the trigger chance:
                // 0% at L0, 5% at L1 up to 50% at L85 (1.3.63), plus +0.1% per Firestorm Chance Research level (up to +20%), capped at 50%.
                // Dec 20, 2026: +1% per level (1% at L1, 85% at L85), not scaled by Emberforge; research adds on top, total hard-capped at 85%.
                rapidChance = rawRapidChance.coerceIn(0.0, rapidCap),
                rapidMult = StrikeRate.FIRESTORM_MULT,   // Dec 23, 2026 redesign: Firestorm always quadruples Strike Rate
                rapidDuration = v(Upgrade.FIRESTORM).toFloat(),
                bounceChance = Upgrade.combineChances(
                    Upgrade.combineChances(chance(v(Upgrade.BOUNCE_SHOT), EnhancementCaps.BOUNCE_CHANCE), chance(s2(Upgrade.RICOCHET), 1.0)),
                    chance(s2(Upgrade.ECHO_REACH), 1.0)),
                bounces = (s2(Upgrade.BOUNCE_SHOT) + lv(Upgrade.RICOCHET)).toInt(),
                bounceRange = v(Upgrade.ECHO_REACH).toFloat(),
                // Dec 20, 2026: armor shred and Splash are percentages, not Emberforge-scaled.
                rendPerHit = chance(v(Upgrade.REND_ARMOR), EnhancementCaps.REND_PER_HIT) + s2(Upgrade.SHRED_ARMOR),
                rendMax = s2(Upgrade.REND_ARMOR) + v(Upgrade.SHRED_ARMOR),
                splashChance = v(Upgrade.SPLASH),
                splashPortion = s2(Upgrade.SPLASH),
                splashRadius = (0.12 + 0.002 * lv(Upgrade.SPLASH)).toFloat(),
                trueDamage = v(Upgrade.TRUE_DAMAGE).coerceAtMost(EnhancementCaps.TRUE_DAMAGE),   // Dec 20, 2026: not Emberforge-scaled
                burnDps = v(Upgrade.BURN), burnDuration = s2(Upgrade.BURN).toFloat(),
                regenPerSec = v(Upgrade.CORE_REPAIR) * healthMult * (1 + m(Mastery.CORE_REPAIR_MASTERY)) * od(ResearchProject.OD_REPAIR),
                thorns = v(Upgrade.COUNTERFIRE),   // Counterfire is a % of enemy max health: not Emberforge-scaled (Dec 20, 2026)
                lifesteal = (chance(v(Upgrade.DRAIN), EnhancementCaps.LIFESTEAL) + WorkshopLabs.drainResearchBonus(save)).coerceAtMost(1.0),
                // 1.3.63: Impact carries its own small Repulse chance (+0.2%/level) so push distance matters
                // on a fresh save without Repulse. Dec 21, 2026: Repulse Research adds +1%/level on top of the 50% Workshop cap.
                knockbackChance = Upgrade.combineChances(
                    (chance(v(Upgrade.REPULSE), EnhancementCaps.KNOCKBACK_CHANCE) + WorkshopLabs.repulseResearchBonus(save)).coerceAtMost(1.0),
                    0.0),
                knockbackWorkshopChance = (Upgrade.combineChances(
                    (chance(v(Upgrade.REPULSE), EnhancementCaps.KNOCKBACK_CHANCE) + WorkshopLabs.repulseResearchBonus(save)).coerceAtMost(1.0),
                    0.0) - ((chance(v(Upgrade.REPULSE), EnhancementCaps.KNOCKBACK_CHANCE) +
                    WorkshopLabs.repulseResearchBonus(save)).coerceAtMost(1.0) - chance(v(Upgrade.REPULSE), EnhancementCaps.KNOCKBACK_CHANCE))).coerceAtLeast(0.0),
                knockbackResearchBonus = (chance(v(Upgrade.REPULSE), EnhancementCaps.KNOCKBACK_CHANCE) +
                    WorkshopLabs.repulseResearchBonus(save)).coerceAtMost(1.0) - chance(v(Upgrade.REPULSE), EnhancementCaps.KNOCKBACK_CHANCE),
                knockbackForce = s2(Upgrade.REPULSE),   // Dec 22, 2026: Impact removed; Repulse keeps its own push distance
                // 1.3.63: Wisp Whirl brings one satellite of its own, so orbit speed matters without Satellites.
                orbs = v(Upgrade.SATELLITES).toInt().let { if (it == 0 && lv(Upgrade.SATELLITE_SPIN) > 0) 1 else it }, orbDamage = dmg * s2(Upgrade.SATELLITES),
                orbSpeed = v(Upgrade.SATELLITE_SPIN).toFloat(),
                // 1.3.63: Pulse Reach starts a slow pulse of its own (Pulse L1 period), so radius matters without Pulse.
                // Dec 22, 2026 Pulse split: Pulse Rate sets the period, Pulse Damage the damage, Pulse Distance the reach.
                // Pulse Distance still starts a slow pulse of its own (Pulse Rate L1 period) without Pulse Rate.
                shockPeriod = v(Upgrade.PULSE).let {
                    if (it <= 0.0 && (lv(Upgrade.PULSE_REACH) > 0 || lv(Upgrade.PULSE_DAMAGE) > 0)) 12.0 else it },
                shockDamage = dmg * WorkshopLabs.researchValue(Upgrade.PULSE_DAMAGE, lv(Upgrade.PULSE_DAMAGE)),
                shockRadius = (v(Upgrade.PULSE_REACH) * (worldH - GameEngine.TOWER_Y_OFFSET)).toFloat(),
                deathDefy = pastCap(Upgrade.LAST_STAND, chance(v(Upgrade.LAST_STAND), EnhancementCaps.DEATH_DEFY), v(Upgrade.LAST_STAND)).coerceAtMost(1.0),
                // 1.3.63: Phoenixwall adds its own small fortification (5% + 0.1%/level of max health) so its
                // regeneration and rebuild matter without Fortification.
                wallMaxHp = health * heirlooms.hull * warband.hull * (v(Upgrade.FORTIFICATION) + Upgrade.phoenixwallOwnWall(lv(Upgrade.RECONSTRUCTION))),
                wallRebuildSec = v(Upgrade.RECONSTRUCTION), wallRegenPerSec = s2(Upgrade.RECONSTRUCTION),
                // 1.3.63: Charge Yield / Charge Blast lay charges of their own, and dropped charges (Charge Drop)
                // detonate even without Charges, so all three work on a fresh save.
                mineInterval = v(Upgrade.CHARGES).let {
                    if (it <= 0.0 && (lv(Upgrade.CHARGE_YIELD) > 0 || lv(Upgrade.CHARGE_BLAST) > 0 || lv(Upgrade.CHARGE_DROP) > 0))
                        Upgrade.CHARGE_SIDE_INTERVAL else it
                },
                // 1.3.63: Charge Yield's bonus above its L0 value adds on top of the Charges multiplier, so every Charge Yield
                // level helps even when Charges already gives a bigger multiplier.
                mineDamage = dmg * (s2(Upgrade.CHARGES) + (v(Upgrade.CHARGE_YIELD) - Upgrade.CHARGE_YIELD.value(0)).coerceAtLeast(0.0)),
                mineRadius = v(Upgrade.CHARGE_BLAST).toFloat(),
                chargeDropChance = chance(v(Upgrade.CHARGE_DROP), EnhancementCaps.PARCEL),
                emberGain = factor(v(Upgrade.BOUNTY_GAIN) * od(ResearchProject.OD_EMBER) * (1 + m(Mastery.BOUNTY_GAIN_MASTERY))) * heirlooms.emberGain * warband.emberGain,
                tribute = factor(v(Upgrade.TRIBUTE) * od(ResearchProject.OD_TRIBUTE) * (1 + m(Mastery.TRIBUTE_MASTERY))) * heirlooms.tribute * warband.tribute,
                // 1.3.63: Yield Ceiling adds +0.02% interest per level, so it pays even before interest is capped
                // and without Ember Yield.
                // Dec 20, 2026: Emberforge no longer scales Interest Per Wave (0.2%/level, 10% at L50).
                interest = pastCap(Upgrade.INTEREST, interestWithOd.coerceAtMost(EnhancementCaps.INTEREST), v(Upgrade.INTEREST)) +
                    m(Mastery.INTEREST_MASTERY) + Upgrade.YIELD_CEILING_INTEREST_PER_LEVEL * lv(Upgrade.INTEREST_CAP),
                waveStipend = mag(v(Upgrade.WAVE_STIPEND)),
                waveEmber = mag(v(Upgrade.WAVE_BOUNTY)),
                interestCapWaveCash = mag(v(Upgrade.INTEREST_CAP) * (1 + 0.05 * save.level(Mastery.INTEREST_MASTERY)) * (1.0 + interestOdOverflow * 10.0)),
                // Dec 21, 2026: Workshop cap stays 85/85 (1%/level, 85% hard cap). Research adds up to +32%;
                // overflow past 85% pays bonus wave-end cash each wave.
                freeChance = WorkshopTab.entries.associateWith {
                    val u = Upgrade.freeUpgradeFor(it)
                    val l = lv(u)
                    val raw = WorkshopLabs.researchValue(u, minOf(l, u.maxLevel)).coerceAtMost(WorkshopLabs.FREE_CHANCE_WORKSHOP_CAP) +
                        WorkshopLabs.freeChanceResearchBonus(u, save)
                    raw.coerceIn(0.0, WorkshopLabs.FREE_CHANCE_TOTAL_CAP)
                },
                freeOverflowCashBonus = WorkshopTab.entries.associateWith {
                    val u = Upgrade.freeUpgradeFor(it)
                    val l = lv(u)
                    val raw = WorkshopLabs.researchValue(u, minOf(l, u.maxLevel)).coerceAtMost(WorkshopLabs.FREE_CHANCE_WORKSHOP_CAP) +
                        WorkshopLabs.freeChanceResearchBonus(u, save)
                    (raw - WorkshopLabs.FREE_CHANCE_TOTAL_CAP).coerceAtLeast(0.0)
                },

                degradeChance = pastCap(Upgrade.D_WAVE, chance(v(Upgrade.D_WAVE), EnhancementCaps.DEGRADE_CHANCE), v(Upgrade.D_WAVE)).coerceAtMost(1.0),
                degradeMaxWaves = s2(Upgrade.D_WAVE).toInt() + m(Mastery.D_WAVE_MASTERY).toInt(),
                forceSkip = chance(v(Upgrade.ENEMY_FORCE_SKIP), EnhancementCaps.SKIP),
                bulkSkip = chance(v(Upgrade.ENEMY_BULK_SKIP), EnhancementCaps.SKIP),
                // 1.3.63: Rekindle Cap adds +0.1% heal per level, so it helps even before Rekindle reaches the cap.
                recoveryAmount = pastCap(Upgrade.RECOVERY_AMOUNT, chance(v(Upgrade.RECOVERY_AMOUNT), EnhancementCaps.RECOVERY_AMOUNT), v(Upgrade.RECOVERY_AMOUNT)) +
                    Upgrade.REKINDLE_CAP_HEAL_PER_LEVEL * lv(Upgrade.MAX_RECOVERY),
                maxRecovery = pastCap(Upgrade.MAX_RECOVERY, chance(v(Upgrade.MAX_RECOVERY), EnhancementCaps.MAX_RECOVERY), v(Upgrade.MAX_RECOVERY)).coerceAtMost(1.0),
                parcelChance = chance(v(Upgrade.PARCEL_CHANCE), EnhancementCaps.PARCEL),
                bossParcelChance = chance(v(Upgrade.BOSS_PARCEL), EnhancementCaps.PARCEL),
                parcelHealFloor = Upgrade.MAX_RECOVERY.value(0),
                bossParcelMult = 1.0 + 0.05 * (lv(Upgrade.BOSS_PARCEL) - BOSS_PARCEL_FULL_LEVEL).coerceAtLeast(0),
                rekindleCapOverflow = REKINDLE_OVERFLOW_CASH_PER_PERCENT *
                    (WorkshopLabs.researchValue(Upgrade.MAX_RECOVERY, lv(Upgrade.MAX_RECOVERY)) * 100.0 - 100.0).coerceAtLeast(0.0),
                heirloomUltimateMult = heirlooms.superCrit,
            )
            // Cinder Runes: equipped rune bonuses (identity when none are equipped).
            return CinderRunes.applyToStats(resolved, CinderRunes.bonuses(save), rangeCap)
        }
    }
}

/** Existing hard caps on percent or chance bonuses (Dec 20, 2026: Emberforge no longer scales them). */
object EnhancementCaps {
    const val BARRIER = 0.9
    const val LIFESTEAL = 0.05
    const val DEATH_DEFY = 0.3
    const val KNOCKBACK_CHANCE = 0.5
    const val INTEREST = 0.10
    const val FREE_CHANCE = 0.85
    const val DEGRADE_CHANCE = 0.5
    const val RECOVERY_AMOUNT = 0.5
    const val MAX_RECOVERY = 1.0
    const val MULTISHOT_CHANCE = 0.5
    /** Firestorm Chance ceiling (1.3.59: was 0.25; 1.3.63: 0.50 combined); Dec 20, 2026: hard cap 0.85. */
    const val RAPID_CHANCE = 0.85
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
