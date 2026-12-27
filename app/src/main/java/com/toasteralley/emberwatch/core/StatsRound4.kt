package com.toasteralley.emberwatch.core

import org.json.JSONArray
import org.json.JSONObject

/** Where an Ember gain came from. Sources always add up to [RunStats.emberEarned]. */
enum class EmberSource(val label: String) {
    KILLS("Kills"), WAVES("Wave rewards"), BOSSES("Bosses"), MILESTONES("Milestones"), STAGE_CLEARS("Stage clears")
}

/** One boss in a run (kept for the This Run list; bounded by [ExtraStats.BOSS_LIST_CAP]). */
class BossRecord(val wave: Int, val stage: Int, val extra: Boolean, val spawnTime: Float) {
    var damageToYou = 0.0
    /** Seconds of game time from spawn to kill, or -1 while alive / never killed. */
    var killSec = -1.0
}

/**
 * Round-4 counters (Efficiency, Ember sources, Bosses, Defense, Ancient uptime, Sessions,
 * background play). One instance per run and one in the lifetime; every update is O(1) and
 * the lifetime copy is saved under the additive "r4" key (missing = zeros).
 */
class ExtraStats {
    // Efficiency
    var interestWaves = 0L
    var interestCapHits = 0L
    // Ember sources
    val emberBySource = DoubleArray(EmberSource.entries.size)
    // Bosses
    var bossesSpawned = 0L
    var bossDamageToYou = 0.0
    var bossKillCount = 0L
    var bossKillSecTotal = 0.0
    val stageBossKills = LongArray(Stats.STAGE_COUNT)
    val stageBossKillSec = DoubleArray(Stats.STAGE_COUNT)
    /** Fastest boss kill per stage in seconds; 0 = none yet. */
    val stageBossFastest = DoubleArray(Stats.STAGE_COUNT)
    var extraBosses = 0L
    var extraBossEmber = 0.0
    var extraBossDiamonds = 0L
    var extraBossCash = 0.0
    // Defense
    var wallBreaks = 0L
    var wallRebuilds = 0L
    var wallAbsorbed = 0.0
    var minesTriggered = 0L
    var orbHits = 0L
    var knockbacks = 0L
    // Ancients: seconds of game time each was active
    val uwActiveSec = DoubleArray(Ancient.entries.size)
    // Background play with Live stats on
    var bgWaves = 0L
    var bgEmber = 0.0
    var bgMs = 0L
    // Sessions (lifetime only)
    var sessions = 0L
    var sessionMs = 0L
    var longestSessionMs = 0L
    /** Per-boss list for the current run (not saved). */
    val bosses = ArrayList<BossRecord>()

    fun earn(src: EmberSource, v: Double) { if (Stats.enabled && v.isFinite()) emberBySource[src.ordinal] += v }
    fun emberSourcesTotal(): Double = emberBySource.sum()

    fun noteInterest(capped: Boolean) { if (!Stats.enabled) return; interestWaves++; if (capped) interestCapHits++ }

    fun bossSpawned(rec: BossRecord) {
        if (!Stats.enabled) return
        bossesSpawned++
        if (rec.extra) extraBosses++
        bosses += rec
        while (bosses.size > BOSS_LIST_CAP) bosses.removeAt(0)
    }
    fun bossHurtYou(rec: BossRecord, d: Double) { if (Stats.enabled && d.isFinite() && d > 0) { rec.damageToYou = WaveRules.finiteSum(rec.damageToYou, d); bossDamageToYou = WaveRules.finiteSum(bossDamageToYou, d) } }
    fun bossKilled(rec: BossRecord, now: Float) {
        if (!Stats.enabled) return
        val sec = (now - rec.spawnTime).toDouble().coerceAtLeast(0.0)
        rec.killSec = sec
        bossKillCount++; bossKillSecTotal += sec
        val si = (rec.stage - 1).coerceIn(0, Stats.STAGE_COUNT - 1)
        stageBossKills[si]++; stageBossKillSec[si] += sec
        if (stageBossFastest[si] <= 0.0 || sec < stageBossFastest[si]) stageBossFastest[si] = sec
    }
    fun extraLoot(ember: Double, diamonds: Long, cash: Double) {
        if (!Stats.enabled) return
        if (ember.isFinite()) extraBossEmber += ember; extraBossDiamonds += diamonds; if (cash.isFinite()) extraBossCash += cash
    }

