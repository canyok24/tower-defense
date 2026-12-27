package com.toasteralley.emberwatch.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Hearth Festivals: Emberwatch's rotating bi-weekly Festival Seasons.
 *
 * Each Festival Season lasts 14 days and cycles through Festival Seasons 1-10. During a season, players
 * complete Festival Missions (waves cleared, bosses felled, runs finished, upgrades bought, Diamonds spent,
 * and more) to earn Festival Medals. The Festival Milestone Track grants the season's featured Trophies
 * automatically: 150 Medals earned grants the lower featured Trophy (Iron or Gilded) and 400 Medals the
 * higher one (Volcanic or Sovereign). The Festival Shop spends Medals on Diamonds, Mithril, Reroll Shards and
 * the season's other two featured Trophies.
 *
 * Medal rewards that belong to the main economy (Diamonds, Mithril, Reroll Shards, Embers) are accumulated in
 * [FestivalState.pendingRewards] until LiveProgress.drainRewards credits SaveData. Trophy ownership lives in
 * [FestivalState.trophies]. Modular: nothing here touches SaveData.
 */
enum class FestivalMissionKind(val label: String) {
    WAVES_CLEARED("Waves cleared"),
    BOSSES_FELLED("Bosses felled"),
    RUNS_FINISHED("Runs finished"),
    UPGRADES_BOUGHT("Upgrades bought"),
    DIAMONDS_SPENT("Diamonds spent"),
    MOBS_DEFEATED("Mobs defeated"),
    EMBERS_EARNED("Embers earned"),
    RESEARCH_COMPLETED("Research Bay levels completed"),
    BEST_WAVE("Best wave reached in one run"),
    ELITES_FELLED("Elites felled"),
}

data class FestivalMission(
    val id: String,
    val title: String,
    val kind: FestivalMissionKind,
    val target: Long,
    val medals: Int,
) {
    /** Best-wave missions keep the highest single value instead of summing. */
    val keepsBest: Boolean get() = kind == FestivalMissionKind.BEST_WAVE
}

enum class FestivalRewardKind(val label: String) {
    DIAMONDS("Diamonds"),
    MITHRIL("Mithril"),
    REROLL_SHARDS("Reroll Shards"),
    EMBERS("Embers"),
    TROPHY("Trophy"),
}

/** Rewards waiting to be credited to the main economy by LiveProgress.drainRewards. */
data class FestivalRewards(
    var diamonds: Long = 0,
    var mithril: Long = 0,
    var rerollShards: Long = 0,
    var embers: Long = 0,
) {
    val isEmpty: Boolean get() = diamonds == 0L && mithril == 0L && rerollShards == 0L && embers == 0L
}

data class FestivalShopItem(
    val id: String,
    val name: String,
    val costMedals: Int,
    val reward: FestivalRewardKind,
    val amount: Long = 0,
    /** Trophy granted when [reward] is TROPHY. */
    val trophyId: String? = null,
    /** 0 = unlimited purchases per season. */
    val limitPerSeason: Int = 0,
)

/** One step of the Festival Milestone Track. */
data class FestivalMilestone(
    val medalsRequired: Int,
    val trophyId: String,
)

/** Persisted Hearth Festival progress. */
class FestivalState {
    /** Absolute bi-weekly cycle index this state belongs to (-1 = not started). */
    var cycleIndex: Long = -1
    /** Festival Medals available to spend. */
    var medals: Int = 0
    /** Festival Medals earned this season (spending never lowers milestone progress). */
    var medalsEarned: Int = 0
    val missionProgress: MutableMap<String, Long> = LinkedHashMap()
    val claimedMissions: MutableSet<String> = LinkedHashSet()
    val claimedMilestones: MutableSet<Int> = LinkedHashSet()
    val shopPurchases: MutableMap<String, Int> = LinkedHashMap()
    val trophies: TrophyCollection = TrophyCollection()
    val pendingRewards: FestivalRewards = FestivalRewards()
    /** Highest Festival Season reached, used to decide which Trophies have become legacy returns. */
    var highestCycleSeen: Long = -1

