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
/** Fingerprints re-recorded again on Dec 26, 2026 for the Health L0 = 15 start, the Strike L0 = 3 curve and the
 *  in-run Cash prices with the 2.9x stretch removed (x0.99); the fingerprint hashes tower health and Cash, and the
 *  Ricochet / Firechain targeting code is unchanged. */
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
        Case(false, 60, 3L, listOf("0bafd26aeecbe453", "28a656de427e93c4", "b56ccac01e9d6fe3", "15b66e0f1f25e37a")),
        Case(false, 60, 11L, listOf("9396655715e3a1eb", "ad9f7be527410dd7", "3f4970778484b2c3", "4b16ae045d9a365f")),
        Case(false, 150, 3L, listOf("68527677f65a6409", "b320dc6d05c67f51", "483a1f53ebf48272", "88515a1f58495dff")),
        Case(false, 150, 11L, listOf("ec38893c1d5b256b", "1fa7eb0d003589a4", "56edb059dedcae54", "dfb7cc040fd99e8c")),
        Case(false, 300, 3L, listOf("2aa7766107fcd54f", "06209bb00c09a77a", "b0a4274ff6b88991", "d7b1390a85893802")),
        Case(false, 300, 11L, listOf("c449c64759600454", "b4d5cce9d41455ba", "c64c1fde0b5c613f", "a4eb336075d1f7f5")),
        Case(true, 60, 3L, listOf("1bcc5d62e3ba010e", "e23aa5d9dde5044a", "b8a0653aadb567e5", "e597400f6d912f13")),
        Case(true, 60, 11L, listOf("5d0d4fd72753f53e", "4fc15d4204824cda", "c78b0176f87d224f", "e196a556d5afc841")),
        Case(true, 150, 3L, listOf("3c1dc0aa04d3612a", "c9bf214a648e0001", "5439c03e29b28bca", "e0e1ee250a477679")),
        Case(true, 150, 11L, listOf("45585296f20ae737", "882a36a0b8a2c2b4", "13d0492fbc8060b7", "396b6f788ad42abb")),
        Case(true, 300, 3L, listOf("c4df68cec19a7402", "61e063d9a4eae50c", "362277141adb0dd6", "c5549c9052b81127")),
        Case(true, 300, 11L, listOf("0e4eac93e076016d", "22a96ce37ad77867", "252099921d82b8c5", "ec6098cf5c62ed81")),
    )
}
