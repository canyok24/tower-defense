package com.toasteralley.emberwatch.core

/**
 * Forge Heirlooms: Emberwatch's permanent passive relic collection.
 *
 * Every unlocked Forge Heirloom is permanently active (there are no equip slots). Bonuses of the same
 * stat stack multiplicatively across the collection: two +5% Strike heirlooms give x1.05 x 1.05.
 * Unlocks are tied to real career milestones and are evaluated automatically (after a run settles, when
 * the gallery opens, and on app load), so existing players retroactively receive every heirloom whose
 * milestone they already cleared. Once unlocked, an heirloom is never taken away.
 *
 * Kept modular: this file owns the catalog, unlock rules, aggregation and persistence helpers; the
 * gallery lives in ui/ForgeHeirloomsScreen.kt. Other systems (Cinder Runes, Crucible Boons) can add
 * their own multipliers next to the [bonuses] calls in TowerStats / ResearchBay / GameEngine.
 */
enum class HeirloomRarity(val label: String) {
    IRON("Iron"),
    GILDED("Gilded"),
    VOLCANIC("Volcanic"),
    MYTHIC("Mythic"),
}

/** Stats a Forge Heirloom can raise. [label] is the Emberwatch stat name shown to players. */
enum class HeirloomStat(val label: String) {
    STRIKE("Strike"),
    HULL("Hull Integrity"),
    STRIKE_RATE("Strike Rate"),
    EMBER_GAIN("Ember Gain"),
    TRIBUTE("Tribute"),
    CRIT_FACTOR("Crit Factor"),
    EMBERPLATE("Emberplate"),
    RESEARCH_SPEED("Research Speed"),
    SUPER_CRIT("Super Crit / Ultimate Damage"),
}

/** Career milestone that unlocks a Forge Heirloom. */
sealed interface HeirloomUnlock {
    /** Current progress toward the milestone, in the milestone's own units. */
    fun progress(save: SaveData): Double
    val target: Double
    /** Short requirement text, e.g. "Clear Wave 500 on Stage 1". */
    val requirement: String
    fun met(save: SaveData): Boolean = progress(save) >= target

    data class StageWave(val stage: Int, val wave: Int) : HeirloomUnlock {
        override fun progress(save: SaveData) = Stages.best(save, stage).toDouble()
        override val target get() = wave.toDouble()
        override val requirement get() = "Clear Wave ${fmt(wave.toLong())} on Stage $stage"
    }

    /** Stage [stage] unlocked by normal play (the debug gate bypass does not count). */
    data class StageUnlocked(val stage: Int) : HeirloomUnlock {
        override fun progress(save: SaveData) = if (Stages.isUnlocked(save, stage)) 1.0 else 0.0
        override val target get() = 1.0
        override val requirement get() = "Unlock Stage $stage"
    }

    data class LifetimeKills(val kills: Long) : HeirloomUnlock {
        override fun progress(save: SaveData) = save.lifetime.kills.toDouble()
        override val target get() = kills.toDouble()
        override val requirement get() = "Defeat ${fmt(kills)} mobs (lifetime)"
    }

    data class LifetimeEmbers(val embers: Double) : HeirloomUnlock {
        override fun progress(save: SaveData) = save.lifetime.emberEarned
        override val target get() = embers
        override val requirement get() = "Earn ${fmt(embers.toLong())} Embers (lifetime)"
    }

    data class BossesDefeated(val bosses: Long) : HeirloomUnlock {
        override fun progress(save: SaveData) = save.lifetime.bossesKilled.toDouble()
        override val target get() = bosses.toDouble()
        override val requirement get() = "Defeat ${fmt(bosses)} bosses (lifetime)"
    }

    /** Completed Research Bay levels, counting Research Bay lines and Mastery Research together. */
    data class ResearchLevels(val levels: Int) : HeirloomUnlock {
        override fun progress(save: SaveData) = ForgeHeirlooms.researchLevelsCompleted(save).toDouble()
        override val target get() = levels.toDouble()
        override val requirement get() = "Complete ${fmt(levels.toLong())} Research Bay levels"
    }

