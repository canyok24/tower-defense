package com.toasteralley.emberwatch.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Explicit, simple JSON fallback for a run paused with the in-run "Emberwatch" button. Used only when the
 * live engine is gone (Android killed the process while the player was on the hub). The same-process path
 * keeps the live [GameEngine] itself, which is exact.
 */
class PausedRunSnapshot(
    val stage: Int,
    val wave: Int,
    val waveTimer: Float,
    val cash: Double,
    val runEmber: Double,
    val runDiamonds: Long,
    val mithrilEarned: Long,
    val healthRatio: Double,
    val wallRatio: Double,
    val platingRatio: Double,
    val runLevels: List<Int>,
    /** [BlessingRun.encode] of this run's blessings (active blessings, stacks, next choice wave). */
    val blessings: String,
    val nextBlessingWave: Int,
    val kills: Int,
    val bossKills: Int,
    val time: Float,
    val speedIndex: Int,
    val deathDefies: Int,
    val uwCooldowns: Map<String, Float>,
    val stats: JSONObject,
) {
    fun toJson(): String = JSONObject().apply {
        put("v", 1)
        put("stage", stage); put("wave", wave); put("waveTimer", waveTimer.toDouble())
        put("cash", cash.toString()); put("runEmber", runEmber.toString()); put("runDiamonds", runDiamonds); put("mithril", mithrilEarned)
        put("hpRatio", healthRatio.toString()); put("wallRatio", wallRatio.toString()); put("platingRatio", platingRatio.toString())
        put("runLevels", JSONArray(runLevels))
        put("blessings", blessings); put("nextBlessingWave", nextBlessingWave)
        put("kills", kills); put("bossKills", bossKills); put("time", time.toDouble())
        put("speedIndex", speedIndex); put("deathDefies", deathDefies)
        put("uw", JSONObject().also { o -> uwCooldowns.forEach { (k, v) -> o.put(k, v.toDouble()) } })
        put("stats", stats)
    }.toString()

    companion object {
        fun capture(e: GameEngine): PausedRunSnapshot = synchronized(e) {
            PausedRunSnapshot(
                stage = e.stage,
                wave = e.wave,
                waveTimer = e.waveTimerSeconds,
                cash = e.cash,
                runEmber = e.runEmber,
                runDiamonds = e.runDiamonds,
                mithrilEarned = e.runStats.mithrilEarned,
                healthRatio = if (e.maxHealth > 0) (e.health / e.maxHealth).coerceIn(0.0, 1.0) else 1.0,
                wallRatio = if (e.stats.wallMaxHp > 0) (e.wallHp / e.stats.wallMaxHp).coerceIn(0.0, 1.0) else 0.0,
                platingRatio = if (e.stats.defenseAbs > 0) (e.platingBudget / e.stats.defenseAbs).coerceIn(0.0, 1.0) else 1.0,
                runLevels = e.runLevels.toList(),
                blessings = e.encodeBlessings(),
                nextBlessingWave = e.blessings.nextChoiceWave,
                kills = e.kills,
                bossKills = e.bossKills,
                time = e.time,
                speedIndex = e.speedIndex,
                deathDefies = e.deathDefies,
                uwCooldowns = e.uwCooldown.entries.associate { it.key.name to it.value },
                stats = statsJson(e.runStats),
            )
        }

        fun fromJson(raw: String?): PausedRunSnapshot? {
            if (raw.isNullOrEmpty()) return null
            return runCatching {
                val j = JSONObject(raw)
                if (j.optInt("v") != 1) return null
                val levels = j.optJSONArray("runLevels") ?: JSONArray()
                val uw = j.optJSONObject("uw") ?: JSONObject()
                PausedRunSnapshot(
                    stage = j.getInt("stage"),
                    wave = j.getInt("wave"),
                    waveTimer = j.optDouble("waveTimer", 0.0).toFloat(),
                    cash = j.optString("cash", "0").toDouble(),
                    runEmber = j.optString("runEmber", "0").toDouble(),
                    runDiamonds = SaveMigrations.legacyLong(j, "runDiamonds", "runGems", 0),
                    mithrilEarned = j.optLong("mithril", 0),
                    healthRatio = j.optString("hpRatio", "1").toDouble(),
                    wallRatio = j.optString("wallRatio", "0").toDouble(),
                    platingRatio = j.optString("platingRatio", "1").toDouble(),
                    runLevels = (0 until levels.length()).map { levels.getInt(it) },
                    blessings = j.optString("blessings", j.optString("boons", "")),
                    nextBlessingWave = j.optInt("nextBlessingWave", j.optInt("nextBoonWave", 0)),
                    kills = j.optInt("kills", 0),
                    bossKills = j.optInt("bossKills", 0),
                    time = j.optDouble("time", 0.0).toFloat(),
                    speedIndex = j.optInt("speedIndex", 0),
                    deathDefies = j.optInt("deathDefies", 0),
                    uwCooldowns = uw.keys().asSequence().associateWith { uw.getDouble(it).toFloat() },
                    stats = j.optJSONObject("stats") ?: JSONObject(),
                )
            }.getOrNull()
        }

        private fun dbl(v: Double): Any = if (v.isFinite()) v.toString() else if (v > 0) "Inf" else if (v < 0) "-Inf" else "NaN"
        private fun unDbl(s: String, def: Double): Double = when (s) { "Inf" -> Double.POSITIVE_INFINITY; "-Inf" -> Double.NEGATIVE_INFINITY; "NaN" -> Double.NaN; else -> s.toDoubleOrNull() ?: def }

        private fun statsJson(r: RunStats): JSONObject = JSONObject().apply {
            put("startMs", r.startMs); put("stage", r.stage); put("startWave", r.startWave)
            put("damageDealt", dbl(r.damageDealt)); put("kills", r.kills); put("emberEarned", dbl(r.emberEarned))
            put("diamondsEarned", r.diamondsEarned); put("mithrilEarned", r.mithrilEarned)
            put("damageByKind", JSONArray(r.damageByKind.map { dbl(it) }))
            put("critDamage", dbl(r.critDamage)); put("superCritDamage", dbl(r.superCritDamage)); put("trueDamage", dbl(r.trueDamage))
            put("overkill", dbl(r.overkill)); put("highestHit", dbl(r.highestHit))
            put("crits", r.crits); put("superCrits", r.superCrits)
            put("shotsFired", r.shotsFired); put("shotsAttempted", r.shotsAttempted); put("shotsHit", r.shotsHit)
            put("armorShredded", dbl(r.armorShredded)); put("burnTicks", r.burnTicks); put("splashHits", r.splashHits); put("ricochetHops", r.ricochetHops)
            put("peakDps", dbl(r.peakDps)); put("bestWaveDamage", dbl(r.bestWaveDamage)); put("bestWaveKills", r.bestWaveKills)
            put("bestKillStreak", r.bestKillStreak)
            put("killsByShape", JSONArray(r.killsByShape.toList()))
            put("damageToPlayerByShape", JSONArray(r.damageToPlayerByShape.map { dbl(it) }))
            put("bossesKilled", r.bossesKilled); put("childrenKilled", r.childrenKilled); put("elitesKilled", r.elitesKilled)
            put("enemiesReached", r.enemiesReached); put("enemiesSlowed", r.enemiesSlowed); put("enemiesStunned", r.enemiesStunned); put("enemiesDegraded", r.enemiesDegraded)
            put("damageTaken", dbl(r.damageTaken)); put("damageBlocked", dbl(r.damageBlocked))
            put("healRegen", dbl(r.healRegen)); put("healDrain", dbl(r.healDrain)); put("healParcels", dbl(r.healParcels)); put("parcels", r.parcels)
            put("lastStandSaves", r.lastStandSaves); put("nearMisses", r.nearMisses)
            put("lowestHealth", dbl(r.lowestHealth)); put("lowestHealthPct", dbl(r.lowestHealthPct))
            put("wavesCleared", r.wavesCleared); put("riftLeaps", r.riftLeaps); put("wavesLeapt", r.wavesLeapt); put("largestLeap", r.largestLeap)
            put("cashEarned", dbl(r.cashEarned)); put("cashSpent", dbl(r.cashSpent)); put("interestEarned", dbl(r.interestEarned)); put("freeUpgrades", r.freeUpgrades)
            put("boughtByTab", JSONArray(r.boughtByTab.toList()))
            put("boughtByUpgrade", JSONArray(r.boughtByUpgrade.toList()))
            put("realMs", r.realMs); put("activeRealMs", r.activeRealMs); put("pausedMs", r.pausedMs); put("gameSec", dbl(r.gameSec))
            put("timeAtSpeedMs", JSONArray(r.timeAtSpeedMs.toList()))
            put("uwActivations", JSONArray(r.uwActivations.toList()))
            put("timeToWave100Ms", r.timeToWave100Ms); put("timeToWave1000Ms", r.timeToWave1000Ms)
        }

        private fun arrD(j: JSONObject, k: String, into: DoubleArray) { j.optJSONArray(k)?.let { a -> for (i in 0 until minOf(a.length(), into.size)) into[i] = unDbl(a.get(i).toString(), 0.0) } }
        private fun arrL(j: JSONObject, k: String, into: LongArray) { j.optJSONArray(k)?.let { a -> for (i in 0 until minOf(a.length(), into.size)) into[i] = a.getLong(i) } }

        fun restoreStats(r: RunStats, j: JSONObject) {
            if (j.length() == 0) return
            fun d(k: String, def: Double) = unDbl(j.optString(k, ""), def)
            r.startMs = j.optLong("startMs", r.startMs); r.stage = j.optInt("stage", r.stage); r.startWave = j.optInt("startWave", r.startWave)
            r.damageDealt = d("damageDealt", r.damageDealt); r.kills = j.optLong("kills", r.kills); r.emberEarned = d("emberEarned", r.emberEarned)
            r.diamondsEarned = SaveMigrations.legacyLong(j, "diamondsEarned", "gemsEarned", r.diamondsEarned); r.mithrilEarned = j.optLong("mithrilEarned", r.mithrilEarned)
            arrD(j, "damageByKind", r.damageByKind)
            r.critDamage = d("critDamage", r.critDamage); r.superCritDamage = d("superCritDamage", r.superCritDamage); r.trueDamage = d("trueDamage", r.trueDamage)
            r.overkill = d("overkill", r.overkill); r.highestHit = d("highestHit", r.highestHit)
            r.crits = j.optLong("crits", r.crits); r.superCrits = j.optLong("superCrits", r.superCrits)
            r.shotsFired = j.optLong("shotsFired", r.shotsFired); r.shotsAttempted = j.optLong("shotsAttempted", r.shotsAttempted); r.shotsHit = j.optLong("shotsHit", r.shotsHit)
            r.armorShredded = d("armorShredded", r.armorShredded); r.burnTicks = j.optLong("burnTicks", r.burnTicks); r.splashHits = j.optLong("splashHits", r.splashHits); r.ricochetHops = j.optLong("ricochetHops", r.ricochetHops)
            r.peakDps = d("peakDps", r.peakDps); r.bestWaveDamage = d("bestWaveDamage", r.bestWaveDamage); r.bestWaveKills = j.optLong("bestWaveKills", r.bestWaveKills)
            r.bestKillStreak = j.optLong("bestKillStreak", r.bestKillStreak)
            arrL(j, "killsByShape", r.killsByShape); arrD(j, "damageToPlayerByShape", r.damageToPlayerByShape)
            r.bossesKilled = j.optLong("bossesKilled", r.bossesKilled); r.childrenKilled = j.optLong("childrenKilled", r.childrenKilled); r.elitesKilled = j.optLong("elitesKilled", r.elitesKilled)
            r.enemiesReached = j.optLong("enemiesReached", r.enemiesReached); r.enemiesSlowed = j.optLong("enemiesSlowed", r.enemiesSlowed)
            r.enemiesStunned = j.optLong("enemiesStunned", r.enemiesStunned); r.enemiesDegraded = j.optLong("enemiesDegraded", r.enemiesDegraded)
            r.damageTaken = d("damageTaken", r.damageTaken); r.damageBlocked = d("damageBlocked", r.damageBlocked)
            r.healRegen = d("healRegen", r.healRegen); r.healDrain = d("healDrain", r.healDrain); r.healParcels = d("healParcels", r.healParcels); r.parcels = j.optLong("parcels", r.parcels)
            r.lastStandSaves = j.optLong("lastStandSaves", r.lastStandSaves); r.nearMisses = j.optLong("nearMisses", r.nearMisses)
            r.lowestHealth = d("lowestHealth", r.lowestHealth); r.lowestHealthPct = d("lowestHealthPct", r.lowestHealthPct)
            r.wavesCleared = j.optInt("wavesCleared", r.wavesCleared); r.riftLeaps = j.optInt("riftLeaps", r.riftLeaps); r.wavesLeapt = j.optInt("wavesLeapt", r.wavesLeapt); r.largestLeap = j.optInt("largestLeap", r.largestLeap)
            r.cashEarned = d("cashEarned", r.cashEarned); r.cashSpent = d("cashSpent", r.cashSpent); r.interestEarned = d("interestEarned", r.interestEarned); r.freeUpgrades = j.optLong("freeUpgrades", r.freeUpgrades)
            arrL(j, "boughtByTab", r.boughtByTab); arrL(j, "boughtByUpgrade", r.boughtByUpgrade)
            r.realMs = j.optLong("realMs", r.realMs); r.activeRealMs = j.optLong("activeRealMs", r.activeRealMs); r.pausedMs = j.optLong("pausedMs", r.pausedMs); r.gameSec = d("gameSec", r.gameSec)
            arrL(j, "timeAtSpeedMs", r.timeAtSpeedMs); arrL(j, "uwActivations", r.uwActivations)
            r.timeToWave100Ms = j.optLong("timeToWave100Ms", r.timeToWave100Ms); r.timeToWave1000Ms = j.optLong("timeToWave1000Ms", r.timeToWave1000Ms)
        }
    }
}

