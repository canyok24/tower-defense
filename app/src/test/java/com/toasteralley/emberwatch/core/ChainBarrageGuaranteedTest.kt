package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.64: Chain Barrage is one Assault upgrade (right after Firestrike) whose extra shots are guaranteed:
 * extra shots = level (L0 none, L1 +1, L2 +2, ...), fired on every shot with no chance roll. The retired legacy
 * extra-target line stays retired and no longer adds chance or targets. Chain Barrage Ember prices use the new
 * table (L1 2,000 ... L12 10T, then x100 per level).
 */
class ChainBarrageGuaranteedTest {

    private val cb = Upgrade.CHAIN_BARRAGE

    private fun save(level: Int, legacy: Int = 0, research: Boolean = false) = SaveData().apply {
        bestWave = 60
        if (research) this.research[WorkshopLabs.project(cb).saveKey] = WorkshopLabs.lineLevels(cb)
        workshop[cb.saveKey] = level
        if (legacy > 0) workshop[Upgrade.MULTISHOT.saveKey] = legacy
    }

    @Test fun assaultOrderHasChainBarrageAfterFirestrikeAndNoChanceTile() {
        val assault = Upgrade.ofTab(WorkshopTab.ASSAULT)
        assertEquals(
            listOf("Strike", "Strike Rate", "Strike Distance", "Firestrike", "Chain Barrage", "Firestorm", "Firestorm Chance",
                "Ricochet", "Echo Reach", "Flashpoint", "Slagmelt", "Splash", "True Damage", "Burn"),
            assault.map { it.label },
        )
        assertEquals(14, assault.size)
        assertFalse(assault.any { it.label.contains("Chain Barrage Chance") })
        assertTrue("legacy extra-target line stays retired", Upgrade.MULTISHOT.retired)
        assertEquals("MULTISHOT", Upgrade.MULTISHOT.saveKey)
    }

    @Test fun extraShotsEqualLevelAndAreGuaranteed() {
        val top = WorkshopLabs.effectiveMax(cb, save(0, research = true))
        assertEquals(99, top)
        for (l in 0..top) {
            val t = TowerStats.resolve(save(l, research = true))
            assertEquals("extra shots L$l", l, t.multishotTargets)
            assertEquals("chance L$l", if (l > 0) 1.0 else 0.0, t.multishotChance, 0.0)
            assertEquals(l.toDouble(), cb.value(l), 0.0)
        }
        assertEquals(0, TowerStats.resolve(save(0)).multishotTargets)
        assertEquals(1, TowerStats.resolve(save(1)).multishotTargets)
        assertEquals(2, TowerStats.resolve(save(2)).multishotTargets)
        assertEquals(3, TowerStats.resolve(save(3)).multishotTargets)
        assertEquals(9, TowerStats.resolve(save(9)).multishotTargets)
        // In-run levels count too.
        val run = TowerStats.resolve(SaveData(), runLevels = IntArray(Upgrade.entries.size).also { it[cb.ordinal] = 4 })
        assertEquals(4, run.multishotTargets); assertEquals(1.0, run.multishotChance, 0.0)
    }

    @Test fun retiredLegacyLevelsNoLongerAddChanceOrTargets() {
        for (legacy in listOf(1, 20, 110)) {
            val s = save(0, legacy = legacy)
            assertEquals(legacy, s.level(Upgrade.MULTISHOT))
            assertEquals(0, TowerStats.resolve(s).multishotTargets)
            assertEquals(0.0, TowerStats.resolve(s).multishotChance, 0.0)
            val s5 = save(5, legacy = legacy)
            assertEquals(5, TowerStats.resolve(s5).multishotTargets)
            assertEquals(1.0, TowerStats.resolve(s5).multishotChance, 0.0)
        }
    }

