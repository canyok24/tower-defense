package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.39: Diamonds as the pay-to-win currency: the 5 Diamond packs, Finish Now pricing and execution. */
class DiamondRushTest {
    private class FakeClock(var t: Long = 1_000_000L) : Clock { override fun now() = t }
    private val M = 60_000L
    private val H = 60 * M
    private val DAY = 24 * H

    // ---- Diamond packs ---------------------------------------------------------------------------------------------

    @Test fun fiveDiamondPacksWithTheExactAmountsAndPrices() {
        assertEquals(listOf(300L, 750L, 2_100L, 4_000L, 7_500L), DiamondPacks.ALL.map { it.diamonds })
        assertEquals(listOf(5, 15, 30, 50, 100), DiamondPacks.ALL.map { it.usd })
        assertEquals(listOf("$5.00", "$15.00", "$30.00", "$50.00", "$100.00"), DiamondPacks.ALL.map { it.listPrice })
        assertEquals(listOf("gems_300", "gems_750", "gems_2100", "gems_4000", "gems_7500"), DiamondPacks.IDS)
        assertEquals(DiamondPacks.IDS.size, DiamondPacks.IDS.toSet().size)
    }

    @Test fun the7500PackIsTheOnlyDefaultAndIdsNeverCollideWithOtherProducts() {
        assertEquals(listOf(DiamondPacks.VAULT), DiamondPacks.ALL.filter { it.featured })
        assertEquals(DiamondPacks.VAULT, DiamondPacks.DEFAULT)
        assertEquals(7_500L, DiamondPacks.DEFAULT.diamonds); assertEquals(100, DiamondPacks.DEFAULT.usd)
        assertTrue(DiamondPacks.IDS.none { it in Products.IDS || it in StonePacks.IDS })
        // Diamond totals rise with price
        assertEquals(DiamondPacks.ALL.sortedBy { it.usd }, DiamondPacks.ALL)
        assertEquals(DiamondPacks.ALL.sortedBy { it.diamonds }, DiamondPacks.ALL)
    }

    @Test fun purchaseCreditsDiamondsExactlyOncePerToken() {
        val s = SaveData().apply { diamonds = 10 }
        assertEquals(300L, DiamondPacks.grant(s, "tok-a", listOf("gems_300")))
        assertEquals(310L, s.diamonds)
        assertEquals(0L, DiamondPacks.grant(s, "tok-a", listOf("gems_300")))   // replayed token
        assertEquals(310L, s.diamonds)
        assertEquals(7_500L, DiamondPacks.grant(s, "tok-b", listOf("gems_7500")))
        assertEquals(7_810L, s.diamonds)
        assertEquals(0L, DiamondPacks.grant(s, "tok-c", listOf("not_a_pack")))
        assertEquals(0L, DiamondPacks.grant(s, "", listOf("gems_750")))
        assertEquals(7_810L, s.diamonds)
        assertEquals(2L, s.lifetime.storePurchases)
        assertEquals(7_800L, s.lifetime.diamondsBought)
        for (p in DiamondPacks.ALL) { val before = s.diamonds; DiamondPacks.grant(s, "all-" + p.id, listOf(p.id)); assertEquals(before + p.diamonds, s.diamonds) }
    }

    @Test fun diamondsBoughtSurvivesASaveRoundTrip() {
        val s = SaveData(); DiamondPacks.grant(s, "t", listOf("gems_2100"))
        val back = com.toasteralley.emberwatch.data.SaveStore.fromJson(com.toasteralley.emberwatch.data.SaveStore.toJson(s))
        assertEquals(2_100L, back.diamonds); assertEquals(2_100L, back.lifetime.diamondsBought)
        assertTrue("t" in back.processedStoneTokens)
    }

    // ---- Finish Now pricing -------------------------------------------------------------------------------------

    @Test fun milestoneCosts() {
        assertEquals(0L, DiamondRush.cost(0)); assertEquals(0L, DiamondRush.cost(-5))
        assertEquals(1L, DiamondRush.cost(1_000))
        assertEquals(4L, DiamondRush.cost(5 * M))
        assertEquals(25L, DiamondRush.cost(H))
        assertEquals(339L, DiamondRush.cost(DAY))
        assertEquals(843L, DiamondRush.cost(3 * DAY))
        assertEquals(1_703L, DiamondRush.cost(7 * DAY))
        assertEquals(3_293L, DiamondRush.cost((15.5 * DAY).toLong()))
        assertEquals(5_696L, DiamondRush.cost(30 * DAY))
        assertEquals(9_135L, DiamondRush.cost(53 * DAY))
        assertEquals(10_126L, DiamondRush.cost(60 * DAY))
        assertEquals(14_177L, DiamondRush.cost(90 * DAY))
        assertEquals(18_000L, DiamondRush.cost(120 * DAY))
        assertEquals(DiamondRush.cost(90 * M), DiamondRush.costSeconds(90 * 60))
    }

