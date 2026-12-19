package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Requisition and Hive: the two long-haul Ultimate Weapons (Mithril stats + Research Bay Duration / Cooldown lines). */
class RequisitionHiveTest {
    private fun rich() = SaveData().apply { mithril = 10_000_000 }

    private fun loadout(vararg us: Ultimate, plus: Boolean = false, levels: Map<Pair<Ultimate, Int>, Int> = emptyMap()) =
        UltimateLoadout(
            us.toSet(),
            Ultimate.active.associateWith { u -> DoubleArray(3) { i -> u.stat(i).value(levels[u to i] ?: 0) } },
            if (plus) us.toSet() else emptySet(),
        )

    private fun steps(e: GameEngine, seconds: Double) = repeat((seconds / GameEngine.STEP).toInt()) { e.step() }

    // ------------------------------------------------------------ roster, stats, unlocks
    @Test fun requisitionAndHiveArePlayableWithThreeMithrilStats() {
        assertTrue(Ultimate.REQUISITION in Ultimate.active && Ultimate.HIVE in Ultimate.active)
        assertEquals(9, Ultimate.active.size)
        val r = Ultimate.REQUISITION
        assertEquals("Requisition", r.label); assertEquals("Requisition+", r.plusLabel)
        assertEquals(listOf("Cash Siphon", "Duration", "Cooldown"), r.stats.map { it.label })
        assertEquals(30, r.stat(0).maxLevel); assertEquals(1.5, r.stat(0).value(0), 1e-9); assertEquals(12.0, r.stat(0).value(30), 1e-9)
        assertEquals("x1.5", r.stat(0).format(0)); assertEquals("x12", r.stat(0).format(30))
        val h = Ultimate.HIVE
        assertEquals("Hive", h.label); assertEquals("Hive+", h.plusLabel)
        assertEquals(listOf("Drones", "Duration", "Cooldown"), h.stats.map { it.label })
        assertEquals(18, h.stat(0).maxLevel)
        assertEquals(2, Ultimates.hiveDrones(0)); assertEquals(11, Ultimates.hiveDrones(9)); assertEquals(20, Ultimates.hiveDrones(18))
        assertEquals(20, Ultimates.hiveDrones(99))
        for (l in 0 until 18) assertEquals(1, Ultimates.hiveDrones(l + 1) - Ultimates.hiveDrones(l))
        for (u in listOf(r, h)) {
            assertEquals(30, u.stat(1).maxLevel); assertEquals(30.0, u.stat(1).value(0), 1e-9); assertEquals(60.0, u.stat(1).value(30), 1e-9)
            assertEquals(24, u.stat(2).maxLevel); assertEquals(300.0, u.stat(2).value(0), 1e-9); assertEquals(60.0, u.stat(2).value(24), 1e-9)
            assertFalse(u.isRetired)
        }
    }

    @Test fun unlockAndUpgradeRequisitionAndHiveWithMithril() {
        val s = rich()
        assertFalse(Ultimates.canUpgrade(s, Ultimate.REQUISITION, 0))
        assertTrue(Ultimates.unlock(s, Ultimate.HIVE))
        assertEquals(10_000_000L - 500, s.mithril)   // first slot costs 500 (1.3.68 ladder)
        assertTrue(Ultimates.unlock(s, Ultimate.REQUISITION))
        assertEquals(10_000_000L - 500 - 1000, s.mithril)
        for (u in listOf(Ultimate.REQUISITION, Ultimate.HIVE)) for (i in 0 until 3) {
            val st = u.stat(i)
            repeat(st.maxLevel) { assertTrue(Ultimates.upgrade(s, u, i)) }
            assertFalse(Ultimates.upgrade(s, u, i))
            assertEquals(st.maxLevel, Ultimates.level(s, u, i))
        }
        assertFalse(Ultimates.plusAvailable(s))
        Ultimate.active.filter { it != Ultimate.REQUISITION && it != Ultimate.HIVE }.forEach { assertTrue(Ultimates.unlock(s, it)) }
        assertTrue(Ultimates.plusAvailable(s))
        assertTrue(Ultimates.buyPlus(s, Ultimate.REQUISITION))
        assertTrue(Ultimates.buyPlus(s, Ultimate.HIVE))
    }