/**
 * Holds the run paused with the in-run "Emberwatch" button while the player is on the Main Menu (hub).
 *
 * Primary: the live [GameEngine] stays in memory, so resuming in the same process is exact.
 * Fallback: [SaveData.pausedRunSnapshot] holds an explicit [PausedRunSnapshot] JSON, so a process restart
 * still resumes at the same stage, wave, cash, HP ratio, in-run upgrades, blessings and run stats.
 */
object PausedRunManager {
    @Volatile private var live: GameEngine? = null
    @Volatile private var liveSave: SaveData? = null

    /** Parks [engine] as the paused run and writes the JSON fallback into [save] (caller persists and banks). */
    @Synchronized fun pauseToHub(save: SaveData, engine: GameEngine) {
        synchronized(engine) { engine.paused = true }
        live = engine
        liveSave = save
        save.pausedRunSnapshot = PausedRunSnapshot.capture(engine).toJson()
    }

    private fun snapshot(save: SaveData): PausedRunSnapshot? {
        val s = PausedRunSnapshot.fromJson(save.pausedRunSnapshot)
        if (s == null && live != null) { live = null; liveSave = null }
        return s
    }

    fun hasPausedRun(save: SaveData): Boolean = snapshot(save) != null

    /** Stage and wave of the paused run, for the hub's "Stage X · Wave Y" line. */
    fun pausedInfo(save: SaveData): Pair<Int, Int>? {
        snapshot(save) ?: return null
        val l = live
        if (l != null && liveSave === save) return synchronized(l) { l.stage to l.wave }
        return PausedRunSnapshot.fromJson(save.pausedRunSnapshot)?.let { it.stage to it.wave }
    }

