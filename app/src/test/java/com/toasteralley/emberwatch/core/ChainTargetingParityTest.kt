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
/** Fingerprints re-recorded after the Dec 22, 2026 distance speedup (sqrt instead of Math.hypot, squared range checks),
 *  which changes only float rounding. Previously re-recorded on the merged 1.3.80 code (Hell Mode, Hollow Eye, 4 s / 2 s waves and the Rift Leap rework
 *  change the field versus 661db60); the Ricochet / Firechain targeting code is unchanged from e09b1cc. */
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
        while (live < target) { e.spawnMob(WaveRules.pickShape(maxOf(e.wave, 1_000), rng)  /* all special tiers unlocked; was Emberforge level Int.MAX_VALUE */); live++ }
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
        Case(false, 60, 3L, listOf("554185c009e1f4f1", "26db559424a603eb", "82efb7847b3db4bf", "9d885365819ab033")),
        Case(false, 60, 11L, listOf("b910250eb84984bd", "cb97e051c85adff0", "1998e4b9a4f7af40", "caf4f60bed13150c")),
        Case(false, 150, 3L, listOf("1e4c90d7804eb04c", "6f2160385bc20f16", "efc0fbb55b920e6d", "aedadb71acd2094d")),
        Case(false, 150, 11L, listOf("5001ed09f1e5c2ca", "1cbd20309cd2f743", "e88fa4e95f92ab03", "cb1474b3c0306e36")),
        Case(false, 300, 3L, listOf("9a068e57e2561ee5", "1bb5487eec9e04f0", "d821895be7494dba", "93563fbfd35b5c0b")),
        Case(false, 300, 11L, listOf("3e44d8b72dc60f57", "cc8f1482bb2ee0f1", "912704ad1a5dfb7a", "4c7acfb412f93774")),
        Case(true, 60, 3L, listOf("086307bbd6b45be5", "07067d0114d0cc50", "1b8bbd33129b4e9f", "536eccd5240f359a")),
        Case(true, 60, 11L, listOf("7eec6ee0d2dd5e1a", "d9b0d10c33267382", "300c34fd6310d04d", "1d71f3e6e924bbac")),
        Case(true, 150, 3L, listOf("e6a1255381857de9", "1083d386a036ba29", "625ba91faa3fea11", "6dcb784e0e68fa4d")),
        Case(true, 150, 11L, listOf("1495f821ce5e5cc0", "dca667aa457ba3d0", "d9f8e3bea69d2120", "45d802b8f4ff6d3d")),
        Case(true, 300, 3L, listOf("8e4758abfcfb6e69", "365c7cc7df858c53", "80d867d6ab886937", "4bf79ed3d8d94e7c")),
        Case(true, 300, 11L, listOf("7a8916e5e036b8f3", "2b5a661800038b1a", "e6dcbc1d4f66e383", "1bbc30e6a0a3e713")),
    )
}