    data class RunsFinished(val runs: Long) : HeirloomUnlock {
        override fun progress(save: SaveData) = save.totalRuns.toDouble()
        override val target get() = runs.toDouble()
        override val requirement get() = "Finish ${fmt(runs)} runs"
    }

    companion object {
        fun fmt(n: Long): String = "%,d".format(java.util.Locale.US, n)
    }
}

/** One Forge Heirloom in the catalog. [id] is the stable save key. [bonus] is a fraction (0.05 = +5%). */
data class ForgeHeirloom(
    val id: String,
    val name: String,
    val rarity: HeirloomRarity,
    val stat: HeirloomStat,
    val bonus: Double,
    val unlock: HeirloomUnlock,
) {
    /** One-line stat label, e.g. "Strike Rate +3%". */
    val statLabel: String get() = "${stat.label} +${pct(bonus)}"
    val requirement: String get() = unlock.requirement

    companion object {
        fun pct(fraction: Double): String =
            ("%.2f".format(java.util.Locale.US, fraction * 100)).trimEnd('0').trimEnd('.') + "%"
    }
}

/** Aggregate multipliers from every active Forge Heirloom (1.0 = no bonus). */
data class HeirloomBonuses(
    val strike: Double = 1.0,
    val hull: Double = 1.0,
    val strikeRate: Double = 1.0,
    val emberGain: Double = 1.0,
    val tribute: Double = 1.0,
    val critFactor: Double = 1.0,
    val emberplate: Double = 1.0,
    val researchSpeed: Double = 1.0,
    val superCrit: Double = 1.0,
) {
    fun of(stat: HeirloomStat): Double = when (stat) {
        HeirloomStat.STRIKE -> strike
        HeirloomStat.HULL -> hull
        HeirloomStat.STRIKE_RATE -> strikeRate
        HeirloomStat.EMBER_GAIN -> emberGain
        HeirloomStat.TRIBUTE -> tribute
        HeirloomStat.CRIT_FACTOR -> critFactor
        HeirloomStat.EMBERPLATE -> emberplate
        HeirloomStat.RESEARCH_SPEED -> researchSpeed
        HeirloomStat.SUPER_CRIT -> superCrit
    }

    companion object { val NONE = HeirloomBonuses() }
}

object ForgeHeirlooms {
    private fun h(id: String, name: String, rarity: HeirloomRarity, stat: HeirloomStat, bonus: Double, unlock: HeirloomUnlock) =
        ForgeHeirloom(id, name, rarity, stat, bonus, unlock)

