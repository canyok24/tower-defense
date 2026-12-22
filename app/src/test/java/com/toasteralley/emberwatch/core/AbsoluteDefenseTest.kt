package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Absolute Defense (the old Plating row), now Emberplate: total incoming damage blocked per second, no level cap. */
class AbsoluteDefenseTest {
    private val u = Upgrade.PLATING

    @Test fun rowIsAbsoluteDefenseAndUncappedNextToBarrier() {
        assertEquals("Emberplate", u.label)
        assertTrue(u.uncapped)
        assertFalse(Upgrade.BARRIER.uncapped)
        val shield = Upgrade.ofTab(WorkshopTab.SHIELD)
        assertEquals(shield.indexOf(Upgrade.BARRIER) + 1, shield.indexOf(u))
        assertEquals(NumberFormat.compact(u.value(1)), u.format(1))   // plain positive number, no "-" and no "/s total"
        assertFalse(u.format(1), u.format(1).contains("-"))
        assertFalse(u.format(1), u.format(1).contains("/s"))
    }

    @Test fun blockValuesAndNoCap() {
        val levels = listOf(1, 100, 10_000, 11_000, 20_000)
        for (l in levels) {
            val v = u.value(l)
            println("Emberplate block L$l = $v (${NumberFormat.compact(v)})")
            assertTrue("L$l $v", v.isFinite() && v > 0.0)
        }
        assertTrue("L1 small", u.value(1) > 0.0 && u.value(1) < 5.0)
        assertEquals(1e10, u.value(10_000), 1.0)
        assertEquals(2e10, u.value(11_000), 2.0)
        // Cubic tail: 2e10 x (20000/11000)^3
        assertEquals(2e10 * Math.pow(20_000.0 / 11_000.0, 3.0), u.value(20_000), u.value(20_000) * 1e-12)
        var prev = -1.0
        for (l in 0..25_000) {
            val v = WorkshopLabs.researchValue(u, l)
            assertTrue("L$l $v", v > prev && v.isFinite()); prev = v
        }
        for (l in listOf(50_000, 1_000_000, 100_000_000, Upgrade.UNCAPPED_LEVEL_CEILING)) {
            val v = u.value(l)
            assertTrue("L$l $v", v > prev && v.isFinite()); prev = v
        }
        val s = SaveData().apply { workshop[u.saveKey] = 20_000; ember = Double.MAX_VALUE / 2 }
        assertTrue(WorkshopLabs.effectiveMax(u, s) > 20_000)
        assertTrue(Workshop.buy(u, s, true))
        assertEquals(20_001, s.level(u))
    }

    @Test fun hitsNeverGoBelowZero() {
        val save = SaveData().apply { workshop[u.saveKey] = 100 }
        val block = TowerStats.resolve(save).defenseAbs
        val e = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 1)
        val hp0 = e.health
        e.hurtTower(block * 0.01, piercing = false)
        e.hurtTower(block * 0.5, piercing = false)
        assertEquals(hp0, e.health, 0.0)
        // 1.3.64: shared pool. 0.51 x block was already spent, so a hit of block lets 0.51 x block through.
        e.hurtTower(block, piercing = false)
        assertEquals(hp0 - block * 0.51, e.health, 1e-9)
        val solo = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 3)
        val s0 = solo.health
        solo.hurtTower(block, piercing = false)
        assertEquals(s0, solo.health, 0.0)
        val hpA = e.health
        e.hurtTower(block + 3.0, piercing = false)
        assertEquals(hpA - (block + 3.0), e.health, 1e-9)       // pool empty
        // 1.3.64: the shared pool is empty now, so the next hit is not blocked (refill is tested in EmberplateTotalBlockTest).
        val hp1 = e.health
        e.hurtTower(block + 3.0, piercing = true)
        assertEquals(hp1 - (block + 3.0), e.health, 1e-9)
        val fresh = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 2)
        val f0 = fresh.health
        fresh.hurtTower(block + 3.0, piercing = true)
        assertEquals(f0 - 3.0, fresh.health, 1e-9)
        assertTrue(e.health <= hp0)
    }

    @Test fun barrierStacksBeforeTheFlatBlock() {
        val save = SaveData().apply { workshop[Upgrade.BARRIER.saveKey] = 40; workshop[u.saveKey] = 100 }
        val st = TowerStats.resolve(save)
        assertEquals(Upgrade.BARRIER.value(40), st.defense, 1e-12)
        val e = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 1)
        val raw = st.defenseAbs * 10
        val hp0 = e.health
        e.hurtTower(raw, piercing = false)
        assertEquals(hp0 - (raw * (1 - st.defense) - st.defenseAbs), e.health, 1e-9)
    }

    @Test fun costsAreFiniteAndIncreasing() {
        for ((name, cost) in listOf<Pair<String, (Int) -> Double>>("Ember" to { u.emberCost(it) }, "Cash" to { u.cashCost(it) })) {
            var prev = 0.0
            for (l in 0..40_000) {
                val c = cost(l)
                assertTrue("$name L$l $c", c > prev && c.isFinite()); prev = c
            }
            for (l in listOf(100_000, 10_000_000, Upgrade.UNCAPPED_LEVEL_CEILING)) {
                val c = cost(l)
                println("Emberplate $name cost at L$l = $c")
                assertTrue("$name L$l $c", c > prev && c.isFinite()); prev = c
            }
            // Dec 21, 2026: the in-run Cash curve is stretched 2.9x (growth 1.18 -> 1.18^(1/2.9)), so L100 -> L200
            // rises about x301 instead of the old x15 million. The Ember curve is unchanged.
            if (name == "Ember") assertTrue("$name steep", cost(200) / cost(100) > 1_000.0)
            else assertTrue("$name steep", cost(200) / cost(100) > 250.0)
        }
    }

    @Test fun savesPastTenThousandAreNotClamped() {
        for (lvl in listOf(10_001, 11_000, 12_345, 20_000, 1_000_000)) {
            val s = SaveData().apply { workshop["PLATING"] = lvl }
            SaveMigrations.clampWorkshop(s)
            assertEquals(lvl, s.level(u))
            SaveMigrations.normalize(s)
            assertEquals(lvl, s.level(u))
        }
        // Other upgrades are still clamped to their max.
        val other = SaveData().apply { workshop[Upgrade.BARRIER.saveKey] = 99_999 }
        SaveMigrations.clampWorkshop(other)
        assertEquals(SaveMigrations.highestResearchMax(Upgrade.BARRIER), other.level(Upgrade.BARRIER))  // absurd value -> full Research max 450
        // A save without the key defaults to 0.
        assertEquals(0, SaveData().level(u))
    }
}
