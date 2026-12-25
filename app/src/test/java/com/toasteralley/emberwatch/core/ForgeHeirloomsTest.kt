package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Forge Heirlooms: catalog, wording, stacking, milestone unlocks, persistence and stat wiring. */
class ForgeHeirloomsTest {

    private fun veteran() = SaveData().apply {
        stageBestWave[1] = 10_000
        stageBestWave[2] = 5_000
        stageBestWave[3] = 5_000
        stageBestWave[4] = 5_000
        stageBestWave[5] = 5_000
        totalRuns = 500
        lifetime.kills = 5_000_000
        lifetime.emberEarned = 1e12
        lifetime.bossesKilled = 5_000
        research["ANY_LINE"] = 1_000
    }

    private fun unlock(save: SaveData, vararg ids: String) = save.apply { forgeHeirlooms += ids }

    @Test fun catalogHas24UniqueHeirloomsAcrossFourTiers() {
        val c = ForgeHeirlooms.CATALOG
        assertEquals(24, c.size)
        assertEquals(24, c.map { it.id }.toSet().size)
        assertEquals(24, c.map { it.name }.toSet().size)
        assertEquals(setOf("Iron", "Gilded", "Volcanic", "Mythic"), HeirloomRarity.entries.map { it.label }.toSet())
        for (r in HeirloomRarity.entries) assertTrue("$r present", c.any { it.rarity == r })
        for (s in HeirloomStat.entries) assertTrue("$s covered", c.any { it.stat == s })
        for (h in c) {
            assertTrue(h.name.isNotBlank() && h.id.isNotBlank())
            assertEquals("${h.stat.label} +${ForgeHeirloom.pct(h.bonus)}", h.statLabel)
            assertTrue(h.statLabel.endsWith("%"))
            assertTrue(h.requirement.isNotBlank())
            val range = when (h.stat) {
                HeirloomStat.STRIKE_RATE, HeirloomStat.RESEARCH_SPEED -> 0.02..0.05
                HeirloomStat.EMBERPLATE, HeirloomStat.SUPER_CRIT -> 0.05..0.10
                else -> 0.02..0.10
            }
            assertTrue("${h.name} bonus ${h.bonus} in range", h.bonus >= range.start - 1e-12 && h.bonus <= range.endInclusive + 1e-12)
        }
        assertEquals("Strike Rate +3%", ForgeHeirlooms.byId("gilded_cadence_gear")!!.statLabel)
    }

    @Test fun zeroBannedWords() {
        val banned = listOf(
            Regex("exten" + "sion", RegexOption.IGNORE_CASE),
            Regex("multi-?\\s*shot", RegexOption.IGNORE_CASE),
            Regex("light\\s+speed", RegexOption.IGNORE_CASE),
            Regex("rapid\\s+fire", RegexOption.IGNORE_CASE),
            Regex("bounce\\s+shot", RegexOption.IGNORE_CASE),
            Regex("\\brend\\b", RegexOption.IGNORE_CASE),
        )
        val texts = ArrayList<String>()
        for (h in ForgeHeirlooms.CATALOG) texts += listOf(h.id, h.name, h.statLabel, h.requirement, h.rarity.label)
        texts += HeirloomStat.entries.map { it.label }
        texts += ForgeHeirlooms.summaryLines(veteran())
        for (t in texts) for (re in banned) assertFalse("banned term in: $t", re.containsMatchIn(t))
    }

    @Test fun freshSaveHasNoHeirloomsAndNeutralBonuses() {
        val s = SaveData()
        assertEquals(0, ForgeHeirlooms.unlockedCount(s))
        assertEquals(HeirloomBonuses.NONE, ForgeHeirlooms.bonuses(s))
        val base = TowerStats.resolve(SaveData())
        assertTrue(base.damage > 0)
    }

    @Test fun sameStatBonusesStackMultiplicatively() {
        val s = unlock(SaveData(), "iron_cinder_nail", "gilded_forge_hammer", "volcanic_brand")
        assertEquals(1.02 * 1.04 * 1.07, ForgeHeirlooms.multiplier(s, HeirloomStat.STRIKE), 1e-12)
        assertEquals(0.02 + 0.04 + 0.07, ForgeHeirlooms.additiveBonus(s, HeirloomStat.STRIKE), 1e-12)
        assertEquals(1.0, ForgeHeirlooms.multiplier(s, HeirloomStat.HULL), 1e-12)
        val all = veteran()
        ForgeHeirlooms.evaluate(all)
        assertEquals(24, ForgeHeirlooms.unlockedCount(all))
        val expectStrike = 1.02 * 1.04 * 1.07 * 1.10
        assertEquals(expectStrike, ForgeHeirlooms.bonuses(all).strike, 1e-12)
        assertEquals(1.02 * 1.03 * 1.05, ForgeHeirlooms.bonuses(all).strikeRate, 1e-12)
        assertEquals(1.02 * 1.05, ForgeHeirlooms.bonuses(all).researchSpeed, 1e-12)
    }

