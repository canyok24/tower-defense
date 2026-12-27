package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 19, 2026: every Workshop upgrade's Ember price was one tenth of its original curve through L150,
 * blended back over L151-299, and exactly the original curve from L300 on.
 * Dec 26, 2026: that early-game discount now applies only to Shield tab upgrades (health and defense).
 * Assault and Vault upgrades pay their original Ember price at every level. In-run Cash prices are unchanged.
 * Index l is the current permanent level (the price of level l + 1).
 */
class EarlyWorkshopEmberDiscountTest {
    /** Original Strike Ember curve: 25 x 1.14^L to L5000, x1.008 per level to L10,000, power-law tail after. */
    private fun strikeOriginal(l: Int): Double = when {
        l <= 5000 -> floor(25.0 * 1.14.pow(l))
        l <= 10_000 -> floor(25.0 * 1.14.pow(5000) * 1.008.pow(l - 5000))
        else -> floor(strikeOriginal(10_000) * (l.toDouble() / 10_000).pow(0.5))
    }

    /** The Dec 19 early-game discount applied to [orig], as Shield upgrades still pay it. */
    private fun discounted(orig: (Int) -> Double, l: Int): Double {
        if (l <= 150) {
            var price = maxOf(floor(orig(0) / 10.0), 1.0)
            for (k in 1..l) {
                val tenth = maxOf(floor(orig(k) / 10.0), 1.0)
                price = if (orig(k) > orig(k - 1)) maxOf(tenth, price + 1.0) else tenth
            }
            return price
        }
        if (l < 300) return floor(orig(l) * 0.10.pow(1.0 - (l - 150) / 150.0))
        return orig(l)
    }

    private fun hullOriginal(k: Int): Double =
        if (k <= 5000) floor(20.0 * 1.13.pow(k)) else floor(20.0 * 1.13.pow(5000) * 1.008.pow(k - 5000))

    private fun healOriginal(k: Int): Double =
        if (k <= 4500) floor(30.0 * 1.15.pow(k)) else floor(30.0 * 1.15.pow(4500) * 1.008.pow(k - 4500))

    @Test fun strikeIsBackOnItsOriginalPriceThroughL56() {
        val d = Upgrade.DAMAGE
        assertEquals(25.0, strikeOriginal(0), 0.0)
        assertEquals(312_672.0, strikeOriginal(72), 0.0)
        assertEquals(25.0, d.emberCost(0), 0.0)               // 2 while the early-game discount applied
        assertEquals(28.0, d.emberCost(1), 0.0)
        assertEquals(17_505.0, d.emberCost(50), 0.0)          // 1,750 while the early-game discount applied
        for (l in 0..56) assertEquals("L$l", strikeOriginal(l), d.emberCost(l), 0.0)
        // L57-L73 ease up to the Dec 21 curve, which prices Strike from L74 (StrikeEmberPriceTest).
        for (l in 57..73) assertTrue("L$l", d.emberCost(l) < strikeOriginal(l) && d.emberCost(l) > d.emberCost(l - 1))
        for (l in 74..299) assertTrue("L$l", d.emberCost(l) < strikeOriginal(l))
        for (l in 1..300) assertTrue("Strike rising L$l", d.emberCost(l) > d.emberCost(l - 1))
    }

