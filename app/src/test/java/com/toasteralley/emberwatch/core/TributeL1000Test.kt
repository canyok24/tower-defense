package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dec 19, 2026: Tribute follows Ember Gain's Workshop cap/curve (L1000, x100) and stage reward scaling for cash. */
class TributeL1000Test {
    private val t = Upgrade.TRIBUTE

    @Test fun tributeCapAndCurveMatchEmberGain() {
        assertEquals(1000, t.maxLevel)
        assertEquals(Upgrade.BOUNTY_GAIN.maxLevel, t.maxLevel)
        assertEquals(1.0, t.value(0), 0.0)
        assertEquals(100.0, t.value(1000), 1e-6)
        assertEquals(4.0, t.value(100), 1e-9)
        assertEquals(16.0, t.value(500), 1e-9)
        for (l in 0..1000) {
            assertEquals("L$l", Upgrade.BOUNTY_GAIN.value(l), t.value(l), 1e-12)
            assertEquals("L$l", maxOf(1.0 + 0.03 * l, Math.pow(100.0, l / 1000.0)), t.value(l), 1e-12)
        }
        assertTrue(t.description.contains("(×100 at L1000)"))
    }

    @Test fun tributeCostsFiniteToL1000() {
        var prevE = 0.0; var prevC = 0.0
        for (l in 0..1100) {
            val e = t.emberCost(l); val c = t.cashCost(l)
            assertTrue("finite at L$l", e.isFinite() && c.isFinite())
            assertTrue("rising at L$l", e > prevE && c > prevC)
            prevE = e; prevC = c
        }
    }

    @Test fun tributeResearchKeepsItsOldLineSize() {
        assertEquals(50, WorkshopLabs.lineLevels(t))
        assertEquals(2, WorkshopLabs.extrasPerLevel(t))
        assertEquals(10, WorkshopLabs.legacyExtrasPerLevel(t))
        val full = SaveData().apply { research[ResearchProject.TRIBUTE_EXT.saveKey] = 50 }
        assertEquals(1100, WorkshopLabs.effectiveMax(t, full))
    }

    /** Cash gained from killing one fresh ellipse on [stage]. */
    private fun killCash(stage: Int, tributeLevel: Int = 0): Double {
        val s = SaveData().apply { workshop[Upgrade.TRIBUTE.saveKey] = tributeLevel }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, stage = stage, seed = 7)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.5f)
        val before = e.cash
        e.hit(m, 1e30)
        return e.cash - before
    }

    @Test fun cashEarnedScalesWithStageRewardMultiplier() {
        val base = killCash(1) / StageDefinitions.get(1).bountyMult
        assertTrue(base > 0.0)
        val expected = listOf(1.6, 2.9, 4.1, 5.8, 7.9)
        for (stage in 1..5) {
            assertEquals(expected[stage - 1], StageDefinitions.get(stage).bountyMult, 1e-9)
            assertEquals("stage $stage", base * expected[stage - 1], killCash(stage), 1e-9 * base * expected[stage - 1])
        }
        assertEquals(7.9 / 1.6, killCash(5) / killCash(1), 1e-9)
        // Tribute stacks multiplicatively on top of the stage multiplier.
        assertEquals(killCash(5) * t.value(20), killCash(5, 20), 1e-9 * killCash(5))
    }
}