    fun avgBossDamage(): Double = if (bossesSpawned <= 0) 0.0 else bossDamageToYou / bossesSpawned
    fun avgBossKillSec(): Double = if (bossKillCount <= 0) 0.0 else bossKillSecTotal / bossKillCount
    fun interestCapPct(): Double = if (interestWaves <= 0) 0.0 else interestCapHits.toDouble() / interestWaves

    fun endSession(ms: Long) {
        if (ms <= 0) return
        sessionMs += ms
        if (ms > longestSessionMs) longestSessionMs = ms
    }

    /** Folds a finished run into this (lifetime) copy. */
    fun addRun(r: ExtraStats) {
        interestWaves += r.interestWaves; interestCapHits += r.interestCapHits
        for (i in emberBySource.indices) emberBySource[i] += r.emberBySource[i]
        bossesSpawned += r.bossesSpawned; bossDamageToYou = WaveRules.finiteSum(bossDamageToYou, r.bossDamageToYou)
        bossKillCount += r.bossKillCount; bossKillSecTotal += r.bossKillSecTotal
        for (i in 0 until Stats.STAGE_COUNT) {
            stageBossKills[i] += r.stageBossKills[i]; stageBossKillSec[i] += r.stageBossKillSec[i]
            val f = r.stageBossFastest[i]
            if (f > 0 && (stageBossFastest[i] <= 0 || f < stageBossFastest[i])) stageBossFastest[i] = f
        }
        extraBosses += r.extraBosses; extraBossEmber += r.extraBossEmber; extraBossDiamonds += r.extraBossDiamonds; extraBossCash += r.extraBossCash
        wallBreaks += r.wallBreaks; wallRebuilds += r.wallRebuilds; wallAbsorbed = WaveRules.finiteSum(wallAbsorbed, r.wallAbsorbed)
        minesTriggered += r.minesTriggered; orbHits += r.orbHits; knockbacks += r.knockbacks
        for (i in uwActiveSec.indices) uwActiveSec[i] += r.uwActiveSec[i]
        bgWaves += r.bgWaves; bgEmber += r.bgEmber; bgMs += r.bgMs
    }

    fun toJson(): JSONObject = JSONObject()
        .pd("iw", interestWaves).pd("ic", interestCapHits)
        .pd("es", arrD(emberBySource))
        .pd("bs", bossesSpawned).pd("bd", bossDamageToYou).pd("bk", bossKillCount).pd("bt", bossKillSecTotal)
        .pd("sbk", arrL(stageBossKills)).pd("sbt", arrD(stageBossKillSec)).pd("sbf", arrD(stageBossFastest))
        .pd("xb", extraBosses).pd("xe", extraBossEmber).pd("xg", extraBossDiamonds).pd("xc", extraBossCash)
        .pd("wb", wallBreaks).pd("wr", wallRebuilds).pd("wa", wallAbsorbed)
        .pd("mt", minesTriggered).pd("oh", orbHits).pd("kb", knockbacks)
        .pd("ua", arrD(uwActiveSec))
        .pd("gw", bgWaves).pd("ge", bgEmber).pd("gm", bgMs)
        .pd("sn", sessions).pd("st", sessionMs).pd("sl", longestSessionMs)

