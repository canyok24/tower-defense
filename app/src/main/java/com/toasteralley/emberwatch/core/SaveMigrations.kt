package com.toasteralley.emberwatch.core

/** Fields that existed in older save versions and are only read for migration. */
data class LegacyFields(
    val unlockedTier: Int = 1,
    val selectedTier: Int = 1,
    /** Pre-v5 saves stored the currency under "coins" (now "bounty"). */
    val coins: Double? = null,
    /** Pre-v6 Diamond Ancient levels (Ember Nova, Frost Lattice, Chain Arc, Gravity Well). */
    val oldAncients: Map<String, Int> = emptyMap(),
    /** Pre-v8 active Research Bay rows whose project name is no longer an enum value (GAME_SPEED_2X…15X). */
    val oldActiveResearch: List<LegacyActiveResearch> = emptyList(),
)

/** An in-progress Research Bay timer that could not be parsed as a current [ResearchProject]. */
data class LegacyActiveResearch(val project: String, val targetLevel: Int, val startMs: Long, val endMs: Long)

/** Pure save migrations (unit-tested; SaveStore only extracts the raw fields). */
object SaveMigrations {
    /**
     * Dec 26, 2026: the Shield stats became Health and Heal. Saves written before the rename store the
     * Workshop levels as HULL_INTEGRITY / CORE_REPAIR and the Mastery levels as HULL_INTEGRITY_MASTERY /
     * CORE_REPAIR_MASTERY. Move them onto the new keys on every load so existing saves keep their levels.
     */
    fun migrateLegacyHealthHealKeys(
        workshop: MutableMap<String, Int>,
        masteries: MutableMap<String, Int>,
        workshopEmberUnlocks: MutableSet<String>,
    ) {
        fun move(map: MutableMap<String, Int>, old: String, new: String) {
            map.remove(old)?.let { map[new] = maxOf(map[new] ?: 0, it) }
        }
        move(workshop, "HULL_INTEGRITY", Upgrade.HEALTH.saveKey)
        move(workshop, "CORE_REPAIR", Upgrade.HEAL.saveKey)
        move(masteries, "HULL_INTEGRITY_MASTERY", Mastery.HEALTH_MASTERY.saveKey)
        move(masteries, "CORE_REPAIR_MASTERY", Mastery.HEAL_MASTERY.saveKey)
        for ((old, new) in listOf("HULL_INTEGRITY" to Upgrade.HEALTH.saveKey, "CORE_REPAIR" to Upgrade.HEAL.saveKey)) {
            if (workshopEmberUnlocks.remove(old)) workshopEmberUnlocks += new
        }
    }

    /** Old v2 WorkshopStat names -> new upgrades. */
    /** v3 -> v4: Shield upgrades renamed (labels and enum names); formulas, caps and costs identical. */
    val SHIELD_V3_TO_V4: Map<String, Upgrade> = mapOf(
        "HEALTH" to Upgrade.HEALTH, "HEALTH_REGEN" to Upgrade.HEAL,
        "DEFENSE_PCT" to Upgrade.BARRIER, "DEFENSE_ABS" to Upgrade.PLATING,
        "THORNS" to Upgrade.COUNTERFIRE, "LIFESTEAL" to Upgrade.DRAIN, "KNOCKBACK" to Upgrade.REPULSE,
        "ORBS" to Upgrade.SATELLITES, "SHOCKWAVE" to Upgrade.PULSE, "DEATH_DEFY" to Upgrade.LAST_STAND,
        "WALL_HEALTH" to Upgrade.FORTIFICATION, "WALL_REBUILD" to Upgrade.RECONSTRUCTION, "LAND_MINES" to Upgrade.CHARGES,
    )

    val WORKSHOP_V2_TO_V3: Map<String, Upgrade> = mapOf(
        "ATTACK" to Upgrade.DAMAGE,          // Assault
        "ATTACK_SPEED" to Upgrade.ATTACK_SPEED,
        "CRIT_CHANCE" to Upgrade.CRIT_CHANCE,
        "CRIT_FACTOR" to Upgrade.CRIT_FACTOR,
        "HEALTH" to Upgrade.HEALTH,          // Shield
        "DEFENSE" to Upgrade.BARRIER,
    )

