
package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.59: Firestorm Chance is its own Assault upgrade (the former retired burst-chance line, same save key),
 * sitting directly left of Firestorm. It sets the per-shot chance to start a Firestorm burst: +0.5% per
 * Workshop level, exactly 30% at the base cap L60. Firestorm Chance Extension research has 200 levels of
 * +0.1% (+20% at L200), so the combined max is exactly 50%. Firestorm itself sets burst duration
 * (2.0 + 0.1 L s) and burst speed (x2 + 0.02 L) and grants no trigger chance.
 */
class FirestormChanceTest {

    private val fc = Upgrade.RAPID_FIRE
    private val ext = ResearchProject.RAPID_FIRE_EXT

    private fun save(chance: Int = 0, firestorm: Int = 0, research: Int = 0, fireRate: Int = 0) = SaveData().apply {
        bestWave = 60
        workshop[Upgrade.ATTACK_SPEED.saveKey] = fireRate
        // Full Firestorm Extension so Firestorm can be leveled to its research max L85.
        this.research[WorkshopLabs.project(Upgrade.FIRESTORM).saveKey] = WorkshopLabs.lineLevels(Upgrade.FIRESTORM)
        workshop[fc.saveKey] = chance
        workshop[Upgrade.FIRESTORM.saveKey] = firestorm
        this.research[ext.saveKey] = research
    }

    // ------------------------------------------------------------------ shop placement

    @Test fun firestormChanceIsVisibleInAssaultDirectlyLeftOfFirestorm() {
        assertFalse(fc.retired)
        assertEquals("Firestorm Chance", fc.label)
        assertEquals("RAPID_FIRE", fc.saveKey)
        val assault = Upgrade.ofTab(WorkshopTab.ASSAULT)
        val i = assault.indexOf(fc)
        assertTrue("Firestorm Chance in Assault tab", i >= 0)
        assertEquals(Upgrade.FIRESTORM, assault[i + 1])
        assertEquals("same grid row", 0, i % 2)
        assertEquals(14, assault.size)
        assertEquals(10, fc.gateWave)
        assertEquals(Upgrade.FIRESTORM.gateWave, fc.gateWave)
    }

    @Test fun oldSavesKeepTheirLevelsAsFirestormChance() {
        val s = SaveData().apply { workshop["RAPID_FIRE"] = 15 }
        assertEquals(15, s.level(fc))
        assertEquals(0.075, TowerStats.resolve(s).rapidChance, 1e-12)
    }

    // ------------------------------------------------------------------ Firestorm Chance curve

    @Test fun chanceRisesEveryLevelFromHalfPercentToExactThirtyAtBaseCap() {
        assertEquals(60, fc.maxLevel)
        assertEquals(0.0, fc.value(0), 0.0)
        assertEquals(0.005, fc.value(1), 1e-12)
        assertEquals(0.30, fc.value(60), 1e-12)
        for (l in 1..60) assertTrue("L$l", fc.value(l) > fc.value(l - 1))
        var prev = TowerStats.resolve(save()).rapidChance
        assertEquals(0.0, prev, 0.0)
        for (l in 1..60) {
            val cur = TowerStats.resolve(save(chance = l)).rapidChance
            assertTrue("resolved L${l - 1}=$prev -> L$l=$cur", cur > prev)
            assertEquals(0.005 * l, cur, 1e-12)
            prev = cur
        }
        assertEquals(0.30, TowerStats.resolve(save(chance = 60)).rapidChance, 1e-12)
    }

    @Test fun chanceTileShowsPercentAndChangesEveryLevel() {
        var prev = fc.format(0)
        for (l in 1..60) {
            val cur = fc.format(l)
            assertTrue("tile L$l '$cur' vs '$prev'", cur != prev && cur.contains("%"))
            prev = cur
        }
        assertEquals("0.5%", fc.format(1))
        assertEquals("30.0%", fc.format(60))
    }