    /** The forged catalog: 24 heirlooms across Iron, Gilded, Volcanic and Mythic. */
    val CATALOG: List<ForgeHeirloom> = listOf(
        // Iron
        h("iron_cinder_nail", "Cinder Nail", HeirloomRarity.IRON, HeirloomStat.STRIKE, 0.02, HeirloomUnlock.StageWave(1, 100)),
        h("iron_ashen_rivet", "Ashen Rivet", HeirloomRarity.IRON, HeirloomStat.HULL, 0.02, HeirloomUnlock.StageWave(1, 500)),
        h("iron_bellows_pin", "Bellows Pin", HeirloomRarity.IRON, HeirloomStat.STRIKE_RATE, 0.02, HeirloomUnlock.LifetimeKills(1_000)),
        h("iron_ember_ladle", "Ember Ladle", HeirloomRarity.IRON, HeirloomStat.EMBER_GAIN, 0.02, HeirloomUnlock.LifetimeEmbers(100_000.0)),
        h("iron_tithe_token", "Tithe Token", HeirloomRarity.IRON, HeirloomStat.TRIBUTE, 0.02, HeirloomUnlock.StageUnlocked(2)),
        h("iron_spark_chisel", "Spark Chisel", HeirloomRarity.IRON, HeirloomStat.CRIT_FACTOR, 0.02, HeirloomUnlock.ResearchLevels(10)),
        // Gilded
        h("gilded_forge_hammer", "Gilded Forge Hammer", HeirloomRarity.GILDED, HeirloomStat.STRIKE, 0.04, HeirloomUnlock.StageWave(1, 1_000)),
        h("gilded_bulwark_plate", "Gilded Bulwark Plate", HeirloomRarity.GILDED, HeirloomStat.HULL, 0.04, HeirloomUnlock.StageUnlocked(3)),
        h("gilded_cadence_gear", "Gilded Cadence Gear", HeirloomRarity.GILDED, HeirloomStat.STRIKE_RATE, 0.03, HeirloomUnlock.StageWave(1, 2_500)),
        h("gilded_ember_chalice", "Gilded Ember Chalice", HeirloomRarity.GILDED, HeirloomStat.EMBER_GAIN, 0.05, HeirloomUnlock.LifetimeEmbers(10_000_000.0)),
        h("gilded_tribute_seal", "Gilded Tribute Seal", HeirloomRarity.GILDED, HeirloomStat.TRIBUTE, 0.05, HeirloomUnlock.LifetimeKills(100_000)),
        h("gilded_keen_temper", "Keen Temper Whetstone", HeirloomRarity.GILDED, HeirloomStat.CRIT_FACTOR, 0.04, HeirloomUnlock.StageUnlocked(4)),
        h("gilded_kiln_hourglass", "Kiln Hourglass", HeirloomRarity.GILDED, HeirloomStat.RESEARCH_SPEED, 0.02, HeirloomUnlock.ResearchLevels(50)),
        // Volcanic
        h("volcanic_brand", "Volcanic Brand", HeirloomRarity.VOLCANIC, HeirloomStat.STRIKE, 0.07, HeirloomUnlock.StageWave(1, 4_500)),
        h("volcanic_magma_bulwark", "Magma Bulwark", HeirloomRarity.VOLCANIC, HeirloomStat.HULL, 0.07, HeirloomUnlock.StageUnlocked(5)),
        h("volcanic_emberplate_scale", "Emberplate Scale", HeirloomRarity.VOLCANIC, HeirloomStat.EMBERPLATE, 0.05, HeirloomUnlock.ResearchLevels(150)),
        h("volcanic_pyre_lens", "Pyre Lens", HeirloomRarity.VOLCANIC, HeirloomStat.SUPER_CRIT, 0.05, HeirloomUnlock.BossesDefeated(500)),
        h("volcanic_cinder_signet", "Cinder Signet", HeirloomRarity.VOLCANIC, HeirloomStat.TRIBUTE, 0.07, HeirloomUnlock.StageWave(3, 1_000)),
        // Mythic
        h("mythic_heart_of_the_forge", "Heart of the Forge", HeirloomRarity.MYTHIC, HeirloomStat.STRIKE, 0.10, HeirloomUnlock.StageWave(1, 10_000)),
        h("mythic_crown_of_cinders", "Crown of Cinders", HeirloomRarity.MYTHIC, HeirloomStat.HULL, 0.10, HeirloomUnlock.StageWave(5, 1_000)),
        h("mythic_eternal_bellows", "Eternal Bellows", HeirloomRarity.MYTHIC, HeirloomStat.STRIKE_RATE, 0.05, HeirloomUnlock.StageWave(4, 2_500)),
        h("mythic_sovereign_ember", "Sovereign Ember", HeirloomRarity.MYTHIC, HeirloomStat.EMBER_GAIN, 0.10, HeirloomUnlock.LifetimeEmbers(1_000_000_000.0)),
        h("mythic_deepforge_pendulum", "Deepforge Pendulum", HeirloomRarity.MYTHIC, HeirloomStat.RESEARCH_SPEED, 0.05, HeirloomUnlock.ResearchLevels(400)),
        h("mythic_obsidian_aegis", "Obsidian Aegis Scale", HeirloomRarity.MYTHIC, HeirloomStat.EMBERPLATE, 0.10, HeirloomUnlock.LifetimeKills(1_000_000)),
    )

    private val BY_ID: Map<String, ForgeHeirloom> = CATALOG.associateBy { it.id }

    fun byId(id: String): ForgeHeirloom? = BY_ID[id]

    /** Completed Research Bay levels: every Research Bay line plus every Mastery Research level. */
    fun researchLevelsCompleted(save: SaveData): Long =
        save.research.values.sumOf { it.coerceAtLeast(0).toLong() } + save.masteries.values.sumOf { it.coerceAtLeast(0).toLong() }

