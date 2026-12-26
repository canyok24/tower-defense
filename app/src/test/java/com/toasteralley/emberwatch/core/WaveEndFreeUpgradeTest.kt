package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Free Assault / Free Shield / Free Vault: each wave advance rolls a free in-run upgrade for that tab. */
class WaveEndFreeUpgradeTest {
    private val tabs = listOf(WorkshopTab.ASSAULT, WorkshopTab.SHIELD, WorkshopTab.LEDGER)
    private fun gift(tab: WorkshopTab) = Upgrade.freeUpgradeFor(tab)

    /** bestWave high enough that every gate is open. */
    private fun openSave() = SaveData().apply { bestWave = 500; WorkshopUnlocks.carryLeanStarters(this) }

    /** Max workshop incl. levels past L50 + full Research Bay line: 85%, the highest reachable chance. */
    private fun maxGift(s: SaveData, tab: WorkshopTab) = s.apply {
        val u = gift(tab)
        research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
        workshop[u.saveKey] = WorkshopLabs.effectiveMax(u, this)
    }

    private fun engine(s: SaveData, seed: Long = 7) = GameEngine(s, AncientLoadout.NONE, 1.0, seed = seed, godMode = true)

    private fun levels(e: GameEngine) = Upgrade.entries.associateWith { e.runLevel(it) }
    private fun gained(before: Map<Upgrade, Int>, e: GameEngine) = Upgrade.entries.filter { e.runLevel(it) > before.getValue(it) }

    /** Runs the engine for [seconds] of game time at 1x in fixed steps. */
    private fun runSeconds(e: GameEngine, seconds: Float) {
        var t = 0f
        while (t < seconds - 1e-4f) { e.step(); t += GameEngine.STEP }
    }

    @Test fun zeroChanceGivesNoWaveEndFreeUpgrades() {
        for (tab in tabs) {
            val e = engine(openSave())
            assertEquals(tab.name, 0.0, e.stats.freeChance[tab] ?: 0.0, 0.0)
            e.testForceWaveFree = true   // even a forced hit needs a chance above 0
            repeat(30) {
                val before = levels(e)
                e.debugFinishWave()
                assertTrue("$tab wave " + e.wave, gained(before, e).isEmpty())
            }
            assertEquals(0, e.waveEndFreeUpgrades)
            assertEquals(0L, e.runStats.freeUpgrades)
        }
    }

    @Test fun zeroChanceNeverRollsOverManyWaves() {
        val e = engine(openSave(), seed = 11)
        repeat(300) { e.debugFinishWave() }
        assertEquals(0, e.waveEndFreeUpgrades)
        assertTrue(Upgrade.entries.all { e.runLevel(it) == 0 })
    }

    @Test fun eightyFivePercentChanceGrantsOneLevelPerTabWithoutSpendingCashOrEmber() {
        for (tab in tabs) {
            val s = maxGift(openSave(), tab)
            val e = engine(s)
            assertEquals(tab.name, 0.85, e.stats.freeChance.getValue(tab), 1e-12)
            e.testForceWaveFree = true
            repeat(10) {
                val before = levels(e)
                val cashBefore = e.cash
                val emberBefore = s.ember
                e.debugFinishWave()
                val g = gained(before, e)
                assertEquals("$tab granted $g", 1, g.size)
                assertEquals(tab, g[0].tab)
                assertEquals(before.getValue(g[0]) + 1, e.runLevel(g[0]))
                assertEquals(listOf(g[0]), e.lastWaveEndFreeUpgrades)
                assertTrue("cash never deducted", e.cash >= cashBefore)
                assertEquals("Ember balance untouched", emberBefore, s.ember, 0.0)
            }
            assertEquals(10, e.waveEndFreeUpgrades)
            assertEquals(10L, e.runStats.freeUpgrades)
            assertEquals(0, e.freePurchases)
            assertEquals(0.0, e.runStats.cashSpent, 0.0)
        }
    }