    @Test fun emberAndCashCostsAreFiniteAndMatchFirestorm() {
        for (l in 0 until 60) {
            assertTrue(fc.emberCost(l).isFinite() && fc.emberCost(l) > 0)
            assertTrue(fc.cashCost(l).isFinite() && fc.cashCost(l) > 0)
            assertEquals(Upgrade.FIRESTORM.emberCost(l), fc.emberCost(l), 0.0)
            assertEquals(Upgrade.FIRESTORM.cashCost(l), fc.cashCost(l), 0.0)
            if (l > 0) {
                assertTrue(fc.emberCost(l) > fc.emberCost(l - 1))
                assertTrue(fc.cashCost(l) > fc.cashCost(l - 1))
            }
        }
        assertEquals(150.0, fc.emberCost(0), 0.0)
        assertEquals(70.0, fc.cashCost(0), 0.0)
    }

    @Test fun permanentWorkshopBuysWorkUpToSixty() {
        val s = SaveData().apply { ember = 1e30 }
        var bought = 0
        while (Workshop.buy(fc, s, true)) bought++
        assertEquals(60, bought)
        assertEquals(60, s.level(fc))
        assertEquals(0.30, TowerStats.resolve(s).rapidChance, 1e-12)
    }

    // ------------------------------------------------------------------ research

    @Test fun extensionIsListedAsFirestormChanceExtensionWithTwoHundredLevels() {
        assertFalse(ext.isRetired)
        assertEquals("Firestorm Chance Extension", ext.label)
        assertEquals(200, ext.maxLevel)
        assertEquals(200, WorkshopLabs.lineLevels(fc))
        assertEquals(ResearchTab.ASSAULT, ext.tab)
        assertEquals(fc, WorkshopLabs.upgradeOf(ext))
        assertTrue(ext.description.contains("+0.1%"))
        // Research adds chance, not Workshop levels.
        val s = save(research = 200)
        assertEquals(60, WorkshopLabs.effectiveMax(fc, s))
    }

    @Test fun extensionAddsOneTenthPercentPerLevelStrictlyUpToTwentyPercent() {
        assertEquals(0.0, TowerStats.resolve(save(research = 0)).rapidChance, 0.0)
        var prev = 0.0
        for (r in 1..200) {
            val cur = TowerStats.resolve(save(research = r)).rapidChance
            assertTrue("research L${r - 1}=$prev -> L$r=$cur", cur > prev)
            assertEquals(0.001 * r, cur, 1e-12)
            prev = cur
        }
        assertEquals(0.20, prev, 1e-12)
        // Research works on top of Workshop levels too.
        assertEquals(0.10 + 0.05, TowerStats.resolve(save(chance = 20, research = 50)).rapidChance, 1e-12)
    }

    @Test fun combinedMaxIsExactlyFiftyPercentAndNotClampedBelow() {
        assertTrue(EnhancementCaps.RAPID_CHANCE >= 0.50)
        val s = save(chance = 60, firestorm = 85, research = 200)
        assertEquals(0.50, TowerStats.resolve(s).rapidChance, 1e-12)
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        assertEquals(0.50, e.stats.rapidChance, 1e-12)
    }

    // ------------------------------------------------------------------ Firestorm itself

    @Test fun firestormControlsDurationAndSpeedAndGrantsNoChance() {
        val top = 85
        var prevD = Upgrade.FIRESTORM.value(0)
        var prevS = Upgrade.firestormSpeed(0)
        assertEquals(2.0, prevD, 0.0)
        assertEquals(2.0, prevS, 0.0)
        for (l in 1..top) {
            val d = Upgrade.FIRESTORM.value(l)
            val sp = Upgrade.firestormSpeed(l)
            assertTrue("duration L$l", d > prevD)
            assertTrue("speed L$l", sp > prevS)
            prevD = d; prevS = sp
            val t = TowerStats.resolve(save(firestorm = l))
            assertEquals("Firestorm L$l grants no trigger chance", 0.0, t.rapidChance, 0.0)
            assertEquals(d, t.rapidDuration.toDouble(), 1e-6)
            assertEquals(sp, t.rapidMult, 1e-12)
            assertFalse(Upgrade.FIRESTORM.format(l).contains("%"))
        }
        assertEquals(2.0 + 0.1 * 10, Upgrade.FIRESTORM.value(10), 1e-12)
        assertEquals(2.0 + 0.02 * 10, Upgrade.firestormSpeed(10), 1e-12)
    }

