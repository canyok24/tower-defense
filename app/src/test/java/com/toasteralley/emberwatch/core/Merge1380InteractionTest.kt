package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Dec 22, 2026: interactions between the merged Hell Mode branch (wave-based special mobs, elite tiers,
 * Hollow Eye, Pulse split, Impact removal, save v15) and the Rift Leap tier rework and Chain Barrage price.
 */
class Merge1380InteractionTest {

    /** Independent copy of the spawn rules: expected bounty multiplier of one wave-mob spawn on wave [w]. */
    private fun expectedBountyPerSpawn(w: Int): Double {
        // Dec 26, 2026 locked roster and base Ember drop table (expected value; Trooper 1 x 20%).
        val allowed = EnemyPool.allowedRosterTiers(w)
        val weights = WaveRules.rosterTierWeights(w).filter { (t, v) -> v > 0 && t in allowed }
            .ifEmpty { mapOf(RosterTier.COMMON to 1.0) }
        val total = weights.values.sum()
        var avg = 0.0
        for ((tier, weight) in weights) {
            val pool = RosterMob.pool(tier)
            var tierAvg = 0.0
            for (mob in pool) {
                val prof = WaveRules.veteran(MobProfiles.of(mob.shape), w)
                tierAvg += mob.baseEmber * mob.dropChance * (if (prof.splits) 1.6 else 1.0)
            }
            avg += weight / total * tierAvg / pool.size
        }
        return avg
    }

    @Test fun skippedWaveLootFollowsTheWaveBasedSpecialMobMix() {
        // Roster tiers arrive by wave: Advanced 25, Elite 60, Legendary 100.
        assertEquals(setOf(RosterTier.COMMON), EnemyPool.allowedRosterTiers(24))
        assertTrue(RosterTier.ADVANCED in EnemyPool.allowedRosterTiers(25))
        assertTrue(RosterTier.ELITE in EnemyPool.allowedRosterTiers(60))
        assertTrue(RosterTier.LEGENDARY in EnemyPool.allowedRosterTiers(100))
        for (w in listOf(1, 100, 499, 500, 600, 749, 750, 899, 900, 1_000, 5_000, 19_999, 20_000, 20_100, 50_000)) {
            assertEquals("wave $w", WaveRules.mobCount(w) * expectedBountyPerSpawn(w), RiftLeap.ordinaryMobKillUnits(w), 1e-9)
        }
        // The mix really changes at each unlock step, so the loot follows it.
        for (w in listOf(25, 60, 100)) {
            assertTrue("unlock at $w changes the average", expectedBountyPerSpawn(w) != expectedBountyPerSpawn(w - 1))
        }
        // Hollow Eye is never in the normal spawn pool, so it is not part of the average.
        assertFalse(MobShape.HOLLOW_EYE in MobShape.SPAWNABLE)
    }

    @Test fun skippedWaveLootMatchesSampledSpawns() {
        val rng = Random(1380)
        for (w in listOf(300, 520, 800, 950, 1_200, 20_050)) {
            val n = 200_000
            var sum = 0.0
            repeat(n) {
                val shape = WaveRules.pickShape(w, rng)
                val prof = WaveRules.veteran(MobProfiles.of(shape), w)
                // Dec 26, 2026 roster base Ember drop table (expected value; Trooper 1 x 20%), not the old profile bounty.
                val mob = RosterMob.of(shape)
                sum += (if (mob != null) mob.baseEmber * mob.dropChance else prof.bounty) * (if (prof.splits) 1.6 else 1.0)
            }
            val sampled = WaveRules.mobCount(w) * sum / n
            val units = RiftLeap.ordinaryMobKillUnits(w)
            assertEquals("wave $w sampled $sampled vs units $units", sampled, units, sampled * 0.02)
        }
    }

    private fun leapEngine(start: Int, size: Int, setup: SaveData.() -> Unit = {}): GameEngine {
        val s = SaveData().apply {
            research[ResearchProject.CHRONO_LEAP.saveKey] = 100
            research[ResearchProject.RIFT_ODDS.saveKey] = 100
            setup()
        }
        return GameEngine(s, AncientLoadout.NONE, 1.0, startWave = start, seed = 7).also {
            it.testForceLeap = true
            it.testForceLeapSize = size
        }
    }

