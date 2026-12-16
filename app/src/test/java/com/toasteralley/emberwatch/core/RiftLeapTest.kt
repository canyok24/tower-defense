package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round
import kotlin.random.Random

class RiftLeapTest {
    private val HOUR = 3_600_000L
    private val DAY = 24 * HOUR

    @Test fun tablesAtKeyRanks() {
        assertEquals(0, RiftLeap.maxWaves(0))
        assertEquals(1, RiftLeap.maxWaves(1))
        assertEquals(25, RiftLeap.maxWaves(50))
        assertEquals(50, RiftLeap.maxWaves(100))
        assertEquals(0.0, RiftLeap.chance(0), 0.0)
        assertEquals(0.008, RiftLeap.chance(1), 1e-12)
        assertEquals(0.40, RiftLeap.chance(50), 1e-12)
        assertEquals(0.80, RiftLeap.chance(100), 1e-12)
        assertEquals(HOUR, RiftLeap.durationMs(0))
        assertEquals(100 * DAY, RiftLeap.durationMs(99))
        assertEquals(HOUR, ResearchProject.CHRONO_LEAP.durationMs(0))
        assertEquals(100 * DAY, ResearchProject.CHRONO_LEAP.durationMs(99))
        assertEquals(HOUR, ResearchProject.RIFT_ODDS.durationMs(0))
        assertEquals(100 * DAY, ResearchProject.RIFT_ODDS.durationMs(99))
        val mid = RiftLeap.durationMs(49)
        assertTrue("L50 duration should sit between 1h and 100d: $mid", mid in (HOUR + 1) until (100 * DAY))
        assertEquals(round(HOUR * 2400.0.pow(49 / 99.0)).toLong(), mid)
        assertEquals(RiftLeap.FIRST_EMBER, RiftLeap.emberCost(0), 0.0)
        assertEquals(RiftLeap.LAST_EMBER, RiftLeap.emberCost(99), 0.0)
        assertEquals(RiftLeap.FIRST_EMBER, ResearchProject.CHRONO_LEAP.emberCost(0), 0.0)
        assertEquals(RiftLeap.LAST_EMBER, ResearchProject.RIFT_ODDS.emberCost(99), 0.0)
        var prevC = 0.0
        var prevD = 0L
        for (l in 0 until 100) {
            val c = RiftLeap.emberCost(l)
            val d = RiftLeap.durationMs(l)
            assertTrue(c.isFinite() && c > prevC)
            assertTrue(d > prevD)
            prevC = c; prevD = d
        }
    }

    @Test fun lockedUntilBothRanksAreAtLeastOne() {
        val s = SaveData()
        assertFalse(RiftLeap.unlocked(s))
        s.research[ResearchProject.CHRONO_LEAP.saveKey] = 1
        assertFalse(RiftLeap.unlocked(s))
        s.research[ResearchProject.RIFT_ODDS.saveKey] = 1
        assertTrue(RiftLeap.unlocked(s))
    }

    @Test fun destinationSkipsMidBossesAndFightsALandingBoss() {
        val cap = 10_000
        // After wave 7, a 5-wave leap lands on 13 and jumps 8..12, including boss 10.
        val over = RiftLeap.destination(7, 5, cap)
        assertEquals(13, over)
        assertEquals(5, RiftLeap.jumpedCount(7, over))
        assertTrue(WaveRules.isBossWave(10, 10))
        assertFalse(WaveRules.isBossWave(13, 10))
        val jumped = (8 until 13).toList()
        assertTrue("mid-leap boss 10 is in the jumped range", 10 in jumped)
        // A 2-wave leap after wave 7 lands exactly on boss wave 10 — that boss is fought.
        val landBoss = RiftLeap.destination(7, 2, cap)
        assertEquals(10, landBoss)
        assertTrue(WaveRules.isBossWave(landBoss, 10))
        assertEquals(listOf(8, 9), (8 until landBoss).toList())
    }

    @Test fun destinationCapsAtStageEnd() {
        val cap = 10_000
        assertEquals(10_000, RiftLeap.destination(9_950, 50, cap))
        assertEquals(49, RiftLeap.jumpedCount(9_950, 10_000))
        // Next wave is the cap: no leap (the player plays the cap wave).
        assertEquals(10_000, RiftLeap.destination(9_999, 50, cap))
        assertEquals(0, RiftLeap.jumpedCount(9_999, 10_000))
        // Once the final milestone is completed there is no cap: leaps work normally (endless waves).
        assertEquals(10_051, RiftLeap.destination(10_000, 50, cap))
        assertEquals(50, RiftLeap.jumpedCount(10_000, 10_051))
        assertEquals(10_001, RiftLeap.destination(10_000, 0, cap))
    }