    fun toJson(): JSONObject = JSONObject().apply {
        put("cycleIndex", cycleIndex)
        put("medals", medals)
        put("medalsEarned", medalsEarned)
        put("missionProgress", JSONObject().also { o -> missionProgress.forEach { (k, v) -> o.put(k, v) } })
        put("claimedMissions", JSONArray(claimedMissions.toList()))
        put("claimedMilestones", JSONArray(claimedMilestones.toList()))
        put("shopPurchases", JSONObject().also { o -> shopPurchases.forEach { (k, v) -> o.put(k, v) } })
        put("trophies", JSONArray(trophies.owned.toList()))
        put("trophySources", JSONObject().also { o -> trophies.sources.forEach { (k, v) -> o.put(k, v.name) } })
        put("pendingRewards", JSONObject().apply {
            put("diamonds", pendingRewards.diamonds)
            put("mithril", pendingRewards.mithril)
            put("rerollShards", pendingRewards.rerollShards)
            put("embers", pendingRewards.embers)
        })
        put("highestCycleSeen", highestCycleSeen)
    }

    companion object {
        fun fromJson(o: JSONObject?): FestivalState {
            val s = FestivalState()
            if (o == null) return s
            s.cycleIndex = o.optLong("cycleIndex", -1)
            s.medals = o.optInt("medals", 0).coerceAtLeast(0)
            s.medalsEarned = o.optInt("medalsEarned", 0).coerceAtLeast(0)
            o.optJSONObject("missionProgress")?.let { p -> p.keys().forEach { k -> s.missionProgress[k] = p.optLong(k, 0) } }
            o.optJSONArray("claimedMissions")?.let { a -> for (i in 0 until a.length()) s.claimedMissions += a.optString(i) }
            o.optJSONArray("claimedMilestones")?.let { a -> for (i in 0 until a.length()) s.claimedMilestones += a.optInt(i) }
            o.optJSONObject("shopPurchases")?.let { p -> p.keys().forEach { k -> s.shopPurchases[k] = p.optInt(k, 0) } }
            o.optJSONArray("trophies")?.let { a -> for (i in 0 until a.length()) a.optString(i).let { if (Trophies.byId(it) != null) s.trophies.owned += it } }
            o.optJSONObject("trophySources")?.let { p ->
                p.keys().forEach { k ->
                    val src = TrophySource.entries.firstOrNull { it.name == p.optString(k) }
                    if (src != null && k in s.trophies.owned) s.trophies.sources[k] = src
                }
            }
            o.optJSONObject("pendingRewards")?.let { r ->
                s.pendingRewards.diamonds = SaveMigrations.legacyLong(r, "diamonds", "gems", 0)
                s.pendingRewards.mithril = r.optLong("mithril", 0)
                s.pendingRewards.rerollShards = r.optLong("rerollShards", 0)
                s.pendingRewards.embers = r.optLong("embers", 0)
            }
            s.highestCycleSeen = o.optLong("highestCycleSeen", s.cycleIndex)
            return s
        }

        fun fromJson(text: String?): FestivalState =
            fromJson(if (text.isNullOrBlank()) null else runCatching { JSONObject(text) }.getOrNull())
    }
}

object HearthFestivals {
    const val SEASON_LENGTH_MS: Long = 14L * 24 * 60 * 60 * 1000
    /** Monday 2026-01-05 00:00 UTC: start of Festival Season 1. */
    const val EPOCH_MS: Long = 1_767_571_200_000L
    const val MILESTONE_LOW = 150
    const val MILESTONE_HIGH = 400

    val SEASON_NAMES = listOf(
        "First Lighting", "Ash Vigil", "Kiln Tide", "Cinderwake", "Hearthfire",
        "Obsidian March", "Emberfall", "Goldvein", "Pyre Crown", "Sovereign Watch",
    )

