package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.68: Magma Pool lava amplification zone, Magma Pool Ember Multiplier, Magma Pool Cooldown Research, Ashfall coverage band. */
class MagmaAshfallReworkTest {
    private fun rich() = SaveData().apply { mithril = 100_000_000 }

    private fun loadout(
        vararg us: Ultimate,
        plus: Boolean = false,
        levels: Map<Pair<Ultimate, Int>, Int> = emptyMap(),
        save: SaveData = SaveData(),
    ) = UltimateLoadout(
        us.toSet(),
        Ultimate.active.associateWith { u -> DoubleArray(u.stats.size) { i -> u.stat(i).value(levels[u to i] ?: 0) } },
        if (plus) us.toSet() else emptySet(),
        magmaCooldown = Ultimates.magmaCooldown(save),
        ashfallCoverage = Ultimates.ashfallCoverage(save),
        magmaDamageLevel = levels[Ultimate.POISON_SWAMP to 0] ?: 0,
    )

    private fun unlockAll(s: SaveData) { Ultimate.active.forEach { if (!Ultimates.isUnlocked(s, it)) Ultimates.unlock(s, it) } }

    // ------------------------------------------------------------ Magma Pool Damage curve
    @Test fun magmaDamageCurvePinsAnchorsAndRisesStrictly() {
        val d = Ultimate.POISON_SWAMP.stat(0)
        assertEquals("Damage", d.label)
        assertEquals(30, d.maxLevel)
        assertEquals(9.70, d.value(0), 1e-9)
        assertEquals(18.40, d.value(1), 1e-9); assertEquals(31.20, d.value(2), 1e-9)
        assertEquals(49.50, d.value(3), 1e-9); assertEquals(74.80, d.value(4), 1e-9)
        assertEquals(780.0, d.value(22), 1e-9)
        assertEquals(8364.77, d.value(30), 1e-9)
        assertEquals(8364.77, d.value(45), 1e-9)   // old saves past the new cap clamp to L30
        for (l in 0 until 30) assertTrue("L$l -> L${l + 1}", d.value(l + 1) > d.value(l))
        // middle climb is gradual compared with the endgame rocket
        assertTrue(d.value(22) / d.value(4) < 11.0)
        assertTrue(d.value(30) / d.value(22) > 10.0)
        assertEquals(31, MAGMA_DAMAGE.size)
    }

    @Test fun magmaEmberMultiplierRunsFromOneToFour() {
        val m = Ultimate.POISON_SWAMP
        assertEquals(listOf("Damage", "Duration", "Cooldown", "Ember Multiplier"), m.stats.map { it.label })
        assertEquals(30, m.stat(3).maxLevel)
        assertEquals(1.0, m.stat(3).value(0), 1e-9)
        assertEquals(4.0, m.stat(3).value(30), 1e-9)
        for (l in 0..30) assertEquals("L$l", 1.0 + 0.1 * l, m.stat(3).value(l), 1e-9)
        assertEquals("x1", m.stat(3).format(0)); assertEquals("x4", m.stat(3).format(30))
        assertEquals("Magma Pool+", m.plusLabel)
        assertEquals("Enemies inside the lava take +50% burn damage from tower hits", m.plusDescription)
        assertTrue(m.description.contains("+25% Tribute"))
        assertTrue(m.description.contains("Ember Multiplier"))
        assertFalse(m.description.contains("ticks"))
    }

