package com.toasteralley.emberwatch.core

/**
 * Deep Research Bay lines for every Workshop upgrade (ASSAULT, SHIELD and LEDGER).
 * Each line has [lineLevels] levels (25–100 depending on the stat, like The Tower's labs);
 * every level adds [extrasPerLevel] purchasable Workshop levels past the upgrade's base
 * [Upgrade.maxLevel]. A fully researched line adds exactly as many extra levels as the
 * old 10-level Research Bay line did at L10, so the v11 migration never loses a level.
 *
 * Existing formula caps still hold at the base max level. Buying the extra levels, or
 * reading [researchValue], continues the formula past that cap.
 */
object WorkshopLabs {
    /** Pre-v11 Research Bay line length (used only by the migration). */
    const val LEGACY_RESEARCH_LEVELS = 10

    /** Workshop Free Assault / Shield / Vault chance at the base max level (85). 1% per level: 85% at L85 (Dec 20, 2026). */
    const val FREE_CHANCE_WORKSHOP_CAP = 0.85
    /**
     * Research bonus at max Free X research, added on top of the workshop chance. It helps below the 85% total cap,
     * for example while the Workshop level is under 85; the total never goes above [FREE_CHANCE_TOTAL_CAP].
     */
    const val FREE_CHANCE_RESEARCH_BONUS = 0.32
    /** Total cap for Free Assault / Shield / Vault, Workshop plus all Research. Emberforge never scales them. */
    const val FREE_CHANCE_TOTAL_CAP = 0.85

    fun isFreeChance(u: Upgrade) = u == Upgrade.FREE_ASSAULT || u == Upgrade.FREE_SHIELD || u == Upgrade.FREE_LEDGER

    fun freeChanceResearchBonus(u: Upgrade, researchLevel: Int): Double {
        if (!isFreeChance(u)) return 0.0
        val cap = lineLevels(u)
        return FREE_CHANCE_RESEARCH_BONUS * researchLevel.coerceIn(0, cap) / cap
    }

    fun freeChanceResearchBonus(u: Upgrade, save: SaveData): Double = freeChanceResearchBonus(u, save.level(project(u)))

    /** Repulse Research: 10 levels, +1% Repulse chance per level (+10% at L10), stacked on top of the 50/50 Workshop cap. */
    const val REPULSE_RESEARCH_LEVELS = 10
    const val REPULSE_RESEARCH_PER_LEVEL = 0.01
    fun repulseResearchBonus(researchLevel: Int): Double =
        REPULSE_RESEARCH_PER_LEVEL * researchLevel.coerceIn(0, REPULSE_RESEARCH_LEVELS)
    fun repulseResearchBonus(save: SaveData): Double = repulseResearchBonus(save.level(ResearchProject.REPULSE_EXT))

    /** Drain Research: 10 levels, +0.5% Drain per level (+5.0% at L10), stacked on top of the 50/50 Workshop cap. */
    const val DRAIN_RESEARCH_LEVELS = 10
    const val DRAIN_RESEARCH_PER_LEVEL = 0.005
    fun drainResearchBonus(researchLevel: Int): Double =
        DRAIN_RESEARCH_PER_LEVEL * researchLevel.coerceIn(0, DRAIN_RESEARCH_LEVELS)
    fun drainResearchBonus(save: SaveData): Double = drainResearchBonus(save.level(ResearchProject.DRAIN_EXT))

    /** Direct multipliers for uncapped Workshop Research Bay lines (Strike, Strike Rate, Emberplate). */
    const val DAMAGE_RESEARCH_PER_LEVEL = 0.0001
    const val ATTACK_SPEED_RESEARCH_PER_LEVEL = 0.0001
    const val PLATING_RESEARCH_PER_LEVEL = 0.0001
    fun uncappedResearchMultiplier(u: Upgrade, researchLevel: Int): Double {
        val l = researchLevel.coerceIn(0, lineLevels(u))
        return when (u) {
            Upgrade.DAMAGE -> 1.0 + DAMAGE_RESEARCH_PER_LEVEL * l
            Upgrade.ATTACK_SPEED -> 1.0 + ATTACK_SPEED_RESEARCH_PER_LEVEL * l
            Upgrade.PLATING -> 1.0 + PLATING_RESEARCH_PER_LEVEL * l
            else -> 1.0
        }
    }
    fun uncappedResearchMultiplier(u: Upgrade, save: SaveData): Double =
        if (u in PROJECTS) uncappedResearchMultiplier(u, save.level(project(u))) else 1.0