    // ------------------------------------------------------------ timing curves
    @Test fun cooldownCurve300To60WithMithrilThen40WithResearch() {
        for (u in listOf(Ultimate.REQUISITION, Ultimate.HIVE)) {
            val s = SaveData()
            val cd = u.stat(2)
            assertEquals("$u L0", 300.0, cd.value(0), 1e-9)
            for (l in 0..24) assertEquals("$u L$l", 300.0 - 10.0 * l, cd.value(l), 1e-6)
            assertEquals(300.0, Ultimates.effectiveCooldown(s, u), 1e-9)
            s.uwStats[u.name + ".2"] = 24
            assertEquals("$u Mithril max", 60.0, Ultimates.effectiveCooldown(s, u), 1e-6)
            val line = if (u == Ultimate.REQUISITION) ResearchProject.REQUISITION_COOLDOWN else ResearchProject.HIVE_COOLDOWN
            for (l in 1..10) {
                s.research[line.saveKey] = l
                assertEquals("$u research $l", 60.0 - 2.0 * l, Ultimates.effectiveCooldown(s, u), 1e-6)
            }
            assertEquals("$u fully maxed", 40.0, Ultimates.effectiveCooldown(s, u), 1e-6)
            s.research[line.saveKey] = 50   // never below 40 s
            assertTrue(Ultimates.effectiveCooldown(s, u) >= 40.0)
        }
    }

    @Test fun uptimeCurve30To60WithMithrilThen120WithResearch() {
        for (u in listOf(Ultimate.REQUISITION, Ultimate.HIVE)) {
            val s = SaveData()
            for (l in 0..30) assertEquals("$u L$l", 30.0 + l, u.stat(1).value(l), 1e-6)
            assertEquals(30.0, Ultimates.effectiveDuration(s, u), 1e-9)
            s.uwStats[u.name + ".1"] = 30
            assertEquals(60.0, Ultimates.effectiveDuration(s, u), 1e-6)
            val line = if (u == Ultimate.REQUISITION) ResearchProject.REQUISITION_DURATION else ResearchProject.HIVE_DURATION
            for (l in 1..12) {
                s.research[line.saveKey] = l
                assertEquals("$u research $l", 60.0 + 5.0 * l, Ultimates.effectiveDuration(s, u), 1e-6)
            }
            assertEquals("$u fully maxed: 2 minutes", 120.0, Ultimates.effectiveDuration(s, u), 1e-6)
            s.research[line.saveKey] = 40
            assertEquals(120.0, Ultimates.effectiveDuration(s, u), 1e-6)
        }
    }

    @Test fun researchLinesFollowTheBayPatternAndNeedTheUltimate() {
        val lines = listOf(ResearchProject.REQUISITION_DURATION, ResearchProject.REQUISITION_COOLDOWN,
            ResearchProject.HIVE_DURATION, ResearchProject.HIVE_COOLDOWN)
        assertEquals(listOf(12, 10, 12, 10), lines.map { it.maxLevel })
        assertEquals(listOf("Requisition Duration Research", "Requisition Cooldown Research", "Hive Duration Research", "Hive Cooldown Research"), lines.map { it.label })
        for (p in lines) {
            assertEquals(ResearchTab.CORE, p.tab)
            assertFalse(p.isRetired || p.isWorkshopLine || p.isOverdrive)
            assertEquals(20, p.gateWave)
            var prevC = 0.0; var prevD = 0L
            for (l in 0 until p.maxLevel) {
                assertTrue(p.emberCost(l) > prevC); prevC = p.emberCost(l)
                assertTrue(p.durationMs(l) > prevD); prevD = p.durationMs(l)
            }
        }
        val s = SaveData().apply { ember = 1e12; bestWave = 100; legacyUnlockedStage = 5; mithril = 100_000 }
        val bay = ResearchBay(s)
        assertEquals("Unlock Requisition", (bay.check(ResearchProject.REQUISITION_DURATION) as ResearchBay.StartResult.Blocked).reason)
        assertEquals("Unlock Hive", (bay.check(ResearchProject.HIVE_COOLDOWN) as ResearchBay.StartResult.Blocked).reason)
        Ultimates.unlock(s, Ultimate.REQUISITION); Ultimates.unlock(s, Ultimate.HIVE)
        for (p in lines) assertEquals(p.name, ResearchBay.StartResult.Ok, bay.check(p))
    }