    @Test fun shieldUpgradesKeepTheDiscountThroughL150BlendToL299AndAreOriginalFromL300() {
        // Every Shield upgrade that follows a plain exponential Ember curve is one tenth of it through L150.
        for (u in Upgrade.entries.filter { it.tab == WorkshopTab.SHIELD && !it.uncapped && it.bountySoftFrom == Int.MAX_VALUE }) {
            for (l in 20..150) {
                val orig = floor(u.bountyBase * u.bountyGrowth.pow(l))
                assertTrue(u.name + " L$l = " + u.emberCost(l) + " vs tenth of " + orig, u.emberCost(l) <= orig / 10.0 + 1.0 && u.emberCost(l) >= floor(orig / 10.0))
            }
            assertEquals(u.name + " L300", floor(u.bountyBase * u.bountyGrowth.pow(300)), u.emberCost(300), 0.0)
        }
        val h = Upgrade.HEALTH
        assertEquals(2.0, h.emberCost(0), 0.0)    // original 20
        assertEquals(3.0, h.emberCost(1), 0.0)
        assertEquals(901.0, h.emberCost(50), 0.0)
        for (l in 0..150) assertEquals("Hull L$l", discounted(::hullOriginal, l), h.emberCost(l), 0.0)
        for (l in 151..299) assertEquals("Hull L$l", discounted(::hullOriginal, l), h.emberCost(l), 0.0)
        for (l in listOf(300, 301, 500, 1000, 2500)) assertEquals("Hull L$l", hullOriginal(l), h.emberCost(l), 0.0)

        val c = Upgrade.HEAL
        assertEquals(3.0, c.emberCost(0), 0.0)    // original 30
        for (l in 0..299) assertEquals("Heal L$l", discounted(::healOriginal, l), c.emberCost(l), 0.0)
        for (l in listOf(300, 301, 500, 1000)) assertEquals("Heal L$l", healOriginal(l), c.emberCost(l), 0.0)

        // Dec 26, 2026: Emberplate is off the early Shield discount: full original price from level 1
        // (the earlier Emberplate price, or its Dec 22 curve wherever that is cheaper).
        val p = Upgrade.PLATING
        for (l in 0..299) {
            val orig = emberplateOriginal(l)
            assertTrue("Emberplate L$l = ${p.emberCost(l)} above original $orig", p.emberCost(l) <= orig)
        }
        assertTrue("Emberplate L0 full price", p.emberCost(0) > 3.0)
    }

    private fun emberplateOriginal(k: Int): Double =
        if (k <= 4500) floor(35.0 * 1.15.pow(k)) else floor(35.0 * 1.15.pow(4500) * 1.008.pow(k - 4500))

    @Test fun assaultAndVaultUpgradesPayTheirOriginalEmberPriceFromL0() {
        for (u in Upgrade.entries.filter { it.tab != WorkshopTab.SHIELD && it != Upgrade.CHAIN_BARRAGE }) {
            assertEquals(u.name + " L0 original", floor(u.bountyBase), u.emberCost(0), 0.0)
        }
        assertEquals(30.0, Upgrade.ATTACK_SPEED.emberCost(0), 0.0)     // 3 with the discount
        assertEquals(34.0, Upgrade.ATTACK_SPEED.emberCost(1), 0.0)
        assertEquals(32_509.0, Upgrade.ATTACK_SPEED.emberCost(50), 0.0)
        assertEquals(40.0, Upgrade.RANGE.emberCost(0), 0.0)
        assertEquals(2_000.0, Upgrade.CHAIN_BARRAGE.emberCost(0), 0.0)  // 200 with the discount
        assertEquals(2_700.0, Upgrade.CHAIN_BARRAGE.emberCost(1), 0.0)
        assertEquals(100.0, Upgrade.BOUNTY_GAIN.emberCost(0), 0.0)     // 10 with the discount
        assertEquals(105.0, Upgrade.BOUNTY_GAIN.emberCost(1), 0.0)
        assertEquals(60.0, Upgrade.TRIBUTE.emberCost(0), 0.0)          // 6 with the discount
        assertEquals(63.0, Upgrade.TRIBUTE.emberCost(1), 0.0)
        assertEquals(688.0, Upgrade.TRIBUTE.emberCost(50), 0.0)
        assertEquals(200.0, Upgrade.INTEREST.emberCost(0), 0.0)
        // Plain exponential Assault / Vault curves are exactly the original at every level.
        for (u in listOf(Upgrade.RANGE, Upgrade.FIRESTRIKE, Upgrade.RAPID_FIRE, Upgrade.FIRESTORM)) {
            for (l in 0..400) assertEquals(u.name + " L$l", floor(u.bountyBase * u.bountyGrowth.pow(l)), u.emberCost(l), 0.0)
        }
        for (u in listOf(Upgrade.INTEREST, Upgrade.WAVE_STIPEND, Upgrade.WAVE_BOUNTY, Upgrade.D_WAVE)) {
            for (l in 0..minOf(400, u.maxLevel)) assertEquals(u.name + " L$l", floor(u.bountyBase * u.bountyGrowth.pow(l)), u.emberCost(l), 0.0)
        }
    }