    fun lineLevels(u: Upgrade): Int = when {
        // Dec 23, 2026 redesign: Strike Rate Workshop max is L200; Strike Rate Research keeps its 100 levels.
        u == Upgrade.ATTACK_SPEED -> 100
        // Dec 18, 2026: Distance Workshop cap is L200; its Research Bay line keeps the 40 levels it had at cap L90.
        u == Upgrade.RANGE -> 40
        // Dec 22, 2026: Pulse Distance Research is 20 levels (+2 each): L35 -> L75 = 100% of the way to the top edge.
        u == Upgrade.PULSE_REACH -> 20
        // Pulse Rate has no Research line.
        u == Upgrade.PULSE -> 0
        // 1.3.59: Firestorm Chance Research is a 200-level direct chance bonus, not a cap raise.
        u == Upgrade.RAPID_FIRE -> Upgrade.FIRESTORM_CHANCE_RESEARCH_LEVELS
        // Dec 19, 2026: Tribute Workshop cap is L1000; Tribute Research keeps the 50 levels (+2 each) it had at cap L100.
        u == Upgrade.TRIBUTE -> 50
        // Dec 21, 2026: Repulse Research and Drain Research are 10-level direct % bonuses (Workshop cap stays 50/50).
        u == Upgrade.REPULSE -> REPULSE_RESEARCH_LEVELS
        u == Upgrade.DRAIN -> DRAIN_RESEARCH_LEVELS
        // Dec 20, 2026: Free Assault / Shield / Vault base max is L85; their Research Bay lines keep the 30 levels they had at cap L50.
        u == Upgrade.FREE_ASSAULT || u == Upgrade.FREE_SHIELD || u == Upgrade.FREE_LEDGER -> 30
        u.maxLevel >= 10_000 -> 100
        u.maxLevel >= 1_000 -> 100
        u.maxLevel >= 200 -> 75
        u.maxLevel >= 100 -> 50
        u.maxLevel >= 80 -> 40
        u.maxLevel >= 50 -> 30
        else -> 25
    }

    fun extrasPerLevel(u: Upgrade): Int = when {
        // Strike Rate Research never adds Workshop levels; keep the pre-L200 value so old-save migration maps the same.
        u == Upgrade.ATTACK_SPEED -> 5
        u == Upgrade.TRIBUTE -> 2
        u.maxLevel >= 10_000 -> 10
        u.maxLevel >= 1_000 -> 5
        else -> 2
    }

    /** Pre-v11 extras per Research Bay level. */
    fun legacyExtrasPerLevel(u: Upgrade): Int = when {
        // Strike Rate keeps the pre-v11 migration mapping it had with the L1000 base max.
        u == Upgrade.ATTACK_SPEED -> 50
        // Distance keeps the pre-v11 migration mapping it had with the L90 cap.
        u == Upgrade.RANGE -> 8
        u == Upgrade.TRIBUTE -> 10
        // Dec 20, 2026: Free Assault / Shield / Vault base max is L85; keep the pre-v11 migration mapping of the L50 cap.
        u == Upgrade.FREE_ASSAULT || u == Upgrade.FREE_SHIELD || u == Upgrade.FREE_LEDGER -> 6
        u.maxLevel >= 10_000 -> 100
        u.maxLevel >= 1_000 -> 50
        u.maxLevel >= 200 -> 15
        u.maxLevel >= 100 -> 10
        u.maxLevel >= 80 -> 8
        u.maxLevel >= 50 -> 6
        else -> 5
    }

    /** v11: an old Research Bay level becomes the smallest deep level giving at least the same extra Workshop levels. */
    fun migrateLegacyLevel(u: Upgrade, oldLevel: Int): Int {
        val extras = oldLevel.coerceIn(0, LEGACY_RESEARCH_LEVELS) * legacyExtrasPerLevel(u)
        val per = extrasPerLevel(u)
        return ((extras + per - 1) / per).coerceIn(0, lineLevels(u))
    }