    /** Absolute bi-weekly cycle index (0 during the first season; before the epoch counts as 0). */
    fun cycleIndex(nowMs: Long): Long = if (nowMs <= EPOCH_MS) 0 else (nowMs - EPOCH_MS) / SEASON_LENGTH_MS

    /** Featured Festival Season 1-10 for [nowMs]. */
    fun seasonId(nowMs: Long): Int = (cycleIndex(nowMs) % Trophies.SEASON_COUNT).toInt() + 1

    fun seasonName(seasonId: Int): String = SEASON_NAMES[(seasonId - 1).coerceIn(0, SEASON_NAMES.size - 1)]

    fun seasonEndsAt(nowMs: Long): Long = EPOCH_MS + (cycleIndex(nowMs) + 1) * SEASON_LENGTH_MS

    fun seasonRemainingMs(nowMs: Long): Long = (seasonEndsAt(nowMs) - nowMs).coerceAtLeast(0)

    /** 14 Festival Missions, the same board every season. */
    val MISSIONS: List<FestivalMission> = listOf(
        FestivalMission("fm_waves_50", "Clear 50 waves", FestivalMissionKind.WAVES_CLEARED, 50, 20),
        FestivalMission("fm_waves_250", "Clear 250 waves", FestivalMissionKind.WAVES_CLEARED, 250, 45),
        FestivalMission("fm_waves_1000", "Clear 1,000 waves", FestivalMissionKind.WAVES_CLEARED, 1_000, 80),
        FestivalMission("fm_bosses_5", "Fell 5 bosses", FestivalMissionKind.BOSSES_FELLED, 5, 25),
        FestivalMission("fm_bosses_25", "Fell 25 bosses", FestivalMissionKind.BOSSES_FELLED, 25, 50),
        FestivalMission("fm_runs_3", "Finish 3 runs", FestivalMissionKind.RUNS_FINISHED, 3, 20),
        FestivalMission("fm_runs_12", "Finish 12 runs", FestivalMissionKind.RUNS_FINISHED, 12, 45),
        FestivalMission("fm_upgrades_25", "Buy 25 upgrades", FestivalMissionKind.UPGRADES_BOUGHT, 25, 20),
        FestivalMission("fm_upgrades_100", "Buy 100 upgrades", FestivalMissionKind.UPGRADES_BOUGHT, 100, 40),
        FestivalMission("fm_gems_100", "Spend 100 Diamonds", FestivalMissionKind.DIAMONDS_SPENT, 100, 30),
        FestivalMission("fm_gems_500", "Spend 500 Diamonds", FestivalMissionKind.DIAMONDS_SPENT, 500, 60),
        FestivalMission("fm_mobs_2500", "Defeat 2,500 mobs", FestivalMissionKind.MOBS_DEFEATED, 2_500, 35),
        FestivalMission("fm_research_5", "Complete 5 Research Bay levels", FestivalMissionKind.RESEARCH_COMPLETED, 5, 30),
        FestivalMission("fm_best_wave_150", "Reach Wave 150 in one run", FestivalMissionKind.BEST_WAVE, 150, 40),
    )

    private val MISSION_BY_ID = MISSIONS.associateBy { it.id }
    fun mission(id: String): FestivalMission? = MISSION_BY_ID[id]

    /** Total Medals available from the mission board (540). */
    val totalMissionMedals: Int get() = MISSIONS.sumOf { it.medals }