    @Test fun firstPricesAreOneTenthOnlyOnTheShieldTab() {
        for (u in Upgrade.entries) assertTrue(u.name + " L0 at least 1 Ember", u.emberCost(0) >= 1.0)
        assertEquals(2.0, Upgrade.HEALTH.emberCost(0), 0.0)   // 20 original
        assertEquals(3.0, Upgrade.HEAL.emberCost(0), 0.0)      // 30 original
        assertEquals(4.0, Upgrade.BARRIER.emberCost(0), 0.0)          // 40 original
        // Dec 22, 2026: Chain Barrage has its own curve; every level rises.
        assertEquals(6_650.0, Upgrade.CHAIN_BARRAGE.emberCost(4), 0.0)
        assertTrue(Upgrade.CHAIN_BARRAGE.emberCost(5) > Upgrade.CHAIN_BARRAGE.emberCost(4))
    }

    @Test fun emberPricesNeverDropAndAlwaysRise() {
        for (u in Upgrade.entries) {
            var prev = u.emberCost(0)
            val last = if (u.uncapped || u.maxLevel >= 10_000 || u == Upgrade.ATTACK_SPEED) 12_000 else if (u == Upgrade.CHAIN_BARRAGE) 110 else u.maxLevel + 200
            for (l in 1..last) {
                val c = u.emberCost(l)
                assertTrue(u.name + " finite L" + l, c.isFinite())
                assertTrue(u.name + " rising L" + l + ": " + prev + " -> " + c, c > prev)
                prev = c
            }
            // Strike, Strike Rate and Emberplate have late tails that stay finite forever; check those.
            if (u.uncapped || u == Upgrade.DAMAGE || u == Upgrade.ATTACK_SPEED) {
                for (l in listOf(100_000, 1_000_000, Int.MAX_VALUE)) {
                    val c = u.emberCost(l)
                    assertTrue(u.name + " finite L" + l, c.isFinite() && c >= u.emberCost(12_000))
                }
            }
        }
    }

    @Test fun blendIsSmoothAtBothEnds() {
        for (u in Upgrade.entries) {
            for (l in listOf(150, 151, 299, 300)) {
                val step = u.emberCost(l) / u.emberCost(l - 1)
                val hi = 1.5
                assertTrue(u.name + " step into L" + l + " = " + step, step > 1.0 && step < hi + 1.0)
            }
        }
    }

    @Test fun inRunCashPricesFollowTheStretchedCurve() {
        // Dec 21, 2026: Strike's in-run Cash curve is the uniform 2.9x curve (was 15 x 1.16^L).
        // Dec 26, 2026: stretch removed, prices x0.99.
        for (l in listOf(0, 72, 100, 150, 2500)) {
            assertEquals(0.99 * 15.0 * 1.16.pow(l), Upgrade.DAMAGE.cashCost(l), 0.99 * 15.0 * 1.16.pow(l) * 1e-12)
        }
        // Ember Gain and Tribute keep their own 4-tier Cash curve.
        assertEquals(50.0, Upgrade.BOUNTY_GAIN.cashCost(0), 0.0)
        assertEquals(30.0, Upgrade.TRIBUTE.cashCost(0), 0.0)
        assertEquals(0.99 * 20.0, Upgrade.ATTACK_SPEED.cashCost(0), 1e-12)
    }
}