    fun extraLevels(u: Upgrade, researchLevel: Int): Int =
        if (u == Upgrade.BOUNTY_GAIN || u == Upgrade.TRUE_DAMAGE || u == Upgrade.RAPID_FIRE ||
            u == Upgrade.REPULSE || u == Upgrade.DRAIN || isFreeChance(u) ||
        // Dec 23, 2026: Strike Rate Research is a direct multiplier; Workshop Strike Rate stops at L200.
        u == Upgrade.ATTACK_SPEED) 0
        else researchLevel.coerceIn(0, lineLevels(u)) * extrasPerLevel(u)

    fun extraLevels(u: Upgrade, save: SaveData): Int = if (u in PROJECTS) extraLevels(u, save.level(project(u))) else 0

    /**
     * Highest purchasable total level. Damage and Hull Integrity have no max level (Strike Rate maxes at L200 since Dec 23, 2026): they can be bought
     * forever, and their curves keep growing past their old caps. Absolute Defense (Plating) is uncapped too, up to a
     * practical ceiling far beyond reach. Every other upgrade keeps its base max + Research Bay levels.
     */
    fun effectiveMax(u: Upgrade, save: SaveData): Int = when {
        // Dec 23, 2026: Workshop Strike Rate maxes at L200 (50/s).
        u == Upgrade.ATTACK_SPEED -> StrikeRate.WORKSHOP_MAX_LEVEL
        u.uncapped -> Upgrade.UNCAPPED_LEVEL_CEILING
        isUncapped(u) -> DAMAGE_NO_CAP
        else -> u.maxLevel + extraLevels(u, save)
    }

    /** Highest level an uncapped upgrade can reach (Int range; costs stay finite up to here). */
    const val DAMAGE_NO_CAP = Int.MAX_VALUE
    /** 1.3.63: Barrier Research Bay levels reach 90% at this level (300 + 0.002 x 75). */
    const val BARRIER_RESEARCH_CAP_LEVEL = 375
    const val BARRIER_RESEARCH_CAP = 0.9
    /** Free Assault / Shield / Vault chance added per purchasable level past the base max (60 levels: +3%). */
    const val FREE_CHANCE_RESEARCH_PER_LEVEL = 0.0005

    /** True for upgrades that can be bought without any level limit (Damage, Hull Integrity, Fire Rate, Absolute Defense). */
    fun isUncapped(u: Upgrade): Boolean = u == Upgrade.DAMAGE || u == Upgrade.HULL_INTEGRITY || u.uncapped

    /** Strike Rate is no longer unbounded: Workshop Strike Rate maxes at L200 (Dec 23, 2026). */
    fun isUnbounded(u: Upgrade) = false

    fun isWorkshopResearch(p: ResearchProject): Boolean = p in PROJECTS.values

    /** The Research Bay line of [u]. Hull Integrity has none: it has no level cap, so its cap-raiser line was removed. */
    fun project(u: Upgrade): ResearchProject = PROJECTS.getValue(u)

    fun upgradeOf(p: ResearchProject): Upgrade? = PROJECTS.entries.firstOrNull { it.value == p }?.key

