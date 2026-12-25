package com.toasteralley.emberwatch.core

/**
 * Trophies: Emberwatch's permanent collectible system for Hearth Festival rewards.
 *
 * Trophies are separate from Heirlooms. Every owned Trophy is permanently active and its bonus
 * stacks multiplicatively with every other Trophy on the same stat (two +5% Trophies give x1.05 x 1.05).
 * Each Trophy belongs to one Festival Season (1-10). Once its season has ended, a Trophy flagged
 * [Trophy.legacyReturning] returns in the Guild Shop, where it can be bought with Guild Crests,
 * so players who joined later can still collect older Festival Trophies.
 *
 * Modular by design: ownership lives in [TrophyCollection] (persisted inside FestivalState), and the
 * aggregate [TrophyBonuses] is applied by TowerStats.
 */
enum class TrophyRarity(val label: String, val guildCrestPrice: Int, val festivalMedalPrice: Int) {
    IRON("Iron", 150, 120),
    GILDED("Gilded", 300, 220),
    VOLCANIC("Volcanic", 550, 360),
    SOVEREIGN("Sovereign", 900, 600),
}

/** Stats a Trophy can raise. [label] is the Emberwatch stat name shown to players. */
enum class TrophyStat(val label: String) {
    ATTACK_DAMAGE("Attack Damage"),
    HULL("Hull Integrity"),
    STRIKE_SPEED("Strike Speed"),
    EMBER_GAIN("Ember Gain"),
    CRIT_FACTOR("Crit Factor"),
    RESEARCH_SPEED("Research Speed"),
    TRIBUTE("Tribute"),
    EMBERPLATE("Emberplate"),
}

/** How a Trophy was first earned. */
enum class TrophySource(val label: String) {
    FESTIVAL_MILESTONE("Festival Milestone"),
    FESTIVAL_SHOP("Festival Shop"),
    GUILD_SHOP("Guild Shop"),
}

/**
 * One collectible Trophy. [bonus] is a fraction (0.05 = +5%). [legacyReturning] marks Trophies that
 * rotate back into the Guild Shop after their Festival Season ends.
 */
data class Trophy(
    val id: String,
    val name: String,
    val rarity: TrophyRarity,
    val stat: TrophyStat,
    val bonus: Double,
    val seasonId: Int,
    val legacyReturning: Boolean = true,
    val lore: String = "",
) {
    /** One-line stat label, e.g. "Ember Gain +5%". */
    val statLabel: String get() = "${stat.label} +${pct(bonus)}"
    val seasonLabel: String get() = "Festival Season $seasonId"

    companion object {
        fun pct(fraction: Double): String =
            ("%.2f".format(java.util.Locale.US, fraction * 100)).trimEnd('0').trimEnd('.') + "%"
    }
}

/** Aggregate multipliers from every owned Trophy (1.0 = no bonus). */
data class TrophyBonuses(
    val attackDamage: Double = 1.0,
    val hull: Double = 1.0,
    val strikeSpeed: Double = 1.0,
    val emberGain: Double = 1.0,
    val critFactor: Double = 1.0,
    val researchSpeed: Double = 1.0,
    val tribute: Double = 1.0,
    val emberplate: Double = 1.0,
) {
    fun of(stat: TrophyStat): Double = when (stat) {
        TrophyStat.ATTACK_DAMAGE -> attackDamage
        TrophyStat.HULL -> hull
        TrophyStat.STRIKE_SPEED -> strikeSpeed
        TrophyStat.EMBER_GAIN -> emberGain
        TrophyStat.CRIT_FACTOR -> critFactor
        TrophyStat.RESEARCH_SPEED -> researchSpeed
        TrophyStat.TRIBUTE -> tribute
        TrophyStat.EMBERPLATE -> emberplate
    }

    companion object { val NONE = TrophyBonuses() }
}

/** Permanent Trophy ownership plus where each Trophy came from. */
class TrophyCollection {
    val owned: MutableSet<String> = LinkedHashSet()
    val sources: MutableMap<String, TrophySource> = LinkedHashMap()