    @Test fun milestoneAutoUnlockAndNeverRelock() {
        val s = SaveData()
        assertTrue(ForgeHeirlooms.evaluate(s).isEmpty())
        s.stageBestWave[1] = 99
        assertTrue(ForgeHeirlooms.evaluate(s).isEmpty())
        s.stageBestWave[1] = 100
        val fresh = ForgeHeirlooms.evaluate(s)
        assertEquals(listOf("iron_cinder_nail", "iron_tithe_token"), fresh.map { it.id })   // Stage 1 Wave 100 also unlocks Stage 2
        assertTrue("iron_cinder_nail" in s.forgeHeirlooms)
        assertTrue(ForgeHeirlooms.evaluate(s).isEmpty())
        // Permanent: losing the milestone record never removes an unlock.
        s.stageBestWave.clear()
        ForgeHeirlooms.evaluate(s)
        assertTrue(ForgeHeirlooms.isUnlocked(s, ForgeHeirlooms.byId("iron_cinder_nail")!!))
    }

    @Test fun stageUnlockHeirloomsFollowNormalUnlockRules() {
        val s = SaveData()
        s.debugBypassGates = true
        ForgeHeirlooms.evaluate(s)
        assertFalse("debug bypass does not grant stage heirlooms", "iron_tithe_token" in s.forgeHeirlooms)
        s.stageBestWave[1] = StageDefinitions.get(2).unlockWave
        ForgeHeirlooms.evaluate(s)
        assertTrue("iron_tithe_token" in s.forgeHeirlooms)
    }

    @Test fun retroactiveUnlockOnLoadForExistingPlayers() {
        // An existing player's save from before Forge Heirlooms: milestones cleared, no heirloom key.
        val old = veteran()
        val json = SaveStore.toJson(old)
        json.remove("forgeHeirlooms")
        val loaded = SaveStore.fromJson(json)
        assertTrue(loaded.forgeHeirlooms.isEmpty())
        val retro = ForgeHeirlooms.evaluateOnLoad(loaded)
        assertEquals(24, retro.size)
        assertEquals(24, loaded.forgeHeirlooms.size)
        // Partial veteran gets exactly what they earned.
        val partial = SaveData().apply { stageBestWave[1] = 1_000; lifetime.kills = 1_500 }
        val got = ForgeHeirlooms.evaluateOnLoad(partial).map { it.id }.toSet()
        assertTrue("iron_cinder_nail" in got && "iron_ashen_rivet" in got && "gilded_forge_hammer" in got)
        assertTrue("iron_bellows_pin" in got)
        assertFalse("volcanic_brand" in got)
    }

    @Test fun saveRoundTripKeepsUnlockedIdsAndOldSavesDefaultToNone() {
        val s = unlock(SaveData(), "iron_cinder_nail", "mythic_heart_of_the_forge")
        val back = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(s.forgeHeirlooms, back.forgeHeirlooms)
        val legacy = JSONObject(SaveStore.toJson(SaveData()).toString()).apply { remove("forgeHeirlooms") }
        assertTrue(SaveStore.fromJson(legacy).forgeHeirlooms.isEmpty())
    }

    @Test fun fullResetClearsHeirlooms() {
        val s = veteran()
        ForgeHeirlooms.evaluate(s)
        ProgressionReset.resetAll(s)
        assertTrue(s.forgeHeirlooms.isEmpty())
        assertEquals(0, ForgeHeirlooms.unlockedCount(s))
    }