    @Test fun leapAcrossTheSpecialMobUnlocksAndHollowEyeStartPaysTheNewMix() {
        for ((start, size) in listOf(470 to 60, 720 to 60, 880 to 60, 990 to 60, 1_100 to 150)) {
            val seqSave = SaveData()
            val seq = GameEngine(seqSave, AncientLoadout.NONE, 1.0, startWave = start, seed = 7).also { it.testForceLeap = false }
            repeat(size + 1) { seq.debugFinishWave() }
            val leap = leapEngine(start, size)
            leap.debugFinishWave()
            val land = start + 1 + size
            assertEquals("land from $start", land, leap.wave)
            var lootE = 0.0
            var lootC = 0.0
            for (w in (start + 1) until land) {
                val u = WaveRules.mobCount(w) * expectedBountyPerSpawn(w)
                lootE += WaveRules.bountyScale(w) * u
                lootC += WaveRules.cashScale(w) * u * StageDefinitions.get(1).bountyMult
            }
            assertEquals("ember from $start", seq.runEmber + lootE, leap.runEmber, 1e-6 * (seq.runEmber + lootE))
            assertEquals("cash from $start", seq.cash + lootC, leap.cash, 1e-6 * (seq.cash + lootC))
        }
    }

    @Test fun leapsPastWave20000StayFiniteAndFast() {
        for (start in listOf(20_000, 20_001, 50_000, 67_000, 1_000_000, Int.MAX_VALUE - 1_000)) {
            val t0 = System.nanoTime()
            val e = leapEngine(start, 150)
            e.debugFinishWave()
            val ms = (System.nanoTime() - t0) / 1e6
            assertEquals(start + 151, e.wave)
            assertEquals(150, e.runStats.wavesLeapt)
            assertTrue("ember finite at $start: ${e.runEmber}", e.runEmber.isFinite() && e.runEmber > 0.0)
            assertTrue("cash finite at $start: ${e.cash}", e.cash.isFinite() && e.cash > 0.0)
            assertTrue("leap at $start took $ms ms", ms < 5_000)
            assertTrue(RiftLeap.ordinaryMobKillUnits(start).isFinite())
        }
        // Stage 1 wave 20,000 anchors are unchanged.
        assertEquals(6.97e20, WaveRules.hpScale(20_000), 6.97e20 * 0.005)
        assertEquals(3.86e9, WaveRules.damageScale(20_000), 3.86e9 * 0.005)
        // Hell doubling continues past it.
        assertEquals(2.0 * WaveRules.hpScale(20_000), WaveRules.hpScale(20_050), WaveRules.hpScale(20_050) * 1e-9)
    }

    @Test fun researchTotalsCodexAndSaveVersion() {
        assertEquals(15, SaveData.CURRENT_VERSION)
        assertEquals(21, Stats.CODEX_SIZE)
        assertEquals(21, MobShape.entries.size)
        val live = ResearchProject.entries.filter { !it.isRetired }
        assertTrue(ResearchProject.PULSE_EXT.isRetired)
        assertTrue(ResearchProject.IMPACT_EXT.isRetired)
        assertFalse(ResearchProject.PULSE_DAMAGE_EXT.isRetired)
        assertEquals(86, live.size)   // +6 Blessings Research Bay lines
        assertEquals(11_807, live.sumOf { it.maxLevel })   // +44 from the six Blessings lines
        // Rift Leap and Chain Barrage lines untouched by the Hell branch.
        assertEquals(100, ResearchProject.CHRONO_LEAP.maxLevel)
        assertEquals(100, ResearchProject.RIFT_ODDS.maxLevel)
    }

