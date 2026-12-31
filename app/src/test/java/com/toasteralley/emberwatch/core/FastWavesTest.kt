package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Wave timing: normal walking speed at 26 s to 13 s spawn windows, live-mob capacity never below 301, full waves at Wave Tempo L0 and L25. */
class FastWavesTest {
    private fun save(tempo: Int) = SaveData().apply { if (tempo > 0) research[ResearchProject.WAVE_TEMPO.saveKey] = tempo }

    private fun engine(tempo: Int, stage: Int = 1, wave: Int = 1) =
        GameEngine(save(tempo), AncientLoadout.NONE, 1.0, stage = stage, startWave = wave, seed = 9, godMode = true).also { it.debugJumpToWave(wave) }

    @Test fun walkingSpeedIsFourOverWaveSeconds() {
        assertEquals(1f, WaveTempo.walkSpeedMultiplier(4f), 0f)
        assertEquals(4f / 3f, WaveTempo.walkSpeedMultiplier(3f), 1e-6f)
        assertEquals(2f, WaveTempo.walkSpeedMultiplier(2f), 1e-6f)
        assertEquals(1f, engine(0).walkSpeedMultiplier, 0f)
        assertEquals(1f, engine(25).walkSpeedMultiplier, 0f)
        assertEquals(1f, WaveTempo.walkSpeedMultiplier(26f), 0f)
        assertEquals(1f, WaveTempo.walkSpeedMultiplier(13f), 0f)
    }

    @Test fun mobsCrossAtNormalSpeedAtEveryWaveTempoLevel() {
        fun crossing(tempo: Int, shape: MobShape): Int {
            val e = engine(tempo, wave = 500)
            e.mobs.clear()
            val m = e.spawnMob(shape)
            var steps = 0
            // Pin the spawn wave so Momentum's speed ramp (tested in MomentumMassTest) does not change this Wave Tempo timing.
            // Other wave spawns are cleared so a Sovereign Warlord Haste-Core field cannot speed the measured mob up.
            while (!m.engaged && steps < 60 * 120) { m.hp = 1e300; m.inheritedSpawnWave = e.wave + 1; e.step(); e.mobs.retainAll { it === m }; steps++ }
            return steps
        }
        for (shape in listOf(MobShape.NONAGON, MobShape.ELLIPSE, MobShape.OCTAGON)) {
            val c4 = crossing(0, shape)
            val c2 = crossing(25, shape)
            assertEquals(shape.name, 1.0, c4.toDouble() / c2, 0.03)
        }
        assertEquals(579.0, crossing(0, MobShape.NONAGON).toDouble(), 3.0)   // bigger Legendary radius reaches the tower a few steps sooner   // 9.48 s measured, a few steps of tolerance
    }

    @Test fun capacityFollowsTheMeasuredCrossingTime() {
        assertEquals(301, WaveTempo.liveMobCapacity(4f))
        assertEquals(301, WaveTempo.liveMobCapacity(3f))
        assertEquals(301, WaveTempo.liveMobCapacity(2f))
        assertEquals(301, engine(0).liveMobCap)
        assertEquals(301, engine(25, stage = 5).liveMobCap)
        assertEquals(500, GameEngine.MAX_MOBS)
        assertEquals(100, WaveRules.MOB_COUNT_MAX)
        assertEquals(100, WaveRules.mobCount(500))
    }

    class SpawnReport(val perWave: Map<Int, Int>, val peak: Int, val peakBefore: Map<Int, Int>, val spawned: Int)

