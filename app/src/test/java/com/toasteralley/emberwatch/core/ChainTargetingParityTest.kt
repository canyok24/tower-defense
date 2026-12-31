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
/** Fingerprints re-recorded on Dec 31, 2026 for TOWER_Y_OFFSET = 0.072f (tower flush to floor); Ricochet / Firechain targeting code is unchanged. */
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
        Case(false, 60, 3L, listOf("01e5703f741b3ef3", "b16a5ffeda759962", "8e68c2b8e17ff7a2", "a7894359fc79edd1")),
        Case(false, 60, 11L, listOf("fe0c0cba14710c04", "9fc6bdeff6b4210e", "81e51842698efc1b", "4faa3725555e2f28")),
        Case(false, 150, 3L, listOf("250e1af93e1c5076", "bdabfa20d04cfccc", "6e6757ffa1674d8d", "f5aea734ef2e18b0")),
        Case(false, 150, 11L, listOf("ee5d033b27fdba3c", "0430b2f1d61835ea", "484a90972345aad1", "d0132b46111254dc")),
        Case(false, 300, 3L, listOf("33673b19ed137cdd", "883033f84ff1d914", "9d960228aebe70d0", "7021d1d22d47ce0d")),
        Case(false, 300, 11L, listOf("8ef2709a76f31ce3", "885afea0a576bbb1", "5dc758e61245ed1a", "5c39807d621e0719")),
        Case(true, 60, 3L, listOf("b7848b1251733c91", "a6313bb3d86374e7", "ebe3939789db113a", "5e11cf43df26495c")),
        Case(true, 60, 11L, listOf("167bad1822588830", "dc65327ae7beb528", "2e0093cc7f69bf17", "04d4d5996761d52b")),
        Case(true, 150, 3L, listOf("eb2bf291a50a3cad", "90de56a41465b622", "193057b163e8587c", "846c85b3a4c1d5b3")),
        Case(true, 150, 11L, listOf("9e773f1e77b9f89e", "8894c16d7186c6a1", "cd34aa5bc079a7e4", "136c0b201996f0ed")),
        Case(true, 300, 3L, listOf("e80c03bf94334361", "046fdec97b67b4ae", "8b8ddd785249ebe3", "a73d92d05dbb681f")),
        Case(true, 300, 11L, listOf("1100e40cb4aa9024", "18b9e0cc3a7b6020", "0ac8fa463f2c4cf5", "a8670640e1b63a80")),
    )
}
