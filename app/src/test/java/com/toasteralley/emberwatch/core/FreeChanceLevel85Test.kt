package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/**
 * Dec 20, 2026: Free Assault / Free Shield / Free Vault base max L85, 1% per level (85% at L85), hard cap 85%.
 * Cost: buying L1..L50 keeps the original gentle curve; L51..L85 climb about x1.9 per level (Ember and Cash).
 */
class FreeChanceLevel85Test {
    private val free = listOf(Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER)

    @Test fun onePercentPerLevelUpTo85PercentAtLevel85() {
        for (u in free) {
            assertEquals(u.name, 85, u.maxLevel)
            assertEquals(u.name, 0.0, u.value(0), 0.0)
            for (l in 1..85) {
                assertEquals(u.name + " L" + l, 0.01 * l, u.value(l), 1e-12)
                assertTrue(u.name, u.value(l) > u.value(l - 1))
            }
            assertEquals(u.name, 0.85, u.value(85), 1e-12)
        }
        assertEquals(0.85, WorkshopLabs.FREE_CHANCE_WORKSHOP_CAP, 0.0)
        assertEquals(0.85, WorkshopLabs.FREE_CHANCE_TOTAL_CAP, 0.0)
        assertEquals(0.85, EnhancementCaps.FREE_CHANCE, 0.0)
    }

    @Test fun levelsOneToFiftyKeepTheGentleOriginalCurve() {
        for (u in free) {
            // Price of buying level k is cost(k - 1).
            for (k in 1..50) {
                val l = k - 1
                // Dec 26, 2026: Free Assault / Free Shield / Free Vault are on the Vault tab, which no longer gets the
                // early-game Ember discount, so the Ember price is the original gentle curve.
                assertEquals(u.name + " Ember L" + k, Math.floor(u.bountyBase * Math.pow(u.bountyGrowth, l.toDouble())),
                    u.emberCost(l), 0.0)
                assertEquals(u.name + " Cash L" + k, Math.floor(u.cashBase * Math.pow(u.cashGrowth, l.toDouble())), u.cashCost(l), 0.0)
            }
            // Gentle: each level up to L50 costs less than x1.25 the previous one.
            for (k in 2..50) {
                assertTrue(u.name + " Ember L" + k, u.emberCost(k - 1) < u.emberCost(k - 2) * 1.25)
                assertTrue(u.name + " Cash L" + k, u.cashCost(k - 1) < u.cashCost(k - 2) * 1.25)
            }
        }
    }

    @Test fun levelsFiftyOneToEightyFiveAreASteepExponentialRamp() {
        for (u in free) {
            for (k in 51..85) {
                val emberPrev = u.emberCost(k - 2); val ember = u.emberCost(k - 1)
                val cashPrev = u.cashCost(k - 2); val cash = u.cashCost(k - 1)
                assertTrue(u.name + " Ember strictly rising at L" + k, ember > emberPrev)
                assertTrue(u.name + " Cash strictly rising at L" + k, cash > cashPrev)
                assertTrue(u.name + " Ember x" + (ember / emberPrev) + " at L" + k, ember / emberPrev in 1.85..1.95)
                assertTrue(u.name + " Cash x" + (cash / cashPrev) + " at L" + k, cash / cashPrev in 1.85..1.95)
            }
            val emberOrders = log10(u.emberCost(84) / u.emberCost(49))
            val cashOrders = log10(u.cashCost(84) / u.cashCost(49))
            assertTrue(u.name + " Ember orders " + emberOrders, emberOrders in 9.0..10.5)
            assertTrue(u.name + " Cash orders " + cashOrders, cashOrders in 9.0..10.5)
            assertTrue(u.name, u.emberCost(84) > u.emberCost(49) * 1e9)
            // The early Ember discount (one tenth through L150) does not flatten the ramp: discounted ratio equals the curve ratio.
            assertEquals(u.name, 1.9, Upgrade.FREE_CHANCE_LATE_GROWTH, 0.0)
        }
    }

    @Test fun costsStayFiniteAndMonotonicFarPastLevel85() {
        for (u in free) {
            var prevE = 0.0; var prevC = 0.0
            for (l in 0..1100) {
                val e = u.emberCost(l); val c = u.cashCost(l)
                assertTrue(u.name + " finite at " + l, e.isFinite() && c.isFinite() && !e.isNaN() && !c.isNaN())
                assertTrue(u.name + " rising at " + l, e > prevE && c > prevC)
                prevE = e; prevC = c
            }
            for (l in listOf(5_000, 100_000, Int.MAX_VALUE)) {
                assertTrue(u.name + " finite at " + l, u.emberCost(l).isFinite() && u.cashCost(l).isFinite())
            }
        }
    }
}