    @Test fun grantedLevelUpdatesDerivedStatsImmediately() {
        val s = maxGift(openSave(), WorkshopTab.ASSAULT)
        val e = engine(s, seed = 3)
        e.testForceWaveFree = true
        var checked = false
        repeat(60) {
            val dmgBefore = e.stats.damage
            e.debugFinishWave()
            val g = e.lastWaveEndFreeUpgrades
            if (g == listOf(Upgrade.DAMAGE)) {
                assertTrue("strike should rise after a free Strike level", e.stats.damage > dmgBefore)
                checked = true
            }
        }
        assertTrue("a free Strike level should have been granted at least once", checked)
    }

    @Test fun allThreeTabsCanGrantInTheSameWave() {
        var s = openSave()
        for (t in tabs) s = maxGift(s, t)
        val e = engine(s)
        e.testForceWaveFree = true
        val before = levels(e)
        e.debugFinishWave()
        val g = gained(before, e)
        assertEquals(3, g.size)
        assertEquals(tabs.toSet(), g.map { it.tab }.toSet())
        assertEquals(3, e.fx.count { it.kind == FxKind.WAVE_FREE })
        for (u in g) assertTrue(e.fx.any { it.kind == FxKind.WAVE_FREE && it.label == "FREE +1 " + u.label })
    }

    @Test fun realRollsHappenAtRoughlyEightyFivePercent() {
        val e = engine(maxGift(openSave(), WorkshopTab.ASSAULT), seed = 5)
        val waves = 2000
        repeat(waves) { e.debugFinishWave() }
        val rate = e.waveEndFreeUpgrades.toDouble() / waves
        assertTrue("rate=$rate", rate in 0.82..0.88)
    }

    @Test fun forcedMissGrantsNothing() {
        var s = openSave()
        for (t in tabs) s = maxGift(s, t)
        val e = engine(s)
        e.testForceWaveFree = false
        repeat(20) { e.debugFinishWave() }
        assertEquals(0, e.waveEndFreeUpgrades)
    }

    @Test fun freeUpgradesSkipLockedAndRetiredUpgrades() {
        for (tab in tabs) {
            val s = maxGift(SaveData(), tab)
            val e = engine(s, seed = 3)
            e.testForceWaveFree = true
            val locked = Upgrade.entries.filter { it.tab == tab && !e.isRunUpgradeOpen(it) }
            assertTrue("$tab should have gated upgrades", locked.isNotEmpty())
            repeat(200) {
                val before = levels(e)
                e.debugFinishWave()
                for (u in gained(before, e)) assertFalse("$tab granted locked " + u.name, u in locked)
            }
            assertTrue(locked.all { e.runLevel(it) == 0 })
        }
        val e = engine(maxGift(openSave(), WorkshopTab.ASSAULT), seed = 21)
        e.testForceWaveFree = true
        repeat(300) { e.debugFinishWave() }
        assertTrue(Upgrade.entries.filter { it.retired }.all { e.runLevel(it) == 0 })
    }

