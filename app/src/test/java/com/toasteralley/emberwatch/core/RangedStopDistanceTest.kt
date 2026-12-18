package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * Ranged (shooting) mobs must stop inside the tower's Distance L0 attack range on every field size, so the tower
 * can always shoot back at level 0, and a knocked-back shooter must walk back in to its stop distance.
 */
class RangedStopDistanceTest {
    private val rangedShapes = listOf(MobShape.TRAPEZOID, MobShape.CROSS, MobShape.STAR)
    private val worldHs = listOf(0.8f, 0.93f, 1.0f, 1.4f, 1.8f, 2.1f, 2.2f, 3.0f)

    private fun engine(worldH: Float, god: Boolean = true) =
        GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 5, godMode = god).also { it.worldH = worldH }

    private fun dist(e: GameEngine, m: Mob) = hypot(m.x - e.towerX, m.y - e.towerY)
    private fun isolated(e: GameEngine, keep: Mob) { for (o in e.mobs) if (o !== keep) o.alive = false }

    /** Runs until [m] engages (or [maxSteps]), keeping it alive and alone. */
    private fun runUntilStopped(e: GameEngine, m: Mob, maxSteps: Int = 60 * 40): Int {
        val hp0 = m.hp
        var n = 0
        while (n < maxSteps && !m.engaged) { isolated(e, m); m.hp = 1e300; e.step(); n++ }
        // Undo the test-only invulnerability so later damage is measurable.
        m.hp = hp0
        return n
    }

    @Test fun rangedMobsStopStrictlyInsideBaseRangeOnEveryFieldSize() {
        for (wh in worldHs) {
            val e = engine(wh)
            val l0 = GameEngine.rangeRadius(0, e.worldH)
            for (shape in rangedShapes) {
                val m = e.spawnMob(shape, 0.5f, -GameEngine.SPAWN_MARGIN)
                assertTrue("$shape is ranged", m.profile.ranged)
                val stop = e.rangedStopDistance(m.radius)
                assertTrue("worldH=$wh $shape: stop $stop strictly inside L0 range $l0", stop < l0)
                assertTrue("worldH=$wh $shape: stop $stop outside tower contact", stop > GameEngine.TOWER_RADIUS + m.radius)
                val steps = runUntilStopped(e, m)
                assertTrue("worldH=$wh $shape: reached its stop line within $steps steps", m.engaged)
                val d = dist(e, m)
                assertEquals("worldH=$wh $shape: stopped at the computed stop distance", stop.toDouble(), d.toDouble(), 2e-3)
                assertTrue("worldH=$wh $shape: stopped inside L0 range ($d < $l0)", d < l0)
                assertTrue("worldH=$wh $shape: stopped outside tower contact", d > GameEngine.TOWER_RADIUS + m.radius)
            }
        }
    }

    @Test fun stopDistanceKeepsClearOfTheWallRingWhenTheFieldAllowsIt() {
        for (wh in listOf(1.4f, 1.8f, 2.2f)) {
            val e = engine(wh)
            for (shape in rangedShapes) {
                val m = e.spawnMob(shape, 0.5f, -GameEngine.SPAWN_MARGIN)
                val stop = e.rangedStopDistance(m.radius)
                assertTrue("worldH=$wh $shape: stop $stop beyond Wall ring + mob", stop > e.wallRadius + m.radius)
            }
        }
    }

    @Test fun stopDistanceScalesWithTheFieldInsteadOfAFixedHalfUnit() {
        val short = engine(0.93f)
        val tall = engine(2.2f)
        val m1 = short.spawnMob(MobShape.TRAPEZOID, 0.5f, -GameEngine.SPAWN_MARGIN)
        val m2 = tall.spawnMob(MobShape.TRAPEZOID, 0.5f, -GameEngine.SPAWN_MARGIN)
        assertTrue(short.rangedStopDistance(m1.radius) < 0.5f)
        assertTrue(tall.rangedStopDistance(m2.radius) < 0.5f)
        assertTrue(tall.rangedStopDistance(m2.radius) > short.rangedStopDistance(m1.radius))
    }

    @Test fun atDistanceL0TheTowerAcquiresFiresAtAndKillsARangedMob() {
        for (wh in listOf(0.93f, 1.0f, 1.4f, 2.2f)) {
            val e = engine(wh)
            assertEquals("Distance L0 base range", GameEngine.rangeRadius(0, e.worldH), e.attackRange, 1e-9)
            val m = e.spawnMob(MobShape.TRAPEZOID, 0.5f, -GameEngine.SPAWN_MARGIN)
            runUntilStopped(e, m)
            assertTrue("worldH=$wh: ranged mob stopped", m.engaged)
            assertTrue("worldH=$wh: stopped inside L0 range", dist(e, m) <= e.attackRange)

            val hp0 = m.hp
            var fired = false
            var steps = 0
            while (steps < 60 * 5 && m.alive && m.hp >= hp0) {
                isolated(e, m)
                val shotsBefore = e.shotsFired
                e.step(); steps++
                if (e.shotsFired > shotsBefore) fired = true
            }
            assertTrue("worldH=$wh: tower fired at the ranged mob", fired)
            assertTrue("worldH=$wh: ranged mob took tower damage", !m.alive || m.hp < hp0)

            steps = 0
            while (steps < 60 * 120 && m.alive) { isolated(e, m); e.step(); steps++ }
            assertFalse("worldH=$wh: ranged mob killed by the tower", m.alive)
        }
    }

    @Test fun knockedBackRangedMobWalksBackToItsStopDistance() {
        for (wh in listOf(0.93f, 1.4f, 2.2f)) {
            val e = engine(wh)
            val m = e.spawnMob(MobShape.CROSS, 0.5f, -GameEngine.SPAWN_MARGIN)
            runUntilStopped(e, m)
            assertTrue(m.engaged)
            val stop = e.rangedStopDistance(m.radius)

            // Push it well past its stop distance (and, on tall fields, possibly outside tower range).
            e.knockBack(m, 0.6f)
            assertFalse("worldH=$wh: knockback disengages the shooter", m.engaged)
            assertTrue("worldH=$wh: pushed outside its stop distance", dist(e, m) > stop + 0.005f)

            val steps = runUntilStopped(e, m)
            assertTrue("worldH=$wh: shooter re-engaged after $steps steps", m.engaged)
            assertEquals("worldH=$wh: back at its stop distance", stop.toDouble(), dist(e, m).toDouble(), 2e-3)
            assertTrue("worldH=$wh: back inside L0 range", dist(e, m) < GameEngine.rangeRadius(0, e.worldH))
        }
    }
}