    /**
     * Wave spawns per wave (bosses included, split children excluded), counted by each mob's own wave ([Mob.statWave]),
     * the peak live count, the peak live count seen before each wave started, and total spawns.
     */
    private fun spawnsPerWave(tempo: Int, stage: Int, startWave: Int, waves: Int, killAll: Boolean): SpawnReport {
        val e = engine(tempo, stage = stage, wave = startWave)
        e.mobs.clear()
        val seen = java.util.IdentityHashMap<Mob, Boolean>()
        val perWave = HashMap<Int, Int>()
        var peak = 0
        val steps = (waves * e.waveDurationSeconds * 60).toInt() + 2
        val peakBefore = HashMap<Int, Int>()
        var lastWave = e.wave
        var liveBefore = e.mobs.size
        repeat(steps) {
            e.step()
            if (e.wave != lastWave) { peakBefore[e.wave] = liveBefore; lastWave = e.wave }
            for (m in e.mobs) if (seen.put(m, true) == null && !m.isChild && !m.isBoss) perWave[m.statWave] = (perWave[m.statWave] ?: 0) + 1
            peak = maxOf(peak, e.mobs.size)
            if (killAll) e.mobs.clear() else for (m in e.mobs) { m.hp = 1e300; m.shield = 0.0 }
            liveBefore = e.mobs.size
        }
        return SpawnReport(perWave, peak, peakBefore, seen.size)
    }

    @Test fun fullWavesSpawnAtTempoZeroAndTwentyFiveOnEveryStage() {
        val report = StringBuilder()
        for (tempo in listOf(0, 25)) for (stage in 1..5) for (start in listOf(1, 100, 500, 5000)) {
            // Strong tower: everything dies at once, so nothing blocks spawning.
            val strong = spawnsPerWave(tempo, stage, start, 6, killAll = true)
            // Weak tower: nothing dies, mobs pile up at the tower.
            val weak = spawnsPerWave(tempo, stage, start, 6, killAll = false)
            report.append("tempo=").append(tempo).append(" stage=").append(stage).append(" start=").append(start)
                .append(" strong=").append((start until start + 5).map { strong.perWave[it] ?: 0 })
                .append(" weak=").append((start until start + 5).map { weak.perWave[it] ?: 0 })
                .append(" weakLiveBefore=").append((start until start + 5).map { weak.peakBefore[it] ?: 0 })
                .append(" expected=").append((start until start + 5).map { WaveRules.mobCount(it) })
                .append(" weakPeak=").append(weak.peak).append('\n')
            for (w in start until start + 5) {
                val exp = WaveRules.mobCount(w)
                val got = strong.perWave[w] ?: 0
                assertTrue(report.toString() + "strong tempo=" + tempo + " stage=" + stage + " wave=" + w + " spawned=" + got + " expected=" + exp, got >= exp)
                // Weak tower: a full wave is required only while the screen had room for it when the wave began.
                val before = weak.peakBefore[w] ?: 0
                if (before + exp <= 301) {
                    val wg = weak.perWave[w] ?: 0
                    assertTrue(report.toString() + "weak tempo=" + tempo + " stage=" + stage + " wave=" + w + " spawned=" + wg + " expected=" + exp, wg >= exp)
                }
            }
            assertTrue(report.toString() + "peak " + weak.peak + " over cap", weak.peak <= 301)
        }
        println(report)
        java.io.File("/workspace/emberwatch-notes/fastwaves/spawns.txt").writeText(report.toString())
    }

    @Test fun repulsePushDistanceIsNotScaledByWaveLength() {
        val a = engine(0, wave = 500)
        val b = engine(25, wave = 500)
        val ma = a.spawnMob(MobShape.ELLIPSE, 0.5f, 1.0f)
        val mb = b.spawnMob(MobShape.ELLIPSE, 0.5f, 1.0f)
        val da = hypot(ma.x - a.towerX, ma.y - a.towerY)
        val db = hypot(mb.x - b.towerX, mb.y - b.towerY)
        a.knockBack(ma, 0.1f); b.knockBack(mb, 0.1f)
        val pa = hypot(ma.x - a.towerX, ma.y - a.towerY) - da
        val pb = hypot(mb.x - b.towerX, mb.y - b.towerY) - db
        assertEquals(pa, pb, 1e-6f)
    }
}