    /**
     * Effect at a (possibly post-cap) total level. For [l] <= [Upgrade.maxLevel]
     * this is exactly [Upgrade.value]. Above the base cap, capped formulas
     * continue so Research Bay levels can raise the stat.
     */
    fun researchValue(u: Upgrade, l: Int): Double {
        if (l <= u.maxLevel) return u.value(l)
        // Continue the pre-cap formula. Upgrades whose cap is hit exactly at
        // maxLevel just keep using the same per-level rule.
        return when (u) {
            Upgrade.ATTACK_SPEED -> Upgrade.fireRateAt(l)
            Upgrade.CRIT_CHANCE -> 0.01 * l
            Upgrade.RANGE -> GameEngine.rangeRadius(l, GameEngine.DEFAULT_WORLD_H)
            Upgrade.MULTISHOT -> 0.5 * l / 110.0
            Upgrade.RAPID_FIRE -> Upgrade.firestormChance(l)
            Upgrade.BOUNCE_SHOT -> 0.5 * l / 60.0
            Upgrade.SUPER_CRIT -> 0.4 * l / 95.0
            Upgrade.REND_ARMOR -> 0.2 * l / 60.0
            // 1.3.63: Barrier keeps gaining +0.05% per level past the 90% point (L375) up to its research max.
            Upgrade.BARRIER -> if (l <= BARRIER_RESEARCH_CAP_LEVEL) 0.75 + 0.002 * (l - u.maxLevel)
                else BARRIER_RESEARCH_CAP + 0.0005 * (l - BARRIER_RESEARCH_CAP_LEVEL)
            // Dec 18 spec: Counterfire keeps gaining +1.98% per Research Bay level past 99% (L50) up to its research max.
            Upgrade.COUNTERFIRE -> Counterfire.curve(l, u.maxLevel)
            Upgrade.DRAIN -> u.value(l)
            Upgrade.REPULSE -> u.value(l)
            Upgrade.LAST_STAND -> 0.005 * l
            Upgrade.FORTIFICATION -> 0.05 * l
            Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER -> u.value(l)
            Upgrade.D_WAVE -> 0.01 * l
            Upgrade.RECOVERY_AMOUNT -> 0.01 * l
            Upgrade.MAX_RECOVERY -> (0.10 + 0.01 * l).coerceAtMost(3.0)
            Upgrade.INTEREST -> 0.002 * l
            // 1.3.63: Phoenixwall rebuild keeps getting 0.1 s faster per level past the 8 s floor (5 s at L115).
            Upgrade.RECONSTRUCTION -> 8.0 - 0.05 * (l - u.maxLevel)
            else -> u.value(l) // uncapped or already scales past max (Damage, new upgrades, etc.)
        }
    }

    fun researchSecondary(u: Upgrade, l: Int): Double {
        if (l <= u.maxLevel) return u.secondary(l)
        return when (u) {
            Upgrade.MULTISHOT -> (1 + 2 * l / 110).toDouble()
            Upgrade.RAPID_FIRE -> 2.0 + l / 60.0
            Upgrade.BOUNCE_SHOT -> (1 + 2 * l / 60).toDouble()
            Upgrade.REND_ARMOR -> 2.0 * l / 60.0
            // 1.3.63: Phoenixwall regen keeps gaining +0.05%/s per level past the 5%/s cap.
            Upgrade.RECONSTRUCTION -> 0.05 + 0.0005 * (l - u.maxLevel)
            Upgrade.REPULSE -> u.secondary(l)
            // 1.3.63: D-Wave Research Bay levels reach one more wave back per level past the base max.
            Upgrade.D_WAVE -> (1 + u.maxLevel / 10 + (l - u.maxLevel)).toDouble()
            else -> u.secondary(l)
        }
    }

