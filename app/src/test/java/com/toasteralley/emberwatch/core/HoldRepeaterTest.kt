package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Press-and-hold auto-repeat on upgrade buttons: 250 ms delay, then 50 buys/s (workshop) or 60 buys/s (in-run), driven by a fake clock. */
class HoldRepeaterTest {
    private class Driver(val results: (Int) -> HoldStep = { HoldStep.CONTINUE }) {
        var t = 0L; val times = ArrayList<Long>()
        val r = HoldRepeater { times += t; results(times.size) }
        fun run(untilMs: Long, stepMs: Long = 1) { while (t < untilMs) { t += stepMs; r.advance(t) } }
    }

    @Test fun constantsMatchTheSpec() {
        assertEquals(250L, HoldRepeater.INITIAL_DELAY_MS); assertEquals(20L, HoldRepeater.INTERVAL_MS)
        assertEquals(1000.0 / 60.0, HoldRepeater.RUN_INTERVAL_MS, 0.0)
    }

    @Test fun inRunHoldGoesStraightTo60PerSecond() {
        val times = ArrayList<Long>()
        var t = 0L
        val r = HoldRepeater(intervalMs = HoldRepeater.RUN_INTERVAL_MS) { times += t; HoldStep.CONTINUE }
        r.press(0)
        while (t < 249) { t++; r.advance(t) }
        assertTrue(times.isEmpty())
        t = 250; r.advance(250); assertEquals(listOf(250L), times)
        while (t < 1250) { t++; r.advance(t) }
        assertEquals("60 per second after the 250 ms delay", 61, times.size)
        // no ramp: the last buy is due at exactly 250 + 60*(1000/60) = 1250
        assertEquals(1250L, times.last())
    }

    @Test fun nothingBeforeTheInitialDelayThenStraightTo50PerSecond() {
        val d = Driver(); d.r.press(0)
        d.run(249); assertTrue("no buy before 250 ms", d.times.isEmpty()); assertFalse(d.r.repeating)
        d.run(250); assertEquals(listOf(250L), d.times)
        d.run(1250)                                     // one more second held
        assertEquals("50 per second after the delay", 51, d.times.size)
        // exactly 20 ms apart from the very first repeat: no ramp-up
        for (i in 1 until d.times.size) assertEquals(20L, d.times[i] - d.times[i - 1])
        assertTrue(d.r.active && d.r.repeating)
    }

    @Test fun releaseBeforeTheDelayIsAPlainTap() {
        val d = Driver(); d.r.press(0); d.run(200)
        assertFalse("tap: click must go through", d.r.release())
        d.run(1000); assertTrue(d.times.isEmpty())
    }

    @Test fun releaseAfterRepeatingSwallowsTheClickAndStops() {
        val d = Driver(); d.r.press(0); d.run(400)
        val n = d.times.size; assertTrue(n > 3)
        assertTrue(d.r.release())
        d.run(2000); assertEquals("no steps after release", n, d.times.size)
        assertFalse(d.r.active); assertNull(d.r.stopReason)
    }

    @Test fun movingOffCancelsLikeARelease() {
        val d = Driver(); d.r.press(0); d.run(300)
        val n = d.times.size; assertTrue(d.r.cancel()); d.run(1000); assertEquals(n, d.times.size)
    }

    @Test fun stopsWhenMaxedOrBrokeAndReportsWhy() {
        for (reason in listOf(HoldStep.MAXED, HoldStep.BROKE, HoldStep.STOP)) {
            val d = Driver { n -> if (n >= 5) reason else HoldStep.CONTINUE }
            d.r.press(0); d.run(2000)
            assertEquals("$reason: exactly 5 buys then stop", 5, d.times.size)
            assertFalse(d.r.active); assertEquals(reason, d.r.stopReason)
        }
    }

    @Test fun brokeIsReportedOnceNotPerTick() {
        var broke = 0
        val d = Driver { HoldStep.BROKE }
        d.r.press(0); d.run(3000)
        assertEquals(1, d.times.size)                      // one step, then it ends: one toast, not 50/s
        assertEquals(HoldStep.BROKE, d.r.stopReason); broke++
        assertEquals(1, broke)
    }

    @Test fun aSlowFrameCatchesUpALittleThenRebases() {
        val d = Driver(); d.r.press(0)
        d.t = 250; d.r.advance(250)
        d.t = 1250; val ran = d.r.advance(1250)            // 1 s freeze
        assertEquals("catch-up is bounded", 5, ran)
        d.t = 1270; assertEquals(1, d.r.advance(1270))     // back on a 20 ms cadence
    }

    @Test fun hapticIsThrottledToEveryTenthBuy() {
        val d = Driver(); d.r.press(0)
        var ticks = 0
        var t = 0L
        while (t < 1250) { t++; val before = d.r.count; d.r.advance(t); if (d.r.count > before && d.r.shouldHaptic()) ticks++ }
        assertEquals(6, ticks)                              // buys 1, 11, 21, 31, 41, 51
    }

    @Test fun pressingAgainStartsAFreshHold() {
        val d = Driver(); d.r.press(0); d.run(500); d.r.release()
        d.times.clear(); d.t = 1000; d.r.press(1000); d.run(1249); assertTrue(d.times.isEmpty())
        d.run(1250); assertEquals(1, d.times.size)
    }

    @Test fun runShopHoldBuysUntilBrokeThenStops() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 5, godMode = true)
        val u = Upgrade.DAMAGE
        e.debugAddCash(u.cashCost(0) + u.cashCost(1) + u.cashCost(2) + 0.5 - e.cash)   // exactly 3 levels
        val r = HoldRepeater { RunShop.holdStep(e, u, BulkTier.X1) }
        r.press(0); var t = 0L; while (t < 5000) { t++; r.advance(t) }
        assertEquals(3, e.runLevel(u)); assertEquals(HoldStep.BROKE, r.stopReason)
        assertEquals("3 buys plus the one that found no cash", 4, r.count)
    }

    @Test fun runShopHoldStopsWhenMaxed() {
        val save = SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = WorkshopLabs.effectiveMax(Upgrade.DAMAGE, this) - 3 }
        val e = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 5, godMode = true).also { it.debugAddCash(1e30) }
        val r = HoldRepeater { RunShop.holdStep(e, Upgrade.DAMAGE, BulkTier.X1) }
        r.press(0); var t = 0L; while (t < 5000) { t++; r.advance(t) }
        assertEquals(HoldStep.MAXED, r.stopReason); assertEquals(3, r.count)
        assertTrue(e.isRunUpgradeMaxed(Upgrade.DAMAGE))
    }

    @Test fun researchHoldAddsLevelsToOneTimerUntilBrokeOrMaxed() {
        val save = SaveData().apply { ember = Overdrive.emberCost(0) + Overdrive.emberCost(1) + Overdrive.emberCost(2) + 1; legacyUnlockedStage = 5 }
        val bay = ResearchBay(save) { 1_000L }
        val p = ResearchProject.OD_DAMAGE
        val r = HoldRepeater {
            when (val x = bay.addLevels(p, BulkTier.X1)) {
                ResearchBay.StartResult.Ok -> HoldStep.CONTINUE
                is ResearchBay.StartResult.Blocked -> if (x.reason == "Need Ember") HoldStep.BROKE else HoldStep.STOP
            }
        }
        r.press(0); var t = 0L; while (t < 5000) { t++; r.advance(t) }
        assertEquals(HoldStep.BROKE, r.stopReason)
        assertEquals(1, save.activeResearch.size); assertEquals(3, save.activeResearch.single().targetLevel)
    }
}