    /**
     * Brings [save] (already filled with all fields that still exist) from
     * [fromVersion] up to [SaveData.CURRENT_VERSION].
     */
    /**
     * Clamp every workshop level to the current max level and drop unknown keys. Runs on EVERY load
     * (not only on a version bump) so a rebalance that lowers a max level (e.g. Crit Factor 500 -> 175)
     * clamps saves written by earlier builds of the same save version.
     */
    /** Clamp stage selection / legacy unlocks to the stages in this build (5). Runs on every load. */
    fun clampStages(save: SaveData): SaveData {
        save.selectedStage = save.selectedStage.coerceIn(1, StageDefinitions.STAGE_COUNT)
        save.legacyUnlockedStage = save.legacyUnlockedStage.coerceIn(1, StageDefinitions.STAGE_COUNT)
        return save
    }

    /** Everything that must hold for any loaded save, whatever its version. */
    fun normalize(save: SaveData): SaveData {
        clampResearch(clampSpeed(clampStages(clampWorkshop(save))))
        // Saves already on the 24-milestone ladder (v14+) were settled by migrateLadderV14; the old
        // settlement would subtract the retired flat awards again from newly reached rows.
        if (StageMithril.LADDER_V14_KEY !in save.awardedEvents && save.version < 14) StageMithril.settle(save)
        // Ancients: saves written before the internal rename stored the earlier enum names.
        AncientSaveKeys.normalize(save)
        return save
    }

    /**
     * v10 -> v11 Research Bay overhaul.
     *  - Each 10-level Workshop Research Bay line becomes a deep line; the old level maps to the smallest
     *    deep level with at least the same extra Workshop levels ([WorkshopLabs.migrateLegacyLevel]).
     *  - A running Research Bay timer keeps its times; its target maps the same way.
     *  - Old slots (2 base + Bay Expansion levels) become unlocked Diamond slots, so nobody loses a slot.
     *  - A running Bay Expansion timer is refunded (Ember) and dropped.
     *  - Running timers are assigned slots 0, 1, … in order.
     *  - Game Speed keeps its level, timer and per-level times.
     */
    fun migrateResearchV11(save: SaveData) {
        // Dec 22, 2026: the Pulse split removed PULSE from WorkshopLabs.PROJECTS (Pulse Rate has no Research line),
        // so the v11 legacy conversion of old Pulse Research is done here explicitly, on the old PULSE_EXT key,
        // before v15 moves those levels to PULSE_DAMAGE_EXT. Saves v11-v14 already have deep levels, so they skip this.
        val legacyPulse = save.research[ResearchProject.PULSE_EXT.saveKey]
        if (legacyPulse != null) {
            save.research[ResearchProject.PULSE_EXT.saveKey] = WorkshopLabs.migrateLegacyLevel(Upgrade.PULSE_DAMAGE, legacyPulse)
        }
        for ((u, p) in WorkshopLabs.PROJECTS) {
            val old = save.research[p.saveKey] ?: continue
            save.research[p.saveKey] = WorkshopLabs.migrateLegacyLevel(u, old)
        }
        val bayLevel = (save.research[ResearchProject.BAY_EXPANSION.saveKey] ?: 0).coerceIn(0, 2)
        save.researchSlotsUnlocked = maxOf(save.researchSlotsUnlocked, 2 + bayLevel).coerceIn(1, ResearchBay.MAX_SLOTS)
        val kept = ArrayList<ActiveResearch>()
        for (a in save.activeResearch) {
            if (a.project == ResearchProject.BAY_EXPANSION) {
                save.ember += ResearchProject.BAY_EXPANSION.emberCost((a.targetLevel - 1).coerceAtLeast(0))
                continue
            }
            val u = WorkshopLabs.upgradeOf(a.project)
            // Old Pulse Research timer: same legacy conversion (it becomes a Pulse Damage Research timer in v15).
            kept += if (a.project == ResearchProject.PULSE_EXT) a.copy(targetLevel = WorkshopLabs.migrateLegacyLevel(Upgrade.PULSE_DAMAGE, a.targetLevel))
                else if (u != null) a.copy(targetLevel = WorkshopLabs.migrateLegacyLevel(u, a.targetLevel)) else a
        }
        save.activeResearch.clear()
        kept.forEachIndexed { i, a -> save.activeResearch += a.copy(slot = i) }
        // After the deep conversion above, so the moved levels are not converted twice.
        movePulseResearchToDamage(save)
    }