    fun read(j: JSONObject?) {
        if (j == null) return
        interestWaves = j.optLong("iw"); interestCapHits = j.optLong("ic")
        rd(j.optJSONArray("es"), emberBySource)
        bossesSpawned = j.optLong("bs"); bossDamageToYou = fin(j.optDouble("bd", 0.0))
        bossKillCount = j.optLong("bk"); bossKillSecTotal = fin(j.optDouble("bt", 0.0))
        rl(j.optJSONArray("sbk"), stageBossKills); rd(j.optJSONArray("sbt"), stageBossKillSec); rd(j.optJSONArray("sbf"), stageBossFastest)
        extraBosses = j.optLong("xb"); extraBossEmber = fin(j.optDouble("xe", 0.0)); extraBossDiamonds = j.optLong("xg"); extraBossCash = fin(j.optDouble("xc", 0.0))
        wallBreaks = j.optLong("wb"); wallRebuilds = j.optLong("wr"); wallAbsorbed = fin(j.optDouble("wa", 0.0))
        minesTriggered = j.optLong("mt"); orbHits = j.optLong("oh"); knockbacks = j.optLong("kb")
        rd(j.optJSONArray("ua"), uwActiveSec)
        bgWaves = j.optLong("gw"); bgEmber = fin(j.optDouble("ge", 0.0)); bgMs = j.optLong("gm")
        sessions = j.optLong("sn"); sessionMs = j.optLong("st"); longestSessionMs = j.optLong("sl")
    }

    companion object {
        const val BOSS_LIST_CAP = 30
        private fun fin(v: Double) = if (v.isFinite()) v else 0.0
        private fun arrD(a: DoubleArray) = JSONArray().also { for (v in a) it.put(if (v.isFinite()) v else 0.0) }
        private fun arrL(a: LongArray) = JSONArray().also { for (v in a) it.put(v) }
        private fun rd(a: JSONArray?, out: DoubleArray) { if (a != null) for (i in 0 until minOf(a.length(), out.size)) out[i] = fin(a.optDouble(i, 0.0)) }
        private fun rl(a: JSONArray?, out: LongArray) { if (a != null) for (i in 0 until minOf(a.length(), out.size)) out[i] = a.optLong(i) }
    }
}

/** Waves and Ember gained while the run was stepped headless (Live stats ON, app in background). */
class BackgroundTally {
    private var active = false
    private var w0 = 0; private var e0 = 0.0; private var t0 = 0L
    val isActive get() = active
    fun begin(waves: Int, ember: Double, nowMs: Long) { active = true; w0 = waves; e0 = ember; t0 = nowMs }
    /** Adds the deltas since [begin] to [into]; no-op if not active. */
    fun end(waves: Int, ember: Double, nowMs: Long, into: ExtraStats) {
        if (!active) return
        active = false
        into.bgWaves += (waves - w0).coerceAtLeast(0)
        val de = ember - e0; if (de.isFinite() && de > 0) into.bgEmber += de
        into.bgMs += (nowMs - t0).coerceAtLeast(0)
    }
}

/** Counts app sessions (first activity started → last activity stopped). */
class SessionTracker(private val life: () -> ExtraStats) {
    private var started = 0
    private var since = 0L
    fun onStart(nowMs: Long) { if (started++ == 0) { since = nowMs; life().sessions++ } }
    /** Returns true when a session just ended. */
    fun onStop(nowMs: Long): Boolean {
        if (started <= 0) return false
        if (--started == 0) { life().endSession(nowMs - since); return true }
        return false
    }
}

/** Run-end Ember (stage milestones) split into milestones vs the stage clear (the final milestone). */
object EmberSplit {
    fun of(rewardEmber: Long, newlyCleared: Boolean, finalMilestoneEmber: Long): Pair<Double, Double> {
        val total = rewardEmber.coerceAtLeast(0L).toDouble()
        val clear = if (newlyCleared) minOf(total, finalMilestoneEmber.coerceAtLeast(0L).toDouble()) else 0.0
        return (total - clear) to clear
    }
}

/** Adds run-end Ember to the run total and its sources so sources keep summing to [RunStats.emberEarned]. */
fun RunStats.addRunEndEmber(milestones: Double, stageClear: Double) {
    val m = if (milestones.isFinite()) milestones.coerceAtLeast(0.0) else 0.0
    val c = if (stageClear.isFinite()) stageClear.coerceAtLeast(0.0) else 0.0
    emberEarned += m + c
    r4.emberBySource[EmberSource.MILESTONES.ordinal] += m
    r4.emberBySource[EmberSource.STAGE_CLEARS.ordinal] += c
}