    val PROJECTS: Map<Upgrade, ResearchProject> = mapOf(
        Upgrade.DAMAGE to ResearchProject.DAMAGE_EXT,
        Upgrade.ATTACK_SPEED to ResearchProject.ATTACK_SPEED_EXT,
        Upgrade.CRIT_CHANCE to ResearchProject.CRIT_CHANCE_EXT,
        Upgrade.CRIT_FACTOR to ResearchProject.CRIT_FACTOR_EXT,
        Upgrade.RANGE to ResearchProject.RANGE_EXT,
        Upgrade.MULTISHOT to ResearchProject.MULTISHOT_EXT,
        Upgrade.RAPID_FIRE to ResearchProject.RAPID_FIRE_EXT,
        Upgrade.BOUNCE_SHOT to ResearchProject.BOUNCE_SHOT_EXT,
        Upgrade.SUPER_CRIT to ResearchProject.SUPER_CRIT_EXT,
        Upgrade.REND_ARMOR to ResearchProject.REND_ARMOR_EXT,
        Upgrade.FIRESTRIKE to ResearchProject.FIRESTRIKE_EXT,
        Upgrade.CHAIN_BARRAGE to ResearchProject.CHAIN_BARRAGE_EXT,
        Upgrade.FIRESTORM to ResearchProject.FIRESTORM_EXT,
        Upgrade.RICOCHET to ResearchProject.RICOCHET_EXT,
        Upgrade.ECHO_REACH to ResearchProject.ECHO_REACH_EXT,
        Upgrade.CRIT_SURGE to ResearchProject.CRIT_SURGE_EXT,
        Upgrade.SHRED_ARMOR to ResearchProject.SHRED_ARMOR_EXT,
        Upgrade.SPLASH to ResearchProject.SPLASH_EXT,
        Upgrade.TRUE_DAMAGE to ResearchProject.TRUE_DAMAGE_EXT,
        Upgrade.BURN to ResearchProject.BURN_EXT,
        Upgrade.CORE_REPAIR to ResearchProject.CORE_REPAIR_EXT,
        Upgrade.BARRIER to ResearchProject.BARRIER_EXT,
        Upgrade.PLATING to ResearchProject.PLATING_EXT,
        Upgrade.COUNTERFIRE to ResearchProject.COUNTERFIRE_EXT,
        Upgrade.DRAIN to ResearchProject.DRAIN_EXT,
        Upgrade.REPULSE to ResearchProject.REPULSE_EXT,
        Upgrade.SATELLITES to ResearchProject.SATELLITES_EXT,
        Upgrade.PULSE_DAMAGE to ResearchProject.PULSE_DAMAGE_EXT,
        Upgrade.LAST_STAND to ResearchProject.LAST_STAND_EXT,
        Upgrade.FORTIFICATION to ResearchProject.FORTIFICATION_EXT,
        Upgrade.RECONSTRUCTION to ResearchProject.RECONSTRUCTION_EXT,
        Upgrade.CHARGES to ResearchProject.CHARGES_EXT,
        Upgrade.IMPACT to ResearchProject.IMPACT_EXT,
        Upgrade.SATELLITE_SPIN to ResearchProject.SATELLITE_SPIN_EXT,
        Upgrade.PULSE_REACH to ResearchProject.PULSE_REACH_EXT,
        Upgrade.CHARGE_DROP to ResearchProject.CHARGE_DROP_EXT,
        Upgrade.CHARGE_YIELD to ResearchProject.CHARGE_YIELD_EXT,
        Upgrade.CHARGE_BLAST to ResearchProject.CHARGE_BLAST_EXT,
        Upgrade.BOUNTY_GAIN to ResearchProject.BOUNTY_GAIN_EXT,
        Upgrade.TRIBUTE to ResearchProject.TRIBUTE_EXT,
        Upgrade.INTEREST to ResearchProject.INTEREST_EXT,
        Upgrade.FREE_ASSAULT to ResearchProject.FREE_ASSAULT_EXT,
        Upgrade.FREE_SHIELD to ResearchProject.FREE_SHIELD_EXT,
        Upgrade.FREE_LEDGER to ResearchProject.FREE_LEDGER_EXT,
        Upgrade.D_WAVE to ResearchProject.D_WAVE_EXT,
        Upgrade.RECOVERY_AMOUNT to ResearchProject.RECOVERY_AMOUNT_EXT,
        Upgrade.MAX_RECOVERY to ResearchProject.MAX_RECOVERY_EXT,
        Upgrade.WAVE_STIPEND to ResearchProject.WAVE_STIPEND_EXT,
        Upgrade.WAVE_BOUNTY to ResearchProject.WAVE_BOUNTY_EXT,
        Upgrade.PARCEL_CHANCE to ResearchProject.PARCEL_CHANCE_EXT,
        Upgrade.INTEREST_CAP to ResearchProject.INTEREST_CAP_EXT,
        Upgrade.BOSS_PARCEL to ResearchProject.BOSS_PARCEL_EXT,
        Upgrade.ENEMY_FORCE_SKIP to ResearchProject.ENEMY_FORCE_SKIP_EXT,
        Upgrade.ENEMY_BULK_SKIP to ResearchProject.ENEMY_BULK_SKIP_EXT,
    )
}