    /** Slots in 1..5; every running timer has a distinct unlocked slot; at most one timer per line. */
    fun clampResearch(save: SaveData): SaveData {
        save.researchSlotsUnlocked = maxOf(save.researchSlotsUnlocked, save.activeResearch.size, ResearchBay.FREE_SLOTS).coerceIn(ResearchBay.FREE_SLOTS, ResearchBay.MAX_SLOTS)
        save.researchAutoSlots.retainAll { it in 0 until ResearchBay.MAX_SLOTS }
        val seenLines = HashSet<ResearchProject>()
        val used = HashSet<Int>()
        val ok = ArrayList<ActiveResearch>()
        val needSlot = ArrayList<ActiveResearch>()
        for (a in save.activeResearch) {
            if (a.project.isRetired) continue   // Retired Research Bay lines / Bay Expansion: drop in-flight timers, no refund
            if (!seenLines.add(a.project)) continue
            if (a.slot in 0 until save.researchSlotsUnlocked && used.add(a.slot)) ok += a else needSlot += a
        }
        for (a in needSlot) {
            val free = (0 until save.researchSlotsUnlocked).firstOrNull { it !in used } ?: break
            used += free; ok += a.copy(slot = free)
        }
        save.activeResearch.clear(); save.activeResearch += ok.sortedBy { it.slot }
        for (p in ResearchProject.entries) save.research[p.saveKey]?.let { if (it > p.maxLevel) save.research[p.saveKey] = p.maxLevel }
        // A running timer aimed past its line's max (e.g. old Wave Tempo levels 26..150) ends at the max instead.
        for (i in save.activeResearch.indices) {
            val a = save.activeResearch[i]
            if (a.targetLevel > a.project.maxLevel) save.activeResearch[i] = a.copy(targetLevel = a.project.maxLevel)
        }
        return save
    }

    /** If the saved speed index points at an unresearched (or unknown) speed, fall back to 1x. */
    fun clampSpeed(save: SaveData): SaveData {
        save.speedIndex = GameSpeeds.clampIndex(save, save.speedIndex)   // O(1): no search loop, any Int is safe
        return save
    }

    val OLD_DIAMOND_UWS = setOf("EMBER_NOVA", "FROST_LATTICE", "CHAIN_ARC", "GRAVITY_WELL")
    /** Pre-1.3.20 unlock / Plus tables (nine Ancients). Used only to refund the two retired weapons. */
    val LEGACY_UW_UNLOCK_COSTS = longArrayOf(5, 50, 150, 300, 600, 1000, 1700, 2900, 3000)
    val LEGACY_UW_PLUS_COSTS = longArrayOf(500, 750, 1000, 1500, 2000, 2500, 3000, 4000, 5000)
    val RETIRED_UWS = setOf("SMART_MISSILES", "INNER_LAND_MINES")

