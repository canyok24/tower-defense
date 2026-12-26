
package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.core.WorkshopUnlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.59: Firestorm Chance is its own Assault upgrade (the former retired burst-chance line, same save key).
 * 1.3.63: it sits directly right of Firestorm. It sets the per-shot chance to start a Firestorm burst: 0% at L0,
 * 5% at L1, rising evenly every level to exactly 50% at the base cap L85. Firestorm Chance Research
 * has 200 levels of +0.1% (+20% at L200), added on top but capped at 50% combined. Firestorm itself sets burst
 * duration (2.0 + 0.1 L s) and burst speed (x2 + 0.02 L) and grants no trigger chance.
 * Dec 20, 2026: +1% per Workshop level (0% at L0, 1% at L1, 33% at L33, 85% at L85). Emberforge no longer
 * scales Firestorm Chance, and the total trigger chance (Workshop + Research) is hard-capped at 85%.
 */
class FirestormChanceTest {

    private val fc = Upgrade.RAPID_FIRE
    private val fsChanceResearch = ResearchProject.RAPID_FIRE_EXT

    private fun save(chance: Int = 0, firestorm: Int = 0, research: Int = 0, fireRate: Int = 0) = SaveData().apply {
        bestWave = 60; legacyUnlockedStage = 5; stageBestWave[5] = 20_000; WorkshopUnlocks.unlockAll(this)   // Firestorm Chance unlocked with Ember
        workshop[Upgrade.ATTACK_SPEED.saveKey] = fireRate
        // Full Firestorm Research so Firestorm can be leveled to its research max L85.
        this.research[WorkshopLabs.project(Upgrade.FIRESTORM).saveKey] = WorkshopLabs.lineLevels(Upgrade.FIRESTORM)
        workshop[fc.saveKey] = chance
        workshop[Upgrade.FIRESTORM.saveKey] = firestorm
        this.research[fsChanceResearch.saveKey] = research
    }

    // ------------------------------------------------------------------ shop placement

    @Test fun firestormChanceIsVisibleInAssaultDirectlyRightOfFirestorm() {
        assertFalse(fc.retired)
        assertEquals("Firestorm Chance", fc.label)
        assertEquals("RAPID_FIRE", fc.saveKey)
        val assault = Upgrade.ofTab(WorkshopTab.ASSAULT)
        val i = assault.indexOf(fc)
        assertTrue("Firestorm Chance in Assault tab", i >= 0)
        assertEquals(Upgrade.FIRESTORM, assault[i - 1])
        // 1.3.64: Chain Barrage moved ahead of Firestorm, so Firestorm Chance opens the next grid row.
        assertEquals("left column, row under Firestorm", 0, i % 2)
        assertEquals(14, assault.size)
        assertEquals(10, fc.gateWave)
        assertEquals(Upgrade.FIRESTORM.gateWave, fc.gateWave)
    }

    @Test fun oldSavesKeepTheirLevelsAsFirestormChance() {
        val s = SaveData().apply { workshop["RAPID_FIRE"] = 15 }
        assertEquals(15, s.level(fc))
        assertEquals(Upgrade.firestormChance(15), TowerStats.resolve(s).rapidChance, 1e-12)
    }

    // ------------------------------------------------------------------ Firestorm Chance curve

    /** Dec 23, 2026 redesign: 0% at L0 rising evenly to exactly 28% at L85. */
    private fun curve(l: Int) = 0.28 * l.coerceIn(0, 85) / 85.0

