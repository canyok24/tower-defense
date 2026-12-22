package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.39: Gems as the pay-to-win currency: the 5 Gem packs, Finish Now pricing and execution. */
class GemRushTest {
    private class FakeClock(var t: Long = 1_000_000L) : Clock { override fun now() = t }
    private val M = 60_000L
    private val H = 60 * M
    private val DAY = 24 * H

    // ---- Gem packs ---------------------------------------------------------------------------------------------

    @Test fun fiveGemPacksWithTheExactAmountsAndPrices() {
        assertEquals(listOf(300L, 750L, 2_100L, 4_000L, 7_500L), GemPacks.ALL.map { it.gems })
        assertEquals(listOf(5, 15, 30, 50, 100), GemPacks.ALL.map { it.usd })
        assertEquals(listOf("$5.00", "$15.00", "$30.00", "$50.00", "$100.00"), GemPacks.ALL.map { it.listPrice })
        assertEquals(listOf("gems_300", "gems_750", "gems_2100", "gems_4000", "gems_7500"), GemPacks.IDS)
        assertEquals(GemPacks.IDS.size, GemPacks.IDS.toSet().size)
    }

    @Test fun the7500PackIsTheOnlyDefaultAndIdsNeverCollideWithOtherProducts() {
        assertEquals(listOf(GemPacks.VAULT), GemPacks.ALL.filter { it.featured })
        assertEquals(GemPacks.VAULT, GemPacks.DEFAULT)
        assertEquals(7_500L, GemPacks.DEFAULT.gems); assertEquals(100, GemPacks.DEFAULT.usd)
        assertTrue(GemPacks.IDS.none { it in Products.IDS || it in StonePacks.IDS })
        // Gem totals rise with price
        assertEquals(GemPacks.ALL.sortedBy { it.usd }, GemPacks.ALL)
        assertEquals(GemPacks.ALL.sortedBy { it.gems }, GemPacks.ALL)
    }

    @Test fun purchaseCreditsGemsExactlyOncePerToken() {
        val s = SaveData().apply { gems = 10 }
        assertEquals(300L, GemPacks.grant(s, "tok-a", listOf("gems_300")))
        assertEquals(310L, s.gems)
        assertEquals(0L, GemPacks.grant(s, "tok-a", listOf("gems_300")))   // replayed token
        assertEquals(310L, s.gems)
        assertEquals(7_500L, GemPacks.grant(s, "tok-b", listOf("gems_7500")))
        assertEquals(7_810L, s.gems)
        assertEquals(0L, GemPacks.grant(s, "tok-c", listOf("not_a_pack")))
        assertEquals(0L, GemPacks.grant(s, "", listOf("gems_750")))
        assertEquals(7_810L, s.gems)
        assertEquals(2L, s.lifetime.storePurchases)
        assertEquals(7_800L, s.lifetime.gemsBought)
        for (p in GemPacks.ALL) { val before = s.gems; GemPacks.grant(s, "all-" + p.id, listOf(p.id)); assertEquals(before + p.gems, s.gems) }
    }

    @Test fun gemsBoughtSurvivesASaveRoundTrip() {
        val s = SaveData(); GemPacks.grant(s, "t", listOf("gems_2100"))
        val back = com.toasteralley.emberwatch.data.SaveStore.fromJson(com.toasteralley.emberwatch.data.SaveStore.toJson(s))
        assertEquals(2_100L, back.gems); assertEquals(2_100L, back.lifetime.gemsBought)
        assertTrue("t" in back.processedStoneTokens)
    }

    // ---- Finish Now pricing -------------------------------------------------------------------------------------

    @Test fun milestoneCosts() {
        assertEquals(0L, GemRush.cost(0)); assertEquals(0L, GemRush.cost(-5))
        assertEquals(1L, GemRush.cost(1_000))
        assertEquals(4L, GemRush.cost(5 * M))
        assertEquals(25L, GemRush.cost(H))
        assertEquals(339L, GemRush.cost(DAY))
        assertEquals(843L, GemRush.cost(3 * DAY))
        assertEquals(1_703L, GemRush.cost(7 * DAY))
        assertEquals(3_293L, GemRush.cost((15.5 * DAY).toLong()))
        assertEquals(5_696L, GemRush.cost(30 * DAY))
        assertEquals(9_135L, GemRush.cost(53 * DAY))
        assertEquals(10_126L, GemRush.cost(60 * DAY))
        assertEquals(14_177L, GemRush.cost(90 * DAY))
        assertEquals(18_000L, GemRush.cost(120 * DAY))
        assertEquals(GemRush.cost(90 * M), GemRush.costSeconds(90 * 60))
    }

    @Test fun costBandsMatchTheDesignTargets() {
        assertEquals(4L, GemRush.cost(5 * M)); assertEquals(25L, GemRush.cost(H)); assertEquals(339L, GemRush.cost(DAY))
        // the 120-day Wave Tempo L150 capstone is anchored at exactly 18,000 Gems
        assertEquals(18_000L, GemRush.cost(120 * DAY))
        assertEquals(18_000L, GemRush.costSeconds(120 * 86_400L))
    }

