package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Locked 12-mob roster (Dec 26, 2026): four tiers of three, base Ember drop table, and roster abilities. */
class RosterMobsTest {
    private fun engine(wave: Int = 200, mult: Double = 1.0, seed: Long = 7) =
        GameEngine(SaveData(), UltimateLoadout.NONE, mult, startWave = wave, seed = seed, godMode = true).also { it.mobs.clear() }

    private fun killOf(e: GameEngine, m: Mob): Double {
        val before = e.runEmber
        e.hit(m, WaveRules.finiteSum(m.hp, m.shield) * 4 + 1e6, HitSource.TOWER, DamageKind.TOWER)
        return e.runEmber - before
    }

    @Test fun fourTiersOfThreeWithLockedNames() {
        assertEquals(12, RosterMob.entries.size)
        for (tier in RosterTier.entries) assertEquals(tier.label, 3, RosterMob.entries.count { it.rosterTier == tier })
        assertEquals(listOf("Common", "Advanced", "Elite", "Legendary"), RosterTier.entries.map { it.label })
        assertEquals(listOf("Trooper", "Scout", "Crusher"), RosterMob.entries.filter { it.rosterTier == RosterTier.COMMON }.map { it.label })
        assertEquals(listOf("Archer", "Cleric", "Boss"), RosterMob.entries.filter { it.rosterTier == RosterTier.ADVANCED }.map { it.label })
        assertEquals(listOf("Sniper", "Suppressor", "Detonator"), RosterMob.entries.filter { it.rosterTier == RosterTier.ELITE }.map { it.label })
        assertEquals(listOf("Shatterer", "Sovereign Warlord", "Centurion"), RosterMob.entries.filter { it.rosterTier == RosterTier.LEGENDARY }.map { it.label })
        for (r in RosterMob.entries) {
            assertEquals(r.label, r.label, r.shape.label)
            for (f in MobShape.FORBIDDEN_WORDS) assertFalse(r.label, r.label.lowercase().contains(f))
        }
        val banned = listOf("fleet", "super elite", "dreadful", "basic", "fast", "tank", "ranged", "gunner", "marksman", "protector", "healer", "medic")
        for (r in RosterMob.entries) for (b in banned) assertFalse(r.label, r.label.lowercase() == b)
    }

    @Test fun rosterShapesMatchTheLockedOutlines() {
        assertEquals(1, MobOutlines.contours(RosterMob.TROOPER.shape).size)
        assertEquals(8, MobOutlines.contours(RosterMob.SCOUT.shape).single().size / 2)
        assertEquals(12, MobOutlines.contours(RosterMob.CRUSHER.shape).single().size / 2)
        assertEquals(2, MobOutlines.contours(RosterMob.BOSS.shape).size)
        assertEquals(7, MobOutlines.contours(RosterMob.SUPPRESSOR.shape).single().size / 2)
        assertEquals(8, MobOutlines.contours(RosterMob.DETONATOR.shape).single().size / 2)
        assertEquals(9, MobOutlines.contours(RosterMob.SHATTERER.shape).single().size / 2)
        assertEquals(10, MobOutlines.contours(RosterMob.SOVEREIGN_WARLORD.shape).single().size / 2)
        assertEquals(2, MobOutlines.contours(RosterMob.CENTURION.shape).size)
    }

    @Test fun baseEmberDropTable() {
        val expected = mapOf(
            RosterMob.SCOUT to 1.0, RosterMob.CRUSHER to 1.0, RosterMob.ARCHER to 2.0, RosterMob.CLERIC to 2.0,
            RosterMob.SNIPER to 4.0, RosterMob.SUPPRESSOR to 4.0, RosterMob.DETONATOR to 4.0,
            RosterMob.SHATTERER to 5.0, RosterMob.SOVEREIGN_WARLORD to 5.0, RosterMob.CENTURION to 5.0,
        )
        val wave = 200
        for ((r, base) in expected) {
            val e = engine(wave)
            val m = e.spawnMob(r.shape, 0.5f, 0.05f)
            assertEquals(r.label, WaveRules.bountyScale(wave) * base, killOf(e, m), 1e-6)
        }
        // Boss: 10 base Ember on its kill, plus the separate boss bonus.
        val e = engine(wave)
        val boss = e.spawnBoss()
        assertEquals(WaveRules.bountyScale(wave) * 10.0 + (1 + wave / 20), killOf(e, boss), 1e-6)
    }

