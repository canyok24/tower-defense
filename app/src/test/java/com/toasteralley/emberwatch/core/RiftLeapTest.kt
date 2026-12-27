package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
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
        assertEquals(15, RiftLeap.maxWaves(1))
        assertEquals(20, RiftLeap.maxWaves(9))
        assertEquals(20, RiftLeap.maxWaves(10))
        assertEquals(25, RiftLeap.maxWaves(19))
        assertEquals(45, RiftLeap.maxWaves(20))
        assertEquals(48, RiftLeap.maxWaves(25))
        assertEquals(62, RiftLeap.maxWaves(50))
        assertEquals(65, RiftLeap.maxWaves(55))
        assertEquals(125, RiftLeap.maxWaves(56))
        assertEquals(136, RiftLeap.maxWaves(75))
        assertEquals(150, RiftLeap.maxWaves(100))
        assertEquals(0.0, RiftLeap.chance(0), 0.0)
        assertEquals(23.0 / 3000, RiftLeap.chance(1), 1e-12)
        assertEquals(23.0 / 120, RiftLeap.chance(25), 1e-12)
        assertEquals(23.0 / 60, RiftLeap.chance(50), 1e-12)
        assertEquals(0.575, RiftLeap.chance(75), 1e-12)
        assertEquals(23.0 / 30, RiftLeap.chance(100), 1e-12)
        // Linear shape kept: equal steps per rank.
        for (l in 1..100) assertEquals(l / 100.0 * 23.0 / 30, RiftLeap.chance(l), 1e-12)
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

    @Test fun chronoLeapMaximumNeverFallsAndUsesValidSizesOnly() {
        assertEquals(15, RiftLeap.maxWaves(1))
        assertEquals(150, RiftLeap.maxWaves(100))
        assertEquals(58, RiftLeap.VALID_SIZES.size)
        for (l in 1..100) assertTrue("L$l max must be a valid size", RiftLeap.isValidSize(RiftLeap.maxWaves(l)))
        for (l in 2..100) {
            val m = RiftLeap.maxWaves(l)
            assertTrue("L$l max $m must not fall below L${l - 1} max ${RiftLeap.maxWaves(l - 1)}", m >= RiftLeap.maxWaves(l - 1))
            assertTrue("L$l max $m must be a valid size", RiftLeap.isValidSize(m))
            assertFalse("L$l max $m is in a gap", m in 1..14 || m in 26..44 || m in 66..124)
        }
        // Every valid size is the maximum at some rank.
        assertEquals(RiftLeap.VALID_SIZES.toList(), (1..100).map { RiftLeap.maxWaves(it) }.distinct())
        // Rare first possible at L20, lucky first possible at L56.
        assertEquals(20, (1..100).first { RiftLeap.maxWaves(it) >= RiftLeap.RARE_MIN })
        assertEquals(56, (1..100).first { RiftLeap.maxWaves(it) >= RiftLeap.LUCKY_MIN })
    }

    @Test fun existingSavesKeepTheirChronoLeapAndRiftOddsLevels() {
        val json = SaveData().apply {
            research[ResearchProject.CHRONO_LEAP.saveKey] = 100
            research[ResearchProject.RIFT_ODDS.saveKey] = 60
        }.let { SaveStore.toJson(it) }
        val back = SaveStore.fromJson(json)
        assertEquals(100, back.level(ResearchProject.CHRONO_LEAP))
        assertEquals(60, back.level(ResearchProject.RIFT_ODDS))
        assertEquals(150, RiftLeap.maxWaves(back.level(ResearchProject.CHRONO_LEAP)))
        // A stored mid rank keeps its level; only the derived maximum follows the new sizes.
        val midSave = SaveStore.fromJson(SaveData().apply { research[ResearchProject.CHRONO_LEAP.saveKey] = 50 }.let { SaveStore.toJson(it) })
        assertEquals(50, midSave.level(ResearchProject.CHRONO_LEAP))
        assertEquals(62, RiftLeap.maxWaves(midSave.level(ResearchProject.CHRONO_LEAP)))
        assertEquals(60 * 23.0 / 3000, RiftLeap.chance(back.level(ResearchProject.RIFT_ODDS)), 1e-12)
        val low = SaveStore.fromJson(SaveData().apply { research[ResearchProject.CHRONO_LEAP.saveKey] = 30 }.let { SaveStore.toJson(it) })
        assertEquals(30, low.level(ResearchProject.CHRONO_LEAP))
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

    @Test fun tierSharesAtFullResearch() {
        val shares = RiftLeap.tierShares(150)
        assertEquals(15.0 / 23, shares[RiftLeap.Tier.COMMON]!!, 1e-12)
        assertEquals(5.0 / 23, shares[RiftLeap.Tier.RARE]!!, 1e-12)
        assertEquals(3.0 / 23, shares[RiftLeap.Tier.LUCKY]!!, 1e-12)
        // Per wave actually played at max Rift Odds (23/30) and max Chrono Leap: 1 in 2, 1 in 6, 1 in 10.
        fun tierChance(t: RiftLeap.Tier) = (1..150).filter { RiftLeap.tierOf(it) == t }.sumOf { RiftLeap.probability(it, 150) } * RiftLeap.chance(100)
        assertEquals(1.0 / 2, tierChance(RiftLeap.Tier.COMMON), 1e-12)
        assertEquals(1.0 / 6, tierChance(RiftLeap.Tier.RARE), 1e-12)
        assertEquals(1.0 / 10, tierChance(RiftLeap.Tier.LUCKY), 1e-12)
        assertEquals(7.0 / 30, 1.0 - RiftLeap.chance(100), 1e-12)
        // The 15 : 5 : 3 ratio holds at every Rift Odds rank.
        for (l in 1..100) {
            assertEquals(l / 200.0, tierChance(RiftLeap.Tier.COMMON) * RiftLeap.chance(l) / RiftLeap.chance(100), 1e-12)
            assertEquals(l / 600.0, tierChance(RiftLeap.Tier.RARE) * RiftLeap.chance(l) / RiftLeap.chance(100), 1e-12)
            assertEquals(l / 1000.0, tierChance(RiftLeap.Tier.LUCKY) * RiftLeap.chance(l) / RiftLeap.chance(100), 1e-12)
        }
        // Even sizes inside each tier.
        for (k in 15..25) assertEquals(15.0 / 23 / 11, RiftLeap.probability(k, 150), 1e-12)
        for (k in 45..65) assertEquals(5.0 / 23 / 21, RiftLeap.probability(k, 150), 1e-12)
        for (k in 125..150) assertEquals(3.0 / 23 / 26, RiftLeap.probability(k, 150), 1e-12)
        // New sizes: means 20, 55, 137.5. 1/2 x 20 + 1/6 x 55 + 1/10 x 137.5 = 32.9167 (was 4.6).
        assertEquals(20.0, (15..25).average(), 1e-12)
        assertEquals(55.0, (45..65).average(), 1e-12)
        assertEquals(137.5, (125..150).average(), 1e-12)
        assertEquals(0.5 * 20 + 55.0 / 6 + 13.75, RiftLeap.expectedWavesGainedPerPlayed(), 1e-12)
    }

    @Test fun unreachedTiersGiveTheirShareToCommonAndPartialTiersRollReachedSizes() {
        // Max 25 (L19): only common, all of the rift.
        assertEquals(1.0, RiftLeap.tierShares(25)[RiftLeap.Tier.COMMON]!!, 1e-12)
        for (k in 15..25) assertEquals(1.0 / 11, RiftLeap.probability(k, 25), 1e-12)
        // Max 15 (L1): only size 15.
        assertEquals(1.0, RiftLeap.probability(15, 15), 1e-12)
        // Max 20: common partly reached, 15..20 evenly.
        for (k in 15..20) assertEquals(1.0 / 6, RiftLeap.probability(k, 20), 1e-12)
        assertEquals(0.0, RiftLeap.probability(21, 20), 0.0)
        // Max 50 (rare partly reached): rare keeps 5/23, sizes 45..50 evenly.
        assertEquals(18.0 / 23, RiftLeap.tierShares(50)[RiftLeap.Tier.COMMON]!!, 1e-12)
        for (k in 45..50) assertEquals(5.0 / 23 / 6, RiftLeap.probability(k, 50), 1e-12)
        assertEquals(0.0, RiftLeap.probability(51, 50), 0.0)
        // Max 65: lucky not reached, its 3/23 goes to common.
        assertEquals(18.0 / 23, RiftLeap.tierShares(65)[RiftLeap.Tier.COMMON]!!, 1e-12)
        assertEquals(5.0 / 23, RiftLeap.tierShares(65)[RiftLeap.Tier.RARE]!!, 1e-12)
        assertEquals(0.0, RiftLeap.tierShares(65)[RiftLeap.Tier.LUCKY]!!, 0.0)
        // Max 135: lucky partly reached, 125..135 evenly.
        for (k in 125..135) assertEquals(3.0 / 23 / 11, RiftLeap.probability(k, 135), 1e-12)
        assertEquals(0.0, RiftLeap.probability(136, 135), 0.0)
        // Gap sizes are never rolled at full max.
        for (k in (1..14) + (26..44) + (66..124)) assertEquals("gap $k", 0.0, RiftLeap.probability(k, 150), 0.0)
        for (l in 1..100) {
            val m = RiftLeap.maxWaves(l)
            assertEquals("L$l", 1.0, RiftLeap.probabilities(m).sum(), 1e-12)
            for (k in 1..m) if (k > m || !RiftLeap.isValidSize(k)) assertEquals(0.0, RiftLeap.probability(k, m), 0.0)
            for (k in (m + 1)..200) assertEquals("roll above max at L$l k=$k", 0.0, RiftLeap.probability(k, m), 0.0)
        }
    }

    /** Seeded Monte Carlo of the one-roll outcome per played wave at max Rift Odds and max Chrono Leap. */
    @Test fun seededTierSharesMatchThePublishedOdds() {
        val rng = Random(20261222L)
        val n = 1_000_000
        var none = 0; var common = 0; var rare = 0; var lucky = 0
        val seen = BooleanArray(151)
        repeat(n) {
            if (rng.nextDouble() >= RiftLeap.chance(100)) { none++; return@repeat }
            val k = RiftLeap.rollSize(150, rng)
            assertTrue("rolled $k", RiftLeap.isValidSize(k) && k in 5..150)
            seen[k] = true
            when (RiftLeap.tierOf(k)) {
                RiftLeap.Tier.COMMON -> common++
                RiftLeap.Tier.RARE -> rare++
                RiftLeap.Tier.LUCKY -> lucky++
            }
        }
        fun check(name: String, count: Int, p: Double) {
            val emp = count.toDouble() / n
            val se = kotlin.math.sqrt(p * (1 - p) / n)
            assertTrue("$name empirical $emp vs $p (se $se)", abs(emp - p) < 6 * se)
        }
        check("none", none, 7.0 / 30)
        check("common", common, 1.0 / 2)
        check("rare", rare, 1.0 / 6)
        check("lucky", lucky, 1.0 / 10)
        for (k in RiftLeap.VALID_SIZES) assertTrue("size $k never rolled", seen[k])
    }

    @Test fun rollsNeverExceedTheMaximumAndNeverHitGaps() {
        for (l in 1..100) {
            val m = RiftLeap.maxWaves(l)
            val rng = Random(l.toLong())
            repeat(20_000) {
                val k = RiftLeap.rollSize(m, rng)
                assertTrue("L$l rolled $k with max $m", k in 15..m && RiftLeap.isValidSize(k))
            }
        }
    }

    @Test fun rollSizeIsDeterministicForASeed() {
        val a = (1..20).map { RiftLeap.rollSize(50, Random(42)) }
        val b = (1..20).map { RiftLeap.rollSize(50, Random(42)) }
        assertEquals(a, b)
        assertTrue(a.all { it in 15..150 && RiftLeap.isValidSize(it) })
        assertEquals(listOf(15), (1..12).map { RiftLeap.rollSize(15, Random(it.toLong())) }.distinct())
    }

    @Test fun toastLabel() {
        assertEquals("RIFT LEAP +15", RiftLeap.toast(15))
        assertEquals("RIFT LEAP +22", RiftLeap.toast(22, 22))
        assertEquals("RARE RIFT LEAP +50", RiftLeap.toast(50, 50))
        assertEquals("LUCKY RIFT LEAP +130", RiftLeap.toast(130, 130))
        // Tier from the size rolled, number from the waves actually jumped (clamped at wave 20,000).
        assertEquals("LUCKY RIFT LEAP +9", RiftLeap.toast(9, 140))
        assertEquals("RARE RIFT LEAP +3", RiftLeap.toast(3, 47))
    }

    private fun engine(unlocked: Boolean, start: Int, forceLeap: Boolean?, forceSize: Int? = null, setup: SaveData.() -> Unit = {}): GameEngine {
        val s = SaveData().apply {
            if (unlocked) {
                research[ResearchProject.CHRONO_LEAP.saveKey] = 100
                research[ResearchProject.RIFT_ODDS.saveKey] = 100
            }
            setup()
        }
        return GameEngine(s, AncientLoadout.NONE, 1.0, startWave = start, seed = 7).also {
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
        // Wave-end rewards match playing 7..12 without a boss kill; skipped waves also pay ordinary mob-kill loot.
        val (lootE, lootC) = skippedLoot(8..12, 1.0, 1.0)
        assertEquals(seq.runEmber + lootE, leap.runEmber, 1e-6)
        assertEquals(seq.cash + lootC, leap.cash, 1e-6)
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
        val (lootE2, _) = skippedLoot(8..9, 1.0, 1.0)
        assertEquals(seq2.runEmber + lootE2, leap.runEmber, 1e-6)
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

    /** Stage 1 Cash multiplier. */
    private val STAGE1_CASH = StageDefinitions.get(1).bountyMult

    /** Ordinary mob-kill Ember and Cash of skipped waves [waves] at the given Ember Gain / Tribute multipliers. */
    private fun skippedLoot(waves: IntRange, emberGain: Double, tribute: Double, enhancement: Int = 0): Pair<Double, Double> {
        var e = 0.0; var c = 0.0
        for (w in waves) {
            val u = RiftLeap.ordinaryMobKillUnits(w)
            e += WaveRules.bountyScale(w) * u * emberGain
            c += WaveRules.cashScale(w) * u * STAGE1_CASH * tribute
        }
        return e to c
    }

    private fun waveEnd(waves: IntRange): Pair<Double, Double> {
        var e = 0.0; var c = 0.0
        for (w in waves) {
            e += WaveRules.bountyScale(w) * 4 + if (w % 5 == 0) 1.0 else 0.0
            c += WaveRules.cashScale(w) * 3 * STAGE1_CASH
        }
        return e to c
    }

    @Test fun skippedWavesInEveryTierPayFullNormalCashAndEmberIncludingMobKills() {
        val tributeL = 300
        val emberGainL = 300
        val tribute = Upgrade.TRIBUTE.value(tributeL)
        val emberGain = Upgrade.BOUNTY_GAIN.value(emberGainL)
        assertTrue(tribute > 1.0 && emberGain > 1.0)
        for (size in listOf(20, 55, 140)) {
            val start = 300
            val plain = engine(unlocked = true, start = start, forceLeap = true, forceSize = size)
            val boosted = engine(unlocked = true, start = start, forceLeap = true, forceSize = size) {
                workshop[Upgrade.TRIBUTE.saveKey] = tributeL
                workshop[Upgrade.BOUNTY_GAIN.saveKey] = emberGainL
            }
            val base = engine(unlocked = true, start = start, forceLeap = false)
            plain.debugFinishWave(); boosted.debugFinishWave(); base.debugFinishWave()
            assertEquals("size $size", start + 1 + size, plain.wave)
            assertEquals("size $size", start + 1 + size, boosted.wave)
            val skipped = (start + 1) until (start + 1 + size)
            val (we, wc) = waveEnd(skipped)
            val (le, lc) = skippedLoot(skipped, 1.0, 1.0)
            assertTrue("mob-kill loot is a real part of the payout", le > we && lc > wc)
            // The played wave pays the same in all three; the difference is exactly the skipped waves.
            assertEquals("size $size Ember", we + le, plain.runEmber - base.runEmber, 1e-6 * (we + le))
            assertEquals("size $size Cash", wc + lc, plain.cash - base.cash, 1e-6 * (wc + lc))
            val (ble, blc) = skippedLoot(skipped, emberGain, tribute)
            var bwe = 0.0; var bwc = 0.0
            for (w in skipped) { bwe += (WaveRules.bountyScale(w) * 4 + if (w % 5 == 0) 1.0 else 0.0) * emberGain; bwc += WaveRules.cashScale(w) * 3 * STAGE1_CASH * tribute }
            assertEquals("size $size Ember with Ember Gain", bwe + ble, boosted.runEmber - base.runEmber * emberGain, 1e-6 * (bwe + ble))
            assertEquals("size $size Cash with Tribute", bwc + blc, boosted.cash - base.cash * tribute, 1e-6 * (bwc + blc))
        }
    }

    @Test fun skippedBossWavePaysOrdinaryMobLootButNoBossBountyOrDiamonds() {
        // Clear 7, leap 5: skips 8..12 including boss wave 10, lands on 13.
        val leap = engine(unlocked = true, start = 7, forceLeap = true, forceSize = 5)
        leap.debugFinishWave()
        assertEquals(13, leap.wave)
        assertEquals(0, leap.runStats.bossesKilled)
        assertEquals(0L, leap.runStats.diamondsEarned)
        val (le, _) = skippedLoot(8..12, 1.0, 1.0)
        val (we, _) = waveEnd(7..7)
        val (se, _) = waveEnd(8..12)
        assertEquals(we + se + le, leap.runEmber, 1e-6 * leap.runEmber)
    }

    @Test fun engineToastsUseTheRolledTierAndTheJumpedCount() {
        val common = engine(unlocked = true, start = 100, forceLeap = true, forceSize = 10)
        common.debugFinishWave()
        assertEquals(listOf("RIFT LEAP +10"), common.takeRiftLeapToasts())
        val rare = engine(unlocked = true, start = 100, forceLeap = true, forceSize = 50)
        rare.debugFinishWave()
        assertEquals(listOf("RARE RIFT LEAP +50"), rare.takeRiftLeapToasts())
        val lucky = engine(unlocked = true, start = 100, forceLeap = true, forceSize = 140)
        lucky.debugFinishWave()
        assertEquals(listOf("LUCKY RIFT LEAP +140"), lucky.takeRiftLeapToasts())
        // Clamped at wave 20,000: rolled 140 (lucky) but only jumped 19951..19999 = 49.
        val clamp = engine(unlocked = true, start = 19_950, forceLeap = true, forceSize = 140)
        clamp.debugFinishWave()
        assertEquals(20_000, clamp.wave)
        assertEquals(listOf("LUCKY RIFT LEAP +49"), clamp.takeRiftLeapToasts())
        assertTrue(clamp.takeRiftLeapToasts().isEmpty())
    }

    @Test fun ordinaryMobKillUnitsMatchTheSpawnRules() {
        // Wave 1: 6 mobs, all Common roster, average base Ember (Trooper 1 x 20% + Scout 1 + Crusher 1) / 3.
        assertEquals(6 * (0.2 + 1.0 + 1.0) / 3, RiftLeap.ordinaryMobKillUnits(1), 1e-9)
        for (w in listOf(10, 100, 1000, 19_000)) assertTrue(RiftLeap.ordinaryMobKillUnits(w) > 0.0)
    }

    /** Returns a fixed [0, 1) value so each CDF bin can be targeted. */
    private class FixedU(private val u: Double) : Random() {
        override fun nextBits(bitCount: Int) = error("unused")
        override fun nextDouble(): Double = u
    }
}