    @Test fun costBandsMatchTheDesignTargets() {
        assertEquals(4L, DiamondRush.cost(5 * M)); assertEquals(25L, DiamondRush.cost(H)); assertEquals(339L, DiamondRush.cost(DAY))
        // the 120-day Wave Tempo L150 capstone is anchored at exactly 18,000 Diamonds
        assertEquals(18_000L, DiamondRush.cost(120 * DAY))
        assertEquals(18_000L, DiamondRush.costSeconds(120 * 86_400L))
    }

    @Test fun strictlyMonotonicAndProportional() {
        var prev = 0L
        var ms = 1_000L
        while (ms <= 365 * DAY) { val c = DiamondRush.cost(ms); assertTrue("at $ms: $c <= $prev", c >= prev); prev = c; ms = ms * 103 / 100 + 1 }
        // distinct milestones are strictly increasing
        val marks = listOf(5 * M, H, DAY, 7 * DAY, 15 * DAY + 12 * H, 30 * DAY, 53 * DAY, 60 * DAY, 120 * DAY).map(DiamondRush::cost)
        assertEquals(marks.sorted().distinct(), marks)
        // proportional: doubling the remaining time never more than doubles the price, and never less than 1.5x at length
        for (t in listOf(H, 6 * H, DAY, 7 * DAY, 30 * DAY, 60 * DAY)) {
            val r = DiamondRush.cost(2 * t).toDouble() / DiamondRush.cost(t)
            assertTrue("x2 at $t = $r", r in 1.6..2.0)
        }
        // 120 days is 2,880 hours: roughly 2,880x one hour's time but sub-linear in price
        assertTrue(DiamondRush.cost(120 * DAY) < 2_880 * DiamondRush.cost(H))
        assertTrue(DiamondRush.cost(Long.MAX_VALUE) > 0)
    }

    @Test fun priceFallsAsTheTimerTicksDown() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; diamonds = 100_000; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.saveKey] = 24
        val bay = ResearchBay(s, clock)
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.WAVE_TEMPO))
        var prev = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
        assertEquals(DiamondRush.cost(WaveTempo.durationMs(24)), prev)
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

    @Test fun finishNowWithEnoughDiamondsSpendsAdvancesAndFreesTheSlot() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; diamonds = 50_000; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.saveKey] = 24
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)
        val price = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
        assertEquals(DiamondRush.cost(WaveTempo.durationMs(24)), price)
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(50_000 - price, s.diamonds)
        assertEquals(25, s.level(ResearchProject.WAVE_TEMPO))
        assertEquals(0, s.activeResearch.size)
        assertNull(bay.inSlot(0)); assertEquals(0, bay.freeSlot())
        assertEquals(price, s.lifetime.diamondsSpentRush)
        assertFalse(bay.finishNow(ResearchProject.WAVE_TEMPO))   // nothing running
        assertEquals(50_000 - price, s.diamonds)
    }

    @Test fun dayOneToDay120ProgressionIsMonotonicAndProportional() {
        var prev = 0L
        for (d in 1..120) {
            val c = DiamondRush.cost(d * DAY)
            assertTrue("day $d: $c <= $prev", c > prev); prev = c
        }
        assertEquals(339L, prev.let { DiamondRush.cost(DAY) })
        assertEquals(18_000L, prev)
        // proportional: the price tracks the 18,000 * (t / 120d) ^ 0.83 power law within rounding
        for (d in listOf(1, 3, 7, 30, 60, 90)) {
            val expected = 18_000.0 * Math.pow(d / 120.0, 0.83)
            assertTrue("day $d", kotlin.math.abs(DiamondRush.cost(d * DAY) - expected) <= 1.0 + expected * 0.002)
        }
    }

    @Test fun finishNowIsRejectedWithoutEnoughDiamondsAndChangesNothing() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; diamonds = DiamondRush.cost(WaveTempo.durationMs(24)) - 1; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.saveKey] = 24
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)
        assertEquals(DiamondRush.cost(WaveTempo.durationMs(24)), bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertFalse(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(DiamondRush.cost(WaveTempo.durationMs(24)) - 1, s.diamonds); assertEquals(24, s.level(ResearchProject.WAVE_TEMPO))
        assertEquals(1, s.activeResearch.size)
        s.diamonds = DiamondRush.cost(WaveTempo.durationMs(24))
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(0L, s.diamonds); assertEquals(25, s.level(ResearchProject.WAVE_TEMPO))
    }

    @Test fun shortResearchIsCheapToFinish() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; diamonds = 100; bestWave = 100_000; legacyUnlockedStage = 5; stageBestWave[1] = 100 }   // Wave Tempo opens at Stage 1 Wave 100
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)   // level 1 takes about 47 minutes
        assertEquals(DiamondRush.cost(WaveTempo.durationMs(0)), bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(100L - DiamondRush.cost(WaveTempo.durationMs(0)), s.diamonds); assertEquals(1, s.level(ResearchProject.WAVE_TEMPO))
    }
}
