package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class StraightMovementTest {
    /** Distance of the mob from its spawn -> tower line (0 = on the line). */
    private fun offLine(e: GameEngine, m: Mob): Float {
        val dx = e.towerX - m.spawnX; val dy = e.towerY - m.spawnY
        return abs((m.x - m.spawnX) * dy - (m.y - m.spawnY) * dx) / hypot(dx, dy)
    }

    @Test fun noMovementPatternIsLateral() {
        assertEquals(listOf(Movement.STRAIGHT, Movement.DASH_PAUSE), Movement.entries.toList())
        for (w in listOf(1, 119, 120, 121, 600, 5000))
            for (s in MobShape.entries) {
                val p = WaveRules.veteran(MobProfiles.of(s), w)
                assertTrue(p.movement == Movement.STRAIGHT || p.movement == Movement.DASH_PAUSE)
            }
    }

    @Test fun everyEnemyStaysOnItsSpawnToTowerLine() {
        for (wave in listOf(5, 150, 700)) {
            val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = wave, seed = 7, godMode = true)
            val tracked = ArrayList<Mob>()
            for ((i, s) in MobShape.SPAWNABLE.withIndex()) tracked += e.spawnMob(s, x = 0.08f + 0.84f * (i % 10) / 9f)
            tracked += e.spawnBoss()
            var checked = 0
            repeat(60 * 40) {
                e.step()
                for (m in e.mobs) {
                    if (!m.alive) continue
                    if (m.x <= m.radius + 1e-4f || m.x >= 1f - m.radius - 1e-4f) continue   // wall clamp at the edge
                    assertTrue("${m.look.shape} wave $wave off line ${offLine(e, m)}", offLine(e, m) < 1e-3f)
                    checked++
                }
            }
            assertTrue(checked > 1000)
        }
    }

    @Test fun mobsHeadTowardTheTowerAndRangedStopAtRange() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 5, seed = 11, godMode = true)
        val left = e.spawnMob(MobShape.ELLIPSE, x = 0.1f)
        val right = e.spawnMob(MobShape.PARALLELOGRAM, x = 0.9f)
        val ranged = e.spawnMob(MobShape.TRAPEZOID, x = 0.2f)
        var lastL = left.x; var lastR = right.x
        repeat(60 * 3) {
            e.step()
            if (left.alive) { assertTrue(left.x >= lastL - 1e-6f); lastL = left.x }
            if (right.alive) { assertTrue(right.x <= lastR + 1e-6f); lastR = right.x }
        }
        assertTrue(lastL > 0.1f); assertTrue(lastR < 0.9f)
        repeat(60 * 60) { e.step() }
        if (ranged.alive) {
            assertTrue(ranged.engaged)
            assertEquals(e.worldH * 0.42f, ranged.y, 1e-4f)
            assertTrue(offLine(e, ranged) < 1e-3f)
        }
    }

    @Test fun speedAlongThePathIsUnchanged() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 1, seed = 2, godMode = true)
        val m = e.spawnMob(MobShape.ELLIPSE, x = 0.1f)
        val x0 = m.x; val y0 = m.y
        e.step()
        if (m.alive && !m.engaged) {
            val travelled = hypot(m.x - x0, m.y - y0)
            val dt = GameEngine.STEP
            assertEquals(m.speed * dt, travelled, m.speed * dt * 0.05f)
        }
    }
}
