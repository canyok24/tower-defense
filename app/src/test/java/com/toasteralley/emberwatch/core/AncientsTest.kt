package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AncientsTest {
    private fun rich() = SaveData().apply { mithril = 10_000_000 }

    @Test fun ninePlayableAncientsAndTwoRetiredKeys() {
        assertEquals(11, Ancient.entries.size)
        assertEquals(9, Ancient.active.size)
        assertTrue(Ancient.SMART_MISSILES.isRetired && Ancient.INNER_LAND_MINES.isRetired)
        assertFalse(Ancient.active.any { it.isRetired })
        assertEquals("Watchfire", AncientNames.LIGHTHOUSE)
        assertEquals(AncientNames.LIGHTHOUSE, Ancient.LIGHTHOUSE.label)
        assertEquals("Ancients", AncientNames.TAB)
        assertEquals(
            listOf("Ember Tower", "Ember Vortex", "Inferno Ring", "Watchfire", "Ashfall", "Firechain", "Magma Pool", "Requisition", "Hive"),
            Ancient.active.map { it.label },
        )
        for (u in Ancient.active) assertEquals(u.name, if (u == Ancient.MAGMA_POOL || u == Ancient.ASHFALL) 4 else 3, u.stats.size)
        assertFalse(Ancient.active.any { it.label.contains("Spotlight", ignoreCase = true) })
        assertEquals("", Ancient.SMART_MISSILES.label)
        assertEquals("", Ancient.INNER_LAND_MINES.label)
    }

    @Test fun unlockCostsSum39874AndEscalateBySlotOrder() {
        val c = Ancient.UNLOCK_COSTS
        assertEquals(listOf(500L, 1000, 1950, 3100, 4400, 5650, 6850, 7750, 8674), c.toList())
        assertEquals(39874L, c.sum())
        for (i in 1 until c.size) assertTrue(c[i] > c[i - 1])
        for (first in Ancient.active) {
            val s = SaveData().apply { mithril = 500 }
            assertTrue(Ancients.unlock(s, first)); assertEquals(0L, s.mithril)
        }
        val s = SaveData().apply { mithril = 39874 }
        for ((i, u) in Ancient.active.reversed().withIndex()) {
            assertEquals(c[i], Ancients.nextUnlockCost(s))
            assertTrue(Ancients.unlock(s, u))
        }
        assertEquals(0L, s.mithril); assertEquals(null, Ancients.nextUnlockCost(s))
        assertFalse(Ancients.unlock(s, Ancient.INFERNO_RING))
        assertFalse(Ancients.unlock(s, Ancient.SMART_MISSILES))
        assertFalse(Ancients.unlock(s, Ancient.INNER_LAND_MINES))
    }

    @Test fun cannotUnlockWithoutStones() {
        val s = SaveData().apply { mithril = 499 }
        assertFalse(Ancients.unlock(s, Ancient.EMBER_TOWER)); assertEquals(499L, s.mithril)
    }

    @Test fun cannotUpgradeBeforeUnlock() {
        val s = rich()
        for (u in Ancient.active) for (i in 0 until 3) {
            assertFalse(Ancients.canUpgrade(s, u, i)); assertFalse(Ancients.upgrade(s, u, i))
        }
        assertEquals(10_000_000L, s.mithril)
        assertTrue(Ancients.unlock(s, Ancient.INFERNO_RING))
        val before = s.mithril
        assertTrue(Ancients.upgrade(s, Ancient.INFERNO_RING, 0))
        assertEquals(1, Ancients.level(s, Ancient.INFERNO_RING, 0))
        assertEquals(before - Ancient.INFERNO_RING.stat(0).cost(0), s.mithril)
        assertFalse(Ancients.upgrade(s, Ancient.EMBER_VORTEX, 0))
    }

    @Test fun statCostsEscalateAndLevelsCap() {
        val s = rich(); Ancient.active.forEach { Ancients.unlock(s, it) }
        for (u in Ancient.active) for (i in 0 until 3) {
            val st = u.stat(i)
            for (l in 0 until st.maxLevel - 1) assertTrue("${u.name}.$i L$l", st.cost(l + 1) > st.cost(l))
            repeat(st.maxLevel) { assertTrue(Ancients.upgrade(s, u, i)) }
            assertFalse("${u.name}.$i capped", Ancients.upgrade(s, u, i))
            assertEquals(st.maxLevel, Ancients.level(s, u, i))
            assertTrue(st.value(st.maxLevel).isFinite())
        }
    }

    @Test fun damageRangesMatchSpec() {
        fun range(u: Ancient, i: Int) = u.stat(i).value(0) to u.stat(i).value(u.stat(i).maxLevel)
        fun check(u: Ancient, i: Int, from: Double, to: Double) {
            val (a, b) = range(u, i)
            assertEquals("${u.name}.$i L0", from, a, from * 1e-9); assertEquals("${u.name}.$i cap", to, b, to * 1e-9)
        }
        check(Ancient.INFERNO_RING, 0, 3.0, 12_000.0)
        check(Ancient.FIRECHAIN, 0, 4.0, 6_000.0)
        check(Ancient.MAGMA_POOL, 0, 9.70, 8_364.77)
        check(Ancient.LIGHTHOUSE, 0, 1.5, 3.0)
        check(Ancient.LIGHTHOUSE, 1, 30.0, 120.0)
        check(Ancient.LIGHTHOUSE, 2, 1.0, 4.0)
        for (u in Ancient.active) for (i in 0 until 3) {
            val st = u.stat(i)
            for (l in 0 until st.maxLevel) assertTrue("${u.name}.$i monotonic", st.value(l + 1) != st.value(l))
        }
    }

    @Test fun plusLockedUntilAllNineThenAnyOrderEscalating() {
        val s = rich()
        for (u in Ancient.active.take(8)) { Ancients.unlock(s, u); assertFalse(Ancients.plusAvailable(s)) }
        assertFalse(Ancients.buyPlus(s, Ancient.EMBER_TOWER))
        Ancients.unlock(s, Ancient.active.last())
        assertTrue(Ancients.plusAvailable(s))
        val order = listOf(Ancient.MAGMA_POOL, Ancient.EMBER_TOWER, Ancient.LIGHTHOUSE, Ancient.EMBER_VORTEX,
            Ancient.ASHFALL, Ancient.INFERNO_RING, Ancient.FIRECHAIN, Ancient.REQUISITION, Ancient.HIVE)
        var last = 0L
        for ((i, u) in order.withIndex()) {
            val c = Ancients.nextPlusCost(s)!!
            assertEquals(Ancient.PLUS_COSTS[i], c); assertTrue(c > last); last = c
            val before = s.mithril
            assertTrue(Ancients.buyPlus(s, u)); assertEquals(before - c, s.mithril)
            assertFalse(Ancients.buyPlus(s, u))
        }
        assertEquals(9, s.uwPlus.size); assertEquals(null, Ancients.nextPlusCost(s))
        assertFalse(Ancients.buyPlus(s, Ancient.SMART_MISSILES))
    }

    // ------------------------------------------------------------ Watchfire stacking
    @Test fun watchfireConesStackMultiplicatively() {
        assertEquals(1.0, Ancients.watchfireMultiplier(5.0, 0), 0.0)
        assertEquals(5.0, Ancients.watchfireMultiplier(5.0, 1), 0.0)
        assertEquals(25.0, Ancients.watchfireMultiplier(5.0, 2), 0.0)
        assertEquals(125.0, Ancients.watchfireMultiplier(5.0, 3), 0.0)
        assertEquals(625.0, Ancients.watchfireMultiplier(5.0, 4), 0.0)
        assertEquals(1.5 * 1.5, Ancients.watchfireMultiplier(1.5, 2), 1e-12)
    }

    @Test fun watchfireNeverOverflowsOrNaN() {
        for (v in listOf(Ancients.watchfireMultiplier(1e200, 4),
                Ancients.watchfireMultiplier(Double.MAX_VALUE, 4),
                Ancients.watchfireMultiplier(Double.NaN, 2),
                Ancients.watchfireMultiplier(Double.POSITIVE_INFINITY, 3))) {
            assertTrue("$v", v.isFinite() && !v.isNaN() && v >= 1.0)
        }
    }

    @Test fun lightsPurchaseCapIs4AndCostsMithril() {
        val s = rich()
        assertEquals(0, Ancients.lights(s))
        assertTrue(Ancients.unlock(s, Ancient.LIGHTHOUSE))
        assertEquals(1, Ancients.lights(s))
        val st = Ancient.LIGHTHOUSE.stat(2)
        assertEquals(3, st.maxLevel)
        val costs = listOf(st.cost(0), st.cost(1), st.cost(2))
        assertEquals(listOf(100L, 250L, 625L), costs)
        assertTrue(costs[1] > costs[0] && costs[2] > costs[1])
        val before = s.mithril
        assertTrue(Ancients.upgrade(s, Ancient.LIGHTHOUSE, 2)); assertEquals(2, Ancients.lights(s))
        assertTrue(Ancients.upgrade(s, Ancient.LIGHTHOUSE, 2)); assertEquals(3, Ancients.lights(s))
        assertTrue(Ancients.upgrade(s, Ancient.LIGHTHOUSE, 2)); assertEquals(4, Ancients.lights(s))
        assertEquals(before - costs.sum(), s.mithril)
        assertFalse(Ancients.upgrade(s, Ancient.LIGHTHOUSE, 2))
        assertEquals(4, Ancients.lights(s))
    }

    private fun engineWithMob(loadout: AncientLoadout, save: SaveData = SaveData()): Pair<GameEngine, Mob> {
        val e = GameEngine(save, loadout, 1.0, seed = 3, godMode = true)
        val m = e.spawnMob(com.toasteralley.emberwatch.core.MobShape.ELLIPSE, e.towerX, e.towerY - 0.6f)
        m.hp = 1e300
        return e to m
    }

    private fun watchfireLoadout(damage: Double, angle: Double, lights: Double, plus: Boolean = false): AncientLoadout {
        val values = Ancient.active.associateWith { u -> DoubleArray(3) { u.stat(it).value(0) } }.toMutableMap()
        values[Ancient.LIGHTHOUSE] = doubleArrayOf(damage, angle, lights)
        val plusSet = if (plus) setOf(Ancient.LIGHTHOUSE) else emptySet()
        return AncientLoadout(setOf(Ancient.LIGHTHOUSE), values, plusSet)
    }

    @Test fun watchfireMaxLevelCurveAndBlessingStacking() {
        val st = Ancient.LIGHTHOUSE.stat(0)
        assertEquals(30, st.maxLevel)
        assertEquals(1.5, st.value(0), 1e-12)
        assertEquals(1.5 * kotlin.math.sqrt(2.0), st.value(15), 1e-12)
        assertEquals(3.0, st.value(30), 1e-12)
        for (n in 1..4) {
            assertEquals(Math.pow(3.0, n.toDouble()), Ancients.watchfireMultiplier(st.value(30), n), 1e-9)
            assertEquals(Math.pow(3.75, n.toDouble()), Ancients.watchfireMultiplier(st.value(30) * 1.25, n), 1e-9)
        }
    }

    @Test fun engineWatchfireInAndOutOfCone() {
        // One 30° cone pointing up at t=0. A mob straight above is lit; one well off to the side is not.
        val (e, lit) = engineWithMob(watchfireLoadout(Ancient.LIGHTHOUSE.stat(0).value(30), 30.0, 1.0))
        assertEquals(1, e.watchfireLights)
        assertEquals(30.0, e.watchfireAngleDeg, 1e-9)
        assertEquals(3.0, e.watchfireMult, 0.0)
        assertEquals(1, e.conesCovering(lit))
        assertEquals(3.0, e.watchfireMultiplierOn(lit), 0.0)
        val dark = e.spawnMob(com.toasteralley.emberwatch.core.MobShape.ELLIPSE, e.towerX + 0.7f, e.towerY)
        dark.hp = 1e300
        assertEquals(0, e.conesCovering(dark))
        assertEquals(1.0, e.watchfireMultiplierOn(dark), 0.0)
        // Direct hit: lit target takes ×3, dark target takes ×1 (Ashfall+ is off).
        val litHp = lit.hp
        e.hit(lit, 100.0, com.toasteralley.emberwatch.core.HitSource.TOWER, com.toasteralley.emberwatch.core.DamageKind.TOWER)
        assertEquals(litHp - 300.0, lit.hp, 1e-6)
        val darkHp = dark.hp
        e.hit(dark, 100.0, com.toasteralley.emberwatch.core.HitSource.TOWER, com.toasteralley.emberwatch.core.DamageKind.TOWER)
        assertEquals(darkHp - 100.0, dark.hp, 1e-6)
    }

    @Test fun fourLightsWithConvergenceAre81EverywhereAtMax() {
        val save = SaveData().apply { research[ResearchProject.WATCHFIRE_CONVERGENCE.saveKey] = 1 }
        val (e, m) = engineWithMob(watchfireLoadout(Ancient.LIGHTHOUSE.stat(0).value(30), 120.0, 4.0), save)
        assertEquals(4, e.watchfireLights)
        assertTrue(e.watchfireConverged)
        assertEquals(360.0, e.watchfireAngleDeg, 1e-9)
        assertEquals(4, e.conesCovering(m))
        assertEquals(81.0, e.watchfireMultiplierOn(m), 0.0)
        val side = e.spawnMob(com.toasteralley.emberwatch.core.MobShape.ELLIPSE, e.towerX + 0.7f, e.towerY)
        side.hp = 1e300
        assertEquals(4, e.conesCovering(side))
        assertEquals(81.0, e.watchfireMultiplierOn(side), 0.0)
        val hp = m.hp
        e.hit(m, 2.0, com.toasteralley.emberwatch.core.HitSource.OTHER, com.toasteralley.emberwatch.core.DamageKind.MAGMA_POOL)
        assertEquals(hp - 162.0, m.hp, 1e-6) // all sources, including other Ancients
    }

    @Test fun watchfirePlusWidensTheCone() {
        val (plain, _) = engineWithMob(watchfireLoadout(1.5, 30.0, 1.0, plus = false))
        val (widened, _) = engineWithMob(watchfireLoadout(1.5, 30.0, 1.0, plus = true))
        assertEquals(30.0, plain.watchfireAngleDeg, 1e-9)
        assertEquals(60.0, widened.watchfireAngleDeg, 1e-9)
    }

    @Test fun watchfireConvergenceResearchIsGatedAndCostsEmber() {
        val p = ResearchProject.WATCHFIRE_CONVERGENCE
        assertEquals(1, p.maxLevel)
        assertEquals(80, p.gateWave)
        assertEquals(8_000_000.0, p.emberCost(0), 0.0)
        assertEquals(48 * 3_600_000L, p.durationMs(0))
        val s = SaveData().apply { ember = 1e12; bestWave = 100; mithril = 10_000; legacyUnlockedStage = 5 }
        val bay = ResearchBay(s)
        assertEquals("Buy all 4 Watchfires", (bay.check(p) as ResearchBay.StartResult.Blocked).reason)
        assertTrue(Ancients.unlock(s, Ancient.LIGHTHOUSE))
        s.uwStats["${Ancient.LIGHTHOUSE.name}.2"] = 3
        assertEquals(4, Ancients.lights(s))
        assertEquals(ResearchBay.StartResult.Ok, bay.check(p))
        val poor = SaveData().apply { bestWave = 50; ember = 1e12; legacyUnlockedStage = 5 }
        Ancients.unlock(poor.apply { mithril = 10_000 }, Ancient.LIGHTHOUSE)
        poor.uwStats["${Ancient.LIGHTHOUSE.name}.2"] = 3
        assertEquals("Reach wave 80", (ResearchBay(poor).check(p) as ResearchBay.StartResult.Blocked).reason)
    }

    @Test fun everyAncientRunsAtCapWithoutNaN() {
        val e = GameEngine(SaveData(), AncientLoadout.all(level = 1000, plus = true), 1.0, startWave = 50, seed = 5, godMode = true)
        repeat(60 * 120) { e.step() }
        for (u in Ancient.active) e.debugTrigger(u)
        repeat(60 * 30) { e.step() }
        assertTrue(e.mobs.all { !it.hp.isNaN() })
        assertTrue(e.runEmber.isFinite() && !e.runEmber.isNaN())
        assertTrue(e.wave >= 50)
    }

    @Test fun debugTriggerForceUnlocksForTheRun() {
        val (e, _) = engineWithMob(AncientLoadout.NONE)
        assertFalse(e.trigger(Ancient.EMBER_TOWER))
        assertTrue(e.debugTrigger(Ancient.EMBER_TOWER, forceUnlock = true))
        assertTrue(e.goldenTimer > 0f)
    }

    // ------------------------------------------------------------ Stones: IAP + events
    @Test fun stonePackIdsAndGrantOncePerToken() {
        assertEquals(listOf("mithril_crate_1", "mithril_crate_2", "mithril_crate_3", "mithril_crate_4", "mithril_crate_5"), StonePacks.ALL.map { it.id })
        assertEquals(listOf(75L, 160L, 250L, 625L, 1100L), StonePacks.ALL.map { it.mithril })
        assertTrue(StonePacks.IDS.none { it in Products.IDS })
        val s = SaveData()
        assertEquals(160L, StonePacks.grant(s, "tok-1", listOf("mithril_crate_2")))
        assertEquals(0L, StonePacks.grant(s, "tok-1", listOf("mithril_crate_2")))
        assertEquals(160L, s.mithril)
        assertEquals(1100L, StonePacks.grant(s, "tok-2", listOf("mithril_crate_5")))
        assertEquals(0L, StonePacks.grant(s, "tok-3", listOf("unknown_product")))
        assertEquals(0L, StonePacks.grant(s, "", listOf("mithril_crate_1")))
        assertEquals(1260L, s.mithril)
    }

    @Test fun eventsAwardOnce() {
        val s = SaveData()
        assertEquals(20L, GameEvents.handle(s, GameEvent.BestWave(50, 250)))   // waves 100 and 200
        assertEquals(0L, GameEvents.handle(s, GameEvent.BestWave(0, 250)))
        assertEquals(10L, GameEvents.handle(s, GameEvent.BestWave(250, 300)))
        // Old flat stage-milestone Mithril is retired; the per-wave table lives in StageMithril.
        assertEquals(0L, GameEvents.handle(s, GameEvent.StageMilestone(3, 0)))
        assertEquals(0L, GameEvents.handle(s, GameEvent.StageMilestone(3, 1)))
        assertEquals(200L, GameEvents.handle(s, GameEvent.StageClear(2)))
        assertEquals(0L, GameEvents.handle(s, GameEvent.StageClear(2)))
        for (a in GameAchievement.entries) {
            assertEquals(a.stones, GameEvents.handle(s, GameEvent.Achievement(a)))
            assertEquals(0L, GameEvents.handle(s, GameEvent.Achievement(a)))
        }
        // Boss kills no longer pay Mithril (farmable Mithril comes from clearing wave 100, 200, …).
        assertEquals(0L, GameEvents.handle(s, GameEvent.BossKill(4)))
        assertEquals(0L, GameEvents.handle(s, GameEvent.BossKill(4)))
    }

    @Test fun awardedEventsSurviveSaveRoundTripKeys() {
        val s = SaveData()
        GameEvents.handle(s, GameEvent.StageClear(1))
        assertTrue("stageclear:1" in s.awardedEvents)
    }

    // ------------------------------------------------------------ migration: old Diamond Ancients refunded
    @Test fun migrationRefundsDiamondsForRemovedAncients() {
        assertEquals(0L, SaveMigrations.oldUwDiamondsSpent(0))
        assertEquals(20L, SaveMigrations.oldUwDiamondsSpent(1))
        assertEquals(54L, SaveMigrations.oldUwDiamondsSpent(3))          // 20 + 14 + 20
        val s = SaveData().apply { version = 5; diamonds = 7 }
        val m = SaveMigrations.migrate(s, 5, LegacyFields(oldAncients = mapOf("EMBER_NOVA" to 3, "CHAIN_ARC" to 1, "GRAVITY_WELL" to 0, "SOMETHING_ELSE" to 9)))
        assertEquals(7L + 54 + 20, m.diamonds)
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        // a v6 save is not refunded again
        val again = SaveMigrations.migrate(m, SaveData.CURRENT_VERSION, LegacyFields(oldAncients = mapOf("EMBER_NOVA" to 3)))
        assertEquals(81L, again.diamonds)
    }

    @Test fun migrationRefundsMithrilForRetiredAncientsIdempotently() {
        // Unlocked as 3rd and 5th slots (150 + 600), plus some stat levels and two Plus purchases.
        val sm = Ancient.SMART_MISSILES
        val ilm = Ancient.INNER_LAND_MINES
        val s = SaveData().apply {
            version = 11
            mithril = 10
            // Written with the earlier internal names, as a v11 save from before the Ancients rename would be.
            uwUnlockOrder += listOf("GOLDEN_TOWER", "BLACK_HOLE", "SMART_MISSILES", "DEATH_WAVE", "INNER_LAND_MINES")
            uwStats["${sm.name}.0"] = 2
            uwStats["${ilm.name}.1"] = 1
            uwPlus += "GOLDEN_TOWER"
            uwPlus += sm.name
            uwPlus += ilm.name
            lifetime.mithrilSpentAncients = 10_000
        }
        val unlockRefund = 150L + 600L
        val statRefund = sm.stat(0).cost(0) + sm.stat(0).cost(1) + ilm.stat(1).cost(0)
        // 3 Plus owned; retiring 2 leaves 1, so refund the last two Plus slots (750+1000 under the 9-cost table? 
        // Wait: PLUS costs are by count already owned at purchase time. Total paid for 3 plus = 500+750+1000.
        // After removing 2, 1 remains, should have paid 500. Refund 750+1000.
        val plusRefund = 750L + 1000L
        val expected = unlockRefund + statRefund + plusRefund
        val m = SaveMigrations.migrate(s, 11, LegacyFields())
        assertEquals(15, SaveData.CURRENT_VERSION)
        assertEquals(SaveData.CURRENT_VERSION, m.version)
        assertEquals(10L + expected, m.mithril)
        assertFalse("SMART_MISSILES" in m.uwUnlockOrder)
        assertFalse("INNER_LAND_MINES" in m.uwUnlockOrder)
        assertEquals(listOf("EMBER_TOWER", "EMBER_VORTEX", "INFERNO_RING"), m.uwUnlockOrder)
        assertFalse(sm.name in m.uwPlus)
        assertFalse(ilm.name in m.uwPlus)
        assertTrue("EMBER_TOWER" in m.uwPlus)
        assertTrue(m.uwStats.keys.none { it.startsWith("SMART_MISSILES") || it.startsWith("INNER_LAND_MINES") })
        val again = m.mithril
        assertEquals(0L, SaveMigrations.refundRetiredAncients(m))
        assertEquals(again, m.mithril)
        val rerun = SaveMigrations.migrate(m, SaveData.CURRENT_VERSION, LegacyFields())
        assertEquals(again, rerun.mithril)
    }

    @Test fun emberTowerRenameKeepsKeysAndShowsEmberMultiplierFirst() {
        val u = Ancient.EMBER_TOWER
        assertEquals("Ember Tower", u.label)
        assertEquals("Ember Tower+", u.plusLabel)
        assertEquals("Ember Tower", DamageKind.EMBER_TOWER.label)
        assertEquals("EMBER_TOWER", u.name)
        assertEquals(listOf("Ember Multiplier", "Duration", "Cooldown"), u.stats.map { it.label })
        assertEquals(2.0, u.stat(0).value(0), 1e-9)
        assertEquals(15.0, u.stat(0).value(30), 1e-9)
        assertEquals(30, u.stat(0).maxLevel)
        assertFalse(Ancient.entries.any { it.label.contains("Gilded", ignoreCase = true) || it.plusLabel.contains("Gilded", ignoreCase = true) })
    }
}