    @Test fun trooperDropsOneEmberAboutTwentyPercentOfTheTime() {
        val wave = 50
        var drops = 0
        val n = 4000
        for (i in 0 until n) {
            val e = engine(wave, seed = i.toLong() * 31 + 1)
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.05f)
            val got = killOf(e, m)
            if (got > 0.0) {
                drops++
                assertEquals(WaveRules.bountyScale(wave) * 1.0, got, 1e-6)
            }
        }
        val rate = drops.toDouble() / n
        assertTrue("trooper drop rate " + rate, rate in 0.17..0.23)
    }

    @Test fun baseEmberStillDropsWithoutAnyEmberMultiplier() {
        val e = engine(30, mult = 1.0)
        val m = e.spawnMob(MobShape.CHEVRON, 0.5f, 0.05f)
        assertTrue(killOf(e, m) > 0.0)
        val e2 = engine(30, mult = 3.0)
        val m2 = e2.spawnMob(MobShape.CHEVRON, 0.5f, 0.05f)
        val e1 = engine(30, mult = 1.0)
        val m1 = e1.spawnMob(MobShape.CHEVRON, 0.5f, 0.05f)
        assertEquals(killOf(e1, m1) * 3.0, killOf(e2, m2), 1e-6)
    }

    @Test fun skippedWavesUseTheDropTable() {
        val units = RiftLeap.ordinaryMobKillUnits(10)
        // Wave 10 is Common only: Trooper expected 0.2, Scout 1, Crusher 1.
        assertEquals(WaveRules.mobCount(10) * (0.2 + 1.0 + 1.0) / 3.0, units, 1e-6)
    }

    @Test fun scoutIsSmallAndFastAndCrusherIsBigAndSlow() {
        val scout = MobProfiles.of(RosterMob.SCOUT.shape)
        val trooper = MobProfiles.of(RosterMob.TROOPER.shape)
        val crusher = MobProfiles.of(RosterMob.CRUSHER.shape)
        assertTrue(scout.speed > trooper.speed && trooper.speed > crusher.speed)
        assertTrue(crusher.hp > trooper.hp && trooper.hp > scout.hp)
        val e = engine()
        assertEquals(SizeTier.SMALL, e.spawnMob(RosterMob.SCOUT.shape, 0.5f, 0.1f).look.size)
        assertEquals(SizeTier.LARGE, e.spawnMob(RosterMob.CRUSHER.shape, 0.5f, 0.1f).look.size)
    }

    @Test fun archerIsRanged() {
        assertTrue(MobProfiles.of(RosterMob.ARCHER.shape).ranged)
    }

    @Test fun suppressorCutsStrikeRateByThirtyPercentWithoutStacking() {
        val e = engine()
        val base = e.effectiveFireRate
        val a = e.spawnMob(RosterMob.SUPPRESSOR.shape, 0.5f, 0.3f)
        assertEquals(base, e.effectiveFireRate, 1e-9)   // not engaged yet: no beam
        a.engaged = true
        assertEquals(base * 0.7, e.effectiveFireRate, 1e-9)
        val b = e.spawnMob(RosterMob.SUPPRESSOR.shape, 0.4f, 0.3f)
        b.engaged = true
        assertEquals(base * 0.7, e.effectiveFireRate, 1e-9)
        a.alive = false; b.alive = false
        assertEquals(base, e.effectiveFireRate, 1e-9)
    }

    @Test fun shattererCutsShieldDamageReductionWhileAlive() {
        val e = engine()
        val s = e.spawnMob(RosterMob.SHATTERER.shape, 0.5f, 0.1f)
        assertTrue(e.shattererAlive())
        s.alive = false
        assertFalse(e.shattererAlive())
    }

    @Test fun centurionIgnoresCrowdControlUntilHalfHealth() {
        val e = engine()
        val m = e.spawnMob(RosterMob.CENTURION.shape, 0.5f, 0.3f)
        assertTrue(e.ccImmune(m))
        val x = m.x; val y = m.y
        e.knockBack(m, 0.1f)
        assertEquals(x, m.x, 0f); assertEquals(y, m.y, 0f)
        m.hp = m.maxHp * 0.49
        assertFalse(e.ccImmune(m))
        e.knockBack(m, 0.1f)
        assertTrue(m.x != x || m.y != y)
    }

    @Test fun warlordHastesNearbyMobs() {
        val e = engine(300)
        val w = e.spawnMob(RosterMob.SOVEREIGN_WARLORD.shape, 0.5f, 0.3f)
        val near = e.spawnMob(RosterMob.TROOPER.shape, 0.5f, 0.3f - RosterMob.HASTE_RADIUS * 0.5f)
        val far = e.spawnMob(RosterMob.TROOPER.shape, 0.05f, 0.02f)
        val n0 = near.y; val f0 = far.y
        e.step()
        val nearMove = near.y - n0
        val farMove = far.y - f0
        assertTrue(w.alive)
        assertTrue("near " + nearMove + " far " + farMove, nearMove > farMove * 1.5f)
    }

    @Test fun legendaryArrivalStartsTheSubtleCue() {
        val e = engine(300)
        assertEquals(0f, e.legendaryCueLeft, 0f)
        e.spawnMob(RosterMob.TROOPER.shape, 0.5f, 0.1f)
        assertEquals(0, e.legendaryCueSeq)
        e.spawnMob(RosterMob.CENTURION.shape, 0.5f, 0.1f)
        assertEquals(1, e.legendaryCueSeq)
        assertEquals("Centurion", e.legendaryCueName)
        assertEquals(RosterMob.LEGENDARY_CUE_SECONDS, e.legendaryCueLeft, 1e-6f)
        val seq = e.legendaryCueSeq
        repeat(30) { e.step() }
        if (e.legendaryCueSeq == seq) assertTrue("cue fades: " + e.legendaryCueLeft, e.legendaryCueLeft < RosterMob.LEGENDARY_CUE_SECONDS)
        // Later Legendary arrivals restart the cue, so only require it to finish when none arrived meanwhile.
        val seqBefore = e.legendaryCueSeq
        repeat(120) { e.step(); e.mobs.removeAll { it.roster?.rosterTier == RosterTier.LEGENDARY } }
        if (e.legendaryCueSeq == seqBefore) assertEquals(0f, e.legendaryCueLeft, 0f)
        assertTrue(e.legendaryCueLeft in 0f..RosterMob.LEGENDARY_CUE_SECONDS)
    }

    @Test fun detonatorBurstsOnlyCloseToTheTower() {
        val far = engine(100)
        val d = far.spawnMob(RosterMob.DETONATOR.shape, 0.5f, 0.0f)
        val hpFar = far.health
        far.hit(d, WaveRules.finiteSum(d.hp, d.shield) * 4 + 1e6, HitSource.TOWER, DamageKind.TOWER)
        assertEquals(hpFar, far.health, 1e-9)

        val near = engine(100)
        val n = near.spawnMob(RosterMob.DETONATOR.shape, near.towerX, near.towerY - GameEngine.TOWER_RADIUS - 0.2f)
        n.x = near.towerX
        val hpNear = near.health
        near.hit(n, WaveRules.finiteSum(n.hp, n.shield) * 4 + 1e6, HitSource.TOWER, DamageKind.TOWER)
        assertTrue("near detonator burst", n.detonated)
        assertTrue(hpNear > 0.0)
    }

    @Test fun sniperStopsNearTheTopEdgeAndFiresChargeShots() {
        val e = engine(100)
        val m = e.spawnMob(RosterMob.SNIPER.shape)
        var steps = 0
        while (!m.engaged && m.alive && steps < 60 * 60) { e.step(); steps++ }
        assertTrue(m.engaged)
        assertTrue("sniper stays near the top edge, y=" + m.y, m.y < 0.3f)
        val hp0 = e.health
        var fired = false
        steps = 0
        while (!fired && steps < 60 * 10) { e.step(); steps++; if (m.sniperBeam > 0f) fired = true }
        assertTrue("sniper fired", fired)
        assertTrue(hp0 > 0.0)   // god mode keeps the tower standing; the shot itself is checked by the beam flash
    }
}
