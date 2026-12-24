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
/** Fingerprints re-recorded after the Dec 23, 2026 Momentum + mass scaling (mobs at wave 20,001 are heavier, and survivors speed up and resist Repulse more),
 *  which moves mobs differently; the Ricochet / Firechain targeting code is unchanged. Previously re-recorded after the Dec 22, 2026 distance speedup (sqrt instead of Math.hypot, squared range checks),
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
        Case(false, 60, 3L, listOf("3be5654ffe832c5b", "8415bb55d2eab8b0", "2095c1d0d7f73707", "3c9d9112bea1b095")),
        Case(false, 60, 11L, listOf("1b008ea11320fcfb", "ed8ff9d6aa526235", "572a6031c58ec119", "de0ecaf363aca7c8")),
        Case(false, 150, 3L, listOf("b101001107f95a29", "a9f68cf01156b4a6", "194ca25c94669973", "7283ef2c8822ce13")),
        Case(false, 150, 11L, listOf("0ddb49b891fe0caa", "4683113bdb71ea4e", "41bde366b092d4f5", "4d616f7663cc92ba")),
        Case(false, 300, 3L, listOf("929cdfa3815c5df1", "5569659a6058ab10", "dde9c514c03c7032", "81be19d31c233a38")),
        Case(false, 300, 11L, listOf("505dad576e412845", "314ee35c7ac5cba8", "78222d907eda470b", "abe0e086d0dbeb9b")),
        Case(true, 60, 3L, listOf("7ee37e7e6d81ba76", "d7f4f457a6a0c602", "d52ce902f9da9d65", "cc23e0d765cdcca8")),
        Case(true, 60, 11L, listOf("5b2fed81f8071cca", "2e7e74e60281d1b4", "3e31478f1ee9ec40", "d3b9892aa8362a6b")),
        Case(true, 150, 3L, listOf("14dc84d9c3e9c722", "3882879110fe4dbd", "483cf805063e7faa", "ded0a4c0a6f72897")),
        Case(true, 150, 11L, listOf("8842869d23623ab1", "a8624a8eb688ef26", "6ecdb18d850c4fcc", "fa70fd978578a1b4")),
        Case(true, 300, 3L, listOf("ffff19a252be2f0c", "e4aeaf9acecc3b8b", "c14cd1e1b3407aba", "6ba4fc35d7649ce3")),
        Case(true, 300, 11L, listOf("18418377834f6f54", "e538db8af21450a7", "4f79589556e8be40", "695c9d9ea95053c8")),
    )
}
