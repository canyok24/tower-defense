package com.toasteralley.emberwatch.core

import org.json.JSONObject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveMigrationTest {
    @Test fun v1TiersBecomeStages() {
        val v1 = SaveData().apply { version = 1; bestWave = 61; ember = 1234.0; diamonds = 30 }
        val m = SaveMigrations.migrate(v1, 1, LegacyFields(unlockedTier = 3, selectedTier = 2))
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(3, m.legacyUnlockedStage)
        assertEquals(2, m.selectedStage)
        assertTrue(Stages.isUnlocked(m, 3)); assertFalse(Stages.isUnlocked(m, 4))
        assertEquals(60, Stages.best(m, 1))                  // reached 61 -> cleared 60
        assertEquals(4, Stages.claimed(m, 1))                // milestones 10, 20, 35, 50 (wave 60 cleared)
        assertEquals(30L + 50 + 100 + 125 + 150, m.diamonds)
        val paidEmber = StageDefinitions.get(1).milestones.take(4).sumOf { it.reward.ember }
        assertEquals(1234.0 + paidEmber, m.ember, 0.0)
    }

    @Test fun selectedTierClampedToUnlocked() {
        val m = SaveMigrations.migrate(SaveData().apply { version = 1 }, 1, LegacyFields(unlockedTier = 1, selectedTier = 9))
        assertEquals(1, m.selectedStage)
        assertEquals(0, Stages.best(m, 1))
    }

    @Test fun v9DropsRewardedBoostFieldHarmlessly() {
        // A leftover boostUntilMs on a v8 save must be zeroed; the field is ignored after v9.
        val s = SaveData().apply { version = 8; boostUntilMs = 99_000_000L; runsSinceInterstitial = 5 }
        SaveMigrations.migrate(s, 8, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, s.version)
        assertEquals(0L, s.boostUntilMs)
        assertEquals(0, s.runsSinceInterstitial)
        // Migrating again is a no-op.
        SaveMigrations.migrate(s, 9, LegacyFields())
        assertEquals(0L, s.boostUntilMs)
        assertEquals(SaveData.CURRENT_VERSION, s.version)
    }

    private fun json(vararg pairs: Pair<String, Int>) = JSONObject().apply {
        for ((k, v) in pairs) put(k, v)
    }

    @Test fun v10MergesCurrenciesIntoEmberDiamondsAndMithril() {
        // Classic pre-v10 keys: bounty + cores fold into Ember; diamonds / stones rename.
        assertEquals(100.0 + 7.0, SaveMigrations.emberFromJson(json("bounty" to 100, "cores" to 7)), 0.0)
        assertEquals(50L, SaveMigrations.diamondsFromJson(json("diamonds" to 50)))
        assertEquals(9L, SaveMigrations.mithrilFromJson(json("stones" to 9)))
        // New keys load as-is.
        assertEquals(88.0, SaveMigrations.emberFromJson(json("ember" to 88)), 0.0)
        assertEquals(3L, SaveMigrations.diamondsFromJson(json("diamonds" to 3)))
        assertEquals(4L, SaveMigrations.mithrilFromJson(json("mithril" to 4)))
        // Brief mid-rename that still had bounty plus ember-as-cores: both add.
        assertEquals(10.0 + 5.0, SaveMigrations.emberFromJson(json("bounty" to 10, "ember" to 5)), 0.0)
        // A finished Ember key is not added to leftover "cores".
        assertEquals(88.0, SaveMigrations.emberFromJson(json("ember" to 88, "cores" to 1)), 0.0)
        val s = SaveData().apply { version = 9; ember = 777.0; diamonds = 12; mithril = 4 }
        SaveMigrations.migrate(s, 9, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, s.version)
        assertEquals(777.0, s.ember, 0.0)
        assertEquals(12L, s.diamonds)
        assertEquals(4L, s.mithril)
    }

    @Test fun currentVersionUntouched() {
        val s = SaveData().apply { selectedStage = 4; legacyUnlockedStage = 1 }
        SaveMigrations.migrate(s, 2, LegacyFields(unlockedTier = 10, selectedTier = 10))
        assertEquals(4, s.selectedStage); assertEquals(1, s.legacyUnlockedStage)
    }
}

class WorkshopMigrationTest {
    @Test fun v2SixStatsMoveIntoTabs() {
        val s = SaveData().apply {
            version = 2
            workshop["HEALTH"] = 12; workshop["ATTACK"] = 30; workshop["DEFENSE"] = 7
            workshop["ATTACK_SPEED"] = 290; workshop["CRIT_CHANCE"] = 9; workshop["CRIT_FACTOR"] = 4
            workshop["SOMETHING_OLD"] = 3
        }
        SaveMigrations.migrate(s, 2, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, s.version)
        assertEquals(30, s.level(Upgrade.DAMAGE))
        assertEquals(200, s.level(Upgrade.ATTACK_SPEED))   // Dec 23, 2026 redesign: Workshop Strike Rate max L200
        assertEquals(9, s.level(Upgrade.CRIT_CHANCE))
        assertEquals(4, s.level(Upgrade.CRIT_FACTOR))
        assertEquals(12, s.level(Upgrade.HEALTH))
        assertEquals(7, s.level(Upgrade.BARRIER))
        assertEquals(WorkshopTab.ASSAULT, Upgrade.DAMAGE.tab); assertEquals(WorkshopTab.SHIELD, Upgrade.BARRIER.tab)
        assertEquals(setOf("DAMAGE", "ATTACK_SPEED", "CRIT_CHANCE", "CRIT_FACTOR", "HEALTH", "BARRIER"), s.workshop.keys)
    }