    @Test fun chanceRisesEveryLevelFromFivePercentAtOneToExactFiftyAtBaseCap() {
        assertEquals(85, fc.maxLevel)
        assertEquals(0.0, fc.value(0), 0.0)
        assertEquals(0.28 / 85, fc.value(1), 1e-12)
        assertEquals(0.28 * 33 / 85, fc.value(33), 1e-12)
        assertEquals(0.28, fc.value(85), 1e-12)
        for (l in 1..85) {
            assertTrue("L$l", fc.value(l) > fc.value(l - 1))
            assertEquals("curve L$l", curve(l), fc.value(l), 1e-12)
        }
        var prev = TowerStats.resolve(save()).rapidChance
        assertEquals(0.0, prev, 0.0)
        for (l in 1..85) {
            val cur = TowerStats.resolve(save(chance = l)).rapidChance
            assertTrue("resolved L${l - 1}=$prev -> L$l=$cur", cur > prev)
            assertEquals(curve(l), cur, 1e-12)
            prev = cur
        }
        assertEquals(0.28, TowerStats.resolve(save(chance = 85)).rapidChance, 1e-12)
    }

    @Test fun chanceTileShowsPercentAndChangesEveryLevel() {
        var prev = fc.format(0)
        for (l in 1..85) {
            val cur = fc.format(l)
            assertTrue("tile L$l '$cur' vs '$prev'", cur != prev && cur.contains("%"))
            prev = cur
        }
        assertEquals("0.3%", fc.format(1))
        assertEquals("10.9%", fc.format(33))
        assertEquals("28.0%", fc.format(85))
    }

    @Test fun emberAndCashCostsAreFiniteAndMatchFirestorm() {
        for (l in 0 until 85) {
            assertTrue(fc.emberCost(l).isFinite() && fc.emberCost(l) > 0)
            assertTrue(fc.cashCost(l).isFinite() && fc.cashCost(l) > 0)
            assertEquals(Upgrade.FIRESTORM.emberCost(l), fc.emberCost(l), 0.0)
            assertEquals(Upgrade.FIRESTORM.cashCost(l), fc.cashCost(l), 0.0)
            if (l > 0) {
                assertTrue(fc.emberCost(l) > fc.emberCost(l - 1))
                assertTrue(fc.cashCost(l) > fc.cashCost(l - 1))
            }
        }
        assertEquals(150.0, fc.emberCost(0), 0.0)   // Dec 26, 2026: Assault upgrades pay the original Ember price again (15 while the early-game discount applied)
        assertEquals(70.0 / 2.9, fc.cashCost(0), 1e-12)   // Dec 21, 2026: soft 2.9x Cash curve for L1-L20
    }

    @Test fun permanentWorkshopBuysWorkUpToEightyFive() {
        val s = SaveData().apply { ember = 1e30 }
        var bought = 0
        while (Workshop.buy(fc, s, true)) bought++
        assertEquals(85, bought)
        assertEquals(85, s.level(fc))
        assertEquals(0.28, TowerStats.resolve(s).rapidChance, 1e-12)
    }

    // ------------------------------------------------------------------ research

    @Test fun firestormChanceResearchIsListedWithTwoHundredLevels() {
        assertFalse(fsChanceResearch.isRetired)
        assertEquals("Firestorm Chance Research", fsChanceResearch.label)
        assertEquals(200, fsChanceResearch.maxLevel)
        assertEquals(200, WorkshopLabs.lineLevels(fc))
        assertEquals(ResearchTab.ASSAULT, fsChanceResearch.tab)
        assertEquals(fc, WorkshopLabs.upgradeOf(fsChanceResearch))
        assertTrue(fsChanceResearch.description.contains("+0.1%"))
        // Research adds chance, not Workshop levels.
        val s = save(research = 200)
        assertEquals(85, WorkshopLabs.effectiveMax(fc, s))
    }

