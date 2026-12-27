package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class RunesTest {
    /** Marks every stage before [stage] as cleared past its unlock wave, so the player has reached [stage]. */
    private fun reachStage(save: SaveData, stage: Int) {
        for (n in 1 until stage) save.stageBestWave[n] = 1_000
    }

    private fun equip(save: SaveData, r: Rune, copies: Int = 1, proficient: Boolean = false) {
        save.runeCopies[r.id] = copies
        save.runeEquipped.add(r.id)
        if (proficient) save.runeProficient.add(r.id)
    }

    @Test fun all32LockedNames() {
        assertEquals(32, Rune.entries.size)
        val common = listOf("Rune of Might", "Rune of Cadence", "Rune of Precision", "Rune of Iron", "Rune of Mending", "Rune of Aegis",
            "Rune of Bastion", "Rune of Sight", "Rune of Mire", "Rune of Tribute", "Rune of Embers", "Rune of Swarm")
        val rare = listOf("Rune of the Rift", "Rune of First Surge", "Rune of Fortune", "Rune of Spoils", "Rune of Orbit",
            "Rune of Sundering", "Rune of Rekindling", "Rune of Cindertrap", "Rune of Essence")
        val epic = listOf("Rune of Incineration", "Rune of Cataclysm", "Rune of Chains", "Rune of Overheat", "Rune of Tempo",
            "Rune of the Phoenix", "Rune of Hellfire", "Rune of the Ward", "Rune of Vengeance", "Rune of Apex Spark", "Rune of Conflagration")
        assertEquals(common, Rune.entries.filter { it.rarity == RuneRarity.COMMON }.map { it.runeName })
        assertEquals(rare, Rune.entries.filter { it.rarity == RuneRarity.RARE }.map { it.runeName })
        assertEquals(epic, Rune.entries.filter { it.rarity == RuneRarity.EPIC }.map { it.runeName })
        assertEquals(32, Rune.entries.map { it.id }.toSet().size)
    }

    @Test fun sevenRanksAndEightyCopies() {
        assertEquals(7, Runes.MAX_RANK)
        assertEquals(80, Runes.MAX_COPIES)
        assertEquals(listOf(1, 3, 5, 8, 12, 20, 80), Runes.RANK_COPIES.toList())
        assertEquals(0, Runes.rankForCopies(0))
        assertEquals(1, Runes.rankForCopies(1))
        assertEquals(1, Runes.rankForCopies(2))
        assertEquals(2, Runes.rankForCopies(3))
        assertEquals(3, Runes.rankForCopies(5))
        assertEquals(4, Runes.rankForCopies(8))
        assertEquals(5, Runes.rankForCopies(12))
        assertEquals(6, Runes.rankForCopies(20))
        assertEquals(6, Runes.rankForCopies(79))
        assertEquals(7, Runes.rankForCopies(80))
        assertEquals(7, Runes.rankForCopies(500))
    }

    @Test fun diamondDrawWeightsAndCosts() {
        val save = SaveData().apply { diamonds = 1000 }
        val rng = Random(7)
        val ok = Runes.draw(save, 1, rng) as Runes.DrawResult.Ok
        assertEquals(1, ok.drawn.size)
        assertEquals(1000 - Runes.DRAW_COST, save.diamonds)
        val ok10 = Runes.draw(save, 10, rng) as Runes.DrawResult.Ok
        assertEquals(10, ok10.drawn.size)
        assertEquals(1000 - Runes.DRAW_COST - Runes.DRAW10_COST, save.diamonds)
        assertEquals(11, save.runeCopies.values.sum())
        // Rarity weighting: Common most frequent, Epic least, over many rolls.
        val counts = HashMap<RuneRarity, Int>()
        // Full rarity weights need every rune unlocked (Stage 10 of the unlock ladder).
        val fresh = SaveData().also { reachStage(it, 10) }
        val r2 = Random(42)
        repeat(20000) { val r = Runes.rollOne(fresh, r2)!!; counts[r.rarity] = (counts[r.rarity] ?: 0) + 1 }
        assertTrue(counts[RuneRarity.COMMON]!! > counts[RuneRarity.RARE]!!)
        assertTrue(counts[RuneRarity.RARE]!! > counts[RuneRarity.EPIC]!!)
        assertEquals(0.68, counts[RuneRarity.COMMON]!! / 20000.0, 0.03)
        assertEquals(100, RuneRarity.entries.sumOf { it.weight })
        // Not enough Diamonds: blocked, nothing spent.
        val poor = SaveData().apply { diamonds = 5 }
        assertTrue(Runes.draw(poor, 1, rng) is Runes.DrawResult.Blocked)
        assertEquals(5, poor.diamonds)
    }

    @Test fun maxedRunesLeaveTheDrawPool() {
        val save = SaveData().apply { diamonds = 100000 }
        reachStage(save, 10)
        for (r in Rune.entries) if (r != Rune.WARD) save.runeCopies[r.id] = 80
        assertEquals(listOf(Rune.WARD), Runes.drawPool(save))
        val rng = Random(3)
        repeat(80) { Runes.draw(save, 1, rng) }
        assertEquals(80, Runes.copies(save, Rune.WARD))
        assertTrue(Runes.drawPool(save).isEmpty())
        val before = save.diamonds
        assertTrue(Runes.draw(save, 1, rng) is Runes.DrawResult.Blocked)
        assertEquals(before, save.diamonds)
        // A 10x draw that crosses the last copies never pushes past 80.
        val s2 = SaveData().apply { diamonds = 1000 }
        reachStage(s2, 10)
        for (r in Rune.entries) s2.runeCopies[r.id] = 80
        s2.runeCopies[Rune.MIGHT.id] = 75
        Runes.draw(s2, 10, rng)
        assertEquals(80, Runes.copies(s2, Rune.MIGHT))
        assertEquals(80 * 32, s2.runeCopies.values.sum())
    }

    @Test fun slotLimitsEquipAndPresets() {
        val save = SaveData().apply { diamonds = 100000 }
        assertEquals(4, Runes.slotsUnlocked(save))
        val runes = Rune.entries.take(6)
        runes.forEach { save.runeCopies[it.id] = 1 }
        for (r in runes.take(4)) assertTrue(Runes.toggleEquip(save, r))
        assertFalse("5th rune needs a 5th slot", Runes.toggleEquip(save, runes[4]))
        assertEquals(4, Runes.equipped(save).size)
        assertTrue(Runes.toggleEquip(save, runes[0]))
        assertFalse(Runes.isEquipped(save, runes[0]))
        // Unowned rune cannot be equipped.
        assertFalse(Runes.toggleEquip(save, Rune.CONFLAGRATION))
        while (Runes.slotsUnlocked(save) < Runes.MAX_SLOTS) assertTrue(Runes.buySlot(save))
        assertEquals(16, Runes.slotsUnlocked(save))
        assertFalse(Runes.buySlot(save))
        assertTrue(Runes.MAX_SLOTS >= 15)
        // Presets auto-save: every equip / unequip writes the active preset (Preset 1 by default).
        val saved = Runes.equipped(save)
        assertEquals(saved.map { it.id }.joinToString(","), save.runePresets[0])
        Runes.toggleEquip(save, runes[5])
        assertNotEquals(saved, Runes.equipped(save))
        assertEquals(Runes.equipped(save).map { it.id }.joinToString(","), save.runePresets[0])
        Runes.applyPreset(save, 0)
        assertEquals(saved + runes[5], Runes.equipped(save))
    }

    @Test fun oneLineTooltipPerRank() {
        for (r in Rune.entries) {
            val lines = (1..7).map { Runes.describe(r, it) }
            for (l in lines) {
                assertFalse(l.contains("\n"))
                assertTrue(l.length <= 70)
                assertFalse(l.lowercase().contains("exten" + "sion"))
            }
            assertEquals(r.runeName + " values change across ranks", 7, lines.toSet().size)
            for (k in 2..7) assertTrue(Runes.valueAt(r, k) > Runes.valueAt(r, k - 1))
        }
        assertEquals("Health ×1.5", Runes.describe(Rune.IRON, 7))
        assertEquals("Health ×1.05", Runes.describe(Rune.IRON, 1))
        assertTrue(Runes.describe(Rune.IRON, 7, proficient = true).endsWith(" · Proficient"))
    }

    @Test fun runeProficiency() {
        val save = SaveData().apply { diamonds = 1000 }
        equip(save, Rune.MIGHT, 79)
        assertFalse(Runes.canGainProficiency(save, Rune.MIGHT))
        assertFalse(Runes.gainProficiency(save, Rune.MIGHT))
        save.runeCopies[Rune.MIGHT.id] = 80
        assertTrue(Runes.canGainProficiency(save, Rune.MIGHT))
        val base = Runes.bonuses(save).strike
        assertTrue(Runes.gainProficiency(save, Rune.MIGHT))
        assertEquals(1000 - Runes.PROFICIENCY_COST, save.diamonds)
        assertTrue(Runes.isProficient(save, Rune.MIGHT))
        assertEquals(1.0 + (base - 1.0) * 1.25, Runes.bonuses(save).strike, 1e-9)
        assertFalse(Runes.gainProficiency(save, Rune.MIGHT))
    }

    @Test fun saveRoundTripAndOldSaves() {
        val save = SaveData().apply { diamonds = 500 }
        equip(save, Rune.IRON, 12)
        equip(save, Rune.PHOENIX, 80, proficient = true)
        save.runeCopies[Rune.MIRE.id] = 3
        save.runeSlotsUnlocked = 7
        Runes.savePreset(save, 1)
        val back = SaveStore.fromJson(SaveStore.toJson(save))
        assertEquals(12, back.runeCopies[Rune.IRON.id])
        assertEquals(3, back.runeCopies[Rune.MIRE.id])
        assertEquals(save.runeEquipped, back.runeEquipped)
        assertEquals(7, back.runeSlotsUnlocked)
        assertEquals(setOf(Rune.PHOENIX.id), back.runeProficient)
        assertEquals(save.runePresets, back.runePresets)
        // Older save without rune keys.
        val old = SaveStore.toJson(SaveData())
        listOf("runeCopies", "runeEquipped", "runeSlotsUnlocked", "runeProficient", "runePresets").forEach { old.remove(it) }
        val loaded = SaveStore.fromJson(JSONObject(old.toString()))
        assertTrue(loaded.runeCopies.isEmpty())
        assertTrue(loaded.runeEquipped.isEmpty())
        assertEquals(4, loaded.runeSlotsUnlocked)
        assertEquals(RuneBonuses.NONE, Runes.bonuses(loaded))
        // Full reset clears runes.
        ProgressionReset.resetAll(save)
        assertTrue(save.runeCopies.isEmpty()); assertTrue(save.runeEquipped.isEmpty()); assertEquals(4, save.runeSlotsUnlocked)
    }

    @Test fun towerStatsIntegration() {
        val plain = SaveData()
        val base = TowerStats.resolve(plain)
        assertEquals(base, TowerStats.resolve(SaveData()))
        val save = SaveData()
        save.runeSlotsUnlocked = 16
        equip(save, Rune.MIGHT, 80)
        equip(save, Rune.IRON, 80)
        equip(save, Rune.TRIBUTE, 80)
        equip(save, Rune.EMBERS, 80)
        equip(save, Rune.SIGHT, 80)
        equip(save, Rune.CHAINS, 80)
        val s = TowerStats.resolve(save)
        assertEquals(base.damage * 1.5, s.damage, 1e-9)
        assertEquals(base.maxHealth * 1.5, s.maxHealth, 1e-9)
        assertEquals(base.tribute * 1.4, s.tribute, 1e-9)
        assertEquals(base.emberGain * 1.4, s.emberGain, 1e-9)
        assertTrue(s.range >= base.range)
        assertTrue(s.range <= GameEngine.strikeDistanceCap(GameEngine.DEFAULT_WORLD_H) + 1e-9)
        assertEquals(base.multishotTargets + 7, s.multishotTargets)
        // Unequipped copies give nothing.
        val owned = SaveData().apply { runeCopies[Rune.MIGHT.id] = 80 }
        assertEquals(base.damage, TowerStats.resolve(owned).damage, 1e-9)
    }

    @Test fun sustainedStrikeRateCap198() {
        assertEquals(198.0, StrikeRate.SUSTAINED_CAP, 0.0)
        val save = SaveData()
        save.workshop[Upgrade.ATTACK_SPEED.saveKey] = 100000
        equip(save, Rune.CADENCE, 80, proficient = true)
        val s = TowerStats.resolve(save)
        assertTrue("sustained " + s.fireRate, s.fireRate <= 198.0)
        // Cadence raises a low Strike Rate.
        val low = SaveData()
        val lowBase = TowerStats.resolve(low).fireRate
        equip(low, Rune.CADENCE, 1)
        assertEquals(lowBase * 1.03, TowerStats.resolve(low).fireRate, 1e-9)
    }

    @Test fun engineHooksApplyInRun() {
        val plain = GameEngine(SaveData(), seed = 1)
        val save = SaveData()
        save.runeSlotsUnlocked = 16
        equip(save, Rune.FIRST_SURGE, 80)
        equip(save, Rune.WARD, 80)
        equip(save, Rune.PHOENIX, 80)
        equip(save, Rune.SWARM, 80)
        equip(save, Rune.TEMPO, 80)
        equip(save, Rune.MIRE, 80)
        val e = GameEngine(save, seed = 1)
        assertEquals(plain.cash * 2.0, e.cash, 1e-6)
        assertEquals(7, e.wardCharges)
        assertTrue(e.phoenixReady)
        assertTrue(e.waveSpawnSeconds < plain.waveSpawnSeconds)
        val mob = e.mobs.firstOrNull() ?: e.spawnMob(MobShape.entries.first())
        assertTrue(e.slowFactor(mob) < 1f)
        // Ward absorbs hits.
        val hp = e.health
        repeat(7) { e.hurtTower(1.0, false) }
        assertEquals(0, e.wardCharges)
    }

@Test fun olderSaveKeyStillRestoresRuneProficiency() {
        val save = SaveData()
        save.runeCopies[Rune.PHOENIX.id] = 80
        save.runeProficient += Rune.PHOENIX.id
        val j = SaveStore.toJson(save)
        // Saves written before the rename kept this list under "runeTempered".
        j.put("runeTempered", j.remove("runeProficient"))
        val back = SaveStore.fromJson(JSONObject(j.toString()))
        assertEquals(setOf(Rune.PHOENIX.id), back.runeProficient)
        assertTrue(Runes.isProficient(back, Rune.PHOENIX))
        val written = SaveStore.toJson(back)
        assertTrue(written.has("runeProficient"))
        assertFalse(written.has("runeTempered"))
    }

    @Test fun olderSaveKeyStillRestoresTheForgeResearchLevelAndTimer() {
        val j = SaveStore.toJson(SaveData())
        val research = j.optJSONObject("research") ?: JSONObject().also { j.put("research", it) }
        // Saves written before the rename stored The Forge Research under "EMBERFORGE_EXT".
        research.put("EMBERFORGE_EXT", 40)
        j.put("activeResearch", org.json.JSONArray().put(JSONObject()
            .put("p", "EMBERFORGE_EXT").put("lvl", 41).put("start", 0L).put("end", 1000L).put("slot", 0)))
        val back = SaveStore.fromJson(JSONObject(j.toString()))
        assertEquals(40, back.level(ResearchProject.FORGE_EXT))
        assertFalse("earlier research key is moved to the current key", "EMBERFORGE_EXT" in back.research.keys)
        assertEquals(ResearchProject.FORGE_EXT, back.activeResearch.single().project)
        assertEquals(ResearchProject.FORGE_EXT, ResearchProject.fromSaveKey("EMBERFORGE_EXT"))
    }
}