    @Test fun oldThreeStatSavesLoadFourthStatsAtLevelZero() {
        val s = rich(); unlockAll(s)
        s.uwStats["POISON_SWAMP.0"] = 40   // old 40-level Damage
        s.uwStats["POISON_SWAMP.1"] = 7
        s.uwStats["POISON_SWAMP.2"] = 20
        s.uwStats["CHRONO_FIELD.1"] = 5
        val json = SaveStore.toJson(s)
        val back = SaveStore.fromJson(JSONObject(json.toString()))
        assertEquals(0, Ultimates.level(back, Ultimate.POISON_SWAMP, 3))
        assertEquals(0, Ultimates.level(back, Ultimate.CHRONO_FIELD, 3))
        assertEquals(30, Ultimates.level(back, Ultimate.POISON_SWAMP, 0))   // clamped to the new cap
        assertEquals(8364.77, Ultimates.value(back, Ultimate.POISON_SWAMP, 0), 1e-9)
        assertEquals(7, Ultimates.level(back, Ultimate.POISON_SWAMP, 1))
        assertEquals(1.0, Ultimates.magmaEmberMultiplier(back), 1e-9)
        assertEquals(0.20, Ultimates.ashfallCoverage(back), 1e-9)
        val lo = UltimateLoadout.from(back)
        assertEquals(4, lo.values[Ultimate.POISON_SWAMP]!!.size)
        assertEquals(4, lo.values[Ultimate.CHRONO_FIELD]!!.size)
        assertEquals(1.0, lo.v(Ultimate.POISON_SWAMP, 3), 1e-9)
        // the 4th stat is buyable and bulk-buyable like the others
        back.mithril = 100_000_000
        assertTrue(Ultimates.upgrade(back, Ultimate.POISON_SWAMP, 3))
        assertEquals(1, Ultimates.level(back, Ultimate.POISON_SWAMP, 3))
        assertTrue(BulkBuy.buyUltimate(back, Ultimate.CHRONO_FIELD, 3, BulkTier.X1) > 0 || BulkBuy.ultimateQuote(back, Ultimate.CHRONO_FIELD, 3, BulkTier.X1).any.not())
    }

    // ------------------------------------------------------------ Magma Pool cooldown
    @Test fun magmaCooldownReachesTenSecondsWithMaxResearch() {
        val s = rich(); unlockAll(s)
        assertEquals(120.0, Ultimates.magmaCooldown(s), 1e-9)
        s.uwStats["POISON_SWAMP.2"] = 20
        assertEquals(40.0, Ultimates.magmaCooldown(s), 1e-9)
        val p = ResearchProject.MAGMA_COOLDOWN
        assertEquals("Magma Pool Cooldown Research", p.label)
        assertEquals(15, p.maxLevel); assertEquals(20, p.gateWave)
        for (l in 1..15) { s.research[p.saveKey] = l; assertEquals("research L$l", 40.0 - 2.0 * l, Ultimates.magmaCooldown(s), 1e-9) }
        assertEquals(10.0, Ultimates.magmaCooldown(s), 1e-9)
        val bay = ResearchBay(SaveData().apply { bestWave = 20 })
        assertTrue(bay.check(p) is ResearchBay.StartResult.Blocked)   // Magma Pool locked
        val e = GameEngine(s, UltimateLoadout.from(s), 1.0, seed = 3, godMode = true)
        assertEquals(10f, e.cooldownOf(Ultimate.POISON_SWAMP)!!, 1e-4f)
    }

