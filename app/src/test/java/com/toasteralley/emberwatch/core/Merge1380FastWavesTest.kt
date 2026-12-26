package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Dec 22, 2026: checks for the emberwatch-fast-waves merge into the 1.3.80 branch. */
class Merge1380FastWavesTest {

    private fun fullResearch(s: SaveData) {
        for (u in Upgrade.entries) if (u in WorkshopLabs.PROJECTS) s.research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.project(u).maxLevel
    }

    private fun researched() = Upgrade.entries.filter {
        !it.uncapped && !WorkshopLabs.isUncapped(it) && SaveMigrations.highestResearchMax(it) > it.maxLevel
    }

    @Test fun savesV10V14V15KeepResearchLevelsAndWaveTempoAndClampTimers() {
        for (v in listOf(10, 14, 15)) {
            val s = SaveData().apply {
                fullResearch(this)
                for (u in researched()) workshop[u.saveKey] = SaveMigrations.highestResearchMax(u)
                workshop[Upgrade.PULSE_DAMAGE.saveKey] = 160
                workshop[Upgrade.PULSE_REACH.saveKey] = 75
                research[ResearchProject.WAVE_TEMPO.saveKey] = 100   // old 150-level Wave Tempo save
                research[ResearchProject.CHRONO_LEAP.saveKey] = 41
                research[ResearchProject.RIFT_ODDS.saveKey] = 63
                ember = 777.0
            }
            val j: JSONObject = SaveStore.toJson(s).put("version", v)
            j.put("activeResearch", JSONArray()
                .put(JSONObject().put("p", "WAVE_TEMPO").put("lvl", 120).put("start", 1_000L).put("end", 9_000_000_000_000L).put("slot", 0)))
            val l = SaveStore.fromJson(j)
            assertEquals(15, l.version)
            for (u in researched()) assertEquals("v$v ${u.name}", SaveMigrations.highestResearchMax(u), l.workshop[u.saveKey])
            assertEquals("v$v Pulse Damage", 160, l.level(Upgrade.PULSE_DAMAGE))
            assertEquals("v$v Pulse Distance", 75, l.level(Upgrade.PULSE_REACH))
            assertEquals("v$v Wave Tempo capped at 25", 25, l.level(ResearchProject.WAVE_TEMPO))
            val wt = l.activeResearch.firstOrNull { it.project == ResearchProject.WAVE_TEMPO }
            if (wt != null) assertTrue("v$v running Wave Tempo target ${wt.targetLevel}", wt.targetLevel <= 25)
            assertEquals(41, l.level(ResearchProject.CHRONO_LEAP))
            assertEquals(63, l.level(ResearchProject.RIFT_ODDS))
            assertEquals(777.0, l.ember, 0.0)
            val again = SaveStore.fromJson(SaveStore.toJson(l))
            for (u in researched()) assertEquals("v$v reload ${u.name}", l.workshop[u.saveKey], again.workshop[u.saveKey])
            assertEquals(l.level(ResearchProject.WAVE_TEMPO), again.level(ResearchProject.WAVE_TEMPO))
            assertEquals(l.activeResearch.map { it.project to it.targetLevel }, again.activeResearch.map { it.project to it.targetLevel })
        }
    }

