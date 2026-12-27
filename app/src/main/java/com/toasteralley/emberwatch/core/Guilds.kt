package com.toasteralley.emberwatch.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Guilds: Emberwatch's guild system, playable solo thanks to simulated Guild mates.
 *
 * Guilds unlock at Stage 3 Wave 10 (the debug bypass opens them early). A player creates a Guild with
 * a custom name and emblem tag, or joins one of the starter Guilds. Every Guild has simulated active
 * mates whose weekly contribution counts toward the Weekly Guild Chests, so solo players earn the full
 * Guild rewards right away. Chests award Guild Crests and Watchwarden Bits.
 *
 * The Guild Shop spends Guild Crests on Diamonds, Mithril, Ember Packs, Watchwarden Bits and returning legacy
 * Festival Trophies, so older event Trophies stay collectible.
 *
 * The Watchwarden is the Guild companion with four Cores (Ember, Assault, Aegis, Bounty) upgraded with
 * Watchwarden Bits, each granting a stacking passive bonus.
 *
 * Modular: state lives in [GuildState] with JSON persistence; [GuildBonuses] is ready for TowerStats.
 */
enum class WatchwardenCore(val label: String, val stat: TrophyStat, val bonusPerLevel: Double, val description: String) {
    EMBER("Ember Core", TrophyStat.EMBER_GAIN, 0.01, "Ember Gain multiplier"),
    ASSAULT("Assault Core", TrophyStat.ATTACK_DAMAGE, 0.01, "Attack Damage multiplier"),
    AEGIS("Aegis Core", TrophyStat.HULL, 0.01, "Health multiplier"),
    BOUNTY("Bounty Core", TrophyStat.TRIBUTE, 0.01, "Tribute multiplier"),
}

/** Passive multipliers from the Watchwarden Cores and owned Trophies (1.0 = no bonus). */
data class GuildBonuses(
    val emberGain: Double = 1.0,
    val attackDamage: Double = 1.0,
    val hull: Double = 1.0,
    val tribute: Double = 1.0,
) {
    companion object { val NONE = GuildBonuses() }
}

data class GuildMate(val name: String, val weeklyContribution: Int)

data class StarterGuild(
    val id: String,
    val name: String,
    val emblemTag: String,
    val motto: String,
    val mates: List<GuildMate>,
)

enum class GuildContractKind(val label: String) {
    SHARED_BOSS_KILLS("Shared boss kills"),
    TOTAL_WAVES_CLEARED("Total waves cleared"),
    RUN_MILESTONES("Runs finished"),
}

/**
 * A weekly Guild Contract: a shared goal the whole Guild works toward together (the player's own
 * progress plus simulated mates). Distinct from the passive Weekly Guild Chests.
 */
data class GuildContract(
    val id: String,
    val title: String,
    val kind: GuildContractKind,
    val target: Long,
    val guildCrests: Int,
    val watchwardenBits: Int,
    /** Share of [target] the simulated mates complete over the week (0..1). */
    val mateShare: Double,
)

data class GuildChest(
    val id: String,
    val name: String,
    val contributionRequired: Int,
    val guildCrests: Int,
    val watchwardenBits: Int,
)

enum class GuildShopReward(val label: String) {
    DIAMONDS("Diamonds"),
    MITHRIL("Mithril"),
    EMBERS("Embers"),
    WATCHWARDEN_BITS("Watchwarden Bits"),
    LEGACY_TROPHY("Legacy Trophy"),
}

data class GuildShopItem(
    val id: String,
    val name: String,
    val costCrests: Int,
    val reward: GuildShopReward,
    val amount: Long = 0,
    val trophyId: String? = null,
    /** 0 = unlimited purchases per week. */
    val limitPerWeek: Int = 0,
)

/** Rewards bought in the Guild Shop that belong to the main economy, waiting for LiveProgress.drainRewards. */
data class GuildShopRewards(
    var diamonds: Long = 0,
    var mithril: Long = 0,
    var embers: Long = 0,
) {
    val isEmpty: Boolean get() = diamonds == 0L && mithril == 0L && embers == 0L
}

