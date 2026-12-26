package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * Scale: 0% = tower centre, 100% = top edge of the field (distance towerY = worldH - TOWER_Y_OFFSET).
 * Distance L0 reaches 25% of towerY. Ranged (shooting) mobs stop with their front edge at 26% of towerY, just outside
 * the L0 ring, so they are not hit at Distance L0; Distance L4 (26.2% of towerY) reaches them. The Workshop
 * Distance cap is L200, which reaches 85% of towerY; Strike Distance Research carries it to 95% at L280. A knocked-back shooter walks back to
 * its stop distance.
 */
class RangedStopDistanceTest {
    private val rangedShapes = listOf(MobShape.TRAPEZOID, MobShape.CROSS, MobShape.STAR)
    private val worldHs = listOf(0.8f, 0.93f, 1.0f, 1.4f, 1.8f, 2.1f, 2.2f, 3.0f)

    private fun engine(worldH: Float, rangeLevel: Int = 0) =
        GameEngine(SaveData().apply { WorkshopUnlocks.unlockAll(this) }, AncientLoadout.NONE, 1.0, seed = 5, godMode = true).also {
            it.worldH = worldH
            it.runLevels[Upgrade.RANGE.ordinal] = rangeLevel
            it.worldH = worldH + 0.0001f   // force a stats refresh with the run level applied
            it.worldH = worldH
        }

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

    /** Steps [seconds] of game time with [m] alone; returns true if [m] lost health or died. */
    private fun damagedWithin(e: GameEngine, m: Mob, seconds: Int): Boolean {
        val hp0 = m.hp
        repeat(60 * seconds) {
            isolated(e, m)
            e.step()
            if (!m.alive || m.hp < hp0) return true
        }
        return false
    }

    @Test fun distanceL0Covers25PercentOfTowerY() {
        for (wh in worldHs) {
            val e = engine(wh)
            assertEquals("worldH=$wh: L0 = 25% of towerY", (0.25 * e.towerY), e.attackRange, 1e-6)
            assertEquals("worldH=$wh: L200 reaches 85% of towerY", 0.85 * e.towerY, GameEngine.rangeRadius(200, e.worldH), 1e-5)
            assertEquals("worldH=$wh: L280 (max Strike Distance Research) reaches 95% of towerY", 0.95 * e.towerY, GameEngine.rangeRadius(280, e.worldH), 1e-5)
            assertEquals("worldH=$wh: past L280 stays at 95% of towerY", 0.95 * e.towerY, GameEngine.rangeRadius(400, e.worldH), 1e-5)
            assertEquals("Distance Workshop cap is L200", 200, Upgrade.RANGE.maxLevel)
            assertEquals("worldH=$wh: L3 = 25.9% of towerY", 0.259 * e.towerY, GameEngine.rangeRadius(3, e.worldH), 1e-6)
            assertEquals("worldH=$wh: L4 = 26.2% of towerY", 0.262 * e.towerY, GameEngine.rangeRadius(4, e.worldH), 1e-6)
            assertEquals("worldH=$wh: L100 = 55% of towerY", 0.55 * e.towerY, GameEngine.rangeRadius(100, e.worldH), 1e-6)
            // Strike Distance Research levels past L200 keep growing up to L280 (no flat dead levels).
            assertTrue("worldH=$wh: L201 keeps growing", GameEngine.rangeRadius(201, e.worldH) > GameEngine.rangeRadius(200, e.worldH))
            for (l in 1..280) assertTrue("worldH=$wh: L$l display differs from L${l - 1}", Upgrade.RANGE.format(l) != Upgrade.RANGE.format(l - 1))
        }
    }