    /**
     * Rolls [state] into the season containing [nowMs]. Seasonal mission progress, claims, milestone
     * claims, shop limits and earned-medal progress reset; unspent Medals and owned Trophies carry over.
     */
    fun syncSeason(state: FestivalState, nowMs: Long): Boolean {
        val cycle = cycleIndex(nowMs)
        if (state.cycleIndex == cycle) {
            if (cycle > state.highestCycleSeen) state.highestCycleSeen = cycle
            return false
        }
        val fresh = state.cycleIndex < 0
        state.cycleIndex = cycle
        state.highestCycleSeen = maxOf(state.highestCycleSeen, cycle)
        if (!fresh || state.missionProgress.isNotEmpty() || state.claimedMissions.isNotEmpty()) {
            state.missionProgress.clear()
            state.claimedMissions.clear()
            state.claimedMilestones.clear()
            state.shopPurchases.clear()
            state.medalsEarned = 0
        }
        return true
    }

    /** Records progress on every mission of [kind]. Returns missions that became complete. */
    fun recordProgress(state: FestivalState, kind: FestivalMissionKind, amount: Long, nowMs: Long): List<FestivalMission> {
        syncSeason(state, nowMs)
        if (amount <= 0) return emptyList()
        val done = ArrayList<FestivalMission>()
        for (m in MISSIONS) if (m.kind == kind) {
            val before = state.missionProgress[m.id] ?: 0L
            val after = if (m.keepsBest) maxOf(before, amount) else before + amount
            state.missionProgress[m.id] = after
            if (before < m.target && after >= m.target) done += m
        }
        return done
    }

    fun progress(state: FestivalState, m: FestivalMission): Long = (state.missionProgress[m.id] ?: 0L).coerceAtMost(m.target)
    fun isComplete(state: FestivalState, m: FestivalMission): Boolean = (state.missionProgress[m.id] ?: 0L) >= m.target
    fun isClaimed(state: FestivalState, m: FestivalMission): Boolean = m.id in state.claimedMissions
    fun canClaim(state: FestivalState, m: FestivalMission): Boolean = isComplete(state, m) && !isClaimed(state, m)

    /** Claims a completed mission's Medals once. Returns Medals granted (0 if not claimable). */
    fun claimMission(state: FestivalState, missionId: String, nowMs: Long): Int {
        syncSeason(state, nowMs)
        val m = mission(missionId) ?: return 0
        if (!canClaim(state, m)) return 0
        state.claimedMissions += m.id
        state.medals += m.medals
        state.medalsEarned += m.medals
        grantMilestones(state, nowMs)
        return m.medals
    }

    fun claimAllMissions(state: FestivalState, nowMs: Long): Int = MISSIONS.sumOf { claimMission(state, it.id, nowMs) }

    /**
     * Milestone Track for a season. Odd seasons: 150 Medals = Iron, 400 = Volcanic.
     * Even seasons: 150 Medals = Gilded, 400 = Sovereign.
     */
    fun milestones(seasonId: Int): List<FestivalMilestone> {
        val low = if (seasonId % 2 == 1) TrophyRarity.IRON else TrophyRarity.GILDED
        val high = if (seasonId % 2 == 1) TrophyRarity.VOLCANIC else TrophyRarity.SOVEREIGN
        return listOfNotNull(
            Trophies.forSeason(seasonId, low)?.let { FestivalMilestone(MILESTONE_LOW, it.id) },
            Trophies.forSeason(seasonId, high)?.let { FestivalMilestone(MILESTONE_HIGH, it.id) },
        )
    }

    /** The season's two featured Trophies sold in the Festival Shop (the ones not on the Milestone Track). */
    fun shopTrophies(seasonId: Int): List<Trophy> {
        val onTrack = milestones(seasonId).map { it.trophyId }.toSet()
        return Trophies.forSeason(seasonId).filter { it.id !in onTrack }
    }

    /** Grants every reached milestone Trophy not yet granted this season. Returns newly granted Trophies. */
    fun grantMilestones(state: FestivalState, nowMs: Long): List<Trophy> {
        syncSeason(state, nowMs)
        val season = seasonId(nowMs)
        val granted = ArrayList<Trophy>()
        for (ms in milestones(season)) if (state.medalsEarned >= ms.medalsRequired && ms.medalsRequired !in state.claimedMilestones) {
            state.claimedMilestones += ms.medalsRequired
            val trophy = Trophies.byId(ms.trophyId) ?: continue
            state.trophies.grant(trophy.id, TrophySource.FESTIVAL_MILESTONE)
            granted += trophy
        }
        return granted
    }

