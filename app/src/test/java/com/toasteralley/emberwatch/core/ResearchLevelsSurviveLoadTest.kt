package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dec 22, 2026: Workshop levels bought past the base max through Research survive save and load. */
class ResearchLevelsSurviveLoadTest {

    private fun capped(): List<Upgrade> = Upgrade.entries.filter { !it.uncapped && !WorkshopLabs.isUncapped(it) }

    private fun researched(): List<Upgrade> = capped().filter { SaveMigrations.highestResearchMax(it) > it.maxLevel }

    private fun fullResearch(s: SaveData) {
        for (u in Upgrade.entries) if (u in WorkshopLabs.PROJECTS) {
            val p = WorkshopLabs.project(u)
            s.research[p.saveKey] = p.maxLevel
        }
    }

    @Test fun everyResearchedUpgradeKeepsItsFullResearchedMax() {
        val list = researched()
        assertTrue("some upgrades raise their cap through Research", list.size >= 20)
        assertTrue(Upgrade.CHAIN_BARRAGE in list)
        assertTrue(Upgrade.PULSE_DAMAGE in list)
        assertTrue(Upgrade.PULSE_REACH in list)
        val s = SaveData().apply { fullResearch(this) }
        for (u in list) s.workshop[u.saveKey] = SaveMigrations.highestResearchMax(u)
        val l = SaveStore.fromJson(SaveStore.toJson(s))
        for (u in list) {
            val full = SaveMigrations.highestResearchMax(u)
            assertEquals("${u.name} full researched max", full, l.workshop[u.saveKey])
            assertEquals("${u.name} matches effective max at full Research", WorkshopLabs.effectiveMax(u, l), full)
        }
        // Loading twice changes nothing.
        val again = SaveStore.fromJson(SaveStore.toJson(l))
        for (u in list) assertEquals(l.workshop[u.saveKey], again.workshop[u.saveKey])
    }

    @Test fun levelsAboveBaseMaxButWithinFullResearchSurviveWithPartialResearch() {
        // Chain Barrage 60 needs only part of its Research; keep it even if the save's Research is lower.
        for (research in listOf(0, 3, 6, 25)) {
            val s = SaveData().apply {
                workshop[Upgrade.CHAIN_BARRAGE.saveKey] = 60
                if (research > 0) research(ResearchProject.CHAIN_BARRAGE_EXT, research)
            }
            assertEquals("research $research", 60, SaveStore.fromJson(SaveStore.toJson(s)).level(Upgrade.CHAIN_BARRAGE))
        }
    }

    private fun SaveData.research(p: ResearchProject, l: Int) { research[p.saveKey] = l }

    @Test fun brokenValuesAreStillRejected() {
        val s = SaveData()
        for (u in capped()) s.workshop[u.saveKey] = Int.MAX_VALUE
        s.workshop[Upgrade.REPULSE.saveKey] = 1_000_000
        val l = SaveStore.fromJson(SaveStore.toJson(s))
        for (u in capped()) assertEquals("${u.name} absurd", SaveMigrations.highestResearchMax(u), l.workshop[u.saveKey])
        val n = SaveData()
        for (u in capped()) n.workshop[u.saveKey] = -7
        val ln = SaveStore.fromJson(SaveStore.toJson(n))
        for (u in capped()) assertEquals("${u.name} negative", 0, ln.workshop[u.saveKey] ?: 0)
        // Research that does not raise the Workshop cap keeps the base max.
        for (u in listOf(Upgrade.REPULSE, Upgrade.DRAIN, Upgrade.RAPID_FIRE, Upgrade.FREE_ASSAULT, Upgrade.PULSE)) {
            assertEquals(u.name, u.maxLevel, SaveMigrations.highestResearchMax(u))
        }
        // Pulse split behaviour kept.
        assertEquals(160, SaveMigrations.highestResearchMax(Upgrade.PULSE_DAMAGE))
        assertEquals(75, SaveMigrations.highestResearchMax(Upgrade.PULSE_REACH))
        assertEquals(99, SaveMigrations.highestResearchMax(Upgrade.CHAIN_BARRAGE))
    }

    @Test fun oldV10AndV14SavesKeepLevelsBoughtPastTheBaseMax() {
        for (v in listOf(10, 14)) {
            val s = SaveData().apply {
                fullResearch(this)
                for (u in researched()) workshop[u.saveKey] = SaveMigrations.highestResearchMax(u)
                ember = 4_242.0
            }
            val l = SaveStore.fromJson(SaveStore.toJson(s).put("version", v))
            assertEquals(15, l.version)
            for (u in researched()) assertEquals("v$v ${u.name}", SaveMigrations.highestResearchMax(u), l.workshop[u.saveKey])
            assertEquals(4_242.0, l.ember, 0.0)
            val again = SaveStore.fromJson(SaveStore.toJson(l))
            for (u in researched()) assertEquals("v$v reload ${u.name}", SaveMigrations.highestResearchMax(u), again.workshop[u.saveKey])
        }
    }
}