    @Test fun powerLawMatchesFormulaAndBounds() {
        val max = RiftLeap.MAX_LEAP
        val z = (1..max).sumOf { it.toDouble().pow(-RiftLeap.ALPHA) }
        for (k in 1..max) {
            assertEquals("P($k)", k.toDouble().pow(-RiftLeap.ALPHA) / z, RiftLeap.probability(k, max), 1e-12)
            assertTrue("P($k) must be reachable", RiftLeap.probability(k, max) > 0.0)
        }
        val p = RiftLeap.probabilities(max)
        assertEquals(1.0, p.sum(), 1e-12)
        val p1to3 = p[0] + p[1] + p[2]
        assertTrue("1–3 wave leaps should be the norm, P(1..3)=$p1to3", p1to3 > 0.60)
        val expected50 = RiftLeap.expectedExactMaxPerPlayed(10_000)
        assertTrue("expected exact-50 leaps per 10k played waves at max ranks: $expected50", expected50 in 8.0..12.0)
        assertEquals(10_000 * 0.80 * RiftLeap.probability(50, 50), expected50, 1e-12)
    }

    /**
     * Seeded Monte Carlo: 400,000 size rolls plus 200,000 played-wave trigger
     * simulations at max ranks. Checks the published P(k) table, that 1–3
     * wave leaps dominate, and that exact-50 leaps land in the 8–12 per
     * 10,000 played waves band (target about 10).
     */
    @Test fun seededDistributionStaysInsidePublishedBounds() {
        val seed = 20261205L
        val max = RiftLeap.MAX_LEAP
        val nRolls = 400_000
        val rng = Random(seed)
        val counts = IntArray(max + 1)
        repeat(nRolls) { counts[RiftLeap.rollSize(max, rng)]++ }
        fun emp(k: Int) = counts[k].toDouble() / nRolls
        val p = RiftLeap.probabilities(max)
        // With N=400k, these absolute tolerances are many standard errors wide.
        for (k in listOf(1, 2, 3, 5, 10, 20, 50)) {
            val se = kotlin.math.sqrt(p[k - 1] * (1 - p[k - 1]) / nRolls)
            val err = abs(emp(k) - p[k - 1])
            assertTrue("empirical P($k)=${emp(k)} vs ${p[k - 1]} (se=$se)", err < 8 * se + 1e-6)
        }
        assertTrue(emp(1) + emp(2) + emp(3) > 0.60)
        val per10kFromRolls = 10_000 * 0.80 * emp(50)
        assertTrue("scaled exact-50 from size rolls: $per10kFromRolls", per10kFromRolls in 8.0..12.0)

        val nPlayed = 200_000
        val trig = Random(seed + 1)
        var exact50 = 0
        var leaps = 0
        repeat(nPlayed) {
            if (trig.nextDouble() < 0.80) {
                leaps++
                if (RiftLeap.rollSize(max, trig) == 50) exact50++
            }
        }
        val per10k = exact50 * (10_000.0 / nPlayed)
        assertTrue("exact-50 leaps per 10k played waves (sim)=$per10k (n50=$exact50, leaps=$leaps)", per10k in 8.0..12.0)
        assertTrue("1–3 should dominate leaps", leaps > nPlayed / 2)
    }

    @Test fun everySizeFromOneToCapIsPossible() {
        for (max in 1..RiftLeap.MAX_LEAP) {
            val p = RiftLeap.probabilities(max)
            assertEquals(max, p.size)
            assertEquals(1.0, p.sum(), 1e-12)
            assertTrue("every k in 1..$max has P(k) > 0", p.all { it > 0.0 })
            var lo = 0.0
            for (k in 1..max) {
                val hi = if (k == max) 1.0 else (lo + p[k - 1]).coerceAtMost(1.0)
                val u = ((lo + hi) / 2).coerceIn(0.0, 0.999999999999)
                assertEquals("CDF midpoint of bin $k at max=$max (u=$u)", k, RiftLeap.rollSize(max, FixedU(u)))
                lo += p[k - 1]
            }
        }
    }

    @Test fun rollSizeIsDeterministicForASeed() {
        val a = (1..20).map { RiftLeap.rollSize(50, Random(42)) }
        val b = (1..20).map { RiftLeap.rollSize(50, Random(42)) }
        assertEquals(a, b)
        assertTrue(a.all { it in 1..50 })
        assertEquals(listOf(1), (1..12).map { RiftLeap.rollSize(1, Random(it.toLong())) }.distinct())
    }

    @Test fun toastLabel() {
        assertEquals("RIFT LEAP +5", RiftLeap.toast(5))
    }