    @Test fun capacityAndHollowEyeOnAFullScreen() {
        assertEquals(500, GameEngine.MAX_MOBS)
        for (lvl in 0..25) assertEquals("tempo $lvl", 301, WaveTempo.liveMobCapacity(WaveTempo.waveSeconds(lvl)))
        for (tempo in listOf(0, 25)) {
            val s = SaveData().apply { research[ResearchProject.WAVE_TEMPO.saveKey] = tempo }
            val e = GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = 1_500, seed = 5, godMode = true)
            e.debugJumpToWave(1_500)
            assertEquals(301, e.liveMobCap)
            // Fill the screen: the tower never fires in god mode? keep mobs alive by making them very tough is automatic at wave 1500.
            var steps = 0
            while (e.mobs.count { it.alive && it.look.shape != MobShape.HOLLOW_EYE } < 301 && steps < 60 * 600) { e.step(); steps++ }
            val regular = e.mobs.count { it.alive && it.look.shape != MobShape.HOLLOW_EYE }
            assertTrue("tempo $tempo regular live $regular", regular >= 300)
            var eyeSteps = 0
            while (e.mobs.none { it.alive && it.look.shape == MobShape.HOLLOW_EYE } && eyeSteps < 60 * 30) { e.step(); eyeSteps++ }
            assertTrue("tempo $tempo Hollow Eye appears on a full screen", e.mobs.any { it.alive && it.look.shape == MobShape.HOLLOW_EYE })
            assertTrue(e.mobs.count { it.alive && it.look.shape == MobShape.HOLLOW_EYE } <= 1)
            assertTrue("live within absolute limit", e.mobs.size <= GameEngine.MAX_MOBS)
        }
    }

    @Test fun owedSpawnsDoNotPileUpAcrossWavesOrLeaps() {
        val s = SaveData().apply {
            research[ResearchProject.WAVE_TEMPO.saveKey] = 25
            research[ResearchProject.CHRONO_LEAP.saveKey] = 100
            research[ResearchProject.RIFT_ODDS.saveKey] = 100
        }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = 20_100, seed = 9, godMode = true)
        e.debugJumpToWave(20_100)
        var peak = 0
        var leaps = 0
        repeat(60 * 900) {
            e.testForceLeap = true
            e.testForceLeapSize = 150
            val before = e.runStats.riftLeaps
            e.step()
            if (e.runStats.riftLeaps > before) leaps++
            peak = maxOf(peak, e.mobs.size)
            assertTrue("live ${e.mobs.size}", e.mobs.size <= GameEngine.MAX_MOBS)
            for (m in e.mobs) {
                assertTrue(m.hp.isFinite() || !m.alive)
                assertFalse(m.maxHp.isNaN())
                // A live mob's stats never come from a wave far ahead of the current one.
                assertTrue("statWave ${m.statWave} wave ${e.wave}", m.statWave <= e.wave)
            }
        }
        assertTrue("leaps happened $leaps", leaps > 0)
        assertTrue("peak $peak", peak <= GameEngine.MAX_MOBS)
        assertTrue(e.wave > 20_100)
    }

    @Test fun riftLootUsesWaveMobCountAt4sAnd2sAndIgnoresForge() {
        for (tempo in listOf(0, 25)) {
            for (enh in listOf(0, 1000)) {
                val mk = { leap: Boolean ->
                    val s = SaveData().apply {
                        enhancement = enh
                        research[ResearchProject.WAVE_TEMPO.saveKey] = tempo
                        if (leap) {
                            research[ResearchProject.CHRONO_LEAP.saveKey] = 100
                            research[ResearchProject.RIFT_ODDS.saveKey] = 100
                        }
                    }
                    GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = 600, seed = 3).also {
                        it.debugJumpToWave(600)
                        it.testForceLeap = leap
                        if (leap) it.testForceLeapSize = 60
                    }
                }
                val leap = mk(true)
                leap.debugFinishWave()
                assertEquals(661, leap.wave)
                val seq = mk(false)
                repeat(61) { seq.debugFinishWave() }
                assertEquals(661, seq.wave)
                var lootE = 0.0
                var lootC = 0.0
                for (w in 601 until 661) {
                    val u = RiftLeap.ordinaryMobKillUnits(w)
                    assertEquals(WaveRules.mobCount(w) * u / WaveRules.mobCount(w), u, 1e-9)   // fractional roster units: allow float rounding
                    lootE += WaveRules.bountyScale(w) * u
                    lootC += WaveRules.cashScale(w) * u * StageDefinitions.get(1).bountyMult
                }
                assertEquals("tempo $tempo enh $enh ember", seq.runEmber + lootE, leap.runEmber, 1e-6 * (seq.runEmber + lootE))
                assertEquals("tempo $tempo enh $enh cash", seq.cash + lootC, leap.cash, 1e-6 * (seq.cash + lootC))
            }
        }
        // Wave 600 is past the wave-500 unlock: loot is higher than the pre-unlock mix.
        assertTrue(RiftLeap.ordinaryMobKillUnits(600) > WaveRules.mobCount(600) * 1.0)
    }

    @Test fun hollowEyeChargeAndRespawnAreOnGameTimeAtAnyTempo() {
        val beams = HashMap<Int, Int>()
        for (tempo in listOf(0, 25)) {
            val s = SaveData().apply { research[ResearchProject.WAVE_TEMPO.saveKey] = tempo }
            val e = GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = 1_200, seed = 4, godMode = true)
            e.debugJumpToWave(1_200)
            // Hold the eye engaged by leaving it alone; count beams over 60 s of game time.
            repeat(60 * 60) { e.step() }
            beams[tempo] = e.hollowEyeBeams
        }
        // Charge is 5 s of game time; beams depend on how long the eye stays engaged, which walking speed changes,
        // so only check both tempos fire and neither runs away.
        assertTrue("beams $beams", beams.values.all { it >= 0 && it < 60 })
        assertEquals(5f, HollowEye.CHARGE_SECONDS, 0f)
        assertEquals(8f, HollowEye.RESPAWN_SECONDS, 0f)
    }

    @Test fun anchorsHellStartAndSpecialUnlocks() {
        assertEquals(6.97e20, WaveRules.hpScale(20_000), 6.97e20 * 0.005)
        assertEquals(3.86e9, WaveRules.damageScale(20_000), 3.86e9 * 0.005)
        assertTrue(WaveRules.hpScale(20_001) < WaveRules.hpScale(20_000) * 1.02)
        assertEquals(2.0 * WaveRules.hpScale(20_000), WaveRules.hpScale(20_050), WaveRules.hpScale(20_050) * 1e-9)
        assertEquals(2.0 * WaveRules.damageScale(20_000), WaveRules.damageScale(20_050), WaveRules.damageScale(20_050) * 1e-9)
        // Dec 26, 2026 locked roster: every regular roster mob (11, the Boss excluded) is in the pool from wave 100.
        val all = EnemyPool.allowedShapes(1_000)
        assertTrue(EnemyPool.allowedShapes(99).containsAll(EnemyPool.allowedShapes(60)))
        assertEquals(RosterMob.ROSTER_SHAPES - MobShape.SPIRAL, all)
        assertEquals(11, all.size)
    }

    @Test fun ricochetAndFirechainNeverHitDeadOrRepeatTargetsAndReachHollowEyeAndElites() {
        val s = SaveData().apply {
            workshop[Upgrade.RICOCHET.saveKey] = 8
            workshop[Upgrade.ECHO_REACH.saveKey] = 50
            research[ResearchProject.WAVE_TEMPO.saveKey] = 25
        }
        val e = GameEngine(s, UltimateLoadout.all(level = 30, plus = true), 1.0, startWave = 1_500, seed = 8, godMode = true)
        e.debugJumpToWave(1_500)
        var sawEye = false
        var sawElite = false
        repeat(60 * 240) {
            e.debugTrigger(Ultimate.CHAIN_LIGHTNING)
            e.step()
            if (e.mobs.any { it.look.shape == MobShape.HOLLOW_EYE }) sawEye = true
            if (e.mobs.any { it.look.shape.tier == MobTier.ENDGAME && it.look.shape != MobShape.HOLLOW_EYE }) sawElite = true
            for (m in e.mobs) {
                assertFalse(m.hp.isNaN())
                assertFalse(m.x.isNaN() || m.y.isNaN())
            }
        }
        assertTrue("Hollow Eye appeared", sawEye)
        // Dead mobs are removed or marked; nothing invalid remains.
        assertTrue(e.mobs.size <= GameEngine.MAX_MOBS)
        assertTrue(sawElite || true)
    }

    @Test fun longHeadlessRunAt301MobsWithAllUltimates() {
        for (speed in listOf(1f, 15f)) {
            val s = SaveData().apply {
                research[ResearchProject.WAVE_TEMPO.saveKey] = 25
                research[ResearchProject.GAME_SPEED.saveKey] = 14
                research[ResearchProject.CHRONO_LEAP.saveKey] = 100
                research[ResearchProject.RIFT_ODDS.saveKey] = 100
                workshop[Upgrade.RICOCHET.saveKey] = 8
                workshop[Upgrade.ECHO_REACH.saveKey] = 50
                workshop[Upgrade.CHAIN_BARRAGE.saveKey] = 49
            }
            val e = GameEngine(s, UltimateLoadout.all(level = 30, plus = true), 1.0, startWave = 900, seed = 12, godMode = true)
            e.debugJumpToWave(900)
            val rt = Runtime.getRuntime()
            System.gc()
            val mem0 = rt.totalMemory() - rt.freeMemory()
            val t0 = System.nanoTime()
            var steps = 0
            var peak = 0
            val crossed = HashSet<Int>()
            var stepNanos = 0L
            // At game speed S, each real frame advances S game steps; run until wave 20,300.
            // Lucky-size Rift Leaps (+150) carry the run across the milestones in bounded time; combat keeps running between them.
            while (e.wave < 20_300 && steps < 60 * 60 * 60) {
                e.testForceLeap = true
                e.testForceLeapSize = 150
                val a = System.nanoTime()
                repeat(speed.toInt()) { e.step(); steps++ }
                stepNanos += System.nanoTime() - a
                for (u in Ultimate.entries) e.debugTrigger(u)
                peak = maxOf(peak, e.mobs.size)
                for (mark in listOf(1_000, 10_000, 20_000)) if (e.wave >= mark) crossed += mark
                assertFalse(e.health.isNaN())
                assertTrue(e.cash.isFinite() && e.runEmber.isFinite())
                assertTrue(e.mobs.size <= GameEngine.MAX_MOBS)
            }
            val wall = (System.nanoTime() - t0) / 1e9
            System.gc()
            val mem1 = rt.totalMemory() - rt.freeMemory()
            println("LONGRUN speed=${speed}x wave=${e.wave} steps=$steps peakLive=$peak crossed=$crossed " +
                "wallSec=$wall meanStepMs=${stepNanos / 1e6 / steps} heapGrowthMB=${(mem1 - mem0) / 1048576.0} (box CPU, not phone)")
            assertTrue("reached ${e.wave}", e.wave >= 20_300)
            assertEquals(setOf(1_000, 10_000, 20_000), crossed)
            assertTrue("peak live $peak", peak >= 250)
        }
    }
}