    @Test fun firestormChanceResearchAddsOneTenthPercentPerLevelStrictlyUntilTheEightyFivePercentCap() {
        assertEquals(0.0, TowerStats.resolve(save(research = 0)).rapidChance, 0.0)
        var prev = 0.0
        for (r in 1..200) {
            val cur = TowerStats.resolve(save(research = r)).rapidChance
            assertTrue("research L${r - 1}=$prev -> L$r=$cur", cur > prev)
            assertEquals(0.001 * r, cur, 1e-12)
            prev = cur
        }
        assertEquals(0.20, prev, 1e-12)
        // Research works on top of Workshop levels while below the 28% cap.
        val w20 = curve(20)
        assertEquals(w20 + 0.05, TowerStats.resolve(save(chance = 20, research = 50)).rapidChance, 1e-12)
        // Research that would pass 28% is cut at 28%.
        assertEquals(0.28, TowerStats.resolve(save(chance = 60, research = 200)).rapidChance, 1e-12)
        assertEquals(0.28, TowerStats.resolve(save(chance = 70, research = 200)).rapidChance, 1e-12)
        // At the base cap the Workshop already gives 28%, so research cannot push past 28%.
        assertEquals(0.28, TowerStats.resolve(save(chance = 85, research = 200)).rapidChance, 1e-12)
    }

    @Test fun combinedMaxIsExactlyEightyFivePercentAndNotClampedBelow() {
        assertEquals(0.85, EnhancementCaps.RAPID_CHANCE, 0.0)
        assertEquals(0.28, Upgrade.FIRESTORM_CHANCE_COMBINED_MAX, 0.0)
        val s = save(chance = 85, firestorm = 85, research = 200)
        assertEquals(0.28, TowerStats.resolve(s).rapidChance, 1e-12)
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        assertEquals(0.28, e.stats.rapidChance, 1e-12)
    }

    // ------------------------------------------------------------------ Emberforge (Dec 20, 2026)

    @Test fun firestormChanceIsOnePercentPerLevelAtL0L1L33AndL85() {
        assertEquals(0.0, TowerStats.resolve(save(chance = 0)).rapidChance, 0.0)
        assertEquals(0.28 / 85, TowerStats.resolve(save(chance = 1)).rapidChance, 1e-12)
        assertEquals(0.28 * 33 / 85, TowerStats.resolve(save(chance = 33)).rapidChance, 1e-12)
        assertEquals(0.28, TowerStats.resolve(save(chance = 85)).rapidChance, 1e-12)
        for (l in 0..85) assertEquals("L$l", curve(l), TowerStats.resolve(save(chance = l)).rapidChance, 1e-12)
    }

    @Test fun highEmberforgeDoesNotInflateFirestormChance() {
        assertFalse("Emberforge must not scale Firestorm Chance", fc.enhancementScales)
        for (enhLevel in listOf(1, 50, 200, 500, 1000)) {
            for (l in listOf(0, 1, 10, 33, 50, 84, 85)) {
                val s = save(chance = l).apply { enhancement = enhLevel }
                assertTrue("enhancement $enhLevel gives a multiplier above 1", TowerStats.resolve(s).enhancement >= 1.0)
                assertEquals("Emberforge L$enhLevel, Firestorm Chance L$l", curve(l), TowerStats.resolve(s).rapidChance, 1e-12)
                assertEquals("tile Emberforge L$enhLevel, L$l", fc.format(l), fc.formatEnhanced(l, TowerStats.resolve(s).enhancement, showBase = false))
            }
        }
        // The reported case: level 33 with a high Emberforge multiplier used to show and roll 100%.
        val s33 = save(chance = 33).apply { enhancement = 1000 }
        assertTrue(TowerStats.resolve(s33).enhancement > 1.0)
        assertEquals(curve(33), TowerStats.resolve(s33).rapidChance, 1e-12)
        assertEquals("10.9%", fc.formatEnhanced(33, TowerStats.resolve(s33).enhancement))
    }