    @Test fun engineUsesResearchBonusesForUptimeAndCooldown() {
        val s = SaveData()
        s.uwStats["REQUISITION.1"] = 30; s.uwStats["REQUISITION.2"] = 24
        s.research[ResearchProject.REQUISITION_DURATION.saveKey] = 12
        s.research[ResearchProject.REQUISITION_COOLDOWN.saveKey] = 10
        s.uwStats["HIVE.1"] = 30; s.uwStats["HIVE.2"] = 24
        s.research[ResearchProject.HIVE_DURATION.saveKey] = 12
        s.research[ResearchProject.HIVE_COOLDOWN.saveKey] = 10
        val e = GameEngine(s, loadout(Ultimate.REQUISITION, Ultimate.HIVE), 1.0, seed = 3, godMode = true)
        assertEquals(40f, e.cooldownOf(Ultimate.REQUISITION)!!, 1e-3f)
        assertEquals(40f, e.cooldownOf(Ultimate.HIVE)!!, 1e-3f)
        assertEquals(120f, e.longHaulDuration(Ultimate.REQUISITION), 1e-3f)
        assertTrue(e.debugTrigger(Ultimate.REQUISITION))
        assertEquals(120f, e.requisitionTimer, 1e-3f)
        assertTrue(e.debugTrigger(Ultimate.HIVE))
        assertEquals(120f, e.hiveTimer, 1e-3f)
    }