    fun isOwned(id: String): Boolean = id in owned

    /** Adds [id] if it is a catalog Trophy and not owned yet. Returns true when newly added. */
    fun grant(id: String, source: TrophySource): Boolean {
        if (Trophies.byId(id) == null || id in owned) return false
        owned += id
        sources[id] = source
        return true
    }

    val ownedCount: Int get() = owned.count { Trophies.byId(it) != null }

    fun copy(): TrophyCollection = TrophyCollection().also {
        it.owned += owned
        it.sources += sources
    }
}

object Trophies {
    const val SEASON_COUNT = 10

    private fun t(
        id: String, name: String, rarity: TrophyRarity, stat: TrophyStat, bonus: Double, season: Int, lore: String,
    ) = Trophy(id, name, rarity, stat, bonus, season, legacyReturning = true, lore = lore)

    /** 40 forged Trophies: four per Festival Season (Iron, Gilded, Volcanic, Sovereign) across Seasons 1-10. */
    val CATALOG: List<Trophy> = listOf(
        // Season 1 - First Lighting
        t("trophy_s1_iron", "Kindled Cup", TrophyRarity.IRON, TrophyStat.EMBER_GAIN, 0.02, 1, "Raised at the first lighting of the Hearth."),
        t("trophy_s1_gilded", "Lantern of the First Watch", TrophyRarity.GILDED, TrophyStat.TRIBUTE, 0.03, 1, "Carried by the watchers of the opening night."),
        t("trophy_s1_volcanic", "Brazier of Beginnings", TrophyRarity.VOLCANIC, TrophyStat.ATTACK_DAMAGE, 0.05, 1, "Its coals have never gone cold."),
        t("trophy_s1_sovereign", "Standard of First Lighting", TrophyRarity.SOVEREIGN, TrophyStat.HULL, 0.08, 1, "The banner that opened the Festival tradition."),
        // Season 2 - Ash Vigil
        t("trophy_s2_iron", "Ashen Nail", TrophyRarity.IRON, TrophyStat.ATTACK_DAMAGE, 0.02, 2, "Hammered from the nails of a fallen gate."),
        t("trophy_s2_gilded", "Vigil Chalice", TrophyRarity.GILDED, TrophyStat.HULL, 0.03, 2, "Passed along the wall through the long vigil."),
        t("trophy_s2_volcanic", "Horn of the Ash Vigil", TrophyRarity.VOLCANIC, TrophyStat.STRIKE_SPEED, 0.05, 2, "Sounded when the ash tide rose."),
        t("trophy_s2_sovereign", "Crown of the Ash Vigil", TrophyRarity.SOVEREIGN, TrophyStat.EMBER_GAIN, 0.08, 2, "Worn by the keeper who never slept."),
        // Season 3 - Kiln Tide
        t("trophy_s3_iron", "Kiln Token", TrophyRarity.IRON, TrophyStat.HULL, 0.02, 3, "Stamped in the heat of the kiln tide."),
        t("trophy_s3_gilded", "Tide Gear", TrophyRarity.GILDED, TrophyStat.STRIKE_SPEED, 0.03, 3, "Turns faster as the tide climbs."),
        t("trophy_s3_volcanic", "Magma Tide Bell", TrophyRarity.VOLCANIC, TrophyStat.CRIT_FACTOR, 0.05, 3, "Rings true at the crest of the flow."),
        t("trophy_s3_sovereign", "Kiln Tide Scepter", TrophyRarity.SOVEREIGN, TrophyStat.RESEARCH_SPEED, 0.06, 3, "Guides the scholars of the kiln."),
        // Season 4 - Cinderwake
        t("trophy_s4_iron", "Cinder Rivet", TrophyRarity.IRON, TrophyStat.STRIKE_SPEED, 0.02, 4, "Pulled from a hull that outran the wake."),
        t("trophy_s4_gilded", "Wake Seal", TrophyRarity.GILDED, TrophyStat.CRIT_FACTOR, 0.03, 4, "Pressed into wax still warm from the forge."),
        t("trophy_s4_volcanic", "Emberplate Crest", TrophyRarity.VOLCANIC, TrophyStat.EMBERPLATE, 0.05, 4, "A crest cut from layered Emberplate."),
        t("trophy_s4_sovereign", "Cinderwake Diadem", TrophyRarity.SOVEREIGN, TrophyStat.ATTACK_DAMAGE, 0.08, 4, "Set with cinders caught mid-flight."),
        // Season 5 - Hearthfire
        t("trophy_s5_iron", "Hearth Ladle", TrophyRarity.IRON, TrophyStat.TRIBUTE, 0.02, 5, "Served every guest of the Hearthfire feast."),
        t("trophy_s5_gilded", "Firekeeper Chalice", TrophyRarity.GILDED, TrophyStat.EMBER_GAIN, 0.04, 5, "Filled for the keeper of the central flame."),
        t("trophy_s5_volcanic", "Hearthfire Brand", TrophyRarity.VOLCANIC, TrophyStat.ATTACK_DAMAGE, 0.06, 5, "Burns with the feast's brightest flame."),
        t("trophy_s5_sovereign", "Hearthfire Mantle", TrophyRarity.SOVEREIGN, TrophyStat.HULL, 0.08, 5, "A mantle woven from fireproof thread."),
        // Season 6 - Obsidian March
        t("trophy_s6_iron", "Obsidian Chip", TrophyRarity.IRON, TrophyStat.CRIT_FACTOR, 0.02, 6, "A sharp flake from the obsidian road."),
        t("trophy_s6_gilded", "March Hourglass", TrophyRarity.GILDED, TrophyStat.RESEARCH_SPEED, 0.03, 6, "Counts the hours of the long march."),
        t("trophy_s6_volcanic", "Obsidian Bulwark", TrophyRarity.VOLCANIC, TrophyStat.HULL, 0.06, 6, "A shield of polished black glass."),
        t("trophy_s6_sovereign", "Obsidian March Banner", TrophyRarity.SOVEREIGN, TrophyStat.TRIBUTE, 0.08, 6, "Carried at the head of the march."),
        // Season 7 - Emberfall
        t("trophy_s7_iron", "Emberfall Pin", TrophyRarity.IRON, TrophyStat.EMBERPLATE, 0.02, 7, "Pins a cloak against the falling embers."),
        t("trophy_s7_gilded", "Fall Signet", TrophyRarity.GILDED, TrophyStat.TRIBUTE, 0.04, 7, "Seals the tribute rolls of Emberfall."),
        t("trophy_s7_volcanic", "Emberfall Lens", TrophyRarity.VOLCANIC, TrophyStat.CRIT_FACTOR, 0.06, 7, "Finds the weak point in any hide."),
        t("trophy_s7_sovereign", "Emberfall Crown", TrophyRarity.SOVEREIGN, TrophyStat.STRIKE_SPEED, 0.07, 7, "Its points flicker like falling sparks."),
        // Season 8 - Goldvein
        t("trophy_s8_iron", "Goldvein Shard", TrophyRarity.IRON, TrophyStat.RESEARCH_SPEED, 0.02, 8, "Chipped from a vein beneath the forge."),
        t("trophy_s8_gilded", "Vein Hammer", TrophyRarity.GILDED, TrophyStat.ATTACK_DAMAGE, 0.04, 8, "Struck the goldvein until it sang."),
        t("trophy_s8_volcanic", "Goldvein Scale", TrophyRarity.VOLCANIC, TrophyStat.EMBERPLATE, 0.06, 8, "A scale plated in vein gold."),
        t("trophy_s8_sovereign", "Goldvein Scepter", TrophyRarity.SOVEREIGN, TrophyStat.EMBER_GAIN, 0.08, 8, "Draws Embers like a lodestone."),
        // Season 9 - Pyre Crown
        t("trophy_s9_iron", "Pyre Spark", TrophyRarity.IRON, TrophyStat.ATTACK_DAMAGE, 0.02, 9, "A spark kept alive in a glass bead."),
        t("trophy_s9_gilded", "Pyre Gear", TrophyRarity.GILDED, TrophyStat.STRIKE_SPEED, 0.04, 9, "Spins in the updraft of the pyre."),
        t("trophy_s9_volcanic", "Pyre Chalice", TrophyRarity.VOLCANIC, TrophyStat.EMBER_GAIN, 0.06, 9, "Catches the Embers that rise from the pyre."),
        t("trophy_s9_sovereign", "Pyre Crown", TrophyRarity.SOVEREIGN, TrophyStat.CRIT_FACTOR, 0.08, 9, "The crown of the pyre's champion."),
        // Season 10 - Sovereign Watch
        t("trophy_s10_iron", "Watch Token", TrophyRarity.IRON, TrophyStat.HULL, 0.02, 10, "Given to every watcher of the last season."),
        t("trophy_s10_gilded", "Sovereign Seal", TrophyRarity.GILDED, TrophyStat.TRIBUTE, 0.04, 10, "Marks the decrees of the Sovereign Watch."),
        t("trophy_s10_volcanic", "Watchward Brand", TrophyRarity.VOLCANIC, TrophyStat.RESEARCH_SPEED, 0.05, 10, "Branded by the Watchwarden itself."),
        t("trophy_s10_sovereign", "Heart of the Sovereign Hearth", TrophyRarity.SOVEREIGN, TrophyStat.EMBERPLATE, 0.08, 10, "The core of the Sovereign Hearth."),
    )

