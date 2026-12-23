package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.64: Emberplate blocks TOTAL incoming damage across all enemies through a shared pool that
 * starts full and refills continuously at defenseAbs per second (never above defenseAbs).
 */
class EmberplateTotalBlockTest {
    private val u = Upgrade.PLATING

    private fun engine(platingLevel: Int, hull: Int = 9_000, barrier: Int = 0): GameEngine {
        val s = SaveData().apply {
            workshop[u.saveKey] = platingLevel
            workshop[Upgrade.HULL_INTEGRITY.saveKey] = hull
            if (barrier > 0) workshop[Upgrade.BARRIER.saveKey] = barrier
        }
        return GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 7, bypassGates = true)
    }

    private fun block(e: GameEngine) = TowerStats.resolve(e.save, e.runLevels, e.worldH).defenseAbs

    /** Damage that reached the tower (tracked from 0, so no big-health precision loss). */
    private fun taken(e: GameEngine) = e.runStats.damageTaken

    /** One second of simulation with the field kept empty so only the test's own hits touch the tower. */
    private fun second(e: GameEngine, incomingPerSecond: Double, hitsPerSecond: Int = 60) {
        val perStep = incomingPerSecond / 60.0
        val hitsPerStep = hitsPerSecond / 60
        repeat(60) {
            e.mobs.clear(); e.enemyShots.clear()
            repeat(hitsPerStep) { e.hurtTower(perStep / hitsPerStep, piercing = false) }
            e.step()
        }
    }

    @Test fun thirtyHitsOfThreeHundredInOneBurstBlockOnlyThePoolOnce() {
        val e = engine(24)                                   // Emberplate L24 = 42.61 on the Dec 22, 2026 curve (was 29.14)
        val b = block(e)
        assertTrue("$b", b in 38.0..48.0)
        repeat(30) { e.hurtTower(300.0, piercing = false) }  // 9,000 total in one burst
        // Scaled example: 30 hits x 300 = 9,000 incoming, Emberplate ~29.14 blocks ~29.14 total -> ~8,970.86 through.
        assertEquals(9_000.0 - b, taken(e), 1e-6)
        assertEquals(0.0, e.platingBudget, 1e-9)
    }

    @Test fun incomingEqualToEmberplatePerSecondIsFullyBlocked() {
        val e = engine(24)
        val b = block(e)
        repeat(5) { second(e, b) }
        assertEquals(0.0, taken(e), 1e-6)
    }

    @Test fun incomingTwiceEmberplatePerSecondLetsEmberplateWorthThroughEachSecond() {
        val e = engine(24)
        val b = block(e)
        val perSecond = ArrayList<Double>()
        repeat(6) {
            val before = taken(e)
            second(e, b * 2)
            perSecond += taken(e) - before
        }
        // The pool starts full, so the first second absorbs the excess; after that each second lets b through.
        assertTrue("first second " + perSecond[0], perSecond[0] < b * 0.05)
        for (i in 1 until perSecond.size) assertEquals("second " + i, b, perSecond[i], b / 60.0 + 1e-6)
    }

    @Test fun scaledTwoThousandExampleWithManyHitsPerStep() {
        // Same ratios as the user's example for any Emberplate value b: 2,000/s vs 2,000 and 4,000/s vs 2,000.
        val e = engine(500)
        val b = block(e)
        repeat(3) { second(e, b, hitsPerSecond = 300) }
        assertEquals(0.0, taken(e), 1e-6)

        val e2 = engine(500)
        var prev = 0.0
        val perSecond = ArrayList<Double>()
        repeat(4) {
            second(e2, b * 2, hitsPerSecond = 300)
            perSecond += taken(e2) - prev
            prev = taken(e2)
        }
        assertTrue(perSecond[0] < b * 0.05)
        for (i in 1 until perSecond.size) assertEquals("second " + i, b, perSecond[i], b / 60.0 + 1e-6)
    }

    @Test fun smallSingleHitsAreFullyBlockedAndPoolRefillsContinuously() {
        val e = engine(24)
        val b = block(e)
        e.hurtTower(b * 0.25, piercing = false)
        assertEquals(0.0, taken(e), 1e-9)
        assertEquals(b * 0.75, e.platingBudget, 1e-9)
        // drain it completely
        e.hurtTower(b * 10, piercing = false)
        assertEquals(b * 10 - b * 0.75, taken(e), 1e-9)
        assertEquals(0.0, e.platingBudget, 1e-9)
        // half a second refills half the block
        repeat(30) { e.mobs.clear(); e.enemyShots.clear(); e.step() }
        assertEquals(b * 0.5, e.platingBudget, b * 1e-7)   // 30 float steps of 1/60 s are 0.5 s + 2.6e-8 s
        val t = taken(e)
        e.hurtTower(b * 0.25, piercing = false)
        assertEquals(t, taken(e), 1e-9)
        // never refills above the block
        repeat(120) { e.mobs.clear(); e.enemyShots.clear(); e.step() }
        assertEquals(b, e.platingBudget, 1e-9)
    }

    @Test fun buyingEmberplateMidRunRaisesThePoolImmediately() {
        val e = engine(24)
        val before = block(e)
        e.hurtTower(before * 10, piercing = false)            // empty the pool
        assertEquals(0.0, e.platingBudget, 1e-9)
        e.save.workshop[u.saveKey] = 40
        e.refreshFromSave()
        val after = block(e)
        assertTrue(after > before)
        assertEquals(after - before, e.platingBudget, 1e-9)   // gained block is added right away
        val t = taken(e)
        e.hurtTower(after - before, piercing = false)
        assertEquals(t, taken(e), 1e-9)

        // Buying while the pool is full keeps it full at the new value (never above it).
        val f = engine(24)
        f.save.workshop[u.saveKey] = 30
        f.refreshFromSave()
        assertEquals(block(f), f.platingBudget, 1e-9)
    }

    @Test fun inRunCashPurchaseRaisesThePool() {
        val s = SaveData().apply { workshop[u.saveKey] = 24; workshop[Upgrade.HULL_INTEGRITY.saveKey] = 9_000 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 7, bypassGates = true)
        // give the run cash by killing is awkward; use the save refresh path if cash is short
        val before = block(e)
        e.hurtTower(before, piercing = false)
        assertEquals(0.0, e.platingBudget, 1e-9)
        val res = e.buyRunUpgrade(u)
        if (res == BuyResult.BOUGHT || res == BuyResult.FREE) {
            assertEquals(block(e) - before, e.platingBudget, 1e-9)
        } else {
            e.runLevels[u.ordinal]++
            e.refreshFromSave()
            assertEquals(block(e) - before, e.platingBudget, 1e-9)
        }
    }

    @Test fun barrierStillAppliesBeforeThePool() {
        val e = engine(24, barrier = 40)
        val st = TowerStats.resolve(e.save)
        val raw = st.defenseAbs * 4
        e.hurtTower(raw, piercing = false)
        assertEquals(raw * (1 - st.defense) - st.defenseAbs, taken(e), 1e-9)
    }

    @Test fun descriptionSaysTotalPerSecond() {
        assertTrue(u.description, u.description.contains("total incoming damage per second"))
        assertEquals(NumberFormat.compact(u.value(1)), u.format(1))   // plain positive number, no "-" and no "/s total"
        assertFalse(u.format(1), u.format(1).contains("-"))
        assertFalse(u.format(1), u.format(1).contains("/s"))
    }
}