    /**
     * Refund every Mithril spent unlocking, upgrading, or buying Plus for the retired
     * Ancients, then drop them from the save. Idempotent: a second call refunds 0.
     */
    fun refundRetiredAncients(save: SaveData): Long {
        val retiredUnlocks = save.uwUnlockOrder.withIndex().filter { it.value in RETIRED_UWS }
        val retiredPlus = save.uwPlus.filter { it in RETIRED_UWS }
        val retiredStats = save.uwStats.filterKeys { it.substringBefore('.') in RETIRED_UWS }
        if (retiredUnlocks.isEmpty() && retiredPlus.isEmpty() && retiredStats.isEmpty()) return 0L

        var refund = 0L
        for ((i, _) in retiredUnlocks) refund += LEGACY_UW_UNLOCK_COSTS.getOrElse(i) { 0L }
        for ((key, lvl) in retiredStats) {
            val name = key.substringBefore('.')
            val stat = key.substringAfter('.').toIntOrNull() ?: continue
            val u = Ancient.entries.firstOrNull { it.name == name } ?: continue
            if (stat !in u.stats.indices) continue
            for (l in 0 until lvl.coerceAtLeast(0)) refund += u.stat(stat).cost(l)
        }
        if (retiredPlus.isNotEmpty()) {
            val oldN = save.uwPlus.size
            val newN = oldN - retiredPlus.size
            for (i in newN until oldN) refund += LEGACY_UW_PLUS_COSTS.getOrElse(i) { 0L }
        }
        save.mithril += refund
        save.lifetime.mithrilSpentAncients = (save.lifetime.mithrilSpentAncients - refund).coerceAtLeast(0)
        for (name in RETIRED_UWS) {
            val u = Ancient.entries.firstOrNull { it.name == name }
            if (u != null) save.lifetime.mithrilSpentByUw[u.ordinal] = 0
            save.uwUnlockOrder.removeAll { it == name }
            save.uwPlus.remove(name)
            save.uwStats.keys.filter { it.startsWith("$name.") }.toList().forEach { save.uwStats.remove(it) }
        }
        return refund
    }


    /** Diamonds spent to reach [level] on an old Ancient: unlock 20, then level k -> k+1 cost 8 + 6k. */
    fun oldUwDiamondsSpent(level: Int): Long {
        if (level <= 0) return 0
        var total = 20L
        for (k in 1 until level) total += 8 + 6L * k
        return total
    }

    /** Highest Workshop level [u] can ever reach: its base max plus the extras of its Research line at full level. */
    fun highestResearchMax(u: Upgrade): Int =
        if (u in WorkshopLabs.PROJECTS) u.maxLevel + WorkshopLabs.extraLevels(u, WorkshopLabs.project(u).maxLevel)
        else u.maxLevel

    fun clampWorkshop(save: SaveData): SaveData {
        for (key in save.workshop.keys.toList()) {
            val u = Upgrade.entries.firstOrNull { it.saveKey == key }
            if (u == null) save.workshop.remove(key) else save.workshop[key] = when {
                u.uncapped -> save.workshop[key]!!.coerceIn(0, Upgrade.UNCAPPED_LEVEL_CEILING)
                WorkshopLabs.isUncapped(u) -> save.workshop[key]!!.coerceAtLeast(0)
                // Dec 22, 2026: every capped upgrade keeps levels bought past its base max through its Research line,
                // up to the highest level full Research can ever reach (base max + full Research extras). Research that
                // does not raise the cap (direct bonuses) adds nothing, so those stay at the base max. Negative and
                // absurdly high values are still rejected. Pulse Damage (L160) and Pulse Distance (L75) keep theirs.
                else -> save.workshop[key]!!.coerceIn(0, highestResearchMax(u))
            }
        }
        return save
    }


    /**
     * Folds v7 per-speed keys into [ResearchProject.GAME_SPEED]. Safe to call on a save that
     * already has the new key or has neither (level stays 0). Old keys are always removed.
     */
    fun migrateLegacyGameSpeeds(save: SaveData, legacy: LegacyFields = LegacyFields()) {
        var level = 0
        for (speed in 2..15) {
            if ((save.research["GAME_SPEED_${speed}X"] ?: 0) > 0) level++ else break
        }
        level = maxOf(level, save.research[ResearchProject.GAME_SPEED.saveKey] ?: 0).coerceIn(0, GameSpeeds.MAX_LEVEL)

        val leftover = legacy.oldActiveResearch.filter { GameSpeeds.oldKeySpeed(it.project) != null } +
            save.activeResearch.map { LegacyActiveResearch(it.project.saveKey, it.targetLevel, it.startMs, it.endMs) }
                .filter { GameSpeeds.oldKeySpeed(it.project) != null }
        save.activeResearch.removeAll { GameSpeeds.oldKeySpeed(it.project.name) != null }

        var converted = false
        for (a in leftover) {
            val speed = GameSpeeds.oldKeySpeed(a.project) ?: continue
            val target = speed - 1   // GAME_SPEED_5X was unlocking 5x = new level 4
            when {
                target <= level -> Unit   // already have this tier; drop the timer
                target == level + 1 && !converted -> {
                    save.activeResearch += ActiveResearch(ResearchProject.GAME_SPEED, target, a.startMs, a.endMs)
                    converted = true
                }
                else -> {   // gap or a second overlapping timer: refund, don't skip a tier
                    save.ember += GameSpeeds.legacyEmberCost(speed) + GameSpeeds.legacyCoreCost(speed)
                }
            }
        }
        save.research[ResearchProject.GAME_SPEED.saveKey] = level
        GameSpeeds.OLD_KEYS.forEach { save.research.remove(it) }
    }

