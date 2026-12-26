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
/** Fingerprints re-recorded on the merged 1.3.83 code (Dec 23, 2026 Momentum + mass scaling, and the Strike Rate
 *  and Firestorm redesign: Workshop Strike Rate max L200 = 50/s, Firestorm burst x4, chance up to 28%),
 *  which moves mobs differently and changes the firing rate; the Ricochet / Firechain targeting code is unchanged.
 *  Previously re-recorded after the Dec 22, 2026 distance speedup (sqrt instead of Math.hypot, squared range checks),
 *  which changes only float rounding. Previously re-recorded on the merged 1.3.80 code (Hell Mode, Hollow Eye, 4 s / 2 s waves and the Rift Leap rework
 *  change the field versus 661db60); the Ricochet / Firechain targeting code is unchanged from e09b1cc. */
/** Fingerprints re-recorded again on Dec 26, 2026 for the 26 s spawn window + 7 s breather wave timing, which changes
 *  when waves advance and spawn versus the 4 s continuous waves; the Ricochet / Firechain targeting code is unchanged. */
/** Fingerprints re-recorded again on Dec 26, 2026 for the locked 12-mob roster, its abilities and the base Ember drop table,
 *  which change which mobs spawn, how they move and what kills pay; the Ricochet / Firechain targeting code is unchanged. */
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
        Case(false, 60, 3L, listOf("d490379951796e56", "48ce92b59cbc7970", "753333ac9ba639af", "87db4542b2407cfa")),
        Case(false, 60, 11L, listOf("e6b25a3f0ee8bf26", "65bb22cf0cda21b4", "bc8f27f378bfa0ba", "1a533c58250f0df4")),
        Case(false, 150, 3L, listOf("f7629636464332d7", "45d071384cddef04", "dd6f62bd25388e92", "b631277a6c4d4f11")),
        Case(false, 150, 11L, listOf("e6c843b247dea828", "c0511635c4f1019a", "b47e5a755065a2b9", "da2c5f1506d4a4b0")),
        Case(false, 300, 3L, listOf("880cc578a168e3ab", "1643d862ae43073f", "029f8978c82338d5", "5d766b0ca950caea")),
        Case(false, 300, 11L, listOf("716432d7923829d7", "40476b185f9cc48c", "72a25211ec3c93f9", "a6b74c353bf63140")),
        Case(true, 60, 3L, listOf("93738e2b2c5b8430", "01f71e29ddb6e154", "8773755e2dae6941", "1397de488773cc96")),
        Case(true, 60, 11L, listOf("9cbd6bb9dc23abf2", "4bfebcbd83691937", "bf13d1df3bcc81ce", "b129859aae7b6681")),
        Case(true, 150, 3L, listOf("bc6c8af05a4db4ab", "eb7b5e4b01df31cb", "4cd8d794810d7a67", "40ac377e5d5b1a0d")),
        Case(true, 150, 11L, listOf("fda5b22f7df9835f", "2d0a45854b0522b3", "d161deabfc5e5b97", "35497baa85d7e57e")),
        Case(true, 300, 3L, listOf("2cf43b638414b0ba", "d7bf5ade8a2914ad", "8b2e2503abe7d5a6", "4be611c1c1311351")),
        Case(true, 300, 11L, listOf("faea511fdc025c53", "f9b13c435500e695", "a487202f169a9e9b", "2869ad8602941ebb")),
    )
}