    @Test fun maxedUpgradesAreNeverRaisedAndAnAllMaxedTabIsSafe() {
        for (tab in tabs) {
            val s = maxGift(openSave(), tab)
            val capped = Upgrade.ofTab(tab).filter { WorkshopLabs.effectiveMax(it, s) < 1_000_000 }
            for (u in capped) s.workshop[u.saveKey] = WorkshopLabs.effectiveMax(u, s)
            // Maxing the whole Vault tab also maxes Free Assault / Free Shield; keep only this tab's chance up,
            // so every grant in this check belongs to the tab under test.
            for (t in tabs) if (t != tab) s.workshop[gift(t).saveKey] = 0
            val e = engine(s, seed = 9)
            for (t in tabs) if (t != tab) assertEquals(0.0, e.stats.freeChance.getValue(t), 0.0)
            e.testForceWaveFree = true
            val chanceLines = tabs.map { gift(it) }.filter { it != gift(tab) }
            assertTrue(capped.filter { it !in chanceLines }.all { e.isRunUpgradeMaxed(it) })
            val uncapped = Upgrade.ofTab(tab).filter { e.isRunUpgradeOpen(it) && !e.isRunUpgradeMaxed(it) }
            repeat(100) {
                val before = levels(e)
                e.debugFinishWave()
                for (u in gained(before, e)) {
                    assertEquals(tab, u.tab)
                    assertTrue("$tab granted maxed " + u.name, u in uncapped)
                }
            }
            assertTrue(capped.filter { it !in chanceLines }.all { e.runLevel(it) == 0 })
            if (uncapped.isEmpty()) assertEquals(tab.name, 0, e.waveEndFreeUpgrades) else assertEquals(tab.name, 100, e.waveEndFreeUpgrades)
        }

        // Every upgrade in every tab at its cap (or the practical ceiling for uncapped lines): nothing granted, no crash.
        var s = openSave()
        for (t in tabs) s = maxGift(s, t)
        for (u in Upgrade.entries) s.workshop[u.saveKey] = WorkshopLabs.effectiveMax(u, s)
        val e = engine(s)
        e.testForceWaveFree = true
        assertTrue(Upgrade.entries.all { e.isRunUpgradeMaxed(it) })
        repeat(50) { e.debugFinishWave() }
        assertEquals(0, e.waveEndFreeUpgrades)
        assertTrue(Upgrade.entries.all { e.runLevel(it) == 0 })
        assertFalse(e.fx.any { it.kind == FxKind.WAVE_FREE })
    }

    @Test fun continuousWaveTimerTriggersTheRolls() {
        for (tempo in listOf(0, 150)) {
            var s = openSave()
            for (t in tabs) s = maxGift(s, t)
            if (tempo > 0) s.research[ResearchProject.WAVE_TEMPO.saveKey] = tempo
            val e = engine(s, seed = 4)
            e.testForceWaveFree = true
            val dur = e.waveDurationSeconds
            // Just before the first wave timer ends: still wave 1, nothing granted.
            runSeconds(e, dur - 0.1f)
            assertEquals(1, e.wave)
            assertEquals(0, e.waveEndFreeUpgrades)
            // Cross the wave boundary (mobs may still be alive; continuous waves advance on the timer).
            runSeconds(e, 0.2f)
            assertEquals(2, e.wave)
            assertEquals("tempo L$tempo", 3, e.waveEndFreeUpgrades)
            // Nine more wave advances -> 10 advances in total, 3 grants each.
            runSeconds(e, dur * 9f)
            assertEquals(11, e.wave)
            assertEquals("tempo L$tempo", 30, e.waveEndFreeUpgrades)
            assertEquals(0.0, e.runStats.cashSpent, 0.0)
        }
    }

    @Test fun noticeExpiresAfterAShortTime() {
        val e = engine(maxGift(openSave(), WorkshopTab.SHIELD))
        e.testForceWaveFree = true
        e.debugFinishWave()
        assertTrue(e.fx.any { it.kind == FxKind.WAVE_FREE })
        runSeconds(e, GameEngine.WAVE_FREE_NOTICE_SECONDS + 0.1f)
        assertFalse(e.fx.any { it.kind == FxKind.WAVE_FREE })
    }

    @Test fun manualPurchaseFreeChanceStillWorks() {
        val s = openSave().apply { workshop[Upgrade.FREE_ASSAULT.saveKey] = 50 }
        val e = engine(s, seed = 42)
        e.debugAddCash(1e300)
        var free = 0
        repeat(400) {
            val cash = e.cash
            if (e.buyRunUpgrade(Upgrade.DAMAGE) == BuyResult.FREE) { free++; assertEquals(cash, e.cash, 0.0) }
        }
        assertTrue("free=$free", free in 160..240)      // ~50% of 400 (Workshop L50 = 50%)
        assertEquals(free, e.freePurchases)
        assertEquals(0, e.waveEndFreeUpgrades)
    }

    @Test fun descriptionsMentionWaveAdvanceAndPurchases() {
        for (t in tabs) {
            val d = gift(t).description
            assertTrue(d, d.contains("wave advances"))
            assertTrue(d, d.contains("purchase is free"))
        }
    }
}
