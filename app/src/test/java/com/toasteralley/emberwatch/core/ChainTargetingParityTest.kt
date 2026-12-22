package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * Ricochet and Firechain now pick each next target in one allocation-free pass using per-chain stamps.
 * The expected fingerprints were recorded on the step 1 commit (661db60), before that change, from the same
 * heavy loadout at Stage 1 wave 20,001 with 60, 150 and 300 live mobs, with and without ultimates, two seeds.
 * Each fingerprint hashes the wave, kills, Cash, Ember, tower health, shots, and every mob's shape, position,
 * HP, shield and state, after 600, 1200, 1800 and 2400 steps.
 */
class ChainTargetingParityTest {
    private fun heavySave() = SaveData().apply {
        workshop[Upgrade.ATTACK_SPEED.saveKey] = 1000
        workshop[Upgrade.DAMAGE.saveKey] = 3000
        workshop[Upgrade.RANGE.saveKey] = 200
        workshop[Upgrade.CHAIN_BARRAGE.saveKey] = 49
        workshop[Upgrade.RICOCHET.saveKey] = 8
        workshop[Upgrade.ECHO_REACH.saveKey] = 50
        workshop[Upgrade.FIRESTORM.saveKey] = 35
        workshop[Upgrade.RAPID_FIRE.saveKey] = 85
        workshop[Upgrade.BURN.saveKey] = 60
        workshop[Upgrade.FIRESTRIKE.saveKey] = 100
        workshop[Upgrade.TRUE_DAMAGE.saveKey] = 50
        workshop[Upgrade.SATELLITES.saveKey] = 60
        workshop[Upgrade.PULSE.saveKey] = 80
        research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
    }

    private fun fingerprint(e: GameEngine): String {
        val sb = StringBuilder()
        sb.append(e.wave).append('|').append(e.kills).append('|').append(e.cash).append('|').append(e.runEmber).append('|')
            .append(e.health).append('|').append(e.shotsFired).append('|').append(e.mobs.size).append('|')
        for (m in e.mobs) sb.append(m.look.shape.ordinal).append(',').append(m.x.toRawBits()).append(',').append(m.y.toRawBits()).append(',')
            .append(java.lang.Double.doubleToRawLongBits(m.hp)).append(',').append(java.lang.Double.doubleToRawLongBits(m.shield)).append(',')
            .append(if (m.alive) 1 else 0).append(if (m.isChild) 1 else 0).append(';')
        return MessageDigest.getInstance("SHA-256").digest(sb.toString().toByteArray()).joinToString("") { "%02x".format(it) }.substring(0, 16)
    }

    private fun topUp(e: GameEngine, target: Int, rng: kotlin.random.Random) {
        var live = e.mobs.count { it.alive }
        while (live < target) { e.spawnMob(WaveRules.pickShape(e.wave, rng, Int.MAX_VALUE)); live++ }
        if (live > target + target / 20) {
            var extra = live - target
            for (i in e.mobs.indices.reversed()) { if (extra <= 0) break; if (!e.mobs[i].isBoss) { e.mobs.removeAt(i); extra-- } }
        }
    }

    private fun run(uw: Boolean, n: Int, seed: Long): List<String> {
        val load = if (uw) UltimateLoadout.all(level = 30, plus = true) else UltimateLoadout.NONE
        val e = GameEngine(heavySave(), load, 1.0, stage = 1, startWave = 20_001, seed = seed, godMode = true)
        e.debugJumpToWave(20_001)
        val rng = kotlin.random.Random(seed.toInt())
        val out = ArrayList<String>()
        topUp(e, n, rng)
        for (i in 0 until 2400) {
            if (uw) for (u in listOf(Ultimate.GOLDEN_TOWER, Ultimate.BLACK_HOLE, Ultimate.DEATH_WAVE, Ultimate.CHRONO_FIELD, Ultimate.POISON_SWAMP, Ultimate.REQUISITION, Ultimate.HIVE)) e.debugTrigger(u)
            e.step()
            topUp(e, n, rng)
            if (i % 600 == 599) out += fingerprint(e)
        }
        return out
    }

    @Test fun ricochetAndFirechainResultsMatchTheCodeBeforeTheSpeedup() {
        for ((uw, n, seed, want) in cases) {
            assertEquals("ultimates=$uw mobs=$n seed=$seed", want, run(uw, n, seed))
        }
    }

    private data class Case(val uw: Boolean, val n: Int, val seed: Long, val want: List<String>)

    private val cases = listOf(
        Case(false, 60, 3L, listOf("f125b9d123b4dd5b", "1244f706f11fb53d", "6e0e7f3e0220788c", "d3bc693d2ff755ba")),
        Case(false, 60, 11L, listOf("47d886a29d757ef4", "1f68cc0e139bd1cc", "caa13969ed359b3f", "606d9dfcfdbade33")),
        Case(false, 150, 3L, listOf("63f532484ea934dc", "db388588798490a0", "6f9c3eb33ef8718c", "2bd955346972ac91")),
        Case(false, 150, 11L, listOf("9fe999e7d6999d0c", "e680c363129b474b", "c6943b1991e413c4", "47a5c1a4c256098b")),
        Case(false, 300, 3L, listOf("fb6f5e8a4853e64b", "387ecaa84a99648e", "a042d8a998fe6b07", "4958d6d16d7913fb")),
        Case(false, 300, 11L, listOf("db15750a9a50e77b", "7159ac688f9fbc04", "6084776ce28408d8", "e471f17e267e5497")),
        Case(true, 60, 3L, listOf("1fdb39a6a72868cb", "7c88d96a3127879a", "a699a113a1f58cda", "306eb1a06cd12cd2")),
        Case(true, 60, 11L, listOf("b5545f5810dff263", "656aa8835be6063d", "b9c613a379670a4d", "686987e2167bf338")),
        Case(true, 150, 3L, listOf("daa98b6621643e3c", "2f449b7566fb07c8", "89244fbc649a4ed2", "ea6a033c3b2e1802")),
        Case(true, 150, 11L, listOf("e893bdfa62c86a1f", "31ff7332e34a3d1a", "434d9c2efc76c108", "9e58b9bb5c78469e")),
        Case(true, 300, 3L, listOf("c9500bf629893156", "7453a8526dc43b82", "5c7401ffa793e85f", "746e04db7d0c29da")),
        Case(true, 300, 11L, listOf("e28d27482ce40516", "8207bb4064aa1516", "30ca309484014b96", "da1dac3f75a42ddb")),
    )
}
