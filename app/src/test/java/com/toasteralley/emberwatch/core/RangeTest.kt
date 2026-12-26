package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class RangeTest {
    private fun engine(rangeLevel: Int = 0, worldH: Float = GameEngine.DEFAULT_WORLD_H): GameEngine {
        val s = SaveData().apply { WorkshopUnlocks.unlockAll(this); if (rangeLevel > 0) workshop[Upgrade.RANGE.saveKey] = rangeLevel }
        return GameEngine(s, AncientLoadout.NONE, 1.0, seed = 9, godMode = false).also { it.worldH = worldH }
    }

    @Test fun baseRangeIsAQuarterOfTheTowerToTopEdgeDistance() {
        val e = engine()
        val expected = 0.25 * e.towerY   // 25% on the scale tower centre = 0%, top edge = 100%
        assertEquals(expected, e.attackRange, 1e-12)
        assertEquals(expected, Upgrade.RANGE.value(0), 1e-12)
        assertEquals(expected, TowerStats.resolve(SaveData()).range, 1e-12)
        val short = engine(worldH = 1.2f)
        assertEquals(0.25 * short.towerY, short.attackRange, 1e-9)
        val tall = engine(worldH = 3f)
        assertEquals(0.25 * tall.towerY, tall.attackRange, 1e-9)
    }

    @Test fun rangeGrowsWithWorkshopInRunAndOverdrive() {
        val base = engine(0).attackRange
        val mid = engine(45).attackRange
        val cap = engine(200).attackRange
        assertTrue("L45 $mid > L0 $base", mid > base + 1e-9)
        assertTrue("L200 $cap > L45 $mid", cap > mid + 1e-9)
        assertEquals(GameEngine.rangeRadius(200, GameEngine.DEFAULT_WORLD_H), cap, 1e-12)
        val run = engine(0)
        run.debugAddCash(1e12)
        repeat(10) { assertEquals(BuyResult.BOUGHT, run.buyRunUpgrade(Upgrade.RANGE)) }
        assertTrue("in-run Range increases the radius", run.attackRange > base + 1e-9)
        val od = SaveData().apply { research[ResearchProject.OD_RANGE.saveKey] = 200 }
        val withOd = TowerStats.resolve(od).range
        assertTrue("overdrive increases range", withOd > base)
    }

    @Test fun towerOnlyHitsEnemiesInsideRangeAndShotsDoNotTravelPastIt() {
        val e = engine(0)
        e.godMode = true
        val r = e.attackRange.toFloat()
        val inside = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - r * 0.5f)
        val outside = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - r * 1.4f)
        inside.hp = 1e12; outside.hp = 1e12
        val ox = outside.x; val oy = outside.y
        val insideHp = inside.hp; val outsideHp = outside.hp
        var maxShot = 0f
        repeat(60 * 3) {
            e.step()
            outside.x = ox; outside.y = oy   // stay out of range; do not walk in
            for (s in e.shots) {
                val d = hypot(s.x - e.towerX, s.y - e.towerY)
                if (d > maxShot) maxShot = d
                assertTrue("shot past range: $d > ${e.attackRange}", d <= e.attackRange + 1e-3f)
            }
        }
        assertTrue("inside range takes damage", inside.hp < insideHp)
        assertEquals("outside range is not hit", outsideHp, outside.hp, 0.0)
        assertTrue("some shots were in flight", maxShot > 0f || inside.hp < insideHp)
    }

    @Test fun contactDamageStillHitsWhenTheEnemyTouchesTheTower() {
        val e = engine(0)
        val m = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - GameEngine.TOWER_RADIUS - 0.02f)
        m.hp = 1e12
        val hp0 = e.health
        repeat(60 * 2) { e.step() }
        assertTrue("contact damage still applies", e.health < hp0)
    }
}
