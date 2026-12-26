package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor
import kotlin.math.pow

/**
 * 1.3.58: Chain Barrage, Firestorm, Ricochet, Echo Reach and Slagmelt work in real combat on a fresh save
 * (no retired legacy levels) and every substat rises at every level up to the Research Bay max,
 * including on legacy saves that still hold retired levels.
 */
class AssaultFiveDeadStatsFixTest {

    /** 1.3.59: Firestorm no longer carries a trigger chance; Firestorm Chance does (see FirestormChanceTest). */
    private val five = listOf(Upgrade.CHAIN_BARRAGE, Upgrade.FIRESTORM, Upgrade.RICOCHET, Upgrade.ECHO_REACH, Upgrade.SHRED_ARMOR)

    private fun researchMax(u: Upgrade): Int {
        val s = SaveData().apply { research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u) }
        return WorkshopLabs.effectiveMax(u, s)
    }

    private fun fresh(u: Upgrade? = null, l: Int = 0, legacy: Pair<Upgrade, Int>? = null) = SaveData().apply {
        if (u != null) {
            research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
            workshop[u.saveKey] = l
        }
        if (legacy != null) workshop[legacy.first.saveKey] = legacy.second
    }

    @Test fun researchBayMaxLevelsAreAsExpected() {
        assertEquals(99, researchMax(Upgrade.CHAIN_BARRAGE))
        assertEquals(85, researchMax(Upgrade.FIRESTORM))
        // 1.3.59: Firestorm Chance Research adds chance, not Workshop levels, so the cap stays the base cap (85 since 1.3.63).
        assertEquals(85, researchMax(Upgrade.RAPID_FIRE))
        assertEquals(85, Upgrade.RAPID_FIRE.maxLevel)
        assertEquals(58, researchMax(Upgrade.RICOCHET))
        assertEquals(110, researchMax(Upgrade.ECHO_REACH))
        assertEquals(120, researchMax(Upgrade.SHRED_ARMOR))
    }

    @Test fun freshSaveLevelZeroHasNoTriggers() {
        val t = TowerStats.resolve(SaveData())
        assertEquals(0.0, t.multishotChance, 0.0)
        assertEquals(0.0, t.rapidChance, 0.0)
        assertEquals(0.0, t.bounceChance, 0.0)
        assertEquals(0.0, t.rendPerHit, 0.0)
    }

    @Test fun levelOneOnFreshSaveTurnsEachTriggerOn() {
        for (u in five) {
            val t = TowerStats.resolve(fresh(u, 1))
            if (u == Upgrade.CHAIN_BARRAGE) {
                // 1.3.64: Chain Barrage extra shots are guaranteed: L1 gives +1 extra shot.
                assertEquals("Chain Barrage L1 extra shots", 1, t.multishotTargets)
                assertEquals(1.0, t.multishotChance, 0.0)
                continue
            }
            if (u == Upgrade.FIRESTORM) {
                // Firestorm L1 raises burst duration and speed; the trigger comes from Firestorm Chance.
                val t0 = TowerStats.resolve(fresh(u, 0))
                assertTrue("Firestorm L1 duration", t.rapidDuration > t0.rapidDuration)
                assertEquals("Firestorm L1 speed stays x4", 4.0, t.rapidMult, 0.0)
                assertEquals("Firestorm alone grants no trigger chance", 0.0, t.rapidChance, 0.0)
                continue
            }
            val on = when (u) {
                Upgrade.CHAIN_BARRAGE -> t.multishotChance
                Upgrade.SHRED_ARMOR -> t.rendPerHit
                else -> t.bounceChance
            }
            assertTrue("\${u.label} L1 trigger $on", on > 0.0)
        }
    }

    /** Every resolved combat substat of [u], as read by the engine. */
    private fun substats(u: Upgrade, t: TowerStats): List<Double> = when (u) {
        Upgrade.CHAIN_BARRAGE -> listOf(t.multishotTargets.toDouble())   // 1.3.64: guaranteed extra shots
        Upgrade.FIRESTORM -> listOf(t.rapidDuration.toDouble(), t.rapidMult)
        Upgrade.RICOCHET -> listOf(t.bounceChance, t.bounces.toDouble())
        Upgrade.ECHO_REACH -> listOf(t.bounceChance, t.bounceRange.toDouble())
        else -> listOf(t.rendPerHit, t.rendMax)
    }

    @Test fun everySubstatRisesAtEveryLevelUpToResearchMaxOnFreshSave() {
        for (u in five) {
            val top = researchMax(u)
            var prev = substats(u, TowerStats.resolve(fresh(u, 0)))
            for (l in 1..top) {
                val cur = substats(u, TowerStats.resolve(fresh(u, l)))
                for (i in cur.indices) {
                    if (u == Upgrade.FIRESTORM && i == 1) assertEquals("Firestorm speed stays x4 at L$l", 4.0, cur[i], 0.0)
                    // Dec 26, 2026: Ricochet jump targets stop at 10; its chance keeps rising at every level.
                    else if (u == Upgrade.RICOCHET && i == 1) {
                        assertTrue("Ricochet jumps L\${l - 1}=\${prev[i]} -> L$l=\${cur[i]}", cur[i] >= prev[i])
                        assertTrue("Ricochet jumps capped at 10 (L$l = \${cur[i]})", cur[i] <= 10.0)
                    }
                    else assertTrue("\${u.label} substat $i L\${l - 1}=\${prev[i]} -> L$l=\${cur[i]}", cur[i] > prev[i])
                }
                prev = cur
            }
        }
    }

    @Test fun everySubstatRisesAtEveryLevelOnLegacySaves() {
        val legacyFor = mapOf(
            Upgrade.CHAIN_BARRAGE to Upgrade.MULTISHOT,
            Upgrade.FIRESTORM to Upgrade.RAPID_FIRE,
            Upgrade.RICOCHET to Upgrade.BOUNCE_SHOT,
            Upgrade.ECHO_REACH to Upgrade.BOUNCE_SHOT,
            Upgrade.SHRED_ARMOR to Upgrade.REND_ARMOR,
        )
        for (u in five) {
            val legacy = legacyFor.getValue(u)
            for (legacyLevel in listOf(1, 30, legacy.maxLevel)) {
                val top = researchMax(u)
                var prev = substats(u, TowerStats.resolve(fresh(u, 0, legacy to legacyLevel)))
                for (l in 1..top) {
                    val cur = substats(u, TowerStats.resolve(fresh(u, l, legacy to legacyLevel)))
                    for (i in cur.indices) {
                        if (u == Upgrade.FIRESTORM && i == 1) assertEquals("Firestorm speed stays x4 at L$l", 4.0, cur[i], 0.0)
                        // Dec 26, 2026: Ricochet jump targets stop at 10 (legacy jump-shot jumps included).
                        else if (u == Upgrade.RICOCHET && i == 1) {
                            assertTrue("Ricochet jumps never fall (L$l)", cur[i] >= prev[i])
                            assertTrue("Ricochet jumps capped at 10 (L$l = \${cur[i]})", cur[i] <= 10.0)
                        }
                        else assertTrue(
                            "\${u.label} with legacy \${legacy.label} L$legacyLevel substat $i L\${l - 1}=\${prev[i]} -> L$l=\${cur[i]}",
                            cur[i] > prev[i])
                    }
                    prev = cur
                }
            }
        }
    }

    @Test fun tileTextShowsChanceAndValueAndChangesEveryLevel() {
        for (u in five) {
            var prev = u.format(0)
            for (l in 1..researchMax(u)) {
                val cur = u.format(l)
                assertTrue("\${u.label} tile L$l '$cur' vs '$prev'", cur != prev)
                prev = cur
            }
            if (u == Upgrade.FIRESTORM) assertTrue("Firestorm tile shows duration and speed, no chance", !u.format(1).contains("%") && u.format(1).contains("s x"))
            else if (u == Upgrade.CHAIN_BARRAGE) assertTrue("Chain Barrage tile shows guaranteed extra shots, no chance", u.format(1) == "+1 extra" && !u.format(2).contains("%"))
            else assertTrue(u.format(1).contains("%"))
        }
    }

    // ------------------------------------------------------------------ real combat

    private class Result(val hops: Long, val shredded: Double, val maxRend: Double, val shots: Long, val rapidSeen: Boolean)

    /** Runs [seconds] of real engine combat against a cluster of tanky mobs around the tower. */
    private fun fight(save: SaveData, seconds: Double = 30.0, spread: Float = 0.08f): Result {
        val e = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 11, godMode = true)
        val mobs = ArrayList<Mob>()
        for (k in 0 until 6) {
            val ang = k * Math.PI / 3
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + spread * Math.cos(ang).toFloat(), e.towerY - 0.2f + spread * Math.sin(ang).toFloat())
            m.hp = 1e300
            mobs += m
        }
        var rapid = false
        repeat((seconds * 60).toInt()) {
            e.step()
            if (e.rapidActive) rapid = true
        }
        return Result(e.runStats.ricochetHops, e.runStats.armorShredded, mobs.maxOf { it.rend }, e.shotsFired, rapid)
    }

    private fun clusterDamage(save: SaveData): Double {
        val e = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 11, godMode = true)
        for (k in 0 until 6) {
            val ang = k * Math.PI / 3
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + 0.08f * Math.cos(ang).toFloat(), e.towerY - 0.2f + 0.08f * Math.sin(ang).toFloat())
            m.hp = 1e300
        }
        repeat(30 * 60) { e.step() }
        return e.runStats.damageDealt
    }

    @Test fun chainBarrageHitsExtraTargetsInCombatOnFreshSave() {
        val base = clusterDamage(fresh())
        val l1 = clusterDamage(fresh(Upgrade.CHAIN_BARRAGE, 1))
        val hi = clusterDamage(fresh(Upgrade.CHAIN_BARRAGE, 49))
        assertTrue("damage L0=$base L1=$l1", l1 > base)
        assertTrue("damage L1=$l1 L49=$hi", hi > l1)
    }

    @Test fun firestormStartsBurstsInCombatOnFreshSave() {
        assertTrue(!fight(fresh()).rapidSeen)
        // L1 is a 5% chance per shot at 1 shot/s, so give it a long fight (about 300 shots) to be reliable.
        // 1.3.59: bursts trigger from Firestorm Chance levels; Firestorm alone never bursts.
        assertTrue(!fight(fresh(Upgrade.FIRESTORM, 20), seconds = 300.0).rapidSeen)
        assertTrue("Firestorm Chance L1 never burst", fight(fresh(Upgrade.RAPID_FIRE, 1), seconds = 300.0).rapidSeen)
        val base = fight(fresh()).shots
        val fs = fight(fresh(Upgrade.RAPID_FIRE, 20).apply { workshop[Upgrade.FIRESTORM.saveKey] = 20 }).shots
        assertTrue("shots base=$base firestorm=$fs", fs > base)
    }

    @Test fun ricochetJumpsInCombatOnFreshSave() {
        // Fire Rate dial-back (0.75/s base): a 30 s fight fires only ~23 shots, too few for a hop at L1, so watch 60 s.
        assertEquals(0L, fight(fresh(), seconds = 60.0).hops)
        assertTrue("Ricochet L1 hops", fight(fresh(Upgrade.RICOCHET, 1), seconds = 60.0).hops > 0)
    }

    @Test fun echoReachJumpsInCombatWithoutRicochetOnFreshSave() {
        assertTrue("Echo Reach L1 hops with Ricochet L0", fight(fresh(Upgrade.ECHO_REACH, 1), seconds = 60.0).hops > 0)
    }

    @Test fun echoReachFartherJumpsLandMoreHops() {
        val near = fight(fresh(Upgrade.ECHO_REACH, 1), spread = 0.3f).hops
        val far = fight(fresh(Upgrade.ECHO_REACH, 110), spread = 0.3f).hops
        assertTrue("hops L1=$near L110=$far", far > near)
    }

    @Test fun slagmeltShredsArmorInCombatOnFreshSave() {
        assertEquals(0.0, fight(fresh()).maxRend, 0.0)
        val l1 = fight(fresh(Upgrade.SHRED_ARMOR, 1))
        assertTrue("Slagmelt L1 shred \${l1.maxRend}", l1.maxRend > 0.0 && l1.shredded > 0.0)
        val l60 = fight(fresh(Upgrade.SHRED_ARMOR, 60))
        assertTrue("shred L1=\${l1.maxRend} L60=\${l60.maxRend}", l60.maxRend > l1.maxRend)
    }

    // ------------------------------------------------------------------ Chain Barrage Ember prices (1.3.64)

    @Test fun chainBarrageEmberPricesFollowTheDec22Curve() {
        val u = Upgrade.CHAIN_BARRAGE
        // Dec 22, 2026: gentle L1-L20, smoothly steeper L21-L49, gentler L50-L99 (see ChainBarrageEmberPriceTest).
        // Dec 26, 2026: Assault upgrades no longer get the early-game Ember discount, so these are the Dec 22 table prices.
        assertEquals(2_000.0, u.emberCost(0), 0.0)
        assertEquals(6_650.0, u.emberCost(4), 0.0)
        assertEquals(600_000.0, u.emberCost(19), 0.0)
        for (p in 1..98) {
            assertTrue("rising at price index $p", u.emberCost(p) > u.emberCost(p - 1))
            assertTrue("no x100 step at price index $p", u.emberCost(p) / u.emberCost(p - 1) < 2.0)
            assertTrue("finite at L${p + 1}", u.emberCost(p).isFinite() && u.emberCost(p) > 0)
        }
        for (l in 0..99) assertEquals(l.toDouble(), u.value(l), 0.0)
    }

    @Test fun ricochetCapsAt65PercentChanceAnd10JumpTargets() {
        val top = fresh(Upgrade.RICOCHET, researchMax(Upgrade.RICOCHET))
        val t = TowerStats.resolve(top)
        assertEquals(0.65, Upgrade.RICOCHET_MAX_CHANCE, 0.0)
        assertEquals(10, Upgrade.RICOCHET_MAX_JUMPS)
        assertEquals("Ricochet chance at the Research Bay max", 0.65, t.bounceChance, 1e-12)
        assertEquals("Ricochet jumps at the Research Bay max", 10, t.bounces)
        assertEquals(0.10, TowerStats.resolve(fresh(Upgrade.RICOCHET, 1)).bounceChance, 1e-12)
        // Workshop L8 alone: jumps 9, still under the cap.
        assertEquals(9, TowerStats.resolve(fresh(Upgrade.RICOCHET, 8)).bounces)
        for (l in 0..researchMax(Upgrade.RICOCHET)) {
            val x = TowerStats.resolve(fresh(Upgrade.RICOCHET, l))
            assertTrue("chance L$l", x.bounceChance <= 0.65 + 1e-12)
            assertTrue("jumps L$l", x.bounces <= 10)
        }
    }
}