    @Test fun towerStatsApplyHeirloomMultipliers() {
        val plain = TowerStats.resolve(SaveData())
        val s = unlock(SaveData(), "iron_cinder_nail", "gilded_forge_hammer", "iron_ashen_rivet", "iron_spark_chisel",
            "iron_ember_ladle", "iron_tithe_token", "volcanic_emberplate_scale", "volcanic_pyre_lens")
        val boosted = TowerStats.resolve(s)
        assertEquals(plain.damage * 1.02 * 1.04, boosted.damage, 1e-9 * plain.damage)
        assertEquals(plain.maxHealth * 1.02, boosted.maxHealth, 1e-9 * plain.maxHealth)
        assertEquals(plain.critFactor * 1.02, boosted.critFactor, 1e-9)
        assertEquals(plain.emberGain * 1.02, boosted.emberGain, 1e-9)
        assertEquals(plain.tribute * 1.02, boosted.tribute, 1e-9)
        assertEquals(plain.superCritFactor * 1.05, boosted.superCritFactor, 1e-9)
        assertEquals(1.05, boosted.heirloomUltimateMult, 1e-12)
        assertEquals(1.0, plain.heirloomUltimateMult, 1e-12)
        if (plain.defenseAbs > 0) assertEquals(plain.defenseAbs * 1.05, boosted.defenseAbs, 1e-9 * plain.defenseAbs)
        // A met milestone applies once it is recorded (run settle / load / gallery open).
        val live = SaveData().apply { stageBestWave[1] = 100 }
        assertEquals(plain.damage, TowerStats.resolve(live).damage, 1e-9 * plain.damage)
        ForgeHeirlooms.evaluate(live)
        assertEquals(plain.damage * 1.02, TowerStats.resolve(live).damage, 1e-9 * plain.damage)
    }

    private fun maxedStrikeRate() = SaveData().apply {
        val u = Upgrade.ATTACK_SPEED
        workshop[u.saveKey] = StrikeRate.WORKSHOP_MAX_LEVEL
        research[ResearchProject.ATTACK_SPEED_EXT.saveKey] = ResearchProject.ATTACK_SPEED_EXT.maxLevel
        research[ResearchProject.LAB_ATTACK_SPEED.saveKey] = ResearchProject.LAB_ATTACK_SPEED.maxLevel
        research[ResearchProject.PROJECTILE_VELOCITY.saveKey] = ResearchProject.PROJECTILE_VELOCITY.maxLevel
        research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
        masteries[Mastery.ATTACK_SPEED_MASTERY.saveKey] = Mastery.ATTACK_SPEED_MASTERY.maxLevel
        research[ResearchProject.OD_FIRE_RATE.saveKey] = Overdrive.MAX_LEVEL
    }

    @Test fun strikeRateHeirloomRaisesRateButRespects198Cap() {
        val plain = TowerStats.resolve(SaveData())
        val s = unlock(SaveData(), "iron_bellows_pin", "gilded_cadence_gear", "mythic_eternal_bellows")
        assertEquals(plain.fireRate * 1.02 * 1.03 * 1.05, TowerStats.resolve(s).fireRate, 1e-9)

        val maxed = maxedStrikeRate()
        val maxedRate = TowerStats.resolve(maxed).fireRate
        assertEquals(StrikeRate.MAXED_SUSTAINED, maxedRate, 0.5)
        val maxedHeir = maxedStrikeRate().also { it.forgeHeirlooms += listOf("iron_bellows_pin", "gilded_cadence_gear", "mythic_eternal_bellows") }
        assertEquals(maxedRate * 1.02 * 1.03 * 1.05, TowerStats.resolve(maxedHeir).fireRate, 1e-6)

        // Even a huge stored Strike Rate bonus can never push sustained Strike Rate past 198/s.
        assertEquals(198.0, StrikeRate.SUSTAINED_CAP, 0.0)
        assertTrue(TowerStats.resolve(maxedHeir).fireRate <= StrikeRate.SUSTAINED_CAP)
        assertEquals(198.0, StrikeRate.clampSustained(maxedRate * 1.02 * 1.03 * 1.05 * 3.0), 0.0)
    }

    @Test fun researchSpeedHeirloomShortensResearchTime() {
        val p = ResearchProject.entries.first { it != ResearchProject.RESEARCH_SPEED && !it.isRetired }
        val plain = ResearchBay(SaveData()).duration(p, 0)
        val s = unlock(SaveData(), "gilded_kiln_hourglass", "mythic_deepforge_pendulum")
        val faster = ResearchBay(s).duration(p, 0)
        assertEquals(plain / (1.02 * 1.05), faster.toDouble(), 2.0)
        assertTrue(faster < plain)
    }

    @Test fun galleryProgressAndSummaryText() {
        val s = SaveData().apply { stageBestWave[1] = 250 }
        val rivet = ForgeHeirlooms.byId("iron_ashen_rivet")!!
        assertEquals("250 / 500", ForgeHeirlooms.progressText(s, rivet))
        assertEquals(0.5, ForgeHeirlooms.progressFraction(s, rivet), 1e-12)
        ForgeHeirlooms.evaluate(s)
        assertEquals(listOf("Strike +2%", "Tribute +2%"), ForgeHeirlooms.summaryLines(s))
    }
}
