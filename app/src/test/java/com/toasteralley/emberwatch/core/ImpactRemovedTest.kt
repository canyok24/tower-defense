package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dec 22, 2026: Impact and Impact Research removed completely, no refund; old saves load safely. */
class ImpactRemovedTest {
    @Test fun impactIsRetiredAndHasNoEffect() {
        assertTrue(Upgrade.IMPACT.retired)
        assertTrue(ResearchProject.IMPACT_EXT.isRetired)
        assertFalse(Upgrade.IMPACT in Upgrade.entries.filter { it.tab == WorkshopTab.SHIELD && !it.retired })
        val plain = TowerStats.resolve(SaveData().apply { workshop[Upgrade.REPULSE.saveKey] = 20 })
        val withImpact = TowerStats.resolve(SaveData().apply {
            workshop[Upgrade.REPULSE.saveKey] = 20
            workshop[Upgrade.IMPACT.saveKey] = 50
            research[ResearchProject.IMPACT_EXT.saveKey] = 10
        })
        assertEquals(plain.knockbackChance, withImpact.knockbackChance, 0.0)
        assertEquals(plain.knockbackForce, withImpact.knockbackForce, 0.0)
        assertEquals(Upgrade.REPULSE.secondary(20), withImpact.knockbackForce, 1e-12)
        // Impact alone no longer gives a Repulse chance.
        assertEquals(0.0, TowerStats.resolve(SaveData().apply { workshop[Upgrade.IMPACT.saveKey] = 50 }).knockbackChance, 0.0)
    }

    @Test fun oldSaveWithImpactAndImpactResearchInProgressLoadsWithoutRefund() {
        val base = SaveData().apply {
            version = SaveData.CURRENT_VERSION
            ember = 12_345.0
            diamonds = 77
            workshop[Upgrade.REPULSE.saveKey] = 33
            workshop[Upgrade.DAMAGE.saveKey] = 120
            workshop[Upgrade.IMPACT.saveKey] = 45
            research[ResearchProject.IMPACT_EXT.saveKey] = 6
            research[ResearchProject.REPULSE_EXT.saveKey] = 4
            stageBestWave[1] = 4_321
        }
        val j = SaveStore.toJson(base)
        // An Impact Research timer running in slot 0, plus another line in slot 1.
        val active = org.json.JSONArray()
        active.put(JSONObject().put("p", "IMPACT_EXT").put("lvl", 7).put("start", 1_000L).put("end", 9_000_000_000_000L).put("slot", 0))
        active.put(JSONObject().put("p", "REPULSE_EXT").put("lvl", 5).put("start", 1_000L).put("end", 9_000_000_000_000L).put("slot", 1))
        j.put("activeResearch", active)
        val s = SaveStore.fromJson(j)
        assertEquals(12_345.0, s.ember, 0.0)
        assertEquals(77L, s.diamonds)
        assertEquals(33, s.level(Upgrade.REPULSE))
        assertEquals(120, s.level(Upgrade.DAMAGE))
        assertEquals(4_321, s.stageBestWave[1])
        assertEquals(4, s.level(ResearchProject.REPULSE_EXT))
        assertTrue("Impact Research timer dropped", s.activeResearch.none { it.project == ResearchProject.IMPACT_EXT })
        assertTrue("other timer kept", s.activeResearch.any { it.project == ResearchProject.REPULSE_EXT })
        val t = TowerStats.resolve(s)
        assertEquals(0.33, t.knockbackWorkshopChance, 1e-9)
        assertEquals(Upgrade.REPULSE.secondary(33), t.knockbackForce, 1e-12)
        // Loading again is stable.
        val again = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(12_345.0, again.ember, 0.0)
        assertEquals(33, again.level(Upgrade.REPULSE))
    }
}