    private val BY_ID: Map<String, Trophy> = CATALOG.associateBy { it.id }

    fun byId(id: String): Trophy? = BY_ID[id]

    fun forSeason(seasonId: Int): List<Trophy> = CATALOG.filter { it.seasonId == seasonId }

    fun forSeason(seasonId: Int, rarity: TrophyRarity): Trophy? =
        CATALOG.firstOrNull { it.seasonId == seasonId && it.rarity == rarity }

    fun isOwned(collection: TrophyCollection, trophy: Trophy): Boolean = collection.isOwned(trophy.id)

    fun ownedCount(collection: TrophyCollection): Int = collection.ownedCount

    /** Multiplicative stacking of every owned Trophy on [stat]. */
    fun multiplier(collection: TrophyCollection, stat: TrophyStat): Double {
        if (collection.owned.isEmpty()) return 1.0
        var m = 1.0
        for (x in CATALOG) if (x.stat == stat && collection.isOwned(x.id)) m *= 1.0 + x.bonus
        return m
    }

    /** Multiplicative aggregate of every owned Trophy, ready for TowerStats. */
    fun bonuses(collection: TrophyCollection): TrophyBonuses = TrophyBonuses(
        attackDamage = multiplier(collection, TrophyStat.ATTACK_DAMAGE),
        hull = multiplier(collection, TrophyStat.HULL),
        strikeSpeed = multiplier(collection, TrophyStat.STRIKE_SPEED),
        emberGain = multiplier(collection, TrophyStat.EMBER_GAIN),
        critFactor = multiplier(collection, TrophyStat.CRIT_FACTOR),
        researchSpeed = multiplier(collection, TrophyStat.RESEARCH_SPEED),
        tribute = multiplier(collection, TrophyStat.TRIBUTE),
        emberplate = multiplier(collection, TrophyStat.EMBERPLATE),
    )

    /** Summary lines for the Trophy Vault header: one per stat with an active bonus. */
    fun summaryLines(collection: TrophyCollection): List<String> {
        val b = bonuses(collection)
        return TrophyStat.entries.mapNotNull { s ->
            val m = b.of(s)
            if (m > 1.0 + 1e-12) "${s.label} +${Trophy.pct(m - 1.0)}" else null
        }
    }
}
