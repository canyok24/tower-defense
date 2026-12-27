package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * Ricochet and Firechain now pick each next target in one allocation-free pass using per-chain stamps.
 * The expected fingerprints were recorded on the step 1 commit (661db60), before that change, from the same
 * heavy loadout at Stage 1 wave 20,001 with 60, 150 and 300 live mobs, with and without ancients, two seeds.
 * Each fingerprint hashes the wave, kills, Cash, Ember, tower health, shots, and every mob's shape, position,
 * HP, shield and state, after 600, 1200, 1800 and 2400 steps.
 */
/** Fingerprints re-recorded on the merged 1.3.83 code (Dec 23, 2026 Momentum + mass scaling, and the Strike Rate
 *  and Firestorm redesign: Workshop Strike Rate max L200 = 50/s, Firestorm burst x4, chance up to 28%),
 *  which moves mobs differently and changes the firing rate; the Ricochet / Firechain targeting code is unchanged.
 *  Previously re-recorded after the Dec 22, 2026 distance speedup (sqrt instead of Math.hypot, squared range checks),
 *  which changes only float rounding. Previously re-recorded on the merged 1.3.80 code (Hell Mode, Hollow Eye, 4 s / 2 s waves and the Rift Leap rework
 *  change the field versus 661db60); the Ricochet / Firechain targeting code is unchanged from e09b1cc. */
/** Fingerprints re-recorded again on Dec 26, 2026 for the Ricochet caps (65% chance, 10 jump targets), and before that for the 26 s spawn window + 7 s breather wave timing, which changes
 *  when waves advance and spawn versus the 4 s continuous waves; the Ricochet / Firechain targeting code is unchanged. */
/** Fingerprints re-recorded again on Dec 26, 2026 for the locked 12-mob roster, its abilities and the base Ember drop table,
 *  which change which mobs spawn, how they move and what kills pay, and once more when that roster was merged with the
 *  Ricochet caps (65% chance, 10 jump targets) and the Ember Token drops; the Ricochet / Firechain targeting code is unchanged. */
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
        while (live < target) { e.spawnMob(WaveRules.pickShape(maxOf(e.wave, 1_000), rng)  /* all special tiers unlocked; was The Forge level Int.MAX_VALUE */); live++ }
        if (live > target + target / 20) {
            var extra = live - target
            for (i in e.mobs.indices.reversed()) { if (extra <= 0) break; if (!e.mobs[i].isBoss) { e.mobs.removeAt(i); extra-- } }
        }
    }

    private fun run(uw: Boolean, n: Int, seed: Long): List<String> {
        val load = if (uw) AncientLoadout.all(level = 30, plus = true) else AncientLoadout.NONE
        val e = GameEngine(heavySave(), load, 1.0, stage = 1, startWave = 20_001, seed = seed, godMode = true)
        e.debugJumpToWave(20_001)
        val rng = kotlin.random.Random(seed.toInt())
        val out = ArrayList<String>()
        topUp(e, n, rng)
        for (i in 0 until 2400) {
            if (uw) for (u in listOf(Ancient.EMBER_TOWER, Ancient.EMBER_VORTEX, Ancient.INFERNO_RING, Ancient.ASHFALL, Ancient.MAGMA_POOL, Ancient.REQUISITION, Ancient.HIVE)) e.debugTrigger(u)
            e.step()
            topUp(e, n, rng)
            if (i % 600 == 599) out += fingerprint(e)
        }
        return out
    }

    @Test fun ricochetAndFirechainResultsMatchTheCodeBeforeTheSpeedup() {
        for ((uw, n, seed, want) in cases) {
            assertEquals("ancients=$uw mobs=$n seed=$seed", want, run(uw, n, seed))
        }
    }

    private data class Case(val uw: Boolean, val n: Int, val seed: Long, val want: List<String>)

    private val cases = listOf(
        Case(false, 60, 3L, listOf("ec80d748a180b3de", "66abaccacb51710b", "80500b2fbad7ce22", "b35b2c1b11275128")),
        Case(false, 60, 11L, listOf("a1521165a7f1c6a6", "6594e40a58d96d05", "8f1f6bc52785b906", "9d3620f20eebac87")),
        Case(false, 150, 3L, listOf("36b385a0a5c42e5e", "9d89a7cddb79b5ee", "3544813ff38f6967", "dbe792689ba36938")),
        Case(false, 150, 11L, listOf("0d27f0e17033ac93", "a58575891526d4ec", "a124b866db1dcba9", "1def9d9b713eded2")),
        Case(false, 300, 3L, listOf("d7586997f16ccd52", "a72eaa0fa20bbae0", "ac2da68bf702113e", "13d7ce4868038c3a")),
        Case(false, 300, 11L, listOf("a7b0e39c522d038e", "e189ab600e2fabeb", "1c8793e8120534ed", "f86e937da3e751ea")),
        Case(true, 60, 3L, listOf("1be55455d44d7a2d", "b8c5fb3b33184eeb", "9a72dcf12717f3ec", "bad47bb143f7a3f8")),
        Case(true, 60, 11L, listOf("b18217d65a38435d", "2c85dc372616f04b", "70c7552146bb0e92", "0f58d5223fa47f94")),
        Case(true, 150, 3L, listOf("1b118713ecaab2af", "a0a6e171953d9b2d", "5eb337bee2769860", "e1fba9386a75683f")),
        Case(true, 150, 11L, listOf("a7bb26d270c45504", "2d7ec9db35f84e40", "0fe6b38bba0ce8ac", "c03d9da08afa34a3")),
        Case(true, 300, 3L, listOf("76f8840189421e36", "41e260e869b20fc1", "3355039ecae32cb6", "a7fa7f3e57d85334")),
        Case(true, 300, 11L, listOf("be8f56ce6b2b65d4", "deeecbabe0edc225", "3076c18b8815696d", "7753d0a2bf55ba90")),
    )
}
