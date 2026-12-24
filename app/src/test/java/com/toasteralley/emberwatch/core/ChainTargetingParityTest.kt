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
 *  Ricochet / Firechain targeting code itself is unchanged. Previously re-recorded on the merged 1.3.80 code (Hell Mode, Hollow Eye, 4 s / 2 s waves and the Rift Leap rework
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
        Case(false, 60, 3L, listOf("1369762e75237829", "daf1b288e97dfd50", "6b51c05164604e08", "1eb602f21580678e")),
        Case(false, 60, 11L, listOf("acfccf02090f5c7e", "4d6ca0b74e1db598", "8012747a1f58fd41", "0cf285d63b8347db")),
        Case(false, 150, 3L, listOf("2695dbd4c0bade82", "217f406656b213f0", "bf9c31691af3d017", "90bc34c67f4d1144")),
        Case(false, 150, 11L, listOf("d7b4deeb27ac0bef", "c98ca31d7981bb17", "966851125d846e5f", "3502ce7d1688fb81")),
        Case(false, 300, 3L, listOf("ac106189c521f8be", "469ace77b9b183e1", "dc01ede1bcdffe54", "8d920d667945bd7c")),
        Case(false, 300, 11L, listOf("f31989f8024c7d14", "f65d26e0cc8da845", "0f51e0c69e7ec146", "84383d15bc72163c")),
        Case(true, 60, 3L, listOf("b8ef5d371a907dd4", "790534324287374c", "706a11dbd833c1eb", "b5190e1cbabfc921")),
        Case(true, 60, 11L, listOf("79449e7c1aa2206f", "968333bbec5cdc79", "300da4c72a90472b", "b893ec2b99102a20")),
        Case(true, 150, 3L, listOf("3648d62fd3425180", "a443db8bbf3b95a6", "22554dc62d37fd81", "35ba745f94842fc0")),
        Case(true, 150, 11L, listOf("9c791608f0eb1a2e", "f3afb9578dc20aff", "fb2dc7d92a5de7bf", "6e8208681762548d")),
        Case(true, 300, 3L, listOf("49911b1d31d3046b", "d5c5cf583c8cc855", "de4a003af2ec11b2", "ff14fa8ce14e544d")),
        Case(true, 300, 11L, listOf("844fb597014f49b1", "9af452d3df821008", "d4938c54c65329e3", "5b53ff4d42258e68")),
    )
}
