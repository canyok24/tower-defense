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
 *  which changes only float rounding. Re-recorded again for the Dec 23, 2026 Strike Rate ceiling: the heavy
 *  loadout's Workshop Strike Rate L1000 is now 160/s (was 150/s), so the tower fires slightly faster; the
 *  Ricochet / Firechain targeting code itself is unchanged. Re-recorded again for the Dec 23, 2026 Strike Rate
 *  and Firestorm redesign (Workshop Strike Rate max L200 = 50/s, Firestorm burst x4, chance up to 28%). Previously re-recorded on the merged 1.3.80 code (Hell Mode, Hollow Eye, 4 s / 2 s waves and the Rift Leap rework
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
        Case(false, 60, 3L, listOf("effdd2a7843c3317", "36897a72084034d7", "18951dcda11ddbe7", "5623705bb9802b96")),
        Case(false, 60, 11L, listOf("6a747ea742ec858f", "cea48a153f710049", "c92638834ceab47c", "e16c151a31a80655")),
        Case(false, 150, 3L, listOf("4138a8bcc6db5c12", "4b576b790c57615a", "719268b68590d14a", "a58144bbc2535888")),
        Case(false, 150, 11L, listOf("30ef3ae3d2593b92", "6264e54033249bfa", "53732c46a73a7a17", "6fb45d4d7f6915d5")),
        Case(false, 300, 3L, listOf("1af9bf5c9245c271", "c76c24bf9563fce7", "a18c5485a6440a23", "8f8ebd84c10b3525")),
        Case(false, 300, 11L, listOf("8bd8072ba22926ed", "d3629b60ddf07668", "7f33481c59536e8e", "034ebcf70f9b832a")),
        Case(true, 60, 3L, listOf("fd080d279edefb57", "ebfb8fe88550413b", "b98300ea6297f9e4", "ff077c42db114909")),
        Case(true, 60, 11L, listOf("5f35f99154528d7c", "06b600f984ef8c7c", "1b599efbbec23788", "c7e8e7f2f5ec827b")),
        Case(true, 150, 3L, listOf("527aea081c658c18", "d57230138ac2ba7d", "0bad85cc7a1b3f8f", "df0f955864364182")),
        Case(true, 150, 11L, listOf("adde226f4975f830", "e538ab0dd3194c28", "51c6eff44d62cf54", "acb86ccd8b7f0bdb")),
        Case(true, 300, 3L, listOf("6a175beae1d70835", "2c3d949f10c74e40", "71e9918600433c7c", "bf7306679c41c872")),
        Case(true, 300, 11L, listOf("8bc52fd93390eae3", "b32c6749a8cb6571", "dcff18b0e1dce82e", "4b4a8a21db18a385")),
    )
}
