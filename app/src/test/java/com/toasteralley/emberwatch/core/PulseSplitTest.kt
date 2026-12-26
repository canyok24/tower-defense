package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dec 22, 2026: Pulse split into Pulse Rate, Pulse Damage and Pulse Distance, with save migration. */
class PulseSplitTest {
    private fun stats(worldH: Float = GameEngine.DEFAULT_WORLD_H, run: IntArray? = null, f: SaveData.() -> Unit) = TowerStats.resolve(SaveData().apply(f), run, worldH)

    @Test fun tilesNamesAndPrices() {
        assertEquals("Pulse Rate", Upgrade.PULSE.label)
        assertEquals("Pulse Damage", Upgrade.PULSE_DAMAGE.label)
        assertEquals("Pulse Distance", Upgrade.PULSE_REACH.label)
        assertEquals(80, Upgrade.PULSE.maxLevel)
        val shown = Upgrade.ofTab(WorkshopTab.SHIELD)
        assertEquals(shown.indexOf(Upgrade.PULSE) + 1, shown.indexOf(Upgrade.PULSE_DAMAGE))
        for (l in 0 until 60) {
            assertEquals(Upgrade.PULSE_REACH.emberCost(l) * 2, Upgrade.PULSE.emberCost(l) * 2, 1e-6)
        }
        // Half the old Pulse price: old base 300 Ember / 120 Cash.
        // Base prices halved from the old Pulse (300 Ember / 120 Cash); the early-level discount applies on top.
        assertEquals(150.0, Upgrade.PULSE.bountyBase, 0.0)
        assertEquals(150.0, Upgrade.PULSE_DAMAGE.bountyBase, 0.0)
        assertEquals(150.0, Upgrade.PULSE_REACH.bountyBase, 0.0)
        assertEquals(60.0, Upgrade.PULSE.cashBase, 0.0)
        assertEquals(60.0, Upgrade.PULSE_DAMAGE.cashBase, 0.0)
        for (l in 0 until 80) {
            assertEquals(Upgrade.PULSE.emberCost(l), Upgrade.PULSE_DAMAGE.emberCost(l), 0.0)
            assertEquals(Upgrade.PULSE.cashCost(l), Upgrade.PULSE_DAMAGE.cashCost(l), 0.0)
        }
        assertEquals(StageUnlocks.MilestoneGate(4, 1_000), StageUnlocks.legacyMilestoneGate(Upgrade.PULSE_DAMAGE))
        assertEquals(StageUnlocks.MilestoneGate(4, 1_000), StageUnlocks.legacyMilestoneGate(Upgrade.PULSE))
        assertEquals(StageUnlocks.MilestoneGate(4, 2_000), StageUnlocks.legacyMilestoneGate(Upgrade.PULSE_REACH))
    }

    @Test fun rateDamageAndDistanceCurves() {
        assertEquals(11.9, Upgrade.PULSE.value(1), 1e-9)
        assertEquals(4.0, Upgrade.PULSE.value(80), 1e-9)
        assertEquals(0, WorkshopLabs.extraLevels(Upgrade.PULSE, 40))
        assertTrue(ResearchProject.PULSE_EXT.isRetired)
        assertFalse(ResearchProject.PULSE_DAMAGE_EXT.isRetired)
        for (l in listOf(0, 1, 80, 160)) assertEquals(1.0 + 0.2 * l, WorkshopLabs.researchValue(Upgrade.PULSE_DAMAGE, l), 1e-9)
        assertEquals(40, WorkshopLabs.lineLevels(Upgrade.PULSE_DAMAGE))
        assertEquals(160, 80 + WorkshopLabs.extraLevels(Upgrade.PULSE_DAMAGE, 40))
        assertEquals(33.0, WorkshopLabs.researchValue(Upgrade.PULSE_DAMAGE, 160), 1e-9)
        assertEquals(20, WorkshopLabs.lineLevels(Upgrade.PULSE_REACH))
        assertEquals(0.25, Upgrade.PULSE_REACH.value(0), 1e-12)
        assertEquals(0.60, Upgrade.PULSE_REACH.value(35), 1e-12)
        assertEquals(0.99, Upgrade.PULSE_REACH.value(74), 1e-12)
        assertEquals(1.0, Upgrade.PULSE_REACH.value(75), 1e-12)
        assertEquals(75, Upgrade.PULSE_REACH.maxLevel + WorkshopLabs.extraLevels(Upgrade.PULSE_REACH, 20))
        assertEquals("25%", Upgrade.PULSE_REACH.format(0))
        assertEquals("100%", Upgrade.PULSE_REACH.format(75))
    }

    @Test fun engineUsesTheThreeTilesAndRingMatchesReach() {
        for (h in listOf(GameEngine.DEFAULT_WORLD_H, 1.6f, 3.0f)) {
            val towerY = h - GameEngine.TOWER_Y_OFFSET
            // Saved Workshop levels stop at the base max L35; levels past it are in-run levels.
            for ((total, rs, frac) in listOf(Triple(0, 0, 0.25), Triple(35, 0, 0.60), Triple(74, 20, 0.99), Triple(75, 20, 1.0), Triple(75, 19, 0.98))) {
                val run = IntArray(Upgrade.entries.size)
                run[Upgrade.PULSE_REACH.ordinal] = (total - 35).coerceAtLeast(0)
                val t = stats(h, run) {
                    workshop[Upgrade.PULSE.saveKey] = 10
                    workshop[Upgrade.PULSE_REACH.saveKey] = minOf(total, 35)
                    research[ResearchProject.PULSE_REACH_EXT.saveKey] = rs
                }
                assertEquals("h $h L$total R$rs", frac * towerY, t.shockRadius.toDouble(), 1e-5)
            }
            // Clamps: levels above 75 and Research above 20 do not reach past the top edge.
            val run = IntArray(Upgrade.entries.size); run[Upgrade.PULSE_REACH.ordinal] = 60
            val over = stats(h, run) { workshop[Upgrade.PULSE_REACH.saveKey] = 35; research[ResearchProject.PULSE_REACH_EXT.saveKey] = 25 }
            assertEquals(towerY.toDouble(), over.shockRadius.toDouble(), 1e-5)
        }
        val d = stats { workshop[Upgrade.PULSE_DAMAGE.saveKey] = 20; workshop[Upgrade.PULSE.saveKey] = 80 }
        assertEquals(5.0 * d.damage, d.shockDamage, 1e-9)
        assertEquals(4.0, d.shockPeriod, 1e-9)
        assertTrue(stats { workshop[Upgrade.PULSE_DAMAGE.saveKey] = 1 }.shockPeriod > 0)
    }