    /**
     * v10 currencies. Ember is the former Bounty pool plus any former Cores (1:1).
     * Diamonds kept their name (they were briefly called Gems in later builds); Mithril is the former Stones.
     * Old JSON keys still load: bounty, cores, ember (brief Cores-only rename), diamonds, gems (legacy Diamond key), stones.
     */
    fun emberFromJson(j: org.json.JSONObject): Double {
        val bounty = if (j.has("bounty")) j.optDouble("bounty") else 0.0
        val cores = if (j.has("cores")) j.optDouble("cores") else 0.0
        val emberKey = if (j.has("ember")) j.optDouble("ember") else 0.0
        return when {
            j.has("bounty") -> bounty + cores + if (j.has("ember")) emberKey else 0.0
            j.has("ember") -> emberKey
            else -> cores
        }
    }
    /**
     * Premium currency balance. New saves write "diamonds"; saves written while the currency was
     * called Gems stored it under the legacy "gems" key, which still loads (same value, no loss).
     */
    fun diamondsFromJson(j: org.json.JSONObject): Long =
        if (j.has("diamonds")) j.optLong("diamonds") else j.optLong("gems")

    /** Reads [key], falling back to the legacy Gem-era key [legacyKey] in older saves. */
    fun legacyLong(j: org.json.JSONObject, key: String, legacyKey: String, default: Long = 0L): Long =
        if (j.has(key)) j.optLong(key, default) else j.optLong(legacyKey, default)
    fun mithrilFromJson(j: org.json.JSONObject): Long =
        if (j.has("mithril")) j.optLong("mithril") else j.optLong("stones")

    /**
     * v13 -> v14 Diamond/Ember/bonus milestones. `stageMilestonesClaimed[s]` counted milestones on the old
     * 11-wave ladder (20 … 20,000). The new index is the number of new milestones up to the last old
     * milestone that was paid, so already-paid rewards are never paid twice and the permanent Ember
     * bonus (same waves and values as before) is unchanged. Old milestones that were reached but not
     * yet paid stay unpaid and are paid normally by [Stages.recordWave]. The milestones added by the
     * new ladder up to that last paid old milestone are paid now, since the index cannot skip them.
     */
    fun migrateMilestoneLadderV14(save: SaveData) {
        val legacy = StageDefinitions.LEGACY_MILESTONE_WAVES
        for (stage in save.stageMilestonesClaimed.keys.toList()) {
            val old = (save.stageMilestonesClaimed[stage] ?: 0).coerceIn(0, legacy.size)
            if (old == 0) { save.stageMilestonesClaimed[stage] = 0; continue }
            val lastPaidWave = legacy[old - 1]
            val paidOldWaves = legacy.take(old).toSet()
            val ms = StageDefinitions.planned(stage).milestones
            var diamonds = 0L
            var ember = 0L
            var idx = 0
            while (idx < ms.size && ms[idx].wave <= lastPaidWave) {
                val m = ms[idx]
                if (m.wave !in paidOldWaves) { diamonds += m.reward.diamonds; ember += m.reward.ember }
                idx++
            }
            save.diamonds += diamonds
            save.ember += ember
            save.stageMilestonesClaimed[stage] = idx
        }
    }