    /**
     * Active heirlooms: exactly the ids stored in [SaveData.forgeHeirlooms]. [evaluate] records newly met
     * milestones on load, when a run settles, and when the gallery opens, so bonuses only ever come from
     * recorded unlocks (and a recorded unlock is never lost).
     */
    fun activeIds(save: SaveData): Set<String> {
        val out = LinkedHashSet<String>()
        for (x in CATALOG) if (x.id in save.forgeHeirlooms) out += x.id
        return out
    }

    fun isUnlocked(save: SaveData, x: ForgeHeirloom): Boolean = x.id in save.forgeHeirlooms

    fun unlockedCount(save: SaveData): Int = activeIds(save).size

    /**
     * Records every heirloom whose milestone is met. Never removes an unlock. Returns the heirlooms that
     * were newly recorded (empty when nothing changed).
     */
    fun evaluate(save: SaveData): List<ForgeHeirloom> {
        val fresh = ArrayList<ForgeHeirloom>()
        for (x in CATALOG) if (x.id !in save.forgeHeirlooms && x.unlock.met(save)) {
            save.forgeHeirlooms += x.id
            fresh += x
        }
        return fresh
    }

    /** Retroactive unlock on load: same as [evaluate]; safe to call on every app start. */
    fun evaluateOnLoad(save: SaveData): List<ForgeHeirloom> = evaluate(save)

    /** Multiplicative stacking of every active heirloom on [stat]. */
    fun multiplier(save: SaveData, stat: HeirloomStat): Double {
        var m = 1.0
        for (x in CATALOG) if (x.stat == stat && isUnlocked(save, x)) m *= 1.0 + x.bonus
        return m
    }

    /** Sum of the active bonus fractions on [stat] (additive view, for reference). */
    fun additiveBonus(save: SaveData, stat: HeirloomStat): Double =
        CATALOG.filter { it.stat == stat && isUnlocked(save, it) }.sumOf { it.bonus }

    fun bonuses(save: SaveData): HeirloomBonuses {
        val active = activeIds(save)
        fun m(stat: HeirloomStat): Double {
            var r = 1.0
            for (x in CATALOG) if (x.stat == stat && x.id in active) r *= 1.0 + x.bonus
            return r
        }
        return HeirloomBonuses(
            strike = m(HeirloomStat.STRIKE),
            hull = m(HeirloomStat.HULL),
            strikeRate = m(HeirloomStat.STRIKE_RATE),
            emberGain = m(HeirloomStat.EMBER_GAIN),
            tribute = m(HeirloomStat.TRIBUTE),
            critFactor = m(HeirloomStat.CRIT_FACTOR),
            emberplate = m(HeirloomStat.EMBERPLATE),
            researchSpeed = m(HeirloomStat.RESEARCH_SPEED),
            superCrit = m(HeirloomStat.SUPER_CRIT),
        )
    }

    /** Progress fraction 0..1 toward [x]'s unlock. */
    fun progressFraction(save: SaveData, x: ForgeHeirloom): Double {
        if (isUnlocked(save, x)) return 1.0
        val t = x.unlock.target
        if (t <= 0.0) return 1.0
        return (x.unlock.progress(save) / t).coerceIn(0.0, 1.0)
    }

    /** Progress text for a locked heirloom, e.g. "320 / 500". */
    fun progressText(save: SaveData, x: ForgeHeirloom): String {
        if (isUnlocked(save, x)) return "Unlocked"
        if (x.unlock is HeirloomUnlock.StageUnlocked) return "Locked"
        val p = x.unlock.progress(save).coerceAtLeast(0.0)
        return "${HeirloomUnlock.fmt(p.toLong())} / ${HeirloomUnlock.fmt(x.unlock.target.toLong())}"
    }

    /** Summary lines for the gallery header: one per stat that has an active bonus. */
    fun summaryLines(save: SaveData): List<String> {
        val b = bonuses(save)
        return HeirloomStat.entries.mapNotNull { s ->
            val m = b.of(s)
            if (m > 1.0 + 1e-12) "${s.label} +${ForgeHeirloom.pct(m - 1.0)}" else null
        }
    }
}
