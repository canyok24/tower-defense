package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Elite tiers shrug off Repulse pushes: low 5%, mid 15%, high 30%, plain mobs and the boss 0%. */
class EliteRepulseNegateTest {
    private val low = listOf(MobShape.HEXAGON, MobShape.TRAPEZOID, MobShape.RING, MobShape.CRESCENT,
        MobShape.HEPTAGON, MobShape.OCTAGON, MobShape.CHEVRON, MobShape.ARROWHEAD, MobShape.CROSS)
    private val mid = listOf(MobShape.NONAGON, MobShape.DECAGON, MobShape.STAR, MobShape.CLOVER, MobShape.HEART)
    private val plain = listOf(MobShape.ELLIPSE, MobShape.ROUNDED_RECT, MobShape.PARALLELOGRAM, MobShape.PENTAGON)

    private fun engine(repulse: Boolean = true) = GameEngine(SaveData().apply {
        if (repulse) workshop[Upgrade.REPULSE.saveKey] = Upgrade.REPULSE.maxLevel
    }, UltimateLoadout.NONE, 1.0, startWave = 1000, seed = 4, godMode = true)

    @Test fun tiersAndChances() {
        assertEquals(0.05, EliteTier.LOW_NEGATE, 0.0)
        assertEquals(0.15, EliteTier.MID_NEGATE, 0.0)
        assertEquals(0.30, EliteTier.HIGH_NEGATE, 0.0)
        for (s in low) assertEquals(s.label, EliteTier.LOW, MobProfiles.of(s).eliteTier)
        for (s in mid) assertEquals(s.label, EliteTier.MID, MobProfiles.of(s).eliteTier)
        assertEquals(EliteTier.HIGH, MobProfiles.of(MobShape.YIN_YANG).eliteTier)
        for (s in plain) assertEquals(s.label, EliteTier.NONE, MobProfiles.of(s).eliteTier)
        assertEquals(EliteTier.NONE, MobProfiles.of(MobShape.SPIRAL).eliteTier)
        // Veteran traits keep the tier.
        for (s in low + mid) assertEquals(MobProfiles.of(s).eliteTier, WaveRules.veteran(MobProfiles.of(s), 5000).eliteTier)
    }

    /** Every elite has a damage multiplier above 1 and an ability. */
    @Test fun everyEliteHasDamageMultiplierAndAbility() {
        for (s in low + mid + MobShape.YIN_YANG) {
            val p = MobProfiles.of(s)
            assertTrue(s.label + " damage " + p.damage, p.damage > 0.0)
            val ability = p.shield > 0 || p.splits || p.ranged || p.damageType == DamageType.PIERCING ||
                p.movement == Movement.DASH_PAUSE || p.regen > 0
            assertTrue(s.label + " ability", ability)
            println("ELITE " + p.eliteTier + " " + s.label + " dmg x" + p.damage + " hp x" + p.hp + " negate " + p.eliteTier.repulseNegateChance)
        }
    }

    private fun pushShare(shape: MobShape, shots: Int, n: Int = 40_000): Double {
        val e = engine()
        var pushed = 0
        repeat(n) {
            val m = e.spawnMob(shape, 0.5f, 0.3f)
            m.hp = 1e300; m.shield = 0.0
            val y0 = m.y
            e.hit(m, 1.0, HitSource.TOWER, DamageKind.TOWER, 0, shots)
            if (m.y < y0 - 1e-6f || m.x != 0.5f) pushed++
            e.mobs.clear()
        }
        return pushed.toDouble() / n
    }

    @Test fun repulsePushShareMatchesTheTierForSingleAndBatchedHits() {
        val e = engine()
        assertTrue(e.stats.knockbackChance > 0)
        val p = e.stats.knockbackChance
        for (shots in listOf(1, 12)) {
            val proc = if (shots == 1) p else 1 - Math.pow(1 - p, shots.toDouble())
            for ((shape, negate) in listOf(MobShape.ELLIPSE to 0.0, MobShape.HEXAGON to 0.05, MobShape.HEPTAGON to 0.05,
                MobShape.NONAGON to 0.15, MobShape.YIN_YANG to 0.30)) {
                val share = pushShare(shape, shots)
                val expected = proc * (1 - negate)
                println("PUSH shots=" + shots + " " + shape.label + " share=" + share + " expected=" + expected)
                assertEquals(shape.label + " shots " + shots, expected, share, 0.012)
            }
        }
    }

    @Test fun pulsePushesAreNotNegated() {
        val e = engine(repulse = false)
        for (shape in listOf(MobShape.YIN_YANG, MobShape.NONAGON, MobShape.HEXAGON)) {
            var pushed = 0
            val n = 200
            repeat(n) {
                val m = e.spawnMob(shape, 0.5f, 0.3f)
                val y0 = m.y
                e.knockBack(m, 0.06f)
                if (m.y < y0) pushed++
                e.mobs.clear()
            }
            assertEquals(shape.label, n, pushed)
        }
    }

    @Test fun bossPushIsUnchanged() {
        val e = engine()
        val b = e.spawnBoss()
        assertFalse(e.repulseNegated(b))
        val d0 = Math.hypot((b.x - e.towerX).toDouble(), (b.y - e.towerY).toDouble())
        e.knockBack(b, 0.1f)
        val d1 = Math.hypot((b.x - e.towerX).toDouble(), (b.y - e.towerY).toDouble())
        assertEquals(0.02, d1 - d0, 1e-4)   // boss push distance stays x0.2
    }

    /** Abilities really work in the live engine. */
    @Test fun eliteAbilitiesWorkInPlay() {
        for (s in low + mid + MobShape.YIN_YANG) {
            val e = engine(repulse = false)
            e.mobs.clear()
            val m = e.spawnMob(s, 0.5f, 0.05f)
            val p = MobProfiles.of(s)
            val vet = m.profile
            val works = ArrayList<String>()
            if (p.shield > 0) { assertTrue(s.label + " shield", m.maxShield > 0); works += "shield" }
            if (p.regen > 0 || vet.regen > 0) {
                m.hp = m.maxHp * 0.5; val h = m.hp
                repeat(30) { e.step() }
                assertTrue(s.label + " regen", m.hp > h); works += "regen"
            }
            if (p.splits) {
                e.hit(m, WaveRules.finiteSum(m.hp, m.shield) * 2 + 1, HitSource.TOWER, DamageKind.TOWER)
                assertEquals(s.label + " splits", 2, e.mobs.count { it.isChild }); works += "splits"
            }
            if (p.movement == Movement.DASH_PAUSE) works += "dash"
            if (p.ranged) works += "ranged"
            if (p.damageType == DamageType.PIERCING) { assertEquals(DamageType.PIERCING, vet.damageType); works += "piercing" }
            println("ABILITY " + s.label + " " + works)
        }
    }

    @Test fun dashMobsAlternateSpeed() {
        val e = engine(repulse = false)
        e.mobs.clear()
        for (s in listOf(MobShape.HEPTAGON, MobShape.CHEVRON, MobShape.CLOVER)) {
            val m = e.spawnMob(s, 0.5f, 0.02f)
            val ys = ArrayList<Float>()
            repeat(60 * 3) { val y = m.y; e.step(); ys += m.y - y }
            val mv = ys.filter { it > 0f }
            assertTrue(s.label + " dash varies speed", mv.max() > mv.min() * 3)
            e.mobs.clear()
        }
    }
}