/** Persisted Guild progress. */
class GuildState {
    var guildId: String? = null
    var guildName: String = ""
    var emblemTag: String = ""
    var founded: Boolean = false
    var guildCrests: Int = 0
    var watchwardenBits: Int = 0
    var weekIndex: Long = -1
    var playerContribution: Int = 0
    var seasonalPoints: Long = 0
    val claimedChests: MutableSet<String> = LinkedHashSet()
    /** Player progress on this week's Guild Contracts, by contract id. */
    val contractProgress: MutableMap<String, Long> = LinkedHashMap()
    val claimedContracts: MutableSet<String> = LinkedHashSet()
    val coreLevels: MutableMap<WatchwardenCore, Int> = LinkedHashMap()
    val shopPurchases: MutableMap<String, Int> = LinkedHashMap()
    val pendingRewards: GuildShopRewards = GuildShopRewards()
    var lifetimeCrestsEarned: Long = 0

    val inGuild: Boolean get() = guildId != null

    fun coreLevel(core: WatchwardenCore): Int = coreLevels[core] ?: 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("guildId", guildId ?: JSONObject.NULL)
        put("guildName", guildName)
        put("emblemTag", emblemTag)
        put("founded", founded)
        put("guildCrests", guildCrests)
        put("watchwardenBits", watchwardenBits)
        put("weekIndex", weekIndex)
        put("playerContribution", playerContribution)
        put("seasonalPoints", seasonalPoints)
        put("claimedChests", JSONArray(claimedChests.toList()))
        put("contractProgress", JSONObject().also { o -> contractProgress.forEach { (k, v) -> o.put(k, v) } })
        put("claimedContracts", JSONArray(claimedContracts.toList()))
        put("coreLevels", JSONObject().also { o -> coreLevels.forEach { (k, v) -> o.put(k.name, v) } })
        put("shopPurchases", JSONObject().also { o -> shopPurchases.forEach { (k, v) -> o.put(k, v) } })
        put("pendingRewards", JSONObject().apply {
            put("diamonds", pendingRewards.diamonds)
            put("mithril", pendingRewards.mithril)
            put("embers", pendingRewards.embers)
        })
        put("lifetimeCrestsEarned", lifetimeCrestsEarned)
    }

    companion object {
        fun fromJson(o: JSONObject?): GuildState {
            val s = GuildState()
            if (o == null) return s
            // Saves written before the Guilds rename stored these two fields as "warbandId" and "warbandName".
            val idKey = if (o.has("guildId")) "guildId" else "warbandId"
            s.guildId = if (o.isNull(idKey)) null else o.optString(idKey).ifBlank { null }
            s.guildName = o.optString("guildName", o.optString("warbandName", ""))
            s.emblemTag = o.optString("emblemTag", "")
            s.founded = o.optBoolean("founded", false)
            s.guildCrests = o.optInt("guildCrests", 0).coerceAtLeast(0)
            s.watchwardenBits = o.optInt("watchwardenBits", 0).coerceAtLeast(0)
            s.weekIndex = o.optLong("weekIndex", -1)
            s.playerContribution = o.optInt("playerContribution", 0).coerceAtLeast(0)
            s.seasonalPoints = o.optLong("seasonalPoints", 0).coerceAtLeast(0)
            o.optJSONArray("claimedChests")?.let { a -> for (i in 0 until a.length()) s.claimedChests += a.optString(i) }
            o.optJSONObject("contractProgress")?.let { p -> p.keys().forEach { k -> s.contractProgress[k] = p.optLong(k, 0) } }
            o.optJSONArray("claimedContracts")?.let { a -> for (i in 0 until a.length()) s.claimedContracts += a.optString(i) }
            o.optJSONObject("coreLevels")?.let { c ->
                c.keys().forEach { k ->
                    WatchwardenCore.entries.firstOrNull { it.name == k }?.let { core ->
                        s.coreLevels[core] = c.optInt(k, 0).coerceIn(0, Guilds.CORE_MAX_LEVEL)
                    }
                }
            }
            o.optJSONObject("shopPurchases")?.let { p -> p.keys().forEach { k -> s.shopPurchases[k] = p.optInt(k, 0) } }
            o.optJSONObject("pendingRewards")?.let { r ->
                s.pendingRewards.diamonds = SaveMigrations.legacyLong(r, "diamonds", "gems", 0)
                s.pendingRewards.mithril = r.optLong("mithril", 0)
                s.pendingRewards.embers = r.optLong("embers", 0)
            }
            s.lifetimeCrestsEarned = o.optLong("lifetimeCrestsEarned", 0)
            return s
        }

        fun fromJson(text: String?): GuildState =
            fromJson(if (text.isNullOrBlank()) null else runCatching { JSONObject(text) }.getOrNull())
    }
}

