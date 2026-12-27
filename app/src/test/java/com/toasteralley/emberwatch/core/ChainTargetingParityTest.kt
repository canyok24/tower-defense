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
/** Fingerprints re-recorded again on Dec 26, 2026 for the in-run Cash curve (The Tower base enemy cash x 1.01): the fingerprint hashes Cash,
 *  and with the old cash curve restored the previous fingerprints reproduce exactly, so combat itself is unchanged. */
/** Fingerprints re-recorded again on Dec 26, 2026 for the combined release: uniform 1.0 dp hollow mob outlines with the new size ladder,
 *  Health L0 = 15, Strike L0 = 3, in-run Cash prices x0.99, wave HP/damage on The Tower curve x0.99 and kill Cash on The Tower base x1.01;
 *  the Ricochet / Firechain targeting code is unchanged. */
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
        Case(false, 60, 3L, listOf("3d2d81e954025fd6", "88362c80ee8561d6", "927f28dcc943a443", "d82300325a6e5e43")),
        Case(false, 60, 11L, listOf("ec7f230fb1a8981e", "25daf2bd03621b6f", "c2b907f14e224ceb", "4655f8d959e3fa83")),
        Case(false, 150, 3L, listOf("c2e6662bc68c9402", "9bade05bacc2990b", "384cea6428b78aa1", "a8a98378223f1614")),
        Case(false, 150, 11L, listOf("526161687a4c54c6", "f256a8c245c3a8a7", "95c5465f1863ce69", "83b8da76af4d04c6")),
        Case(false, 300, 3L, listOf("bf79deecfc194c64", "6bc65d0bf31071f6", "f75767179ec11526", "495ede41e7d10d13")),
        Case(false, 300, 11L, listOf("b6852770b8856961", "98fc14dc550f431a", "e07b73156b3fa379", "f3782a8a3b524d98")),
        Case(true, 60, 3L, listOf("70ae6b95d35fdeae", "b4e3ff9e7cbe85aa", "14422df539ed0923", "475eb6263fbc7c7c")),
        Case(true, 60, 11L, listOf("cd0178e18b167447", "216276207f682665", "6d6ad3e027a37089", "97e4535ebcad51ba")),
        Case(true, 150, 3L, listOf("7f275d7f1c6f6475", "88aa649045302a0d", "b761e54857d7440c", "15c812bc86c64e01")),
        Case(true, 150, 11L, listOf("c2f4d1fc7f990377", "791fea860c60f2f8", "70b8b1beb27fb5b1", "8652dddce365da16")),
        Case(true, 300, 3L, listOf("1ec3d8320a77f554", "68147e8bb017d9d5", "4b449c48f9e1d2c8", "b00f7627fcca2e6f")),
        Case(true, 300, 11L, listOf("8ebf70fa8c941b57", "18b6261f0fce59e5", "b023b9ec3fa5bf39", "f8f96343070c3d1e")),
    )
}