    @Test fun rangedMobsStopWithFrontEdgeAt26PercentJustOutsideL0() {
        for (wh in worldHs) {
            val e = engine(wh)
            val l0 = e.attackRange
            for (shape in rangedShapes) {
                val m = e.spawnMob(shape, 0.5f, -GameEngine.SPAWN_MARGIN)
                assertTrue("$shape is ranged", m.profile.ranged)
                val steps = runUntilStopped(e, m)
                assertTrue("worldH=$wh $shape: reached its stop line within $steps steps", m.engaged)
                val d = dist(e, m)
                val front = d - m.radius
                assertEquals("worldH=$wh $shape: front edge at 26% of towerY", (0.26f * e.towerY).toDouble(), front.toDouble(), 2e-3)
                assertEquals("worldH=$wh $shape: 26% on the tower-to-top scale", 26.0, front / e.towerY * 100.0, 0.5)
                assertTrue("worldH=$wh $shape: front edge $front outside L0 reach $l0", front > l0)
                assertTrue("worldH=$wh $shape: centre $d outside targeting reach " + (l0 + m.radius), d > l0 + m.radius)
                assertTrue("worldH=$wh $shape: outside tower contact", d > GameEngine.TOWER_RADIUS + m.radius)
            }
        }
    }

    @Test fun atDistanceL0TheTowerDoesNotHitAStoppedShooter() {
        for (wh in listOf(0.93f, 1.0f, 1.4f, 2.2f)) {
            for (shape in rangedShapes) {
                val e = engine(wh)
                val m = e.spawnMob(shape, 0.5f, -GameEngine.SPAWN_MARGIN)
                runUntilStopped(e, m)
                assertTrue("worldH=$wh $shape: stopped", m.engaged)
                val shots0 = e.shotsFired
                assertFalse("worldH=$wh $shape: not damaged at Strike Distance L0", damagedWithin(e, m, 8))
                assertEquals("worldH=$wh $shape: no shot fired at the out-of-reach shooter", shots0, e.shotsFired)
            }
        }
    }

    @Test fun upgradingDistanceByFourLevelsLetsTheTowerKillTheShooter() {
        for (wh in listOf(0.93f, 1.0f, 1.4f, 2.2f)) {
            for (lvl in listOf(1, 2, 3, 4)) {
                val e = engine(wh)
                val m = e.spawnMob(MobShape.TRAPEZOID, 0.5f, -GameEngine.SPAWN_MARGIN)
                runUntilStopped(e, m)
                assertFalse("worldH=$wh: safe at L0", damagedWithin(e, m, 3))
                e.debugAddCash(1e12)
                repeat(lvl) { assertEquals(BuyResult.BOUGHT, e.buyRunUpgrade(Upgrade.RANGE)) }
                assertEquals("worldH=$wh: Strike Distance L" + lvl, GameEngine.rangeRadius(lvl, e.worldH), e.attackRange, 1e-6)
                val front = dist(e, m) - m.radius
                if (lvl < 4) {
                    // L1 reaches 25.3%, L2 25.6% and L3 25.9% of towerY: still short of the 26% front edge.
                    assertTrue("worldH=$wh: L$lvl reach " + e.attackRange + " still short of front edge $front", e.attackRange < front)
                } else {
                    assertTrue("worldH=$wh: L4 reach " + e.attackRange + " covers front edge $front", e.attackRange >= front)
                    assertTrue("worldH=$wh: shooter damaged at Strike Distance L4", damagedWithin(e, m, 8))
                    var steps = 0
                    while (steps < 60 * 120 && m.alive) { isolated(e, m); e.step(); steps++ }
                    assertFalse("worldH=$wh: shooter killed at Strike Distance L4", m.alive)
                }
            }
        }
    }

    @Test fun knockedBackRangedMobWalksBackToItsStopDistance() {
        for (wh in listOf(0.93f, 1.4f, 2.2f)) {
            val e = engine(wh)
            val m = e.spawnMob(MobShape.CROSS, 0.5f, -GameEngine.SPAWN_MARGIN)
            runUntilStopped(e, m)
            assertTrue(m.engaged)
            val stop = e.rangedStopDistance(m.radius)

            e.knockBack(m, 0.6f)
            assertFalse("worldH=$wh: knockback disengages the shooter", m.engaged)
            assertTrue("worldH=$wh: pushed outside its stop distance", dist(e, m) > stop + 0.005f)

            val steps = runUntilStopped(e, m)
            assertTrue("worldH=$wh: shooter re-engaged after $steps steps", m.engaged)
            assertEquals("worldH=$wh: back at its stop distance", stop.toDouble(), dist(e, m).toDouble(), 2e-3)
            assertEquals("worldH=$wh: front edge back at 26%", (0.26f * e.towerY).toDouble(), (dist(e, m) - m.radius).toDouble(), 2e-3)
        }
    }
}