object Guilds {
    const val UNLOCK_STAGE = 3
    const val UNLOCK_WAVE = 10
    const val WEEK_MS: Long = 7L * 24 * 60 * 60 * 1000
    /** Monday 2026-01-05 00:00 UTC. */
    const val EPOCH_MS: Long = 1_767_571_200_000L
    const val CORE_MAX_LEVEL = 20
    const val NAME_MIN = 3
    const val NAME_MAX = 20
    const val TAG_MIN = 2
    const val TAG_MAX = 4
    const val CREATED_ID = "created"

    /** Unlocks at Stage 3 Wave 10; [debugBypass] (debug builds only) opens Guilds early. */
    fun isUnlocked(save: SaveData, debugBypass: Boolean = false): Boolean =
        debugBypass || Stages.best(save, UNLOCK_STAGE) >= UNLOCK_WAVE

    fun unlockText(): String = "Unlocks at Stage $UNLOCK_STAGE Wave $UNLOCK_WAVE"

    private fun mates(vararg pairs: Pair<String, Int>) = pairs.map { GuildMate(it.first, it.second) }

    /** Starter NPC Guild roster. Mate contributions alone reach the top chest. */
    val STARTER_GUILDS: List<StarterGuild> = listOf(
        StarterGuild("ashen_brotherhood", "Ashen Brotherhood", "ASH", "Stand together in the ash.",
            mates("Ashwalker" to 180, "Cinderhand" to 160, "Greybellows" to 150, "Sootwarden" to 140)),
        StarterGuild("kilnwardens", "Kilnwardens", "KILN", "Keep the kiln burning.",
            mates("Kilnmaster" to 200, "Bricklayer" to 150, "Stoker" to 150, "Fluekeeper" to 130)),
        StarterGuild("cinder_covenant", "Cinder Covenant", "CNDR", "Sworn to the last ember.",
            mates("Covenant Lead" to 170, "Oathkeeper" to 170, "Sparkbearer" to 150, "Vigilant" to 140)),
        StarterGuild("obsidian_watch", "Obsidian Watch", "OBSW", "Eyes on the black glass.",
            mates("Watch Captain" to 190, "Glasscutter" to 160, "Nightwarden" to 140, "Lookout" to 140)),
    )

    fun starter(id: String): StarterGuild? = STARTER_GUILDS.firstOrNull { it.id == id }

    /** Simulated mates for a player-founded Guild, seeded from its name so they stay stable. */
    fun foundedMates(name: String): List<GuildMate> {
        val pool = listOf("Forgehand", "Emberkin", "Hearthguard", "Coalrunner", "Anvilborn", "Pyrelook", "Slagwright", "Torchbearer")
        val seed = Math.floorMod(name.hashCode(), pool.size)
        return (0 until 4).map { i ->
            GuildMate(pool[(seed + i) % pool.size], 170 - i * 10)
        }
    }

    fun mates(state: GuildState): List<GuildMate> = when {
        !state.inGuild -> emptyList()
        state.founded -> foundedMates(state.guildName)
        else -> starter(state.guildId ?: "")?.mates ?: emptyList()
    }

    fun matesContribution(state: GuildState): Int = mates(state).sumOf { it.weeklyContribution }

    fun weekIndex(nowMs: Long): Long = if (nowMs <= EPOCH_MS) 0 else (nowMs - EPOCH_MS) / WEEK_MS

    /**
     * Rolls weekly contribution, chest claims and Guild Contracts when a new week starts.
     * Guild Crests and Watchwarden Bits are permanent: they never reset between weeks or Festival Seasons.
     */
    fun syncWeek(state: GuildState, nowMs: Long): Boolean {
        val week = weekIndex(nowMs)
        if (state.weekIndex == week) return false
        state.weekIndex = week
        state.playerContribution = 0
        state.claimedChests.clear()
        state.shopPurchases.clear()
        state.contractProgress.clear()
        state.claimedContracts.clear()
        return true
    }