    // ------------------------------------------------------------ Requisition gameplay
    private fun killOne(e: GameEngine): Double {
        val before = e.cash
        val m = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - 0.6f)
        e.hit(m, 1e300, HitSource.OTHER, DamageKind.OTHER)
        assertFalse(m.alive)
        return e.cash - before
    }

    @Test fun requisitionSiphonsBonusCashOnlyWhileActive() {
        val base = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val plain = killOne(base)
        assertTrue(plain > 0.0)

        val e = GameEngine(SaveData(), loadout(Ultimate.REQUISITION), 1.0, seed = 3, godMode = true)
        assertEquals(plain, killOne(e), plain * 1e-9)   // not active yet
        assertTrue(e.debugTrigger(Ultimate.REQUISITION))
        assertEquals(30f, e.requisitionTimer, 1e-3f)
        val got = killOne(e)
        assertEquals("plain=$plain got=$got reqCash=" + e.requisitionCash + " siphon=" + e.ultimates.v(Ultimate.REQUISITION, 0),
            plain * 1.5, got, plain * 1e-6)   // L0 Cash Siphon x1.5
        steps(e, 30.5)
        assertEquals(0f, e.requisitionTimer, 0f)
        val before = e.cash
        val m = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - 0.6f)
        e.hit(m, 1e300, HitSource.OTHER, DamageKind.OTHER)
        assertEquals("expired: plain kill pays base cash", m.cash * StageDefinitions.get(1).bountyMult, (e.cash - before) / 1.0, m.cash * 1e-6)   // Stage 1 reward multiplier applies to cash
    }

    @Test fun maxedCashSiphonPaysTwelveTimesAndPlusBurstsEveryTenthDeath() {
        val plain = killOne(GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 3, godMode = true))
        val maxed = loadout(Ultimate.REQUISITION, levels = mapOf((Ultimate.REQUISITION to 0) to 30))
        val e = GameEngine(SaveData(), maxed, 1.0, seed = 3, godMode = true)
        e.debugTrigger(Ultimate.REQUISITION)
        assertEquals(plain * 12.0, killOne(e), plain * 1e-6)

        val p = GameEngine(SaveData(), loadout(Ultimate.REQUISITION, plus = true), 1.0, seed = 3, godMode = true)
        p.debugTrigger(Ultimate.REQUISITION)
        var total = 0.0
        repeat(10) { total += killOne(p) }
        // 10 deaths at x1.5, plus one burst on the 10th death worth another x1.5
        assertEquals(plain * 1.5 * 10 + plain * 1.5, total, plain * 1e-6)
        assertEquals(10, p.requisitionDeaths)
    }

    // ------------------------------------------------------------ Hive gameplay
    @Test fun hiveStartsWithTwoDronesAndCapsAtTwenty() {
        val e0 = GameEngine(SaveData(), loadout(Ultimate.HIVE), 1.0, seed = 3, godMode = true)
        assertEquals(2, e0.hiveDroneCount)
        e0.spawnMob(MobShape.ELLIPSE, 0.5f, 0.3f)
        assertTrue(e0.debugTrigger(Ultimate.HIVE))
        assertEquals(2, e0.hiveDrones.size)
        assertEquals(30f, e0.hiveTimer, 1e-3f)

        val e18 = GameEngine(SaveData(), loadout(Ultimate.HIVE, levels = mapOf((Ultimate.HIVE to 0) to 18)), 1.0, seed = 3, godMode = true)
        assertEquals(20, e18.hiveDroneCount)
        e18.debugTrigger(Ultimate.HIVE)
        assertEquals(20, e18.hiveDrones.size)
        assertEquals(20, e18.hiveDrones.map { it.x to it.y }.toSet().size)
        for (d in e18.hiveDrones) assertTrue(d.x in 0f..1f && d.y > 0f && d.y < e18.towerY)
        steps(e18, 30.5)
        assertEquals(0f, e18.hiveTimer, 0f)
        assertTrue(e18.hiveDrones.isEmpty())
    }

    @Test fun hiveConvertsNonBossMobsIntoFriendliesThatHuntAndDamageEnemies() {
        val e = GameEngine(SaveData(), loadout(Ultimate.HIVE, levels = mapOf((Ultimate.HIVE to 0) to 18)), 1.0, seed = 7, godMode = true)
        val mobs = (0 until 6).map { i -> e.spawnMob(MobShape.ELLIPSE, 0.15f + 0.14f * i, 0.5f).also { it.hp = 1e12 } }
        val boss = e.spawnBoss().also { it.x = 0.5f; it.y = 0.6f; it.hp = 1e15 }   // cannot be converted: stays as a target
        assertTrue(e.debugTrigger(Ultimate.HIVE))
        var guard = 0
        while (e.hiveAllies.isEmpty() && guard++ < 60 * 10) e.step()
        assertTrue("a drone bolt converted a mob", e.hiveAllies.isNotEmpty())
        assertTrue(e.hiveConversions >= 1)
        val dmgBefore = e.runStats.damageByKind[DamageKind.HIVE.ordinal]
        val bossBefore = boss.hp
        steps(e, 8.0)
        assertTrue("friendly units damaged the boss: " + bossBefore + " -> " + boss.hp,
            boss.hp < bossBefore && e.runStats.damageByKind[DamageKind.HIVE.ordinal] > dmgBefore)
        assertTrue(mobs.isNotEmpty())
    }

    @Test fun hiveNeverConvertsBosses() {
        val e = GameEngine(SaveData(), loadout(Ultimate.HIVE, levels = mapOf((Ultimate.HIVE to 0) to 18)), 1.0, seed = 9, godMode = true)
        val b = e.spawnBoss(); b.x = 0.5f; b.y = 0.4f; b.hp = 1e30
        e.debugTrigger(Ultimate.HIVE)
        var convertedWhileOnlyBoss = 0
        repeat(60 * 8) {
            e.step()
            e.mobs.removeAll { !it.isBoss }   // wave spawns would add convertible mobs; keep only the boss
            convertedWhileOnlyBoss += e.hiveConversions
        }
        assertTrue(e.hiveAllies.isEmpty())
        assertEquals(0, convertedWhileOnlyBoss)
        assertTrue(b.alive)
    }

    @Test fun hivePlusFriendlyExplodesOnItsFinalHit() {
        // Bosses can never be converted, so they stay enemies and soak up friendly-unit hits and Hive+ splash.
        class Result(val bossLost: Double, val conversions: Int, val hiveDamage: Double, val splashFx: Int)
        fun run(plus: Boolean): Result {
            val e = GameEngine(SaveData(), loadout(Ultimate.HIVE, plus = plus, levels = mapOf((Ultimate.HIVE to 0) to 18)), 1.0, seed = 11, godMode = true)
            val bosses = (0 until 4).map { i -> e.spawnBoss().also { it.x = 0.46f + 0.025f * i; it.y = 0.5f; it.hp = 1e15 } }
            (0 until 6).forEach { i -> e.spawnMob(MobShape.ELLIPSE, 0.2f + 0.12f * i, 0.35f).hp = 1e15 }
            e.debugTrigger(Ultimate.HIVE)
            var splashFx = 0
            repeat(60 * 25) {
                e.step()
                splashFx += e.fx.count { it.kind == FxKind.NOVA && it.x2 == GameEngine.HIVE_PLUS_SPLASH }
            }
            return Result(bosses.sumOf { 1e15 - it.hp }, e.hiveConversions, e.runStats.damageByKind[DamageKind.HIVE.ordinal], splashFx)
        }
        val plain = run(false)
        val plus = run(true)
        val info = "plain lost=" + plain.bossLost + " conv=" + plain.conversions + " hiveDmg=" + plain.hiveDamage + " splashFx=" + plain.splashFx +
            " | plus lost=" + plus.bossLost + " conv=" + plus.conversions + " hiveDmg=" + plus.hiveDamage + " splashFx=" + plus.splashFx
        assertTrue("Hive converted mobs: $info", plain.conversions > 0 && plus.conversions > 0)
        assertTrue("friendly units damaged the bosses: $info", plain.bossLost > 0.0 && plain.hiveDamage > 0.0)
        assertEquals("no splash without Hive+: $info", 0, plain.splashFx)
        assertTrue("Hive+ final-hit explosions happened: $info", plus.splashFx > 0)
        assertTrue("Hive+ splash adds damage: $info", plus.bossLost > plain.bossLost && plus.hiveDamage > plain.hiveDamage)
    }

    @Test fun bothUltimatesRunAtCapWithoutNaN() {
        val e = GameEngine(SaveData(), UltimateLoadout.all(level = 1000, plus = true), 1.0, startWave = 30, seed = 5, godMode = true)
        repeat(60 * 90) { e.step() }
        assertTrue(e.cash.isFinite() && e.hiveAllies.all { it.x.isFinite() && it.y.isFinite() })
    }

    // ------------------------------------------------------------ save compatibility
    @Test fun oldSevenUltimateSaveLoadsUnchanged() {
        val old = JSONObject()
            .put("version", SaveData.CURRENT_VERSION)
            .put("mithril", 1234)
            .put("uwUnlockOrder", JSONArray(listOf("GOLDEN_TOWER", "BLACK_HOLE", "DEATH_WAVE", "LIGHTHOUSE", "CHRONO_FIELD", "CHAIN_LIGHTNING", "POISON_SWAMP")))
            .put("uwStats", JSONObject().put("GOLDEN_TOWER.0", 12).put("POISON_SWAMP.2", 7).put("LIGHTHOUSE.2", 3))
            .put("uwPlus", JSONArray(listOf("GOLDEN_TOWER", "POISON_SWAMP")))
        val s = SaveStore.fromJson(old)
        assertEquals(1234L, s.mithril)
        assertEquals(7, Ultimates.unlockedCount(s))
        assertEquals(12, Ultimates.level(s, Ultimate.GOLDEN_TOWER, 0))
        assertEquals(7, Ultimates.level(s, Ultimate.POISON_SWAMP, 2))
        assertEquals(4, Ultimates.lights(s))
        assertEquals(2, Ultimates.plusCount(s))
        assertFalse(Ultimates.isUnlocked(s, Ultimate.REQUISITION))
        assertFalse(Ultimates.isUnlocked(s, Ultimate.HIVE))
        // All seven owned: the 8th unlock is the next slot (7,750 on the 1.3.68 ladder), and Plus waits for all nine.
        assertEquals(7750L, Ultimates.nextUnlockCost(s))
        assertFalse(Ultimates.plusAvailable(s))
        assertTrue(Ultimates.hasPlus(s, Ultimate.GOLDEN_TOWER))
        val round = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(s.uwUnlockOrder, round.uwUnlockOrder)
        assertEquals(s.uwStats, round.uwStats)
        assertEquals(s.uwPlus, round.uwPlus)
        val loadout = UltimateLoadout.from(round)
        assertEquals(7, loadout.unlocked.size)
        assertNotNull(GameEngine(round, loadout, 1.0, seed = 1))
    }

    @Test fun newSaveWithRequisitionAndHiveRoundTrips() {
        val s = rich()
        Ultimate.active.forEach { Ultimates.unlock(s, it) }
        s.uwStats["REQUISITION.0"] = 17; s.uwStats["HIVE.0"] = 18
        s.research[ResearchProject.HIVE_DURATION.saveKey] = 5
        Ultimates.buyPlus(s, Ultimate.HIVE)
        val round = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(9, Ultimates.unlockedCount(round))
        assertEquals(17, Ultimates.level(round, Ultimate.REQUISITION, 0))
        assertEquals(20, Ultimates.hiveDrones(Ultimates.level(round, Ultimate.HIVE, 0)))
        assertEquals(5, round.level(ResearchProject.HIVE_DURATION))
        assertTrue(Ultimates.hasPlus(round, Ultimate.HIVE))
    }
}