    /** True when the exact live engine is still held (same process). */
    @Synchronized fun holdsLiveEngine(save: SaveData): Boolean = snapshot(save) != null && live != null && liveSave === save

    /**
     * Takes the paused run back: the live engine when it is still held, otherwise a fresh engine rebuilt from
     * the JSON fallback with [factory]. Either way it is re-bound to the latest [save] via refreshFromSave.
     * The paused state is cleared (the run is live again).
     */
    @Synchronized fun takeForResume(save: SaveData, factory: (Int) -> GameEngine, emberMultiplier: Double): GameEngine? {
        val s = snapshot(save) ?: return null
        val l = live
        val engine = if (l != null && liveSave === save && !l.gameOver) {
            synchronized(l) { l.refreshFromSave(emberMultiplier); l.paused = true }
            l
        } else {
            factory(s.stage).also { e -> e.emberMultiplier = emberMultiplier; e.restorePausedSnapshot(s) }
        }
        clear(save)
        return engine
    }

    /** Drops the paused run (caller settles it if it should count as abandoned). */
    @Synchronized fun clear(save: SaveData) {
        live = null; liveSave = null
        save.pausedRunSnapshot = null
    }

    /** Simulates Android killing the process: the in-memory engine is lost, the saved JSON fallback stays. */
    @Synchronized internal fun dropLiveForProcessRestart() { live = null; liveSave = null }

    /** The live engine of the paused run, if still held (for settling an abandoned paused run exactly). */
    @Synchronized fun liveEngine(save: SaveData): GameEngine? = if (snapshot(save) != null && liveSave === save) live else null
}