    fun validateName(name: String): String? {
        val n = name.trim()
        return when {
            n.length < NAME_MIN -> "Name needs at least $NAME_MIN characters"
            n.length > NAME_MAX -> "Name can be at most $NAME_MAX characters"
            !n.all { it.isLetterOrDigit() || it == ' ' || it == '\'' || it == '-' } -> "Use letters, numbers, spaces, - or '"
            else -> null
        }
    }

    fun validateTag(tag: String): String? {
        val t = tag.trim()
        return when {
            t.length < TAG_MIN || t.length > TAG_MAX -> "Emblem tag must be $TAG_MIN-$TAG_MAX characters"
            !t.all { it.isLetterOrDigit() } -> "Emblem tag uses letters and numbers only"
            else -> null
        }
    }

    /** Creates a player-founded Guild. Returns null on success or an error message. */
    fun create(state: GuildState, save: SaveData, name: String, emblemTag: String, nowMs: Long, debugBypass: Boolean = false): String? {
        if (!isUnlocked(save, debugBypass)) return unlockText()
        if (state.inGuild) return "Leave your current Guild first"
        validateName(name)?.let { return it }
        validateTag(emblemTag)?.let { return it }
        syncWeek(state, nowMs)
        state.guildId = CREATED_ID
        state.guildName = name.trim()
        state.emblemTag = emblemTag.trim().uppercase()
        state.founded = true
        return null
    }

    /** Joins a starter Guild. Returns null on success or an error message. */
    fun join(state: GuildState, save: SaveData, starterId: String, nowMs: Long, debugBypass: Boolean = false): String? {
        if (!isUnlocked(save, debugBypass)) return unlockText()
        if (state.inGuild) return "Leave your current Guild first"
        val s = starter(starterId) ?: return "Unknown Guild"
        syncWeek(state, nowMs)
        state.guildId = s.id
        state.guildName = s.name
        state.emblemTag = s.emblemTag
        state.founded = false
        return null
    }

    /** Leaves the Guild. Guild Crests, Bits, Cores and Trophies are kept. */
    fun leave(state: GuildState) {
        state.guildId = null
        state.guildName = ""
        state.emblemTag = ""
        state.founded = false
    }

    /** Adds the player's weekly contribution (and seasonal points). */
    fun contribute(state: GuildState, points: Int, nowMs: Long): Boolean {
        if (!state.inGuild || points <= 0) return false
        syncWeek(state, nowMs)
        state.playerContribution += points
        state.seasonalPoints += points
        return true
    }

    /** Weekly total: the player's contribution plus simulated mates. */
    fun weeklyTotal(state: GuildState, nowMs: Long): Int {
        syncWeek(state, nowMs)
        if (!state.inGuild) return 0
        return state.playerContribution + matesContribution(state)
    }

    val CHESTS: List<GuildChest> = listOf(
        GuildChest("chest_bronze", "Bronze Guild Chest", 150, 40, 10),
        GuildChest("chest_silver", "Silver Guild Chest", 350, 90, 25),
        GuildChest("chest_gold", "Gold Guild Chest", 600, 180, 50),
    )

    fun chestUnlocked(state: GuildState, chest: GuildChest, nowMs: Long): Boolean =
        state.inGuild && weeklyTotal(state, nowMs) >= chest.contributionRequired

    fun chestClaimed(state: GuildState, chest: GuildChest): Boolean = chest.id in state.claimedChests

    /** Claims a Weekly Guild Chest once. Returns the chest when claimed, null otherwise. */
    fun claimChest(state: GuildState, chestId: String, nowMs: Long): GuildChest? {
        syncWeek(state, nowMs)
        val chest = CHESTS.firstOrNull { it.id == chestId } ?: return null
        if (!chestUnlocked(state, chest, nowMs) || chestClaimed(state, chest)) return null
        state.claimedChests += chest.id
        state.guildCrests += chest.guildCrests
        state.watchwardenBits += chest.watchwardenBits
        state.lifetimeCrestsEarned += chest.guildCrests
        return chest
    }


    // ---------------------------------------------------------------- Weekly Guild Contracts

    val CONTRACTS: List<GuildContract> = listOf(
        GuildContract("contract_bosses", "Fell 60 bosses together", GuildContractKind.SHARED_BOSS_KILLS, 60, 60, 15, 0.6),
        GuildContract("contract_waves", "Clear 1,500 waves together", GuildContractKind.TOTAL_WAVES_CLEARED, 1_500, 70, 20, 0.6),
        GuildContract("contract_runs", "Finish 30 runs together", GuildContractKind.RUN_MILESTONES, 30, 50, 10, 0.5),
        GuildContract("contract_bosses_elite", "Fell 150 bosses together", GuildContractKind.SHARED_BOSS_KILLS, 150, 120, 30, 0.5),
    )