    @Test fun v14SaveWithImpactPulseRiftOddsChronoLeapAndChainBarrageKeepsEverything() {
        val base = SaveData().apply {
            ember = 98_765.0
            diamonds = 321
            mithril = 45
            enhancement = 12
            workshop[Upgrade.IMPACT.saveKey] = 37
            workshop[Upgrade.PULSE.saveKey] = 120
            workshop[Upgrade.PULSE_REACH.saveKey] = 30
            workshop[Upgrade.REPULSE.saveKey] = 44
            workshop[Upgrade.CHAIN_BARRAGE.saveKey] = 45
            workshop[Upgrade.DAMAGE.saveKey] = 250
            research[ResearchProject.IMPACT_EXT.saveKey] = 5
            research[ResearchProject.PULSE_EXT.saveKey] = 7
            research[ResearchProject.PULSE_REACH_EXT.saveKey] = 8
            research[ResearchProject.RIFT_ODDS.saveKey] = 63
            research[ResearchProject.CHRONO_LEAP.saveKey] = 41
            research[ResearchProject.CHAIN_BARRAGE_EXT.saveKey] = 9
            stageBestWave[1] = 12_345
            stageBestWave[3] = 2_000
        }
        val j: JSONObject = SaveStore.toJson(base).put("version", 14)
        j.put("activeResearch", JSONArray()
            .put(JSONObject().put("p", "IMPACT_EXT").put("lvl", 6).put("start", 1_000L).put("end", 9_000_000_000_000L).put("slot", 0))
            .put(JSONObject().put("p", "PULSE_EXT").put("lvl", 8).put("start", 1_000L).put("end", 9_000_000_000_000L).put("slot", 1))
            .put(JSONObject().put("p", "CHRONO_LEAP").put("lvl", 42).put("start", 1_000L).put("end", 9_000_000_000_000L).put("slot", 2)))
        val s = SaveStore.fromJson(j)
        assertEquals(15, s.version)
        // Currencies and progress
        assertEquals(98_765.0, s.ember, 0.0)
        assertEquals(321L, s.diamonds)
        assertEquals(45L, s.mithril)
        assertEquals(12, s.enhancement)
        assertEquals(12_345, s.stageBestWave[1])
        assertEquals(2_000, s.stageBestWave[3])
        // Pulse split: old Pulse 120 -> Pulse Rate 80 and Pulse Damage 120; old Pulse Research -> Pulse Damage Research
        assertEquals(80, s.level(Upgrade.PULSE))
        assertEquals(120, s.level(Upgrade.PULSE_DAMAGE))
        assertEquals(30, s.level(Upgrade.PULSE_REACH))
        assertEquals(7, s.level(ResearchProject.PULSE_DAMAGE_EXT))
        assertEquals(0, s.level(ResearchProject.PULSE_EXT))
        assertEquals(8, s.level(ResearchProject.PULSE_REACH_EXT))
        // Impact: stored levels stay (retired, no effect, no refund); its running timer is dropped
        assertEquals(37, s.workshop[Upgrade.IMPACT.saveKey])
        assertTrue(s.activeResearch.none { it.project == ResearchProject.IMPACT_EXT })
        // Pulse Research timer follows to Pulse Damage Research
        assertTrue(s.activeResearch.any { it.project == ResearchProject.PULSE_DAMAGE_EXT && it.targetLevel == 8 })
        assertTrue(s.activeResearch.any { it.project == ResearchProject.CHRONO_LEAP && it.targetLevel == 42 })
        // Rift Leap ranks kept, derived maxima from the new tier table
        assertEquals(63, s.level(ResearchProject.RIFT_ODDS))
        assertEquals(41, s.level(ResearchProject.CHRONO_LEAP))
        assertTrue(RiftLeap.unlocked(s))
        assertEquals(RiftLeap.chance(63), 63 * 23.0 / 3000, 1e-12)
        assertTrue(RiftLeap.isValidSize(RiftLeap.maxWaves(41)))
        // Chain Barrage levels kept; new price applies only to future buys
        assertEquals(45, s.level(Upgrade.CHAIN_BARRAGE))
        assertEquals(9, s.level(ResearchProject.CHAIN_BARRAGE_EXT))
        assertEquals(44, s.level(Upgrade.REPULSE))
        assertEquals(250, s.level(Upgrade.DAMAGE))
        val t = TowerStats.resolve(s)
        assertEquals((12.0 - 0.1 * 80), t.shockPeriod, 1e-9)
        // Reloading the migrated save is stable.
        val again = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(80, again.level(Upgrade.PULSE))
        assertEquals(120, again.level(Upgrade.PULSE_DAMAGE))
        assertEquals(45, again.level(Upgrade.CHAIN_BARRAGE))
        assertEquals(63, again.level(ResearchProject.RIFT_ODDS))
        assertEquals(41, again.level(ResearchProject.CHRONO_LEAP))
        assertEquals(37, again.workshop[Upgrade.IMPACT.saveKey])
    }
}