    @Test fun strictlyMonotonicAndProportional() {
        var prev = 0L
        var ms = 1_000L
        while (ms <= 365 * DAY) { val c = GemRush.cost(ms); assertTrue("at $ms: $c <= $prev", c >= prev); prev = c; ms = ms * 103 / 100 + 1 }
        // distinct milestones are strictly increasing
        val marks = listOf(5 * M, H, DAY, 7 * DAY, 15 * DAY + 12 * H, 30 * DAY, 53 * DAY, 60 * DAY, 120 * DAY).map(GemRush::cost)
        assertEquals(marks.sorted().distinct(), marks)
        // proportional: doubling the remaining time never more than doubles the price, and never less than 1.5x at length
        for (t in listOf(H, 6 * H, DAY, 7 * DAY, 30 * DAY, 60 * DAY)) {
            val r = GemRush.cost(2 * t).toDouble() / GemRush.cost(t)
            assertTrue("x2 at $t = $r", r in 1.6..2.0)
        }
        // 120 days is 2,880 hours: roughly 2,880x one hour's time but sub-linear in price
        assertTrue(GemRush.cost(120 * DAY) < 2_880 * GemRush.cost(H))
        assertTrue(GemRush.cost(Long.MAX_VALUE) > 0)
    }

    @Test fun priceFallsAsTheTimerTicksDown() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; gems = 100_000; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.saveKey] = 24
        val bay = ResearchBay(s, clock)
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.WAVE_TEMPO))
        var prev = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
        assertEquals(GemRush.cost(WaveTempo.durationMs(24)), prev)
        repeat(10) {
            clock.t += WaveTempo.durationMs(24) / 10
            val now = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
            assertTrue("$now < $prev", now < prev); prev = now
        }
        // the whole level elapsed: nothing left to pay and tick() completes it for free
        clock.t += WaveTempo.durationMs(24)
        assertEquals(0L, bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertEquals(listOf(ResearchProject.WAVE_TEMPO), bay.tick())
        assertEquals(25, s.level(ResearchProject.WAVE_TEMPO))
        assertNull(bay.finishNowPrice(ResearchProject.WAVE_TEMPO))   // not running any more
    }

    // ---- Finish Now execution -----------------------------------------------------------------------------------

    @Test fun finishNowWithEnoughGemsSpendsAdvancesAndFreesTheSlot() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; gems = 50_000; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.saveKey] = 24
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)
        val price = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
        assertEquals(GemRush.cost(WaveTempo.durationMs(24)), price)
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(50_000 - price, s.gems)
        assertEquals(25, s.level(ResearchProject.WAVE_TEMPO))
        assertEquals(0, s.activeResearch.size)
        assertNull(bay.inSlot(0)); assertEquals(0, bay.freeSlot())
        assertEquals(price, s.lifetime.gemsSpentRush)
        assertFalse(bay.finishNow(ResearchProject.WAVE_TEMPO))   // nothing running
        assertEquals(50_000 - price, s.gems)
    }

    @Test fun dayOneToDay120ProgressionIsMonotonicAndProportional() {
        var prev = 0L
        for (d in 1..120) {
            val c = GemRush.cost(d * DAY)
            assertTrue("day $d: $c <= $prev", c > prev); prev = c
        }
        assertEquals(339L, prev.let { GemRush.cost(DAY) })
        assertEquals(18_000L, prev)
        // proportional: the price tracks the 18,000 * (t / 120d) ^ 0.83 power law within rounding
        for (d in listOf(1, 3, 7, 30, 60, 90)) {
            val expected = 18_000.0 * Math.pow(d / 120.0, 0.83)
            assertTrue("day $d", kotlin.math.abs(GemRush.cost(d * DAY) - expected) <= 1.0 + expected * 0.002)
        }
    }

    @Test fun finishNowIsRejectedWithoutEnoughGemsAndChangesNothing() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; gems = GemRush.cost(WaveTempo.durationMs(24)) - 1; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.saveKey] = 24
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)
        assertEquals(GemRush.cost(WaveTempo.durationMs(24)), bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertFalse(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(GemRush.cost(WaveTempo.durationMs(24)) - 1, s.gems); assertEquals(24, s.level(ResearchProject.WAVE_TEMPO))
        assertEquals(1, s.activeResearch.size)
        s.gems = GemRush.cost(WaveTempo.durationMs(24))
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(0L, s.gems); assertEquals(25, s.level(ResearchProject.WAVE_TEMPO))
    }

    @Test fun shortResearchIsCheapToFinish() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; gems = 100; bestWave = 100_000; legacyUnlockedStage = 5; stageBestWave[1] = 100 }   // Wave Tempo opens at Stage 1 Wave 100
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)   // level 1 takes about 47 minutes
        assertEquals(GemRush.cost(WaveTempo.durationMs(0)), bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(100L - GemRush.cost(WaveTempo.durationMs(0)), s.gems); assertEquals(1, s.level(ResearchProject.WAVE_TEMPO))
    }
}