    private fun engine(unlocked: Boolean, start: Int, forceLeap: Boolean?, forceSize: Int? = null): GameEngine {
        val s = SaveData().apply {
            if (unlocked) {
                research[ResearchProject.CHRONO_LEAP.saveKey] = 100
                research[ResearchProject.RIFT_ODDS.saveKey] = 100
            }
        }
        return GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = start, seed = 7).also {
            it.testForceLeap = forceLeap
            it.testForceLeapSize = forceSize
        }
    }

    @Test fun lockedRunDoesNotLeap() {
        val e = engine(unlocked = false, start = 7, forceLeap = true, forceSize = 5)
        e.debugFinishWave()
        assertEquals(8, e.wave)
        assertEquals(0, e.runStats.riftLeaps)
        assertEquals(0, e.runStats.wavesLeapt)
        assertEquals(0, e.runStats.largestLeap)
        assertEquals(0, e.takeRiftLeap())
    }

    @Test fun leapOverABossSkipsItAndGrantsOrdinaryWaveEmber() {
        val seq = engine(unlocked = false, start = 7, forceLeap = false)
        seq.debugFinishWave()
        repeat(5) { seq.debugFinishWave() } // clear 7..12, land on 13
        assertEquals(13, seq.wave)

        val leap = engine(unlocked = true, start = 7, forceLeap = true, forceSize = 5)
        val bossesBefore = leap.runStats.bossesKilled
        leap.debugFinishWave()
        assertEquals(13, leap.wave)
        assertFalse("landing wave 13 is not a boss wave", WaveRules.isBossWave(leap.wave, 10))
        assertFalse(leap.bossIncoming)
        assertEquals(0, leap.mobs.count { it.isBoss })
        assertEquals(bossesBefore, leap.runStats.bossesKilled)
        assertEquals(1, leap.runStats.riftLeaps)
        assertEquals(5, leap.runStats.wavesLeapt)
        assertEquals(5, leap.runStats.largestLeap)
        assertEquals("RIFT LEAP +5", RiftLeap.toast(leap.takeRiftLeap()))
        // Same ordinary (non-boss) Ember/cash as playing 7..12 without a boss kill.
        assertEquals(seq.runEmber, leap.runEmber, 1e-6)
        assertEquals(seq.cash, leap.cash, 1e-6)
        assertEquals(seq.runStats.wavesCleared, leap.runStats.wavesCleared)
    }

    @Test fun leapLandingExactlyOnABossWaveFightsIt() {
        // After completing 7 with size 2: jumped 8,9, land on 10. Sequential: finish 7, 8, 9.
        val seq2 = engine(unlocked = false, start = 7, forceLeap = false)
        repeat(3) { seq2.debugFinishWave() }
        assertEquals(10, seq2.wave)

        val leap = engine(unlocked = true, start = 7, forceLeap = true, forceSize = 2)
        leap.debugFinishWave()
        assertEquals(10, leap.wave)
        assertTrue(WaveRules.isBossWave(10, 10))
        assertTrue("player lands on the boss wave and must fight it", leap.bossIncoming)
        assertEquals(1, leap.runStats.riftLeaps)
        assertEquals(2, leap.runStats.wavesLeapt)
        assertEquals(seq2.runEmber, leap.runEmber, 1e-6)
        // The boss itself has not been settled — startWave scheduled it.
        assertEquals(0, leap.runStats.bossesKilled)
        leap.debugSpawnBoss()
        assertTrue(leap.mobs.any { it.isBoss })
    }

    @Test fun leapStopsAtTheStageCap() {
        val cap = StageDefinitions.get(1).fullRewardWave
        assertEquals(20_000, cap)
        val e = engine(unlocked = true, start = 19_950, forceLeap = true, forceSize = 50)
        e.debugFinishWave()
        assertEquals(cap, e.wave)
        assertEquals(cap - 19_951, e.runStats.wavesLeapt) // jumped 19951..19999
        assertEquals(1, e.runStats.riftLeaps)
        // The final milestone does not end the run or cap leaps: past it waves are endless.
        e.testForceLeap = true
        e.testForceLeapSize = 50
        e.debugFinishWave()
        assertEquals(cap + 51, e.wave)
        assertEquals(2, e.runStats.riftLeaps)
    }

    @Test fun largestLeapTracksTheBestJumpAndFoldsIntoLifetime() {
        val e = engine(unlocked = true, start = 3, forceLeap = true, forceSize = 3)
        e.debugFinishWave() // 3 → 7, jumped 3
        assertEquals(3, e.runStats.largestLeap)
        e.testForceLeapSize = 7
        e.debugFinishWave() // 7 → 15, jumped 7
        assertEquals(7, e.runStats.largestLeap)
        e.testForceLeapSize = 2
        e.debugFinishWave() // 15 → 18, jumped 2
        assertEquals(7, e.runStats.largestLeap)
        assertEquals(3, e.runStats.riftLeaps)
        assertEquals(12, e.runStats.wavesLeapt)

        val life = LifetimeStats()
        life.record(e.runStats, died = false)
        assertEquals(3L, life.riftLeaps)
        assertEquals(12L, life.wavesLeapt)
        assertEquals(7, life.largestLeap)
        val second = RunStats().also { it.largestLeap = 4; it.riftLeaps = 1; it.wavesLeapt = 4 }
        life.record(second, died = false)
        assertEquals(7, life.largestLeap)
        assertEquals(4L, life.riftLeaps)
        assertEquals(16L, life.wavesLeapt)
        val json = LifetimeStats.fromJson(life.toJson())
        assertEquals(7, json.largestLeap)
        assertEquals(4L, json.riftLeaps)
        assertEquals(16L, json.wavesLeapt)
    }

    /** Returns a fixed [0, 1) value so each CDF bin can be targeted. */
    private class FixedU(private val u: Double) : Random() {
        override fun nextBits(bitCount: Int) = error("unused")
        override fun nextDouble(): Double = u
    }
}