    @Test fun tileShowsGuaranteedExtraShotsWithoutPercent() {
        assertEquals("+0 extra", cb.format(0))
        assertEquals("+1 extra", cb.format(1))
        assertEquals("+2 extra", cb.format(2))
        var prev = cb.format(0)
        for (l in 1..99) {
            val cur = cb.format(l)
            assertTrue("L$l '$cur'", cur != prev && !cur.contains("%"))
            prev = cur
        }
        assertFalse(cb.description.contains("%"))
        assertTrue(cb.description.contains("Guaranteed"))
    }

    @Test fun emberPricesMatchTheNewTableAndGrowByHundredAfterL12() {
        val table = doubleArrayOf(
            2_000.0, 10_000.0, 40_000.0, 100_000.0, 250_000.0, 250_000.0,
            500_000.0, 1_000_000.0, 10_000_000.0, 1_000_000_000.0, 100_000_000_000.0, 10_000_000_000_000.0,
        )
        // Dec 19, 2026: Workshop Ember prices are one tenth of the original through L150 (early-game discount).
        for (p in table.indices) assertEquals("price of L${p + 1}", table[p], cb.emberCost(p) * 10.0, 0.0)
        assertEquals(1e14, cb.emberCost(12), 1.0)   // L13 (1e15 before the early-game discount)
        assertEquals(1e16, cb.emberCost(13), 1e3)   // L14 (1e17 before the early-game discount)
        for (p in 12..98) {
            assertEquals("x100 L${p + 1}", 100.0, cb.emberCost(p) / cb.emberCost(p - 1), 1e-9)
            assertTrue(cb.emberCost(p).isFinite() && cb.emberCost(p) > 0)
        }
        // Buying with Ember follows the table.
        val s = SaveData().apply { ember = 200.0 }   // L1 was 2,000 before the early-game discount
        assertTrue(Workshop.buy(cb, s, true))
        assertEquals(0.0, s.ember, 1e-9)
        assertEquals(1, s.level(cb))
        assertFalse(Workshop.buy(cb, s.apply { ember = 999.0 }, true))
    }

    /** Counts enemy projectiles per tower volley in real combat against a ring of tanky enemies. */
    private fun volleySizes(level: Int, enemies: Int, seconds: Double = 20.0): List<Int> {
        val e = GameEngine(save(level), UltimateLoadout.NONE, 1.0, seed = 11L, godMode = true)
        for (k in 0 until enemies) {
            val ang = k * 2 * Math.PI / enemies
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + 0.08f * Math.cos(ang).toFloat(), e.towerY - 0.2f + 0.08f * Math.sin(ang).toFloat())
            m.hp = 1e300
        }
        val sizes = ArrayList<Int>()
        repeat((seconds * 60).toInt()) {
            val before = e.runStats.shotsAttempted
            e.step()
            val fired = (e.runStats.shotsAttempted - before).toInt()
            if (fired > 0) sizes += fired
        }
        return sizes
    }

    @Test fun everyVolleyHitsExactlyOnePlusLevelEnemiesWhenEnoughAreInRange() {
        for (l in listOf(0, 1, 2, 3, 5, 10)) {
            val sizes = volleySizes(l, enemies = 14)
            assertTrue("L$l fired volleys", sizes.size > 5)
            for (n in sizes) assertEquals("L$l volley size $n in $sizes", 1 + l, n)
        }
    }

    @Test fun volleysAreDeterministicAcrossSeeds() {
        for (seed in listOf(1, 2, 3, 7)) {
            val e = GameEngine(save(3), UltimateLoadout.NONE, 1.0, seed = seed.toLong(), godMode = true)
            for (k in 0 until 6) {
                val ang = k * Math.PI / 3
                val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + 0.08f * Math.cos(ang).toFloat(), e.towerY - 0.2f + 0.08f * Math.sin(ang).toFloat())
                m.hp = 1e300
            }
            var volleys = 0
            repeat(20 * 60) {
                val before = e.runStats.shotsAttempted
                e.step()
                val fired = (e.runStats.shotsAttempted - before).toInt()
                if (fired > 0) { volleys++; assertEquals("seed $seed", 4, fired) }
            }
            assertTrue(volleys > 5)
        }
    }
}
