package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** 1.3.16: no lanes or path. Mobs spawn above the top edge, charge the tower in a straight line and hit it on contact. */
class RadialSeekTest {
    private fun dist(e: GameEngine, m: Mob) = hypot(m.x - e.towerX, m.y - e.towerY)
    private fun isolated(e: GameEngine, keep: Mob) { for (o in e.mobs) if (o !== keep) o.alive = false }

    @Test fun noMovementPatternIsLateral() {
        assertEquals(listOf(Movement.STRAIGHT, Movement.DASH_PAUSE), Movement.entries.toList())
    }

    @Test fun mobsAndBossesSpawnOnTheTopEdgeAwayFromTheTower() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        var bottom = false
        repeat(400) {
            val m = if (it % 20 == 0) e.spawnBoss() else e.spawnMob(MobShape.ELLIPSE)
            assertTrue("spawn too close: ${dist(e, m)}", dist(e, m) >= GameEngine.MIN_SPAWN_DIST - 1e-4f)
            assertTrue("spawn y above the top edge: ${m.y}", m.y <= -GameEngine.SPAWN_MARGIN + 1e-4f)
            assertTrue("spawn x inside the side margins: " + m.x, m.x >= GameEngine.SPAWN_X_MARGIN - 1e-4f && m.x <= 1f - GameEngine.SPAWN_X_MARGIN + 1e-4f)
            if (m.y > e.worldH) bottom = true
        }
        assertFalse("nothing spawns from the bottom edge", bottom)
    }

    @Test fun everyMobAndBossSpawnsOnlyFromTheTopEdgeAtARandomX() {
        val margin = GameEngine.SPAWN_X_MARGIN
        for (seed in listOf(1L, 2L, 3L, 7L, 11L, 42L, 1234L)) {
            for (wave in listOf(1, 50, 500)) {
                val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = wave, seed = seed, godMode = true)
                val xs = HashSet<Int>()
                var bosses = 0; var regular = 0; var minX = 1f; var maxX = 0f
                var leftHalf = 0; var rightHalf = 0
                repeat(600) {
                    val boss = it % 7 == 0
                    val m = if (boss) e.spawnBoss() else e.spawnMob(MobShape.SPAWNABLE[it % MobShape.SPAWNABLE.size])
                    if (boss) bosses++ else regular++
                    val who = if (boss) "boss" else "mob ${m.look.shape}"
                    assertEquals("seed $seed wave $wave $who y at the top edge", -GameEngine.SPAWN_MARGIN, m.y, 1e-4f)
                    assertTrue("seed $seed wave $wave $who x=${m.x} inside left margin", m.x >= margin - 1e-4f)
                    assertTrue("seed $seed wave $wave $who x=${m.x} inside right margin", m.x <= 1f - margin + 1e-4f)
                    xs += (m.x * 1000f).toInt()
                    minX = minOf(minX, m.x); maxX = maxOf(maxX, m.x)
                    if (m.x < 0.5f) leftHalf++ else rightHalf++
                }
                assertTrue("bosses and regular mobs both sampled", bosses > 0 && regular > 0)
                assertTrue("seed $seed wave $wave x values spread out: ${xs.size} distinct", xs.size > 300)
                assertTrue("seed $seed wave $wave spans the width: $minX..$maxX", minX < 0.15f && maxX > 0.85f)
                assertTrue("seed $seed wave $wave uses both halves: $leftHalf / $rightHalf", leftHalf > 150 && rightHalf > 150)
            }
        }
    }

    @Test fun everyEnemyChargesStraightAtTheTowerRegardlessOfSpawnFields() {
        for (wave in listOf(5, 150, 700)) {
            val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = wave, seed = 7, godMode = true)
            val tracked = ArrayList<Mob>()
            for (s in MobShape.SPAWNABLE) tracked += e.spawnMob(s)
            tracked += e.spawnBoss()
            // The old spawn -> tower "path" is gone: scrambling these fields must change nothing.
            for (m in tracked) { m.spawnX = 0.93f; m.spawnY = 7f }
            var checked = 0
            val last = HashMap<Mob, Float>()
            for (m in tracked) last[m] = dist(e, m)
            repeat(60 * 30) {
                val before = tracked.associateWith { (it.x to it.y) }
                e.step()
                for (m in tracked) {
                    if (!m.alive || m.profile.ranged) continue
                    val (px, py) = before.getValue(m)
                    val mx = m.x - px; val my = m.y - py
                    val moved = hypot(mx, my)
                    if (moved < 1e-6f) continue
                    // displacement is parallel to the line toward the tower and points at it
                    val tx = e.towerX - px; val ty = e.towerY - py; val td = hypot(tx, ty)
                    assertTrue("${m.look.shape} cross", abs(mx * ty - my * tx) / (moved * td) < 1e-3f)
                    assertTrue("${m.look.shape} approaches", mx * tx + my * ty > 0f)
                    checked++
                }
            }
            assertTrue(checked > 1000)
        }
    }

    @Test fun meleeMobStopsExactlyAtCircleContactAndHitsOnACooldown() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 1, seed = 4)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.5f)
        val contact = GameEngine.TOWER_RADIUS + m.radius
        val hp0 = e.health
        var hits = 0; var lastHp = hp0; var firstHitTime = -1f
        val t0 = e.time
        repeat(60 * 5) {
            isolated(e, m); m.hp = 1e300; e.step()
            if (dist(e, m) > contact + 1e-3f) assertEquals("no damage before contact", hp0, e.health, 1e-12)
            if (e.health < lastHp - 1e-12) {
                assertEquals("contact damage = mob damage", m.damage, lastHp - e.health, m.damage * 1e-6)
                if (firstHitTime < 0) firstHitTime = e.time - t0
                hits++; lastHp = e.health
            }
        }
        assertEquals("stops on the tower's edge", contact, dist(e, m), 2e-3f)
        assertTrue(m.alive)   // not a kamikaze: it stays and keeps attacking
        assertTrue("hit repeatedly: $hits", hits >= 2)
        val travel = (0.5f - contact) / m.speed
        val expected = ((5f - travel - 0.2f) / GameEngine.CONTACT_COOLDOWN).toInt() + 1
        assertEquals("one hit per ~1 s while touching", expected, hits)
    }

    @Test fun bossHitsHarderOnItsOwnCooldownAndNeverDies() {
        val e = GameEngine(SaveData().apply { workshop[Upgrade.HULL_INTEGRITY.saveKey] = 900 }, UltimateLoadout.NONE, 1.0, startWave = 10, seed = 5)
        val boss = e.spawnBoss()
        boss.x = e.towerX; boss.y = e.towerY - GameEngine.TOWER_RADIUS - boss.radius - 0.001f
        var hits = 0; var lastHp = e.health
        repeat(60 * 6) {
            isolated(e, boss); boss.hp = 1e300; e.step()
            if (e.health < lastHp - 1e-12) { hits++; lastHp = e.health }
        }
        assertTrue(boss.alive)
        // t=0.2 then every 1.5 s: 0.2, 1.7, 3.2, 4.7
        assertEquals(4, hits)
    }

    @Test fun repulseKnockbackPushesAwayFromTheTowerThenTheMobCharges() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 1, seed = 6, godMode = true)
        val m = e.spawnMob(MobShape.ELLIPSE, e.towerX + 0.3f, e.towerY)   // to the side: no lane involved
        repeat(60 * 10) { isolated(e, m); m.hp = 1e300; e.step() }
        assertTrue(m.engaged)
        val d0 = dist(e, m)
        e.knockBack(m, 0.1f)
        assertEquals(d0 + 0.1f, dist(e, m), 1e-4f)
        assertTrue("pushed along the radius, not down the screen", m.x > e.towerX + 0.15f && abs(m.y - e.towerY) < 1e-4f)
        assertFalse(m.engaged)
        repeat(60 * 5) { isolated(e, m); m.hp = 1e300; e.step() }
        assertTrue(m.engaged); assertEquals(d0, dist(e, m), 2e-3f)
    }

    @Test fun deathWaveIsAnExpandingRingAroundTheTower() {
        val e = GameEngine(SaveData(), UltimateLoadout.all(level = 1000), 1.0, startWave = 5, seed = 8, godMode = true)
        val side = e.spawnMob(MobShape.ELLIPSE, e.towerX + 0.35f, e.towerY)
        val above = e.spawnMob(MobShape.ELLIPSE, e.towerX, e.towerY - 0.35f)
        val h0 = side.hp; val h1 = above.hp
        e.trigger(Ultimate.DEATH_WAVE)
        repeat(60) { for (o in e.mobs) if (o !== side && o !== above) o.alive = false; e.step() }
        assertTrue("a mob to the SIDE is hit by the ring", side.hp < h0 || !side.alive)
        assertTrue("a mob above is hit by the same ring", above.hp < h1 || !above.alive)
    }

    @Test fun splashKillThatSplitsAMobDoesNotThrowConcurrentModification() {
        val s = SaveData().apply { workshop[Upgrade.SPLASH.saveKey] = 60 }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = 1, seed = 9, godMode = true)
        val splitter = MobShape.entries.first { MobProfiles.of(it).splits }
        val a = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.5f)
        var splits = 0
        repeat(60) {
            for (o in e.mobs.toList()) if (o !== a) o.alive = false
            e.mobs.removeAll { it !== a }
            repeat(4) { e.spawnMob(splitter, 0.5f + it * 0.001f, 0.5f) }
            val before = e.mobs.size
            a.hp = 1e300
            // Splash kills a splitter inside hit()'s splash loop; its children are appended to the list mid-iteration.
            e.hit(a, 1e12, HitSource.TOWER, DamageKind.TOWER)
            if (e.mobs.size > before) splits++
        }
        assertTrue("splash should have split mobs at least once: $splits", splits > 0)
    }
}
