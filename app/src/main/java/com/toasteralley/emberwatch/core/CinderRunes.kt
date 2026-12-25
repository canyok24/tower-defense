package com.toasteralley.emberwatch.core

import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

/** Rarity tiers of the 32 locked Cinder Runes. */
enum class RuneRarity(val label: String, val weight: Int) {
    COMMON("Common", 68),
    RARE("Rare", 24),
    EPIC("Epic", 8),
}

/**
 * The 32 locked Cinder Runes (Dec 23, 2026 roster). [id] is the stable save key.
 * Effect numbers are the rank-1 and rank-7 values; ranks 2..6 interpolate linearly.
 */
enum class CinderRune(
    val id: String,
    val runeName: String,
    val rarity: RuneRarity,
    val atRank1: Double,
    val atRank7: Double,
    /** Stage the player must reach before this rune can be drawn (stage unlock ladder, Stages 1-10). */
    val unlockStage: Int,
) {
    // Common (12)
    MIGHT("might", "Rune of Might", RuneRarity.COMMON, 0.05, 0.50, 1),
    CADENCE("cadence", "Rune of Cadence", RuneRarity.COMMON, 0.03, 0.30, 1),
    PRECISION("precision", "Rune of Precision", RuneRarity.COMMON, 0.01, 0.08, 3),
    IRON("iron", "Rune of Iron", RuneRarity.COMMON, 0.05, 0.50, 1),
    MENDING("mending", "Rune of Mending", RuneRarity.COMMON, 0.05, 0.50, 2),
    AEGIS("aegis", "Rune of Aegis", RuneRarity.COMMON, 0.01, 0.08, 2),
    BASTION("bastion", "Rune of Bastion", RuneRarity.COMMON, 0.05, 0.50, 2),
    SIGHT("sight", "Rune of Sight", RuneRarity.COMMON, 0.02, 0.15, 3),
    MIRE("mire", "Rune of Mire", RuneRarity.COMMON, 0.02, 0.15, 3),
    TRIBUTE("tribute", "Rune of Tribute", RuneRarity.COMMON, 0.05, 0.40, 2),
    EMBERS("embers", "Rune of Embers", RuneRarity.COMMON, 0.05, 0.40, 1),
    SWARM("swarm", "Rune of Swarm", RuneRarity.COMMON, 0.03, 0.25, 3),
    // Rare (9)
    RIFT("rift", "Rune of the Rift", RuneRarity.RARE, 0.05, 0.40, 5),
    FIRST_SURGE("first_surge", "Rune of First Surge", RuneRarity.RARE, 0.10, 1.00, 4),
    FORTUNE("fortune", "Rune of Fortune", RuneRarity.RARE, 0.02, 0.15, 4),
    SPOILS("spoils", "Rune of Spoils", RuneRarity.RARE, 0.05, 0.40, 4),
    ORBIT("orbit", "Rune of Orbit", RuneRarity.RARE, 0.05, 0.40, 5),
    SUNDERING("sundering", "Rune of Sundering", RuneRarity.RARE, 0.05, 0.35, 5),
    REKINDLING("rekindling", "Rune of Rekindling", RuneRarity.RARE, 0.05, 0.40, 6),
    CINDERTRAP("cindertrap", "Rune of Cindertrap", RuneRarity.RARE, 0.08, 0.60, 6),
    ESSENCE("essence", "Rune of Essence", RuneRarity.RARE, 0.03, 0.20, 6),
    // Epic (11)
    INCINERATION("incineration", "Rune of Incineration", RuneRarity.EPIC, 0.10, 0.80, 6),
    CATACLYSM("cataclysm", "Rune of Cataclysm", RuneRarity.EPIC, 0.10, 0.75, 9),
    CHAINS("chains", "Rune of Chains", RuneRarity.EPIC, 1.0, 7.0, 6),
    OVERHEAT("overheat", "Rune of Overheat", RuneRarity.EPIC, 0.02, 0.12, 7),
    TEMPO("tempo", "Rune of Tempo", RuneRarity.EPIC, 0.02, 0.15, 8),
    PHOENIX("phoenix", "Rune of the Phoenix", RuneRarity.EPIC, 0.20, 0.80, 10),
    HELLFIRE("hellfire", "Rune of Hellfire", RuneRarity.EPIC, 0.10, 0.60, 9),
    WARD("ward", "Rune of the Ward", RuneRarity.EPIC, 1.0, 7.0, 7),
    VENGEANCE("vengeance", "Rune of Vengeance", RuneRarity.EPIC, 0.02, 0.15, 8),
    APEX_SPARK("apex_spark", "Rune of Apex Spark", RuneRarity.EPIC, 0.01, 0.08, 10),
    CONFLAGRATION("conflagration", "Rune of Conflagration", RuneRarity.EPIC, 0.05, 0.50, 10);

    companion object {
        fun byId(id: String): CinderRune? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Cinder Runes: Gem draws, copies and ranks, loadout slots, presets and Runic Tempering.
 * All state lives on [SaveData] (additive keys, so older saves load with no runes).
 */
object CinderRunes {
    const val MAX_RANK = 7
    const val MAX_COPIES = 80
    /** Copies needed to reach ranks 1..7 (cumulative). */
    val RANK_COPIES = intArrayOf(1, 3, 5, 8, 12, 20, 80)

    const val START_SLOTS = 4
    const val MAX_SLOTS = 16
    const val PRESET_COUNT = 3

    const val DRAW_COST = 20L
    const val DRAW10_COST = 180L
    const val TEMPER_COST = 150L
    /** Runic Tempering raises a maxed rune's bonus by this share. */
    const val TEMPER_BONUS = 0.25

    /** Gem price of unlocking the slot after [unlocked] slots are open. */
    fun slotCost(unlocked: Int): Long = 40L + 20L * (unlocked - START_SLOTS).coerceAtLeast(0)

    fun rankForCopies(copies: Int): Int {
        var rank = 0
        for (i in RANK_COPIES.indices) if (copies >= RANK_COPIES[i]) rank = i + 1
        return rank
    }

    fun copies(save: SaveData, r: CinderRune): Int = (save.runeCopies[r.id] ?: 0).coerceIn(0, MAX_COPIES)
    fun rank(save: SaveData, r: CinderRune): Int = rankForCopies(copies(save, r))
    fun isMaxed(save: SaveData, r: CinderRune): Boolean = copies(save, r) >= MAX_COPIES
    fun isTempered(save: SaveData, r: CinderRune): Boolean = r.id in save.runeTempered && isMaxed(save, r)

    fun slotsUnlocked(save: SaveData): Int = save.runeSlotsUnlocked.coerceIn(START_SLOTS, MAX_SLOTS)

    /** Raw effect value of [r] at [rank] (0 when not owned). */
    fun valueAt(r: CinderRune, rank: Int, tempered: Boolean = false): Double {
        if (rank <= 0) return 0.0
        val k = rank.coerceAtMost(MAX_RANK)
        val v = r.atRank1 + (r.atRank7 - r.atRank1) * (k - 1) / (MAX_RANK - 1).toDouble()
        return if (tempered && k >= MAX_RANK) v * (1.0 + TEMPER_BONUS) else v
    }

    fun value(save: SaveData, r: CinderRune): Double = valueAt(r, rank(save, r), isTempered(save, r))

    private fun pct(x: Double) = (x * 100).let { "%.1f".format(it) }.trimEnd('0').trimEnd('.') + "%"
    private fun mult(x: Double) = "×" + "%.2f".format(x).trimEnd('0').trimEnd('.')
    private fun whole(x: Double) = x.roundToInt().toString()

    /** Compact one-line description of [r] at [rank] (Emberwatch wording). */
    fun describe(r: CinderRune, rank: Int, tempered: Boolean = false): String {
        val v = valueAt(r, rank, tempered)
        val shown = rank.coerceAtLeast(1)
        val vv = if (rank <= 0) valueAt(r, 1) else v
        val text = when (r) {
            CinderRune.MIGHT -> "Strike " + mult(1 + vv)
            CinderRune.CADENCE -> "Strike Rate " + mult(1 + vv)
            CinderRune.PRECISION -> "Crit Chance +" + pct(vv)
            CinderRune.IRON -> "Hull Integrity " + mult(1 + vv)
            CinderRune.MENDING -> "Core Repair " + mult(1 + vv)
            CinderRune.AEGIS -> "Defense +" + pct(vv)
            CinderRune.BASTION -> "Emberplate " + mult(1 + vv)
            CinderRune.SIGHT -> "Strike Distance " + mult(1 + vv)
            CinderRune.MIRE -> "Enemy Slow " + pct(vv)
            CinderRune.TRIBUTE -> "Tribute " + mult(1 + vv)
            CinderRune.EMBERS -> "Ember Gain " + mult(1 + vv)
            CinderRune.SWARM -> "Mob density +" + pct(vv)
            CinderRune.RIFT -> "Rift Leap chance +" + pct(vv)
            CinderRune.FIRST_SURGE -> "Starting Cash " + mult(1 + vv)
            CinderRune.FORTUNE -> "Critical Ember chance " + pct(vv)
            CinderRune.SPOILS -> "Kill Tribute and Ember " + mult(1 + vv)
            CinderRune.ORBIT -> "Satellite speed " + mult(1 + vv) + if (shown >= 4) ", +1 Satellite" else ""
            CinderRune.SUNDERING -> "Slagmelt and Crit damage " + mult(1 + vv)
            CinderRune.REKINDLING -> "Rekindle " + mult(1 + vv)
            CinderRune.CINDERTRAP -> "Charge damage " + mult(1 + vv) + ", radius " + mult(1 + vv / 2)
            CinderRune.ESSENCE -> "Research time −" + pct(vv)
            CinderRune.INCINERATION -> "Ultimate damage and Burn " + mult(1 + vv)
            CinderRune.CATACLYSM -> "Boss and elite damage " + mult(1 + vv)
            CinderRune.CHAINS -> "Chain Barrage +" + whole(vv) + ", Ricochet chance +" + pct(vv * 0.03)
            CinderRune.OVERHEAT -> "Firestorm Chance +" + pct(vv) + ", Firestorm +" + pct(vv)
            CinderRune.TEMPO -> "Wave Tempo " + pct(vv) + " faster"
            CinderRune.PHOENIX -> "Revive once per run at " + pct(vv) + " Hull Integrity"
            CinderRune.HELLFIRE -> "Hellfire burst on bosses " + pct(vv) + " of Strike"
            CinderRune.WARD -> "Ward charges " + whole(vv)
            CinderRune.VENGEANCE -> "Counterfire +" + pct(vv)
            CinderRune.APEX_SPARK -> "Super Crit chance +" + pct(vv)
            CinderRune.CONFLAGRATION -> "All damage " + mult(1 + vv)
        }
        val prefix = if (rank <= 0) "Not owned · " else ""
        val suffix = if (tempered && rank >= MAX_RANK) " · Tempered" else ""
        return prefix + text + suffix
    }

    fun describe(save: SaveData, r: CinderRune): String = describe(r, rank(save, r), isTempered(save, r))

    private fun mult2(x: Double) = "×" + "%.2f".format(x)

    /**
     * Brief card-back text for [r] at [rank] (with Runic Tempering), one or two short lines. Multiplier runes read
     * as a clean multiplier ("Attack Damage ×1.50"); other runes get a punchy 3-6 word effect with the live value.
     * An unowned rune shows its Rank 1 value.
     */
    fun briefBack(r: CinderRune, rank: Int, tempered: Boolean = false): List<String> {
        val vv = if (rank <= 0) valueAt(r, 1) else valueAt(r, rank, tempered)
        val shown = rank.coerceAtLeast(1)
        return when (r) {
            CinderRune.MIGHT -> listOf("Attack Damage " + mult2(1 + vv))
            CinderRune.CADENCE -> listOf("Strike Speed " + mult2(1 + vv))
            CinderRune.PRECISION -> listOf("Crit Chance +" + pct(vv))
            CinderRune.IRON -> listOf("Health " + mult2(1 + vv))
            CinderRune.MENDING -> listOf("Health Regen " + mult2(1 + vv))
            CinderRune.AEGIS -> listOf("Barrier Defense +" + pct(vv))
            CinderRune.BASTION -> listOf("Emberplate " + mult2(1 + vv))
            CinderRune.SIGHT -> listOf("Strike Distance " + mult2(1 + vv))
            CinderRune.MIRE -> listOf("Slows enemies by " + pct(vv))
            CinderRune.TRIBUTE -> listOf("Tribute " + mult2(1 + vv))
            CinderRune.EMBERS -> listOf("Ember Gain " + mult2(1 + vv))
            CinderRune.SWARM -> listOf("Enemy swarms +" + pct(vv) + " denser")
            CinderRune.RIFT -> listOf("Rift Leap chance +" + pct(vv))
            CinderRune.FIRST_SURGE -> listOf("Starting Cash " + mult2(1 + vv))
            CinderRune.FORTUNE -> listOf("Critical Ember chance " + pct(vv))
            CinderRune.SPOILS -> listOf("Kill Rewards " + mult2(1 + vv))
            CinderRune.ORBIT -> if (shown >= 4) listOf("Satellite Speed " + mult2(1 + vv), "+1 Satellite") else listOf("Satellite Speed " + mult2(1 + vv))
            CinderRune.SUNDERING -> listOf("Crit Damage " + mult2(1 + vv))
            CinderRune.REKINDLING -> listOf("Rekindle " + mult2(1 + vv))
            CinderRune.CINDERTRAP -> listOf("Charge Damage " + mult2(1 + vv), "Charge Radius " + mult2(1 + vv / 2))
            CinderRune.ESSENCE -> listOf("Research time −" + pct(vv))
            CinderRune.INCINERATION -> listOf("Ultimate Damage " + mult2(1 + vv))
            CinderRune.CATACLYSM -> listOf("Boss Damage " + mult2(1 + vv))
            CinderRune.CHAINS -> listOf("Chain Barrage +" + whole(vv), "Ricochet +" + pct(vv * 0.03))
            CinderRune.OVERHEAT -> listOf("Firestorm Chance +" + pct(vv))
            CinderRune.TEMPO -> listOf("Waves " + pct(vv) + " faster")
            CinderRune.PHOENIX -> listOf("Revives once at", pct(vv) + " Health")
            CinderRune.HELLFIRE -> listOf("Boss burst " + pct(vv), "of Attack Damage")
            CinderRune.WARD -> listOf(whole(vv) + " Ward charges")
            CinderRune.VENGEANCE -> listOf("Counterfire +" + pct(vv))
            CinderRune.APEX_SPARK -> listOf("Super Crit +" + pct(vv))
            CinderRune.CONFLAGRATION -> listOf("All Damage " + mult2(1 + vv))
        }
    }

    fun briefBack(save: SaveData, r: CinderRune): List<String> = briefBack(r, rank(save, r), isTempered(save, r))

    // ------------------------------------------------------------------ stage unlock ladder
    const val PRESETS_UNLOCK_STAGE = 14
    /** Last stage of the rune unlock ladder: every rune is unlocked once this stage is reached. */
    const val LAST_RUNE_UNLOCK_STAGE = 10
    const val PRESETS_LOCKED_HINT = "Presets unlock at Stage 14"

    /**
     * Highest stage the player has reached. [Stages.highestUnlocked] stops at the released stage count, so this
     * walks the same unlock rule (best cleared wave of the previous stage, or the legacy unlock) across every
     * planned stage; it equals [Stages.highestUnlocked] while the reached stage is released.
     */
    fun highestStageReached(save: SaveData): Int {
        var h = 1
        while (h < StageDefinitions.PLANNED_STAGE_COUNT) {
            val next = h + 1
            val open = next <= save.legacyUnlockedStage ||
                (save.stageBestWave[h] ?: 0) >= StageDefinitions.planned(next).unlockWave
            if (!open) break
            h = next
        }
        return maxOf(h, Stages.highestUnlocked(save))
    }

    /** A rune is unlocked once its stage is reached, or if the player already owns copies (older saves). */
    fun isRuneUnlocked(r: CinderRune, save: SaveData): Boolean =
        highestStageReached(save) >= r.unlockStage || copies(save, r) > 0

    fun unlockedRunes(save: SaveData): List<CinderRune> = CinderRune.entries.filter { isRuneUnlocked(it, save) }

    /** Next stage that unlocks a rune the player has not unlocked yet, or null when all 32 are unlocked. */
    fun nextRuneUnlockStage(save: SaveData): Int? =
        CinderRune.entries.filter { !isRuneUnlocked(it, save) }.minOfOrNull { it.unlockStage }

    /** Preset switching (Presets 2 and 3) opens at Stage [PRESETS_UNLOCK_STAGE]. Preset 1 is the default loadout. */
    fun isPresetsUnlocked(save: SaveData): Boolean = highestStageReached(save) >= PRESETS_UNLOCK_STAGE

    /** Preset 1 is always usable; Presets 2 and 3 need Stage [PRESETS_UNLOCK_STAGE]. */
    fun isPresetAvailable(save: SaveData, index: Int): Boolean =
        index in 0 until PRESET_COUNT && (index == 0 || isPresetsUnlocked(save))

    // ------------------------------------------------------------------ draws
    /** Unlocked runes (stage reached or already owned) that are not maxed. */
    fun drawPool(save: SaveData): List<CinderRune> = CinderRune.entries.filter { isRuneUnlocked(it, save) && !isMaxed(save, it) }

    /** Why a draw cannot happen right now, or null when the pool has runes. */
    fun drawBlockedReason(save: SaveData): String? {
        if (drawPool(save).isNotEmpty()) return null
        val next = nextRuneUnlockStage(save)
        return if (next != null) "All unlocked runes are maxed — reach Stage " + next + " to unlock more"
        else "Every Cinder Rune is maxed"
    }

    /**
     * One weighted random rune from the unlocked pool (rarity weight split evenly inside the rarity); null if every
     * unlocked rune is maxed. Rarities with no eligible unlocked rune drop out and the remaining weights re-normalize.
     */
    fun rollOne(save: SaveData, rng: Random): CinderRune? {
        val pool = drawPool(save)
        if (pool.isEmpty()) return null
        val rarities = RuneRarity.entries.filter { rr -> pool.any { it.rarity == rr } }
        val total = rarities.sumOf { it.weight }
        var pick = rng.nextInt(total)
        var chosen = rarities.last()
        for (rr in rarities) { if (pick < rr.weight) { chosen = rr; break }; pick -= rr.weight }
        val ofRarity = pool.filter { it.rarity == chosen }
        return ofRarity[rng.nextInt(ofRarity.size)]
    }

    sealed interface DrawResult {
        data class Ok(val drawn: List<CinderRune>) : DrawResult
        data class Blocked(val reason: String) : DrawResult
    }

    /** Draws [count] runes for [cost] Gems. Fails without spending when Gems are short or every unlocked rune is maxed. */
    fun draw(save: SaveData, count: Int, rng: Random = Random.Default): DrawResult {
        val cost = if (count >= 10) DRAW10_COST else DRAW_COST * count
        drawBlockedReason(save)?.let { return DrawResult.Blocked(it) }
        if (save.gems < cost) return DrawResult.Blocked("Need $cost Gems")
        save.gems -= cost
        LiveProgress.gemsSpent(save, cost.toLong())
        val drawn = ArrayList<CinderRune>()
        repeat(count) {
            val r = rollOne(save, rng) ?: return@repeat
            save.runeCopies[r.id] = (copies(save, r) + 1).coerceAtMost(MAX_COPIES)
            drawn += r
        }
        return DrawResult.Ok(drawn)
    }

    // ------------------------------------------------------------------ slots and loadout
    fun buySlot(save: SaveData): Boolean {
        val open = slotsUnlocked(save)
        if (open >= MAX_SLOTS) return false
        val cost = slotCost(open)
        if (save.gems < cost) return false
        save.gems -= cost
        LiveProgress.gemsSpent(save, cost.toLong())
        save.runeSlotsUnlocked = open + 1
        return true
    }

    /** Equipped rune ids in slot order, trimmed to the unlocked slot count, owned and unique. */
    fun equipped(save: SaveData): List<CinderRune> {
        val out = ArrayList<CinderRune>()
        for (id in save.runeEquipped) {
            val r = CinderRune.byId(id) ?: continue
            if (r in out || copies(save, r) <= 0) continue
            out += r
            if (out.size >= slotsUnlocked(save)) break
        }
        return out
    }

    fun isEquipped(save: SaveData, r: CinderRune) = r in equipped(save)

    /** Equips [r] into the first free slot, or unequips it if equipped. Returns true if the loadout changed. */
    fun toggleEquip(save: SaveData, r: CinderRune): Boolean {
        val cur = equipped(save).toMutableList()
        if (r in cur) cur.remove(r)
        else {
            if (copies(save, r) <= 0 || cur.size >= slotsUnlocked(save)) return false
            cur += r
        }
        save.runeEquipped.clear(); save.runeEquipped.addAll(cur.map { it.id })
        autoSaveActivePreset(save)
        return true
    }

    fun savePreset(save: SaveData, index: Int) {
        if (index !in 0 until PRESET_COUNT) return
        while (save.runePresets.size < PRESET_COUNT) save.runePresets.add("")
        save.runePresets[index] = equipped(save).joinToString(",") { it.id }
    }

    /** Preset the loadout currently shows (0 = Preset 1). Falls back to Preset 1 while Presets 2/3 are locked. */
    fun activePreset(save: SaveData): Int {
        val i = save.runeActivePreset
        return if (isPresetAvailable(save, i)) i else 0
    }

    /**
     * Older saves (before preset auto-save) may hold a loadout that was never stored in a preset. When no preset
     * has been stored yet, Preset 1 takes the current loadout so switching away and back never loses it.
     */
    fun seedPresets(save: SaveData) {
        if (save.runePresets.isEmpty() && save.runeEquipped.isNotEmpty()) savePreset(save, 0)
    }

    /** Auto-save: the current loadout is written into the active preset after every equip or unequip. */
    fun autoSaveActivePreset(save: SaveData) {
        val i = activePreset(save)
        save.runeActivePreset = i
        savePreset(save, i)
    }

    fun preset(save: SaveData, index: Int): List<CinderRune> {
        val raw = save.runePresets.getOrNull(index) ?: return emptyList()
        return raw.split(",").mapNotNull { CinderRune.byId(it) }.filter { copies(save, it) > 0 }.distinct().take(slotsUnlocked(save))
    }

    /**
     * Switches the loadout to preset [index] and makes it the active preset (later equips auto-save into it).
     * The outgoing preset is auto-saved first. Returns false (and changes nothing) for Presets 2/3 before Stage 14.
     */
    fun applyPreset(save: SaveData, index: Int): Boolean {
        if (!isPresetAvailable(save, index)) return false
        seedPresets(save)
        autoSaveActivePreset(save)
        save.runeActivePreset = index
        save.runeEquipped.clear(); save.runeEquipped.addAll(preset(save, index).map { it.id })
        return true
    }

    // ------------------------------------------------------------------ Runic Tempering
    fun canTemper(save: SaveData, r: CinderRune) = isMaxed(save, r) && r.id !in save.runeTempered

    fun temper(save: SaveData, r: CinderRune): Boolean {
        if (!canTemper(save, r) || save.gems < TEMPER_COST) return false
        save.gems -= TEMPER_COST
        LiveProgress.gemsSpent(save, TEMPER_COST.toLong())
        save.runeTempered.add(r.id)
        return true
    }

    // ------------------------------------------------------------------ bonuses
    fun bonuses(save: SaveData): RuneBonuses {
        val eq = equipped(save)
        if (eq.isEmpty()) return RuneBonuses.NONE
        fun v(r: CinderRune) = if (r in eq) value(save, r) else 0.0
        val orbitRank = if (CinderRune.ORBIT in eq) rank(save, CinderRune.ORBIT) else 0
        return RuneBonuses(
            strike = 1 + v(CinderRune.MIGHT),
            strikeRate = 1 + v(CinderRune.CADENCE),
            critChance = v(CinderRune.PRECISION),
            hull = 1 + v(CinderRune.IRON),
            coreRepair = 1 + v(CinderRune.MENDING),
            defense = v(CinderRune.AEGIS),
            emberplate = 1 + v(CinderRune.BASTION),
            strikeDistance = 1 + v(CinderRune.SIGHT),
            enemySlow = v(CinderRune.MIRE),
            tribute = 1 + v(CinderRune.TRIBUTE),
            emberGain = 1 + v(CinderRune.EMBERS),
            swarm = v(CinderRune.SWARM),
            riftChance = v(CinderRune.RIFT),
            startingCash = 1 + v(CinderRune.FIRST_SURGE),
            fortuneChance = v(CinderRune.FORTUNE),
            spoils = 1 + v(CinderRune.SPOILS),
            orbSpeed = 1 + v(CinderRune.ORBIT),
            extraOrbs = if (orbitRank >= 4) 1 else 0,
            sundering = 1 + v(CinderRune.SUNDERING),
            rekindle = 1 + v(CinderRune.REKINDLING),
            chargeDamage = 1 + v(CinderRune.CINDERTRAP),
            chargeRadius = 1 + v(CinderRune.CINDERTRAP) / 2,
            researchSpeed = 1.0 / (1.0 - v(CinderRune.ESSENCE)).coerceAtLeast(0.1),
            incineration = 1 + v(CinderRune.INCINERATION),
            cataclysm = 1 + v(CinderRune.CATACLYSM),
            chainTargets = v(CinderRune.CHAINS).roundToInt(),
            ricochetChance = v(CinderRune.CHAINS) * 0.03,
            firestormChance = v(CinderRune.OVERHEAT),
            firestormDuration = 1 + v(CinderRune.OVERHEAT),
            tempo = v(CinderRune.TEMPO),
            phoenixHealth = v(CinderRune.PHOENIX),
            hellfire = v(CinderRune.HELLFIRE),
            wardCharges = v(CinderRune.WARD).roundToInt(),
            counterfire = v(CinderRune.VENGEANCE),
            superCritChance = v(CinderRune.APEX_SPARK),
            allDamage = 1 + v(CinderRune.CONFLAGRATION),
        )
    }

    /**
     * Applies equipped Cinder Rune bonuses to resolved [stats]. Strike Distance keeps its 95% hard cap
     * ([rangeCap]); sustained Strike Rate keeps the 198/s cap (Firestorm bursts still multiply past it).
     */
    fun applyToStats(stats: TowerStats, b: RuneBonuses, rangeCap: Double): TowerStats {
        if (b == RuneBonuses.NONE) return stats
        val dmgMult = b.strike * b.allDamage
        val chain = stats.multishotTargets + b.chainTargets
        fun raiseCap(cur: Double, add: Double, cap: Double) = if (cur >= cap) cur else (cur + add).coerceAtMost(cap)
        return stats.copy(
            damage = stats.damage * dmgMult,
            orbDamage = stats.orbDamage * dmgMult,
            shockDamage = stats.shockDamage * dmgMult,
            maxHealth = stats.maxHealth * b.hull,
            wallMaxHp = stats.wallMaxHp * b.hull,
            regenPerSec = stats.regenPerSec * b.coreRepair,
            fireRate = StrikeRate.clampSustained(stats.fireRate * b.strikeRate),
            critChance = stats.critChance + b.critChance,
            critFactor = stats.critFactor * b.sundering,
            superCritChance = (stats.superCritChance + b.superCritChance).coerceAtMost(1.0),
            defense = raiseCap(stats.defense, b.defense, EnhancementCaps.BARRIER),
            defenseAbs = stats.defenseAbs * b.emberplate,
            range = (stats.range * b.strikeDistance).coerceAtMost(rangeCap),
            tribute = stats.tribute * b.tribute,
            emberGain = stats.emberGain * b.emberGain,
            startingCash = stats.startingCash * b.startingCash,
            orbs = stats.orbs + b.extraOrbs,
            orbSpeed = (stats.orbSpeed * b.orbSpeed).toFloat(),
            rendPerHit = stats.rendPerHit * b.sundering,
            recoveryAmount = stats.recoveryAmount * b.rekindle,
            mineDamage = stats.mineDamage * dmgMult * b.chargeDamage,
            mineRadius = (stats.mineRadius * b.chargeRadius).toFloat(),
            burnDps = stats.burnDps * b.incineration,
            multishotTargets = chain,
            multishotChance = if (b.chainTargets > 0 && chain > 0) 1.0 else stats.multishotChance,
            bounceChance = raiseCap(stats.bounceChance, b.ricochetChance, 1.0),
            rapidChance = raiseCap(stats.rapidChance, b.firestormChance, EnhancementCaps.RAPID_CHANCE),
            rapidDuration = (stats.rapidDuration * b.firestormDuration).toFloat(),
            thorns = stats.thorns + b.counterfire,
        )
    }

    fun swarmCount(base: Int, swarm: Double): Int = if (swarm <= 0.0) base else ceil(base * (1 + swarm)).toInt()
}

/** Resolved bonuses of the equipped Cinder Runes. [NONE] is the identity (no rune equipped). */
data class RuneBonuses(
    val strike: Double = 1.0,
    val strikeRate: Double = 1.0,
    val critChance: Double = 0.0,
    val hull: Double = 1.0,
    val coreRepair: Double = 1.0,
    val defense: Double = 0.0,
    val emberplate: Double = 1.0,
    val strikeDistance: Double = 1.0,
    val enemySlow: Double = 0.0,
    val tribute: Double = 1.0,
    val emberGain: Double = 1.0,
    val swarm: Double = 0.0,
    val riftChance: Double = 0.0,
    val startingCash: Double = 1.0,
    val fortuneChance: Double = 0.0,
    val spoils: Double = 1.0,
    val orbSpeed: Double = 1.0,
    val extraOrbs: Int = 0,
    val sundering: Double = 1.0,
    val rekindle: Double = 1.0,
    val chargeDamage: Double = 1.0,
    val chargeRadius: Double = 1.0,
    val researchSpeed: Double = 1.0,
    val incineration: Double = 1.0,
    val cataclysm: Double = 1.0,
    val chainTargets: Int = 0,
    val ricochetChance: Double = 0.0,
    val firestormChance: Double = 0.0,
    val firestormDuration: Double = 1.0,
    val tempo: Double = 0.0,
    val phoenixHealth: Double = 0.0,
    val hellfire: Double = 0.0,
    val wardCharges: Int = 0,
    val counterfire: Double = 0.0,
    val superCritChance: Double = 0.0,
    val allDamage: Double = 1.0,
) {
    companion object { val NONE = RuneBonuses() }
}