    @Test fun maxEmberforgeAndMaxResearchNeverPushFirestormChanceAboveEightyFivePercent() {
        for (l in 0..85) {
            val s = save(chance = l, research = 200).apply { enhancement = 1000 }
            val c = TowerStats.resolve(s).rapidChance
            assertTrue("L$l with max research and max Emberforge: $c", c <= 0.28 + 1e-12)
            assertEquals("L$l", minOf(0.28, curve(l) + 0.20), c, 1e-12)
        }
        val e = GameEngine(save(chance = 33, research = 200).apply { enhancement = 1000 }, UltimateLoadout.NONE, 1.0, seed = 7, godMode = true)
        assertEquals(minOf(0.28, curve(33) + 0.20), e.stats.rapidChance, 1e-12)
        val top = GameEngine(save(chance = 85, research = 200).apply { enhancement = 1000 }, UltimateLoadout.NONE, 1.0, seed = 7, godMode = true)
        assertEquals(0.28, top.stats.rapidChance, 1e-12)
    }

    // ------------------------------------------------------------------ Firestorm itself

    @Test fun firestormControlsDurationAndSpeedAndGrantsNoChance() {
        val top = 85
        var prevD = Upgrade.FIRESTORM.value(0)
        var prevS = Upgrade.firestormSpeed(0)
        assertEquals(2.0, prevD, 0.0)
        assertEquals(4.0, prevS, 0.0)
        for (l in 1..top) {
            val d = Upgrade.FIRESTORM.value(l)
            val sp = Upgrade.firestormSpeed(l)
            assertTrue("duration L$l", d > prevD)
            assertEquals("speed L$l is x4", 4.0, sp, 0.0)
            prevD = d; prevS = sp
            val t = TowerStats.resolve(save(firestorm = l))
            assertEquals("Firestorm L$l grants no trigger chance", 0.0, t.rapidChance, 0.0)
            assertEquals(d, t.rapidDuration.toDouble(), 1e-6)
            assertEquals(sp, t.rapidMult, 1e-12)
            assertFalse(Upgrade.FIRESTORM.format(l).contains("%"))
        }
        assertEquals(2.0 + 3.55 * 10 / 85, Upgrade.FIRESTORM.value(10), 1e-12)
        assertEquals(5.55, Upgrade.FIRESTORM.value(85), 1e-12)
        assertEquals(4.0, Upgrade.firestormSpeed(10), 0.0)
    }

    @Test fun burstSpeedComesOnlyFromFirestorm() {
        assertEquals(4.0, TowerStats.resolve(save(chance = 85)).rapidMult, 1e-12)
        assertEquals(4.0, TowerStats.resolve(save(chance = 85, firestorm = 10)).rapidMult, 1e-12)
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
        // Firestorm L0: base 2.0 s burst at x4 speed.
        val a0 = measure(save(chance = 4, firestorm = 0, fireRate = 60))
        assertTrue("chance L4 bursts with Firestorm L0", a0.started)
        assertEquals(2.0 * 60, a0.steps.toDouble(), 2.0)
        // Firestorm L10: 2.42 s burst at x4.
        val a10 = measure(save(chance = 4, firestorm = 10, fireRate = 60))
        assertTrue(a10.started)
        assertEquals(Upgrade.firestormDuration(10) * 60, a10.steps.toDouble(), 2.0)
        assertTrue("burst longer at Firestorm L10: ${a0.steps} -> ${a10.steps}", a10.steps > a0.steps)
        val rate0 = a0.burstShots.toDouble() / a0.steps
        val rate10 = a10.burstShots.toDouble() / a10.steps
        assertEquals("burst shot rate L0=$rate0 L10=$rate10 (both x4)", rate0, rate10, rate0 * 0.05)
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
        for (l in 1..85) {
            assertEquals("buy L$l", BuyResult.BOUGHT, e.buyRunUpgrade(fc))
            val cur = e.stats.rapidChance
            assertTrue("run L$l $prev -> $cur", cur > prev)
            prev = cur
        }
        assertEquals(0.28, e.stats.rapidChance, 1e-12)
        assertEquals(BuyResult.MAXED, e.buyRunUpgrade(fc))
    }
}