    @Test fun v1SaveRunsBothMigrations() {
        val s = SaveData().apply { version = 1; bestWave = 11; workshop["ATTACK"] = 5 }
        SaveMigrations.migrate(s, 1, LegacyFields(unlockedTier = 2, selectedTier = 2))
        assertEquals(SaveData.CURRENT_VERSION, s.version)
        assertEquals(5, s.level(Upgrade.DAMAGE)); assertEquals(2, s.selectedStage)
    }

    @Test fun v3ShieldKeysRenamedAndClamped() {
        val old = mapOf("HEALTH" to 40, "HEALTH_REGEN" to 3, "DEFENSE_PCT" to 9, "DEFENSE_ABS" to 11, "THORNS" to 2,
            "LIFESTEAL" to 4, "KNOCKBACK" to 5, "ORBS" to 6, "SHOCKWAVE" to 7, "DEATH_DEFY" to 8, "WALL_HEALTH" to 10,
            "WALL_REBUILD" to 12, "LAND_MINES" to 13)
        val s = SaveData().apply { version = 3; workshop.putAll(old); workshop["CRIT_FACTOR"] = 500; workshop["DAMAGE"] = 20 }
        SaveMigrations.migrate(s, 3, LegacyFields())
        assertEquals(SaveData.CURRENT_VERSION, s.version)
        for ((k, v) in old) assertEquals(k, v, s.level(SaveMigrations.SHIELD_V3_TO_V4.getValue(k)))
        assertEquals(listOf(Upgrade.HEALTH, Upgrade.HEAL, Upgrade.BARRIER, Upgrade.PLATING, Upgrade.COUNTERFIRE,
            Upgrade.DRAIN, Upgrade.REPULSE, Upgrade.SATELLITES, Upgrade.PULSE, Upgrade.LAST_STAND, Upgrade.FORTIFICATION,
            Upgrade.RECONSTRUCTION, Upgrade.CHARGES), old.keys.map { SaveMigrations.SHIELD_V3_TO_V4.getValue(it) })
        // "HEALTH" is both the v3 key and the current Health key (Dec 26, 2026 rename), so only the other v3 keys must be gone.
        assertTrue((old.keys - "HEALTH").none { it in s.workshop })
        assertEquals(SaveMigrations.highestResearchMax(Upgrade.CRIT_FACTOR), s.level(Upgrade.CRIT_FACTOR))  // Crit Factor 500 -> full Research max 275
        assertEquals(20, s.level(Upgrade.DAMAGE))
        // old Health Regen levels (max 50) carry over 1:1 into Heal
        val r = SaveData().apply { version = 3; workshop["HEALTH_REGEN"] = 50 }
        SaveMigrations.migrate(r, 3, LegacyFields())
        assertEquals(50, r.level(Upgrade.HEAL))
    }

    @Test fun currentVersionSavesAreClampedOnLoad() {
        val s = SaveData().apply { workshop["CRIT_FACTOR"] = 400; workshop["CRIT_CHANCE"] = 95; workshop["GONE"] = 1 }
        SaveMigrations.clampWorkshop(s)
        assertEquals(SaveMigrations.highestResearchMax(Upgrade.CRIT_FACTOR), s.level(Upgrade.CRIT_FACTOR)); assertEquals(95, s.level(Upgrade.CRIT_CHANCE)); assertFalse("GONE" in s.workshop)
    }

    @Test fun v4CoinsBecomeBounty() {
        val s = SaveData().apply { version = 4; workshop["BOUNTY"] = 17; research["COIN_BONUS"] = 6 }
        SaveMigrations.migrate(s, 4, LegacyFields(coins = 98_765.0))
        assertEquals(SaveData.CURRENT_VERSION, s.version)
        assertEquals(98_765.0, s.ember, 0.0)                         // same single currency, no conversion
        assertEquals(17, s.level(Upgrade.BOUNTY_GAIN)); assertFalse("BOUNTY" in s.workshop)
        assertEquals(6, s.level(ResearchProject.BOUNTY_BONUS)); assertFalse("COIN_BONUS" in s.research)
        assertEquals("Ember Gain", Upgrade.BOUNTY_GAIN.label)
    }

    @Test fun emberGainHardCapClampsLevelAndIgnoresResearch() {
        val s = SaveData().apply {
            workshop[Upgrade.BOUNTY_GAIN.saveKey] = 1500
            research[ResearchProject.BOUNTY_GAIN_EXT.saveKey] = 50
            research[ResearchProject.TRIBUTE_EXT.saveKey] = 10
            activeResearch += ActiveResearch(ResearchProject.BOUNTY_GAIN_EXT, 51, 10, 20)
            ember = 0.0
        }
        SaveMigrations.normalize(s)
        assertEquals(1000, s.level(Upgrade.BOUNTY_GAIN))
        assertEquals(50, s.level(ResearchProject.BOUNTY_GAIN_EXT))   // kept in the save, ignored
        assertEquals(10, s.level(ResearchProject.TRIBUTE_EXT))
        assertTrue(s.activeResearch.none { it.project == ResearchProject.BOUNTY_GAIN_EXT })
        assertEquals(0.0, s.ember, 0.0)                             // no refund
        assertEquals(1000, WorkshopLabs.effectiveMax(Upgrade.BOUNTY_GAIN, s))
        assertTrue(WorkshopLabs.effectiveMax(Upgrade.TRIBUTE, s) > Upgrade.TRIBUTE.maxLevel)
        assertTrue(ResearchBay(s).start(ResearchProject.BOUNTY_GAIN_EXT) is ResearchBay.StartResult.Blocked)
    }
}
