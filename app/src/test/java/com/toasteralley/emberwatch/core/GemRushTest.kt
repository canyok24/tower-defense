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
        assertEquals(2L, GemRush.cost(5 * M))
        assertEquals(10L, GemRush.cost(H))
        assertEquals(140L, GemRush.cost(DAY))
        assertEquals(704L, GemRush.cost(7 * DAY))
        assertEquals(1_361L, GemRush.cost((15.5 * DAY).toLong()))
        assertEquals(2_353L, GemRush.cost(30 * DAY))
        assertEquals(3_774L, GemRush.cost(53 * DAY))
        assertEquals(4_183L, GemRush.cost(60 * DAY))
        assertEquals(7_436L, GemRush.cost(120 * DAY))
        assertEquals(GemRush.cost(90 * M), GemRush.costSeconds(90 * 60))
    }

    @Test fun costBandsMatchTheDesignTargets() {
        assertTrue(GemRush.cost(5 * M) in 1..5)
        assertTrue(GemRush.cost(H) in 10..15)
        assertTrue(GemRush.cost(DAY) in 100..200)
        // the 120-day Wave Tempo L150 capstone costs about one top ($100 / 7,500 Gem) pack
        val c = GemRush.cost(120 * DAY)
        assertTrue("120d = $c", c in 7_000..12_000)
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
        s.research[ResearchProject.WAVE_TEMPO.name] = 149
        val bay = ResearchBay(s, clock)
        assertEquals(ResearchBay.StartResult.Ok, bay.start(ResearchProject.WAVE_TEMPO))
        var prev = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
        assertTrue("start price $prev", prev in 7_000..12_000)
        repeat(10) {
            clock.t += 12 * DAY
            val now = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
            assertTrue("$now < $prev", now < prev); prev = now
        }
        // all 120 days elapsed: nothing left to pay and tick() completes it for free
        clock.t += DAY
        assertEquals(0L, bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertEquals(listOf(ResearchProject.WAVE_TEMPO), bay.tick())
        assertEquals(150, s.level(ResearchProject.WAVE_TEMPO))
        assertNull(bay.finishNowPrice(ResearchProject.WAVE_TEMPO))   // not running any more
    }

    // ---- Finish Now execution -----------------------------------------------------------------------------------

    @Test fun finishNowWithEnoughGemsSpendsAdvancesAndFreesTheSlot() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; gems = 50_000; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.name] = 149
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)
        val price = bay.finishNowPrice(ResearchProject.WAVE_TEMPO)!!
        assertEquals(GemRush.cost(120 * DAY), price)
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(50_000 - price, s.gems)
        assertEquals(150, s.level(ResearchProject.WAVE_TEMPO))
        assertEquals(0, s.activeResearch.size)
        assertNull(bay.inSlot(0)); assertEquals(0, bay.freeSlot())
        assertEquals(price, s.lifetime.gemsSpentRush)
        assertFalse(bay.finishNow(ResearchProject.WAVE_TEMPO))   // nothing running
        assertEquals(50_000 - price, s.gems)
    }

    @Test fun finishNowIsRejectedWithoutEnoughGemsAndChangesNothing() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; gems = 7_435; bestWave = 100_000 }
        s.research[ResearchProject.WAVE_TEMPO.name] = 149
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)
        assertEquals(7_436L, bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertFalse(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(7_435L, s.gems); assertEquals(149, s.level(ResearchProject.WAVE_TEMPO))
        assertEquals(1, s.activeResearch.size)
        s.gems = 7_436
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(0L, s.gems); assertEquals(150, s.level(ResearchProject.WAVE_TEMPO))
    }

    @Test fun shortResearchIsCheapToFinish() {
        val clock = FakeClock()
        val s = SaveData().apply { ember = 1e300; gems = 100; bestWave = 100_000 }
        val bay = ResearchBay(s, clock)
        bay.start(ResearchProject.WAVE_TEMPO)   // level 1 takes 5 minutes
        assertEquals(2L, bay.finishNowPrice(ResearchProject.WAVE_TEMPO))
        assertTrue(bay.finishNow(ResearchProject.WAVE_TEMPO))
        assertEquals(98L, s.gems); assertEquals(1, s.level(ResearchProject.WAVE_TEMPO))
    }
}