    // ------------------------------------------------------------ Magma Pool gameplay
    private fun mobInLava(e: GameEngine) = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - 0.1f).also { it.hp = 1e6; it.shield = 0.0 }
    private fun mobAboveLava(e: GameEngine) = e.spawnMob(MobShape.ELLIPSE, e.towerX, 0.02f).also { it.hp = 1e6; it.shield = 0.0 }

    private fun towerHitDamage(e: GameEngine, m: Mob): Double {
        val before = m.hp + m.shield
        e.hit(m, 1.0, HitSource.TOWER, DamageKind.TOWER)
        return before - (m.hp + m.shield)
    }

    @Test fun lavaAmplifiesTowerHitsAndPlusAddsFiftyPercent() {
        val plain = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val base = towerHitDamage(plain, mobInLava(plain))
        assertTrue(base > 0.0)

        val e = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP), 1.0, seed = 3, godMode = true)
        assertEquals("inactive: no amplification", base, towerHitDamage(e, mobInLava(e)), base * 1e-6)
        assertTrue(e.debugTrigger(Ultimate.POISON_SWAMP))
        assertTrue(e.swampTimer > 0f)
        val inside = mobInLava(e)
        assertTrue(e.inMagmaPool(inside))
        assertEquals(base * 9.70, towerHitDamage(e, inside), base * 1e-6)
        val outside = mobAboveLava(e)
        assertFalse(e.inMagmaPool(outside))
        assertEquals(base, towerHitDamage(e, outside), base * 1e-6)
        // no passive lava ticks any more
        val hp = inside.hp
        repeat(120) { e.step() }
        assertTrue(e.swampTimer > 0f)

        val maxed = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP, levels = mapOf(Ultimate.POISON_SWAMP to 0 to 30)), 1.0, seed = 3, godMode = true)
        maxed.debugTrigger(Ultimate.POISON_SWAMP)
        assertEquals(base * 8364.77, towerHitDamage(maxed, mobInLava(maxed)), base * 8364.77 * 1e-6)

        val plus = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP, plus = true), 1.0, seed = 3, godMode = true)
        plus.debugTrigger(Ultimate.POISON_SWAMP)
        val pm = mobInLava(plus)
        assertEquals(base * 9.70 * 1.5, towerHitDamage(plus, pm), base * 1e-6)
        assertEquals("Magma Pool+ no longer slows", 1f, plus.slowFactor(pm), 0f)
    }

    @Test fun activeMagmaPoolPaysTributeBonusAndEmberMultiplier() {
        fun kill(e: GameEngine): Pair<Double, Double> {
            val c0 = e.cash; val m0 = e.runEmber
            val m = e.spawnMob(MobShape.HEPTAGON, e.towerX, e.towerY - 0.3f)   // Scout: always drops its base Ember
            e.hit(m, 1e300, HitSource.OTHER, DamageKind.OTHER)
            assertFalse(m.alive)
            return (e.cash - c0) to (e.runEmber - m0)
        }
        val base = kill(GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 3, godMode = true))
        assertTrue(base.first > 0 && base.second > 0)

        val idle = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP, levels = mapOf(Ultimate.POISON_SWAMP to 3 to 30)), 1.0, seed = 3, godMode = true)
        val k0 = kill(idle)
        assertEquals(base.first, k0.first, base.first * 1e-9); assertEquals(base.second, k0.second, base.second * 1e-9)

        val l0 = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP), 1.0, seed = 3, godMode = true)
        l0.debugTrigger(Ultimate.POISON_SWAMP)
        val k1 = kill(l0)
        assertEquals(base.first * 1.25, k1.first, base.first * 1e-9)
        assertEquals(base.second * 1.0, k1.second, base.second * 1e-9)

        val l30 = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP, levels = mapOf(Ultimate.POISON_SWAMP to 3 to 30)), 1.0, seed = 3, godMode = true)
        l30.debugTrigger(Ultimate.POISON_SWAMP)
        val k2 = kill(l30)
        assertEquals(base.first * 1.25, k2.first, base.first * 1e-9)
        assertEquals(base.second * 4.0, k2.second, base.second * 1e-9)

        val l15 = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP, levels = mapOf(Ultimate.POISON_SWAMP to 3 to 15)), 1.0, seed = 3, godMode = true)
        l15.debugTrigger(Ultimate.POISON_SWAMP)
        assertEquals(base.second * 2.5, kill(l15).second, base.second * 1e-9)
    }

    @Test fun magmaCoverageRunsFromThirtyFiveToEightyFivePercent() {
        assertEquals(0.35, Ultimates.magmaCoverage(0), 1e-9)
        assertEquals(0.85, Ultimates.magmaCoverage(30), 1e-9)
        for (l in 0 until 30) assertTrue(Ultimates.magmaCoverage(l + 1) > Ultimates.magmaCoverage(l))
        val e = GameEngine(SaveData(), loadout(Ultimate.POISON_SWAMP, levels = mapOf(Ultimate.POISON_SWAMP to 0 to 30)), 1.0, seed = 3, godMode = true)
        assertEquals((e.towerY * 0.15).toFloat(), e.magmaBandTop, 1e-4f)
    }

    // ------------------------------------------------------------ Ashfall coverage
    @Test fun ashfallCoverageRunsTwentyToSixtyToEightyFivePercent() {
        val a = Ultimate.CHRONO_FIELD
        assertEquals(listOf("Duration", "Slow", "Cooldown", "Coverage"), a.stats.map { it.label })
        assertEquals(20, a.stat(3).maxLevel)
        assertEquals(0.20, a.stat(3).value(0), 1e-9)
        assertEquals(0.60, a.stat(3).value(20), 1e-9)
        for (l in 0..20) assertEquals("L$l", 0.20 + 0.02 * l, a.stat(3).value(l), 1e-9)
        assertEquals("20%", a.stat(3).format(0)); assertEquals("60%", a.stat(3).format(20))
        val s = rich(); unlockAll(s)
        assertEquals(0.20, Ultimates.ashfallCoverage(s), 1e-9)
        s.uwStats["CHRONO_FIELD.3"] = 20
        assertEquals(0.60, Ultimates.ashfallCoverage(s), 1e-9)
        val p = ResearchProject.ASHFALL_COVERAGE
        assertEquals("Ashfall Coverage Research", p.label)
        assertEquals(10, p.maxLevel); assertEquals(20, p.gateWave)
        for (l in 1..10) { s.research[p.saveKey] = l; assertEquals("research L$l", 0.60 + 0.025 * l, Ultimates.ashfallCoverage(s), 1e-9) }
        assertEquals(0.85, Ultimates.ashfallCoverage(s), 1e-9)
        assertTrue(ResearchBay(SaveData().apply { bestWave = 20 }).check(p) is ResearchBay.StartResult.Blocked)
    }

    @Test fun ashfallSlowsEveryEnemyInsideTheCoveredBand() {
        val s = SaveData()
        s.uwStats["CHRONO_FIELD.3"] = 20; s.research[ResearchProject.ASHFALL_COVERAGE.saveKey] = 10
        val e = GameEngine(s, loadout(Ultimate.CHRONO_FIELD, levels = mapOf(Ultimate.CHRONO_FIELD to 3 to 20), save = s), 1.0, seed = 3, godMode = true)
        assertEquals(0.85, e.ashfallCoverage, 1e-9)
        val top = e.spawnMob(MobShape.ELLIPSE, 0.1f, e.towerY * 0.2f)
        val side = e.spawnMob(MobShape.ELLIPSE, 0.95f, e.towerY * 0.8f)
        assertFalse(e.inAshfall(top))
        e.debugTrigger(Ultimate.CHRONO_FIELD)
        assertTrue("near the top edge, inside 85%", e.inAshfall(top))
        assertTrue("far to the side, inside the band", e.inAshfall(side))
        assertTrue(e.slowFactor(top) < 1f)

        val l0 = GameEngine(SaveData(), loadout(Ultimate.CHRONO_FIELD), 1.0, seed = 3, godMode = true)
        l0.debugTrigger(Ultimate.CHRONO_FIELD)
        assertEquals(0.20, l0.ashfallCoverage, 1e-9)
        val high = l0.spawnMob(MobShape.ELLIPSE, l0.towerX, l0.towerY * 0.5f)
        val low = l0.spawnMob(MobShape.ELLIPSE, l0.towerX, l0.towerY * 0.9f)
        assertFalse("above the 20% band", l0.inAshfall(high))
        assertTrue("inside the 20% band", l0.inAshfall(low))
    }

    // ------------------------------------------------------------ Firechain links
    @Test fun firechainRecordsLinksBetweenChainedEnemies() {
        val e = GameEngine(SaveData(), loadout(Ultimate.CHAIN_LIGHTNING, levels = mapOf(Ultimate.CHAIN_LIGHTNING to 2 to 25)), 1.0, seed = 3, godMode = true)
        val a = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - 0.5f)
        val b = e.spawnMob(MobShape.ELLIPSE, e.towerX + 0.05f, e.towerY - 0.6f)
        val c = e.spawnMob(MobShape.ELLIPSE, e.towerX - 0.05f, e.towerY - 0.7f)
        listOf(a, b, c).forEach { it.hp = 1e6; it.shield = 0.0 }
        var links = 0
        for (i in 0 until 400) {
            e.hit(a, 0.001, HitSource.TOWER, DamageKind.TOWER)
            links = e.fx.count { it.kind == FxKind.FIRECHAIN }
            if (links > 0) break
        }
        assertTrue("firechain links recorded", links > 0)
        for (f in e.fx.filter { it.kind == FxKind.FIRECHAIN }) assertEquals(0.32f, f.maxLife, 1e-6f)
    }
}
