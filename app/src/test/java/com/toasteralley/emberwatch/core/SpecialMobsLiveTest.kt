package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * All 11 special mobs (locked before because they needed The Forge 1,001 / 5,001 while The Forge stops at 1,000)
 * now unlock by wave and really spawn, draw, move, attack, heal, split and die in the live engine by wave 1,000.
 */
class SpecialMobsLiveTest {
    // Locked roster (Dec 26, 2026): the regular roster mobs beyond Common.
    private val advanced = RosterMob.pool(RosterTier.ADVANCED).map { it.shape }
    private val elite = RosterMob.pool(RosterTier.ELITE).map { it.shape }
    private val legendary = RosterMob.pool(RosterTier.LEGENDARY).map { it.shape }
    private val special = advanced + elite + legendary

    private fun engine(stage: Int, wave: Int, seed: Long = 1, enh: Int = 0) =
        GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, stage = stage, startWave = wave, enhancementLevel = enh, seed = seed, godMode = true)

    @Test fun allElevenSpawnInALiveStageOneRunByWaveOneThousand() {
        val e = engine(1, 1)
        val firstWave = HashMap<MobShape, Int>()
        var steps = 0
        while (e.wave <= 1000 && steps < 60 * 60 * 2000) {
            e.step(); steps++
            if (steps % 30 == 0) e.mobs.clear()   // the tower kills mobs; free the field for new spawns
            for (m in e.mobs) if (!m.isBoss && !m.isChild) firstWave.putIfAbsent(m.look.shape, e.wave)
        }
        assertTrue(e.wave > 1000)
        for (s in special) assertTrue(s.label + " never spawned by wave 1000", (firstWave[s] ?: Int.MAX_VALUE) <= 1000)
        for (s in advanced) assertTrue(s.label + " before 25", firstWave[s]!! >= EnemyPool.ADVANCED_UNLOCK_WAVE)
        for (s in elite) assertTrue(s.label + " before 60", firstWave[s]!! >= EnemyPool.ELITE_UNLOCK_WAVE)
        for (s in legendary) assertTrue(s.label + " before 100", firstWave[s]!! >= EnemyPool.LEGENDARY_UNLOCK_WAVE)
        for (m in e.mobs) assertTrue(m.isBoss || m.look.shape in RosterMob.ROSTER_SHAPES)
        println("FIRST SEEN " + special.joinToString { it.label + "=" + firstWave[it] })
    }

    @Test fun allElevenSpawnOnEveryStage() {
        for (stage in 2..5) {
            val e = engine(stage, 90, seed = stage.toLong())
            val seen = HashSet<MobShape>()
            var steps = 0
            while (e.wave <= 1000) {
                e.step(); steps++
                e.mobs.forEach { if (!it.isBoss) seen += it.look.shape }
                if (steps % 30 == 0) e.mobs.clear()
            }
            assertTrue("stage " + stage + " " + seen, seen.containsAll(special))
        }
    }

    @Test fun everySpecialMobHasADrawableOutline() {
        for (s in special) {
            val c = MobOutlines.contours(s)
            assertTrue(s.label + " outline", c.isNotEmpty() && c.all { it.size >= 6 })
            assertTrue(MobShape.FORBIDDEN_WORDS.none { s.label.lowercase().contains(it) })
        }
    }

    @Test fun everySpecialMobMovesReachesOrAttacksTheTowerAndDies() {
        for (s in special) {
            val e = engine(1, 1000, seed = 11)
            e.mobs.clear()
            val m = e.spawnMob(s, 0.5f, 0.05f)
            val y0 = m.y
            var moved = false
            var steps = 0
            while (!m.engaged && steps < 60 * 120) { e.step(); steps++; if (m.y > y0 + 0.01f) moved = true }
            assertTrue(s.label + " moves", moved)
            // A Detonator that reaches the tower bursts and is spent.
            if (s == MobShape.RING) { assertTrue(s.label + " spent on reaching the tower", !m.alive || m.detonated); continue }
            assertTrue(s.label + " reaches the tower / standoff line", m.engaged)
            // Attacks: contact mobs hurt the tower, ranged mobs fire shots.
            val shotsBefore = e.enemyShots.size
            var attacked = false
            var t = 0
            while (!attacked && t < 60 * 10) {
                e.step(); t++
                if (e.runStats.enemiesReached > 0 && (e.runStats.damageTaken > 0 || e.runStats.damageBlocked > 0)) attacked = true
                if (m.profile.ranged && e.enemyShots.any { it.source === m }) attacked = true
                if (s == MobShape.CRESCENT && m.sniperBeam > 0f) attacked = true
                if (s == MobShape.TRAPEZOID && e.suppressorActive()) attacked = true
                if (!m.profile.ranged && m.attackTimer > 0f && t > 60) attacked = true
            }
            assertTrue(s.label + " attacks (" + shotsBefore + ")", attacked)
            // Dies to damage.
            e.hit(m, WaveRules.finiteSum(m.hp, m.shield) * 2 + 1, HitSource.TOWER, DamageKind.TOWER)
            assertTrue(s.label + " dies", !m.alive)
        }
    }

    @Test fun healersRegenerateAndSplittersSplit() {
        for (s in special) {
            val e = engine(1, 1000, seed = 5)
            e.mobs.clear()
            val m = e.spawnMob(s, 0.5f, 0.05f)
            if (m.profile.regen > 0) {
                m.hp = m.maxHp * 0.5
                val hp0 = m.hp
                repeat(30) { e.step() }
                assertTrue(s.label + " heals", m.hp > hp0)
            }
            if (MobProfiles.of(s).splits) {
                e.hit(m, WaveRules.finiteSum(m.hp, m.shield) * 2 + 1, HitSource.TOWER, DamageKind.TOWER)
                assertEquals(s.label + " splits into 2", 2, e.mobs.count { it.isChild && it.look.shape == s })
            }
        }
        // Cleric aura heals a damaged neighbour.
        val e = engine(1, 1000, seed = 5)
        e.mobs.clear()
        val cleric = e.spawnMob(MobShape.ARROWHEAD, 0.5f, 0.3f)
        val ally = e.spawnMob(MobShape.ELLIPSE, 0.52f, 0.32f)
        ally.hp = ally.maxHp * 0.5
        val hp0 = ally.hp
        repeat(30) { e.step() }
        assertTrue("cleric aura heals", ally.hp > hp0 || !ally.alive)
        assertTrue(cleric.alive)
    }

    /** Mid-run: a save written and reloaded while a run is past the unlock waves keeps the same The Forge level and the pool stays wave-based. */
    @Test fun savesMidRunKeepTheWavePool() {
        val save = SaveData().apply { enhancement = 1000 }
        val json = SaveStore.toJson(save).toString()
        val loaded = SaveStore.fromJson(org.json.JSONObject(json))
        assertEquals(1000, loaded.enhancement)
        for (w in listOf(24, 25, 60, 100, 1000, 20_001)) {
            val e = GameEngine(loaded, UltimateLoadout.NONE, 1.0, startWave = w, enhancementLevel = loaded.enhancement, seed = 2, godMode = true)
            val seen = HashSet<MobShape>()
            // Sample only while the run is still on wave w (later waves unlock more tiers).
            repeat(60 * 40) { e.step(); if (e.wave == w) e.mobs.filter { !it.isBoss && !it.isChild && it.look.shape != MobShape.HOLLOW_EYE }.forEach { seen += it.look.shape } }
            assertTrue("wave " + w + " sampled", seen.isNotEmpty())
            assertTrue("wave " + w + " " + seen, EnemyPool.allowedShapes(w).containsAll(seen))
        }
    }

    /** Average health and damage multiplier of the spawn mix, new pool vs the old The Forge-capped pool. */
    @Test fun mixDifficultyReport() {
        fun mix(wave: Int, old: Boolean): Pair<Double, Double> {
            val rng = Random(99)
            var hp = 0.0; var dmg = 0.0; val n = 200_000
            repeat(n) {
                val shape = if (!old) WaveRules.pickShape(wave, rng) else {
                    // Old rule: common + mid only at any The Forge level up to the cap.
                    val w = WaveRules.tierWeights(wave).filter { (t, v) -> v > 0 && t in setOf(MobTier.COMMON, MobTier.MID) }
                    var roll = rng.nextDouble() * w.values.sum(); var tier = MobTier.COMMON
                    for ((t, wt) in w) { roll -= wt; if (roll <= 0) { tier = t; break } }
                    rng.nextInt(3); rng.nextInt(5); rng.nextInt(3); rng.nextFloat(); rng.nextFloat(); rng.nextFloat()
                    MobShape.ofTier(tier)[rng.nextInt(MobShape.ofTier(tier).size)]
                }
                val p = WaveRules.veteran(MobProfiles.of(shape), wave)
                hp += p.hp * (1 + p.shield); dmg += p.damage
            }
            return hp / n to dmg / n
        }
        for (w in listOf(499, 500, 749, 750, 899, 900, 1000, 5000, 20_000, 20_001)) {
            val (oh, od) = mix(w, true)
            val (nh, nd) = mix(w, false)
            println("MIX W" + w + " old hpEff=" + oh + " dmg=" + od + " new hpEff=" + nh + " dmg=" + nd +
                " hpRatio=" + nh / oh + " dmgRatio=" + nd / od)
        }
    }
}