    fun contract(id: String): GuildContract? = CONTRACTS.firstOrNull { it.id == id }

    /** Records the player's progress on every contract of [kind] this week. */
    fun recordContractProgress(state: GuildState, kind: GuildContractKind, amount: Long, nowMs: Long): Boolean {
        if (!state.inGuild || amount <= 0) return false
        syncWeek(state, nowMs)
        for (c in CONTRACTS) if (c.kind == kind) state.contractProgress[c.id] = (state.contractProgress[c.id] ?: 0L) + amount
        return true
    }

    /**
     * Simulated mates' progress on [c]: grows through the week up to [GuildContract.mateShare] of the
     * target, so the player still has to play to finish the contract.
     */
    fun mateContractProgress(state: GuildState, c: GuildContract, nowMs: Long): Long {
        if (!state.inGuild) return 0
        val week = weekIndex(nowMs)
        val elapsed = if (nowMs <= EPOCH_MS) WEEK_MS else (nowMs - EPOCH_MS) - week * WEEK_MS
        val frac = (elapsed.toDouble() / WEEK_MS).coerceIn(0.0, 1.0)
        // Mates are active from the start of the week: at least a fifth of their share is already done.
        val grown = 0.2 + 0.8 * frac
        return Math.floor(c.target * c.mateShare * grown).toLong()
    }

    fun playerContractProgress(state: GuildState, c: GuildContract): Long = state.contractProgress[c.id] ?: 0L

    fun contractProgress(state: GuildState, c: GuildContract, nowMs: Long): Long {
        syncWeek(state, nowMs)
        return (playerContractProgress(state, c) + mateContractProgress(state, c, nowMs)).coerceAtMost(c.target)
    }

    fun contractComplete(state: GuildState, c: GuildContract, nowMs: Long): Boolean =
        state.inGuild && contractProgress(state, c, nowMs) >= c.target

    fun contractClaimed(state: GuildState, c: GuildContract): Boolean = c.id in state.claimedContracts

    /** Claims a completed Guild Contract once. Returns the contract when claimed. */
    fun claimContract(state: GuildState, contractId: String, nowMs: Long): GuildContract? {
        syncWeek(state, nowMs)
        val c = contract(contractId) ?: return null
        if (!contractComplete(state, c, nowMs) || contractClaimed(state, c)) return null
        state.claimedContracts += c.id
        state.guildCrests += c.guildCrests
        state.watchwardenBits += c.watchwardenBits
        state.lifetimeCrestsEarned += c.guildCrests
        return c
    }

    // ---------------------------------------------------------------- Guild Shop

    val GUILD_SHOP_BASE: List<GuildShopItem> = listOf(
        GuildShopItem("gs_gems", "Pouch of Diamonds", 60, GuildShopReward.DIAMONDS, 20, limitPerWeek = 5),
        GuildShopItem("gs_mithril", "Mithril Bundle", 90, GuildShopReward.MITHRIL, 8, limitPerWeek = 5),
        GuildShopItem("gs_embers", "Ember Pack", 40, GuildShopReward.EMBERS, 40_000, limitPerWeek = 10),
        GuildShopItem("gs_bits", "Watchwarden Bits", 50, GuildShopReward.WATCHWARDEN_BITS, 15, limitPerWeek = 5),
    )

    /** How many legacy Trophies the Guild Shop stocks at once. */
    const val LEGACY_STOCK = 6

    /**
     * Rotating legacy Trophy stock: legacy Trophies the player does not own, windowed by week so the
     * stock rotates and every older Trophy comes back around.
     */
    fun legacyStock(festival: FestivalState, nowMs: Long): List<Trophy> {
        val legacy = HearthFestivals.legacyTrophies(festival, nowMs).filter { !festival.trophies.isOwned(it.id) }
        if (legacy.size <= LEGACY_STOCK) return legacy
        val start = Math.floorMod(weekIndex(nowMs) * LEGACY_STOCK, legacy.size.toLong()).toInt()
        return (0 until LEGACY_STOCK).map { legacy[(start + it) % legacy.size] }
    }