    /** Festival Shop stock for the current season. */
    fun shopItems(nowMs: Long): List<FestivalShopItem> {
        val season = seasonId(nowMs)
        val base = listOf(
            FestivalShopItem("fs_gems_small", "Pouch of Diamonds", 40, FestivalRewardKind.DIAMONDS, 25, limitPerSeason = 5),
            FestivalShopItem("fs_gems_large", "Chest of Diamonds", 120, FestivalRewardKind.DIAMONDS, 90, limitPerSeason = 3),
            FestivalShopItem("fs_mithril", "Mithril Bundle", 60, FestivalRewardKind.MITHRIL, 10, limitPerSeason = 5),
            FestivalShopItem("fs_reroll", "Reroll Shards", 50, FestivalRewardKind.REROLL_SHARDS, 5, limitPerSeason = 5),
            FestivalShopItem("fs_embers", "Ember Pack", 30, FestivalRewardKind.EMBERS, 50_000, limitPerSeason = 10),
        )
        val trophies = shopTrophies(season).map { t ->
            FestivalShopItem("fs_${t.id}", t.name, t.rarity.festivalMedalPrice, FestivalRewardKind.TROPHY, 1, t.id, limitPerSeason = 1)
        }
        return base + trophies
    }

    fun purchasesLeft(state: FestivalState, item: FestivalShopItem): Int =
        if (item.limitPerSeason <= 0) Int.MAX_VALUE else (item.limitPerSeason - (state.shopPurchases[item.id] ?: 0)).coerceAtLeast(0)

    fun canBuy(state: FestivalState, item: FestivalShopItem): Boolean {
        if (state.medals < item.costMedals || purchasesLeft(state, item) <= 0) return false
        if (item.trophyId != null && state.trophies.isOwned(item.trophyId)) return false
        return true
    }

    /** Buys a Festival Shop item with Medals. Returns true on success. */
    fun buy(state: FestivalState, itemId: String, nowMs: Long): Boolean {
        syncSeason(state, nowMs)
        val item = shopItems(nowMs).firstOrNull { it.id == itemId } ?: return false
        if (!canBuy(state, item)) return false
        state.medals -= item.costMedals
        state.shopPurchases[item.id] = (state.shopPurchases[item.id] ?: 0) + 1
        when (item.reward) {
            FestivalRewardKind.DIAMONDS -> state.pendingRewards.diamonds += item.amount
            FestivalRewardKind.MITHRIL -> state.pendingRewards.mithril += item.amount
            FestivalRewardKind.REROLL_SHARDS -> state.pendingRewards.rerollShards += item.amount
            FestivalRewardKind.EMBERS -> state.pendingRewards.embers += item.amount
            FestivalRewardKind.TROPHY -> item.trophyId?.let { state.trophies.grant(it, TrophySource.FESTIVAL_SHOP) }
        }
        return true
    }

    /**
     * Legacy Trophies: Trophies from Festival Seasons that have already run and are not the current
     * featured season. These return in the Guild Shop for Guild Crests.
     */
    fun legacyTrophies(state: FestivalState, nowMs: Long): List<Trophy> {
        val current = seasonId(nowMs)
        val reached = maxOf(state.highestCycleSeen, cycleIndex(nowMs))
        return Trophies.CATALOG.filter { t ->
            t.legacyReturning && t.seasonId != current && (t.seasonId - 1) <= reached
        }
    }

    fun isLegacy(state: FestivalState, trophy: Trophy, nowMs: Long): Boolean =
        legacyTrophies(state, nowMs).any { it.id == trophy.id }
}