    fun migrate(save: SaveData, fromVersion: Int, legacy: LegacyFields): SaveData {
        var v = fromVersion
        if (v < 2) {
            // v1 -> v2: "Difficulty Tiers 1-10" became "Stages 1-24".
            // Tier N maps to Stage N. Old tier unlocks were cheaper (wave 50), so we keep
            // every previously unlocked tier unlocked as a stage rather than re-locking it.
            val unlocked = legacy.unlockedTier.coerceIn(1, StageDefinitions.STAGE_COUNT)
            save.legacyUnlockedStage = unlocked
            save.selectedStage = legacy.selectedTier.coerceIn(1, unlocked)
            // The old global best wave becomes Stage 1 progress (waves cleared = reached - 1),
            // paying any Stage 1 milestones already passed.
            if (save.bestWave > 1) Stages.recordWave(save, 1, save.bestWave - 1)
            v = 2
        }
        if (v < 3) {
            // v2 -> v3: six workshop stats -> three tabs. Keys that kept their name stay.
            for ((old, new) in WORKSHOP_V2_TO_V3) {
                val lvl = save.workshop.remove(old) ?: continue
                save.workshop[new.saveKey] = maxOf(save.workshop[new.saveKey] ?: 0, lvl)
            }
            v = 3
        }
        if (v < 4) {
            for ((old, new) in SHIELD_V3_TO_V4) {
                val lvl = save.workshop.remove(old) ?: continue
                save.workshop[new.saveKey] = maxOf(save.workshop[new.saveKey] ?: 0, lvl)
            }
            v = 4
        }
        if (v < 5) {
            // v4 -> v5: currency "coins" renamed to Bounty (same single pool, no conversion);
            // Ledger "Bounty" multiplier renamed to Bounty Gain; Research Bay COIN_BONUS -> BOUNTY_BONUS.
            legacy.coins?.let { if (save.ember == 0.0) save.ember = it }
            save.workshop.remove("BOUNTY")?.let { save.workshop[Upgrade.BOUNTY_GAIN.saveKey] = maxOf(save.workshop[Upgrade.BOUNTY_GAIN.saveKey] ?: 0, it) }
            save.research.remove("COIN_BONUS")?.let { save.research[ResearchProject.BOUNTY_BONUS.saveKey] = maxOf(save.research[ResearchProject.BOUNTY_BONUS.saveKey] ?: 0, it) }
            v = 5
        }
        if (v < 6) {
            // v5 -> v6: the four Diamond Ancients are removed (replaced by the nine Stone Ancients).
            // Refund every Diamond spent on them.
            save.diamonds += legacy.oldAncients.filterKeys { it in OLD_DIAMOND_UWS }.values.sumOf { oldUwDiamondsSpent(it) }
            v = 6
        }
        if (v < 7) {
            // v6 -> v7: game speeds 2x..15x become Research Bay projects (sequential chain).
            // Existing players previously had 2x/3x/5x free; those are NOT granted here —
            // they must be researched. New keys default to level 0 (absent from the map).
            // Before v7 the speed index (if it was ever stored) pointed into intArrayOf(1, 2, 3, 5); the same
            // number now means a different speed (1->2x, 2->3x, 3->4x, ...). Never reinterpret it: always 1x.
            // After this, normalize() also clamps any index that points at an unresearched speed.
            save.speedIndex = 0
            v = 7
        }
        if (v < 8) {
            // v7 -> v8: 14 one-level projects GAME_SPEED_2X…15X become a single GAME_SPEED
            // with 14 levels (L1 = 2x … L14 = 15x). Level = the highest contiguous unlocked
            // chain from 2x. An in-progress per-speed timer becomes GAME_SPEED for the
            // matching next level, with its remaining time kept; a timer that is not the
            // next contiguous level is refunded (Bounty + ember) so a gap cannot skip a tier.
            migrateLegacyGameSpeeds(save, legacy)
            v = 8
        }
        if (v < 9) {
            // v8 -> v9: the rewarded-ad 1.5x Bounty boost is gone. Drop any leftover timer.
            save.boostUntilMs = 0
            save.runsSinceInterstitial = 0
            v = 9
        }
        if (v < 10) {
            // v9 -> v10: Bounty and Cores merge 1:1 into Ember; the premium currency stays Diamonds (stored as "diamonds"; the later legacy "gems" key still loads); Stones become Mithril.
            // SaveStore.fromJson already folds old JSON keys (bounty, cores, diamonds, stones) into the new fields.
            v = 10
        }
        if (v < 11) {
            migrateResearchV11(save)
            v = 11
        }
        if (v < 12) {
            // v11 -> v12: Smart Missiles and Inner Land Mines are retired. Refund Mithril
            // spent unlocking, upgrading, or buying Plus for them, then drop their slots.
            refundRetiredAncients(save)
            v = 12
        }
        if (v < 13) {
            // v12 -> v13: 1.3.61 inserts 1.5x at speed index 1 and caps at 15x, so old indices shift.
            save.speedIndex = GameSpeeds.migrateSpeedIndexV13(save.speedIndex)
            v = 13
        }
        if (v < 14) {
            // v13 -> v14: 11 Diamond/Ember milestones and 12 Mithril milestones per stage became one 24-milestone
            // ladder. Realign claimed indices and credit milestone rewards already reached but never paid.
            // (v1 saves have no stage milestone indices; the v1 step above pays them on the current ladder.)
            if (fromVersion >= 2) migrateMilestoneLadderV14(save)
            StageMithril.migrateLadderV14(save)
            v = 14
        }
        if (v < 15) {
            // v14 -> v15: Pulse split. An old Pulse level L becomes Pulse Rate min(L, 80) and Pulse Damage L;
            // old Pulse Research levels become Pulse Damage Research. Pulse Distance: Workshop levels above 75
            // clamp to 75 and Research levels above 20 clamp to 20.
            migratePulseSplitV15(save)
            v = 15
        }
        normalize(save)
        save.version = SaveData.CURRENT_VERSION
        return save
    }
}

    /**
     * Moves old Pulse Research levels and timers (PULSE_EXT) to Pulse Damage Research (PULSE_DAMAGE_EXT).
     * Called from the v11 Research Bay conversion (so v10 saves keep the converted deep level) and from v15.
     */
    fun movePulseResearchToDamage(save: SaveData) {
        val oldResearch = save.research.remove(ResearchProject.PULSE_EXT.saveKey) ?: 0
        if (oldResearch > 0) {
            save.research[ResearchProject.PULSE_DAMAGE_EXT.saveKey] =
                maxOf(save.research[ResearchProject.PULSE_DAMAGE_EXT.saveKey] ?: 0, oldResearch)
        }
        for (a in save.activeResearch.toList()) {
            if (a.project == ResearchProject.PULSE_EXT) {
                val i = save.activeResearch.indexOf(a)
                if (save.activeResearch.none { it.project == ResearchProject.PULSE_DAMAGE_EXT })
                    save.activeResearch[i] = a.copy(project = ResearchProject.PULSE_DAMAGE_EXT)
                else save.activeResearch.removeAt(i)
            }
        }
    }

    /** v14 -> v15 (Dec 22, 2026): Pulse split into Pulse Rate (PULSE), Pulse Damage and Pulse Distance (PULSE_REACH). */
    fun migratePulseSplitV15(save: SaveData) {
        val oldPulse = save.workshop[Upgrade.PULSE.saveKey] ?: 0
        if (oldPulse > 0) {
            save.workshop[Upgrade.PULSE_DAMAGE.saveKey] = maxOf(save.workshop[Upgrade.PULSE_DAMAGE.saveKey] ?: 0, oldPulse)
            save.workshop[Upgrade.PULSE.saveKey] = minOf(oldPulse, Upgrade.PULSE.maxLevel)
        }
        movePulseResearchToDamage(save)
        save.workshop[Upgrade.PULSE_REACH.saveKey]?.let { if (it > 75) save.workshop[Upgrade.PULSE_REACH.saveKey] = 75 }
        save.research[ResearchProject.PULSE_REACH_EXT.saveKey]?.let { if (it > 20) save.research[ResearchProject.PULSE_REACH_EXT.saveKey] = 20 }
    }