    @Test fun burstSpeedComesOnlyFromFirestorm() {
        assertEquals(2.0, TowerStats.resolve(save(chance = 60)).rapidMult, 1e-12)
        assertEquals(2.2, TowerStats.resolve(save(chance = 60, firestorm = 10)).rapidMult, 1e-12)
    }

    // ------------------------------------------------------------------ real combat

    private class Burst(val started: Boolean, val steps: Int, val burstShots: Long, val normalShotsPerStep: Double)

    /**
     * Runs real combat and measures the first Firestorm burst: steps it lasts and shots fired inside it.
     * Uses a low trigger chance so a second burst rarely starts on the step the first one ends.
     */
    private fun measure(s: SaveData, seconds: Double = 400.0): Burst {
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 11, godMode = true)
        for (k in 0 until 6) {
            val ang = k * Math.PI / 3
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + 0.08f * Math.cos(ang).toFloat(), e.towerY - 0.2f + 0.08f * Math.sin(ang).toFloat())
            m.hp = 1e300
        }
        var normalSteps = 0
        var normalShots = 0L
        repeat((seconds * 60).toInt()) {
            val before = e.shotsFired
            e.step()
            if (e.rapidActive) {
                var steps = 1
                var shots = e.shotsFired - before
                while (steps < 10_000) {
                    val b = e.shotsFired
                    e.step()
                    if (!e.rapidActive) break
                    steps++
                    shots += e.shotsFired - b
                }
                return Burst(true, steps, shots, if (normalSteps > 0) normalShots.toDouble() / normalSteps else 0.0)
            }
            normalSteps++
            normalShots += e.shotsFired - before
        }
        return Burst(false, 0, 0, if (normalSteps > 0) normalShots.toDouble() / normalSteps else 0.0)
    }

    @Test fun firestormChanceZeroNeverBurstsEvenWithFirestormTen() {
        assertFalse(measure(save(chance = 0, firestorm = 10)).started)
        assertFalse(measure(save(chance = 0, firestorm = 85, research = 0)).started)
    }

    @Test fun firestormChanceAboveZeroBurstsAndUsesFirestormDurationAndSpeed() {
        // Firestorm L0: base 2.0 s burst at x2.0 speed.
        val a0 = measure(save(chance = 4, firestorm = 0, fireRate = 60))
        assertTrue("chance L4 bursts with Firestorm L0", a0.started)
        assertEquals(2.0 * 60, a0.steps.toDouble(), 2.0)
        // Firestorm L10: 3.0 s burst at x2.2.
        val a10 = measure(save(chance = 4, firestorm = 10, fireRate = 60))
        assertTrue(a10.started)
        assertEquals(3.0 * 60, a10.steps.toDouble(), 2.0)
        assertTrue("burst longer at Firestorm L10: ${a0.steps} -> ${a10.steps}", a10.steps > a0.steps)
        val rate0 = a0.burstShots.toDouble() / a0.steps
        val rate10 = a10.burstShots.toDouble() / a10.steps
        assertTrue("burst shot rate L0=$rate0 L10=$rate10", rate10 > rate0 * 1.03)
        assertTrue("burst faster than normal fire", rate10 > a10.normalShotsPerStep * 1.5)
        // Research alone can also trigger bursts.
        assertTrue(measure(save(chance = 0, firestorm = 10, research = 200)).started)
    }

    // ------------------------------------------------------------------ in-run Cash

    @Test fun inRunCashBuysRaiseFirestormChanceDuringARun() {
        val e = GameEngine(save(), UltimateLoadout.NONE, 1.0, seed = 5, godMode = true, startWave = 10)
        GameEngine::class.java.getDeclaredField("cash").apply { isAccessible = true }.setDouble(e, 1e30)
        assertTrue(e.isRunUpgradeOpen(fc))
        assertEquals(0.0, e.stats.rapidChance, 0.0)
        var prev = 0.0
        for (l in 1..60) {
            assertEquals("buy L$l", BuyResult.BOUGHT, e.buyRunUpgrade(fc))
            val cur = e.stats.rapidChance
            assertTrue("run L$l $prev -> $cur", cur > prev)
            prev = cur
        }
        assertEquals(0.30, e.stats.rapidChance, 1e-12)
        assertEquals(BuyResult.MAXED, e.buyRunUpgrade(fc))
    }
}
