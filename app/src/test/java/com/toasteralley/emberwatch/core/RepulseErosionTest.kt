package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Repulse erosion (Dec 22, 2026): Workshop part 1.0 through wave 10,000, linear to 0.2 at 50,000, flat after; Research never erodes. */
class RepulseErosionTest {
    private val waves = listOf(10_000, 15_000, 20_000, 25_000, 50_000, 80_000)

    private fun save(ws: Boolean, rs: Boolean) = SaveData().apply {
        if (ws) workshop[Upgrade.REPULSE.saveKey] = Upgrade.REPULSE.maxLevel
        if (rs) research[ResearchProject.REPULSE_EXT.saveKey] = 10
    }

    private fun engine(stage: Int, wave: Int, workshop: Boolean, research: Boolean) =
        GameEngine(save(workshop, research), UltimateLoadout.NONE, 1.0, stage = stage, startWave = wave, seed = 11, godMode = true)

    @Test fun shareCurve() {
        assertEquals(1.0, WaveRules.repulseWorkshopShare(1), 0.0)
        assertEquals(1.0, WaveRules.repulseWorkshopShare(10_000), 0.0)
        assertEquals(0.9, WaveRules.repulseWorkshopShare(15_000), 1e-12)
        assertEquals(0.8, WaveRules.repulseWorkshopShare(20_000), 1e-12)
        assertEquals(0.7, WaveRules.repulseWorkshopShare(25_000), 1e-12)
        assertEquals(0.2, WaveRules.repulseWorkshopShare(50_000), 1e-12)
        assertEquals(0.2, WaveRules.repulseWorkshopShare(90_000), 0.0)
    }

    @Test fun chanceAtTheSpecPointsOnEveryStage() {
        val noResearch = listOf(0.50, 0.45, 0.40, 0.35, 0.10, 0.10)
        val maxed = listOf(0.60, 0.55, 0.50, 0.45, 0.20, 0.20)
        for (stage in 1..5) for ((i, w) in waves.withIndex()) {
            val a = engine(stage, w, workshop = true, research = false)
            val b = engine(stage, w, workshop = true, research = true)
            println("EROSION stage " + stage + " wave " + w + " noResearch=" + a.repulseChanceAtWave() + " maxed=" + b.repulseChanceAtWave())
            assertEquals("stage " + stage + " wave " + w + " no research", noResearch[i], a.repulseChanceAtWave(), 1e-9)
            assertEquals("stage " + stage + " wave " + w + " maxed", maxed[i], b.repulseChanceAtWave(), 1e-9)
            assertEquals(0.50, a.stats.knockbackChance, 1e-9)
            assertEquals(0.60, b.stats.knockbackChance, 1e-9)
        }
        for (stage in 1..5) {
            assertEquals(0.50, engine(stage, 1, true, false).repulseChanceAtWave(), 1e-9)
            assertEquals(0.60, engine(stage, 5_000, true, true).repulseChanceAtWave(), 1e-9)
        }
    }

    private fun pushShare(e: GameEngine, shape: MobShape?, n: Int): Double {
        var pushed = 0
        repeat(n) {
            val m = if (shape == null) e.spawnBoss() else e.spawnMob(shape, 0.5f, 0.3f)
            m.hp = 1e300; m.shield = 0.0
            val x0 = m.x; val y0 = m.y
            e.hit(m, 1.0, HitSource.TOWER, DamageKind.TOWER, 0, 1)
            if (m.x != x0 || m.y != y0) pushed++
            e.mobs.clear()
        }
        return pushed.toDouble() / n
    }

    @Test fun livePushesFollowTheErodedChanceForPlainMobsElitesAndTheBoss() {
        for (stage in 1..5) for (w in listOf(10_000, 25_000, 50_000)) {
            val e = engine(stage, w, workshop = true, research = true)
            val p = e.repulseChanceAtWave()
            for ((shape, negate) in listOf<Pair<MobShape?, Double>>(MobShape.ELLIPSE to 0.0, MobShape.NONAGON to 0.15,
                MobShape.YIN_YANG to 0.30, null to 0.0)) {
                val share = pushShare(e, shape, if (shape == null) 12_000 else 30_000)
                val expected = p * (1 - negate)
                println("EROSION PUSH stage " + stage + " wave " + w + " " + (shape?.label ?: "Boss") + " share=" + share + " expected=" + expected)
                assertEquals("stage " + stage + " wave " + w + " " + (shape?.label ?: "Boss"), expected, share, 0.015)
            }
        }
    }
}