    fun guildShopItems(festival: FestivalState, nowMs: Long): List<GuildShopItem> =
        GUILD_SHOP_BASE + legacyStock(festival, nowMs).map { t ->
            GuildShopItem("gs_${t.id}", t.name, t.rarity.guildCrestPrice, GuildShopReward.LEGACY_TROPHY, 1, t.id, limitPerWeek = 1)
        }

    fun purchasesLeft(state: GuildState, item: GuildShopItem): Int =
        if (item.limitPerWeek <= 0) Int.MAX_VALUE else (item.limitPerWeek - (state.shopPurchases[item.id] ?: 0)).coerceAtLeast(0)

    fun canBuy(state: GuildState, festival: FestivalState, item: GuildShopItem): Boolean {
        if (!state.inGuild) return false
        if (state.guildCrests < item.costCrests || purchasesLeft(state, item) <= 0) return false
        if (item.trophyId != null && festival.trophies.isOwned(item.trophyId)) return false
        return true
    }

    /** Buys a Guild Shop item with Guild Crests. Returns true on success. */
    fun buy(state: GuildState, festival: FestivalState, itemId: String, nowMs: Long): Boolean {
        syncWeek(state, nowMs)
        HearthFestivals.syncSeason(festival, nowMs)
        val item = guildShopItems(festival, nowMs).firstOrNull { it.id == itemId } ?: return false
        if (!canBuy(state, festival, item)) return false
        state.guildCrests -= item.costCrests
        state.shopPurchases[item.id] = (state.shopPurchases[item.id] ?: 0) + 1
        when (item.reward) {
            GuildShopReward.DIAMONDS -> state.pendingRewards.diamonds += item.amount
            GuildShopReward.MITHRIL -> state.pendingRewards.mithril += item.amount
            GuildShopReward.EMBERS -> state.pendingRewards.embers += item.amount
            GuildShopReward.WATCHWARDEN_BITS -> state.watchwardenBits += item.amount.toInt()
            GuildShopReward.LEGACY_TROPHY -> item.trophyId?.let { festival.trophies.grant(it, TrophySource.GUILD_SHOP) }
        }
        return true
    }

    // ---------------------------------------------------------------- Watchwarden

    /** Watchwarden Bits needed to go from [level] to [level] + 1. */
    fun coreUpgradeCost(level: Int): Int = 10 + level * 5

    fun canUpgradeCore(state: GuildState, core: WatchwardenCore): Boolean {
        val level = state.coreLevel(core)
        return state.inGuild && level < CORE_MAX_LEVEL && state.watchwardenBits >= coreUpgradeCost(level)
    }

    fun upgradeCore(state: GuildState, core: WatchwardenCore): Boolean {
        if (!canUpgradeCore(state, core)) return false
        val level = state.coreLevel(core)
        state.watchwardenBits -= coreUpgradeCost(level)
        state.coreLevels[core] = level + 1
        return true
    }

    fun coreMultiplier(state: GuildState, core: WatchwardenCore): Double =
        Math.pow(1.0 + core.bonusPerLevel, state.coreLevel(core).toDouble())

    /** Watchwarden Core bonuses combined multiplicatively with owned Trophy bonuses. */
    fun bonuses(state: GuildState, festival: FestivalState): GuildBonuses {
        val t = Trophies.bonuses(festival.trophies)
        return GuildBonuses(
            emberGain = coreMultiplier(state, WatchwardenCore.EMBER) * t.emberGain,
            attackDamage = coreMultiplier(state, WatchwardenCore.ASSAULT) * t.attackDamage,
            hull = coreMultiplier(state, WatchwardenCore.AEGIS) * t.hull,
            tribute = coreMultiplier(state, WatchwardenCore.BOUNTY) * t.tribute,
        )
    }

    /** Watchwarden Core bonuses only. */
    fun coreBonuses(state: GuildState): GuildBonuses = GuildBonuses(
        emberGain = coreMultiplier(state, WatchwardenCore.EMBER),
        attackDamage = coreMultiplier(state, WatchwardenCore.ASSAULT),
        hull = coreMultiplier(state, WatchwardenCore.AEGIS),
        tribute = coreMultiplier(state, WatchwardenCore.BOUNTY),
    )
}