    private fun oldSave(pulse: Int, pulseResearch: Int, reach: Int, reachResearch: Int): JSONObject {
        val base = SaveData().apply {
            ember = 5_000.0
            workshop[Upgrade.REPULSE.saveKey] = 30
            workshop[Upgrade.DAMAGE.saveKey] = 200
            workshop[Upgrade.IMPACT.saveKey] = 12
            if (pulse > 0) workshop[Upgrade.PULSE.saveKey] = pulse
            if (pulseResearch > 0) research[ResearchProject.PULSE_EXT.saveKey] = pulseResearch
            if (reach > 0) workshop[Upgrade.PULSE_REACH.saveKey] = reach
            if (reachResearch > 0) research[ResearchProject.PULSE_REACH_EXT.saveKey] = reachResearch
            stageBestWave[4] = 3_000
        }
        return SaveStore.toJson(base).put("version", 14)
    }

    @Test fun oldPulseLevelsCarryToRateAndDamage() {
        for (l in listOf(1, 40, 80)) {
            val s = SaveStore.fromJson(oldSave(l, 0, 0, 0))
            assertEquals(15, s.version)
            assertEquals("rate L$l", minOf(l, 80), s.level(Upgrade.PULSE))
            assertEquals("damage L$l", l, s.level(Upgrade.PULSE_DAMAGE))
            assertEquals("rate L$l", l, s.level(Upgrade.PULSE))
            assertEquals(30, s.level(Upgrade.REPULSE))
            assertEquals(200, s.level(Upgrade.DAMAGE))
            assertEquals(5_000.0, s.ember, 0.0)
            assertEquals(3_000, s.stageBestWave[4])
            val t = TowerStats.resolve(s)
            // No loss of power: period as before, damage as before.
            assertEquals((12.0 - 0.1 * l).coerceAtLeast(4.0), t.shockPeriod, 1e-9)
            assertEquals((1.0 + 0.2 * l) * t.damage, t.shockDamage, 1e-6)
        }
    }

    @Test fun oldPulseResearchMovesToPulseDamageResearchAndTimersFollow() {
        val j = oldSave(80, 35, 85, 25).also { it.getJSONObject("workshop").put("PULSE", 150) }
        j.put("activeResearch", JSONArray().put(JSONObject().put("p", "PULSE_EXT").put("lvl", 36).put("start", 1_000L).put("end", 9_000_000_000_000L).put("slot", 0)))
        val s = SaveStore.fromJson(j)
        assertEquals(35, s.level(ResearchProject.PULSE_DAMAGE_EXT))
        assertEquals(0, s.level(ResearchProject.PULSE_EXT))
        assertTrue(s.activeResearch.any { it.project == ResearchProject.PULSE_DAMAGE_EXT })
        assertTrue(s.activeResearch.none { it.project == ResearchProject.PULSE_EXT })
        assertEquals(80, s.level(Upgrade.PULSE))
        assertEquals(150, s.level(Upgrade.PULSE_DAMAGE))
        assertEquals(75, s.level(Upgrade.PULSE_REACH))
        assertEquals(20, s.level(ResearchProject.PULSE_REACH_EXT))
        // Loading the migrated save again changes nothing.
        val again = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(150, again.level(Upgrade.PULSE_DAMAGE))
        assertEquals(80, again.level(Upgrade.PULSE))
        assertEquals(35, again.level(ResearchProject.PULSE_DAMAGE_EXT))
        assertEquals(75, again.level(Upgrade.PULSE_REACH))
    }

    @Test fun v10SaveConvertsLegacyPulseResearchBeforeMovingItToPulseDamage() {
        for (old in 0..10) {
            val base = SaveData().apply {
                workshop[Upgrade.PULSE.saveKey] = 60
                if (old > 0) research[ResearchProject.PULSE_EXT.saveKey] = old
                workshop[Upgrade.REPULSE.saveKey] = 12
            }
            val s = SaveStore.fromJson(SaveStore.toJson(base).put("version", 10))
            val deep = WorkshopLabs.migrateLegacyLevel(Upgrade.PULSE_DAMAGE, old)
            assertEquals("v10 Pulse Research " + old, deep, s.level(ResearchProject.PULSE_DAMAGE_EXT))
            assertEquals(0, s.level(ResearchProject.PULSE_EXT))
            assertEquals(60, s.level(Upgrade.PULSE))
            assertEquals(60, s.level(Upgrade.PULSE_DAMAGE))
            assertEquals(12, s.level(Upgrade.REPULSE))
            assertEquals(80 + old * 8, WorkshopLabs.effectiveMax(Upgrade.PULSE_DAMAGE, s))
        }
    }
}
