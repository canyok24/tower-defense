package com.toasteralley.emberwatch.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Run and lifetime statistics. Event hooks are O(1). Heavy aggregates are computed
 * lazily when the Stats panel opens. Series are downsampled to [SERIES_CAP] points
 * so the save stays bounded.
 */
/** JSON cannot hold NaN / Infinity: clamp before writing. */
internal fun finiteOr0(v: Double): Double = when {
    v.isNaN() -> 0.0
    v == Double.POSITIVE_INFINITY -> Double.MAX_VALUE
    v == Double.NEGATIVE_INFINITY -> -Double.MAX_VALUE
    else -> v
}
internal fun JSONObject.pd(key: String, v: Double): JSONObject = put(key, finiteOr0(v))
internal fun JSONObject.pd(key: String, v: Long): JSONObject = put(key, v)
internal fun JSONObject.pd(key: String, v: Int): JSONObject = put(key, v)
internal fun JSONObject.pd(key: String, v: Any?): JSONObject = put(key, v)

object Stats {
    /** Test hook: when false, recorders no-op (perf comparison). Default on. */
    @Volatile var enabled: Boolean = true
    const val HISTORY_CAP = 10
    const val SERIES_CAP = 200
    const val UW_HISTORY_CAP = 80
    const val PB_CAP = 20
    const val CODEX_SIZE = 21   // 21 with the Hollow Eye (Dec 22, 2026)
    const val SPEED_COUNT = 15
    const val STAGE_COUNT = 5
    /** Full-screen stats backdrop: ~90% opaque dark (0xE6 / 255 ≈ 90%). */
    const val PANEL_SCRIM = 0xE6070707.toInt()
    /** Cards on the scrim, slightly more opaque so text stays readable. */
    const val PANEL_CARD = 0xF0121212.toInt()
    const val REFRESH_MS = 500L
    /** Workshop upgrades that own a damage source (Build Insight: share, spend vs damage, return). */
    val UPGRADE_DAMAGE: Map<Upgrade, DamageKind> = mapOf(
            Upgrade.SPLASH to DamageKind.SPLASH, Upgrade.FIRESTORM to DamageKind.BURN,
            Upgrade.TRUE_DAMAGE to DamageKind.TOWER, Upgrade.RICOCHET to DamageKind.BOUNCE,
            Upgrade.CHAIN_BARRAGE to DamageKind.MULTISHOT, Upgrade.COUNTERFIRE to DamageKind.THORNS,
            Upgrade.SATELLITES to DamageKind.SATELLITE, Upgrade.PULSE to DamageKind.PULSE,
            Upgrade.CHARGES to DamageKind.CHARGE,
    )

    fun today(): String {
        val c = Calendar.getInstance()
        return "%04d-%02d-%02d".format(
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
        )
    }

    fun daysBetween(a: String, b: String): Int {
        fun parse(s: String): Long {
            val p = s.split("-")
            if (p.size != 3) return 0L
            val c = Calendar.getInstance(); c.clear()
            c.set(p[0].toInt(), p[1].toInt() - 1, p[2].toInt())
            return c.timeInMillis / 86_400_000L
        }
        return (parse(b) - parse(a)).toInt()
    }
}

/**
 * Live-stats setting behaviour, kept free of Android so unit tests can cover it.
 * [REFRESH_MS] is the minimum gap between panel rebuilds (~2/s).
 */
object LiveStatsPolicy {
    const val REFRESH_MS = Stats.REFRESH_MS
    /** Opening the panel pauses the run only when Live stats is off. */
    fun pauseWhenPanelOpens(liveStats: Boolean) = !liveStats
    /** Backgrounding pauses the run only when Live stats is off (historical behaviour). */
    fun pauseWhenBackgrounded(liveStats: Boolean) = !liveStats
    /** Headless stepping while backgrounded, only if Live stats is on and the run is still going. */
    fun runHeadlessWhenBackgrounded(liveStats: Boolean, gameOver: Boolean) = liveStats && !gameOver
    /**
     * Whether the panel should rebuild at [nowMs].
     * Always once when opened ([lastRefreshMs] == 0). After that, only when Live stats is
     * on and at least [REFRESH_MS] have passed.
     */
    fun shouldRefresh(liveStats: Boolean, panelOpen: Boolean, lastRefreshMs: Long, nowMs: Long): Boolean {
        if (!panelOpen) return false
        if (lastRefreshMs == 0L) return true
        return liveStats && nowMs - lastRefreshMs >= REFRESH_MS
    }
}

/** Primary damage channel (mutually exclusive). Crit / True Damage are also tracked as overlapping subtotals. */
enum class DamageKind(val label: String) {
    TOWER("Tower shots"),
    MULTISHOT("Chain Barrage"),
    BOUNCE("Ricochet"),
    SPLASH("Splash"),
    BURN("Burn"),
    THORNS("Counterfire"),
    SATELLITE("Satellites"),
    PULSE("Pulse"),
    CHARGE("Charges"),
    EMBER_TOWER("Ember Tower"),
    EMBER_VORTEX("Ember Vortex"),
    INFERNO_RING("Inferno Ring"),
    LIGHTHOUSE("Watchfire"),
    FIRECHAIN("Firechain"),
    SMART_MISSILES("Ember Seekers"),
    INNER_LAND_MINES("Cinder Traps"),
    MAGMA_POOL("Magma Pool"),
    ASHFALL("Ashfall"),
    OTHER("Other"),
    HIVE("Hive"),
    REQUISITION("Requisition");

    companion object {
        fun ofAncient(u: Ancient) = when (u) {
            Ancient.EMBER_TOWER -> EMBER_TOWER
            Ancient.EMBER_VORTEX -> EMBER_VORTEX
            Ancient.INFERNO_RING -> INFERNO_RING
            Ancient.LIGHTHOUSE -> LIGHTHOUSE
            Ancient.FIRECHAIN -> FIRECHAIN
            Ancient.SMART_MISSILES -> SMART_MISSILES
            Ancient.INNER_LAND_MINES -> INNER_LAND_MINES
            Ancient.MAGMA_POOL -> MAGMA_POOL
            Ancient.ASHFALL -> ASHFALL
            Ancient.REQUISITION -> REQUISITION
            Ancient.HIVE -> HIVE
        }
    }
}

enum class EmberSpend(val label: String) {
    WORKSHOP("Workshop"), RESEARCH("Research Bay"), MASTERY("Mastery"), ENHANCEMENT("The Forge"),
}

/** Bounded downsampled per-wave (or per-sample) series. */
class WaveSeries(val cap: Int = Stats.SERIES_CAP) {
    val dealt = DoubleArray(cap)
    val taken = DoubleArray(cap)
    val kills = LongArray(cap)
    val health = DoubleArray(cap)
    var points = 0
        private set
    var wavesRepresented = 0
        private set
    private var bucket = 1

    fun add(dDealt: Double, dTaken: Double, dKills: Long, hp: Double) {
        if (points < cap) {
            dealt[points] = dDealt; taken[points] = dTaken; kills[points] = dKills; health[points] = hp
            points++
            wavesRepresented++
            return
        }
        // Downsample in place: average adjacent pairs, then append.
        val half = cap / 2
        for (i in 0 until half) {
            val a = i * 2; val b = a + 1
            dealt[i] = (dealt[a] + dealt[b]) / 2
            taken[i] = (taken[a] + taken[b]) / 2
            kills[i] = (kills[a] + kills[b] + 1) / 2
            health[i] = (health[a] + health[b]) / 2
        }
        for (i in half until cap) { dealt[i] = 0.0; taken[i] = 0.0; kills[i] = 0; health[i] = 0.0 }
        points = half
        bucket *= 2
        add(dDealt, dTaken, dKills, hp)
    }

    fun toJson() = JSONObject().pd("n", points).pd("w", wavesRepresented).pd("b", bucket)
        .pd("d", JSONArray().also { a -> for (i in 0 until points) a.put(finiteOr0(dealt[i])) })
        .pd("t", JSONArray().also { a -> for (i in 0 until points) a.put(finiteOr0(taken[i])) })
        .pd("k", JSONArray().also { a -> for (i in 0 until points) a.put(kills[i]) })
        .pd("h", JSONArray().also { a -> for (i in 0 until points) a.put(finiteOr0(health[i])) })

    companion object {
        fun fromJson(j: JSONObject?): WaveSeries {
            val s = WaveSeries()
            if (j == null) return s
            s.wavesRepresented = j.optInt("w")
            s.bucket = j.optInt("b", 1).coerceAtLeast(1)
            val n = j.optInt("n").coerceIn(0, s.cap)
            fun arr(key: String) = j.optJSONArray(key)
            val d = arr("d"); val t = arr("t"); val k = arr("k"); val h = arr("h")
            for (i in 0 until n) {
                s.dealt[i] = d?.optDouble(i, 0.0) ?: 0.0
                s.taken[i] = t?.optDouble(i, 0.0) ?: 0.0
                s.kills[i] = k?.optLong(i, 0) ?: 0L
                s.health[i] = h?.optDouble(i, 0.0) ?: 0.0
            }
            s.points = n
            return s
        }
    }
}

/** Rolling ~5 s DPS window, O(1) amortized. */
class DpsWindow(val windowSec: Float = 5f, private val buckets: Int = 50) {
    private val bin = DoubleArray(buckets)
    private var i = 0
    private var fill = 0
    private var acc = 0.0
    private var t = 0f
    private val binSec = windowSec / buckets
    var peak = 0.0
        private set
    fun record(amount: Double) { if (Stats.enabled) acc = WaveRules.finiteSum(acc, amount) }
    fun tick(dt: Float) {
        if (!Stats.enabled) return
        t += dt
        while (t >= binSec) {
            t -= binSec
            bin[i] = acc; acc = 0.0
            i = (i + 1) % buckets
            if (fill < buckets) fill++
            var s = 0.0; for (k in 0 until fill) s += bin[k]
            val dps = s / (fill * binSec)
            if (dps > peak) peak = dps
        }
    }
    fun current(): Double {
        if (fill == 0) return 0.0
        var s = acc; for (k in 0 until fill) s += bin[k]
        return s / (fill * binSec + t)
    }
}

class CodexEntry {
    var firstDate: String = ""
    var firstWave: Int = 0
    var killed: Long = 0
    var damageToPlayer: Double = 0.0
    var hardestWave: Int = 0
    fun toJson() = JSONObject()
        .pd("d", firstDate).pd("w", firstWave).pd("k", killed).pd("p", damageToPlayer).pd("h", hardestWave)
    companion object {
        fun fromJson(j: JSONObject?) = CodexEntry().also {
            if (j == null) return@also
            it.firstDate = j.optString("d"); it.firstWave = j.optInt("w")
            it.killed = j.optLong("k"); it.damageToPlayer = j.optDouble("p", 0.0); it.hardestWave = j.optInt("h")
        }
    }
}

/** Compact history row plus a downsampled wave graph. */
class RunRecord {
    var date: String = ""
    var stage: Int = 1
    var waves: Int = 0
    var kills: Long = 0
    var ember: Double = 0.0
    var diamonds: Long = 0
    var mithril: Long = 0
    var damage: Double = 0.0
    var taken: Double = 0.0
    var realMs: Long = 0
    var gameSec: Double = 0.0
    var died: Boolean = true
    var speed: Int = 1
    val series = WaveSeries()
    fun toJson() = JSONObject()
        .pd("date", date).pd("stage", stage).pd("waves", waves).pd("kills", kills)
        .pd("ember", ember).pd("diamonds", diamonds).pd("mithril", mithril)
        .pd("damage", damage).pd("taken", taken).pd("realMs", realMs).pd("gameSec", gameSec)
        .pd("died", died).pd("speed", speed).pd("series", series.toJson())
    companion object {
        fun fromJson(j: JSONObject) = RunRecord().also {
            it.date = j.optString("date"); it.stage = j.optInt("stage", 1)
            it.waves = j.optInt("waves"); it.kills = j.optLong("kills")
            it.ember = j.optDouble("ember", 0.0); it.diamonds = SaveMigrations.legacyLong(j, "diamonds", "gems"); it.mithril = j.optLong("mithril")
            it.damage = j.optDouble("damage", 0.0); it.taken = j.optDouble("taken", 0.0)
            it.realMs = j.optLong("realMs"); it.gameSec = j.optDouble("gameSec", 0.0)
            it.died = j.optBoolean("died", true); it.speed = j.optInt("speed", 1)
            val s = WaveSeries.fromJson(j.optJSONObject("series"))
            for (i in 0 until s.points) it.series.add(s.dealt[i], s.taken[i], s.kills[i], s.health[i])
        }
    }
}

class PersonalBest(var date: String = "", var stage: Int = 1, var wave: Int = 0) {
    fun toJson() = JSONObject().pd("d", date).pd("s", stage).pd("w", wave)
    companion object { fun fromJson(j: JSONObject) = PersonalBest(j.optString("d"), j.optInt("s", 1), j.optInt("w")) }
}

class UwLevelEvent(var date: String = "", var uw: String = "", var stat: Int = 0, var level: Int = 0) {
    fun toJson() = JSONObject().pd("d", date).pd("u", uw).pd("s", stat).pd("l", level)
    companion object {
        fun fromJson(j: JSONObject) = UwLevelEvent(j.optString("d"), AncientSaveKeys.canonicalName(j.optString("u")), j.optInt("s"), j.optInt("l"))
    }
}

class RunStats {
    var startMs: Long = System.currentTimeMillis()
    var stage: Int = 1
    var startWave: Int = 1
    // Core
    var damageDealt: Double = 0.0
    var kills: Long = 0
    var emberEarned: Double = 0.0
    var diamondsEarned: Long = 0
    var mithrilEarned: Long = 0
    // Combat
    val damageByKind = DoubleArray(DamageKind.entries.size)
    var critDamage: Double = 0.0
    var superCritDamage: Double = 0.0
    var trueDamage: Double = 0.0
    var overkill: Double = 0.0
    var highestHit: Double = 0.0
    var crits: Long = 0
    var superCrits: Long = 0
    var shotsFired: Long = 0
    var shotsAttempted: Long = 0
    var shotsHit: Long = 0
    var armorShredded: Double = 0.0
    var burnTicks: Long = 0
    var splashHits: Long = 0
    var ricochetHops: Long = 0
    val dps = DpsWindow()
    /** Round-4 counters (efficiency, Ember sources, bosses, defense, uptime, background). */
    val r4 = ExtraStats()
    var peakDps: Double = 0.0
    var waveDamage: Double = 0.0
    var waveTaken: Double = 0.0
    var waveKills: Long = 0
    var bestWaveDamage: Double = 0.0
    var bestWaveKills: Long = 0
    var killStreak: Long = 0
    var bestKillStreak: Long = 0
    // Enemies
    val killsByShape = LongArray(MobShape.entries.size)
    val damageToPlayerByShape = DoubleArray(MobShape.entries.size)
    var bossesKilled: Long = 0
    var childrenKilled: Long = 0
    var elitesKilled: Long = 0
    var enemiesReached: Long = 0
    var enemiesSlowed: Long = 0
    /** Enemies held in place by Ember Vortex (Ancient crowd control). */
    var enemiesStunned: Long = 0
    var enemiesDegraded: Long = 0
    var closestApproach: Float = Float.POSITIVE_INFINITY
    var fastestBossSec: Double = Double.POSITIVE_INFINITY
    var bossSpawnTime: Float = -1f
    // Survival
    var damageTaken: Double = 0.0
    var damageBlocked: Double = 0.0
    var healRegen: Double = 0.0
    var healDrain: Double = 0.0
    var healParcels: Double = 0.0
    var parcels: Long = 0
    var lastStandSaves: Long = 0
    /** Hits that left the tower under 10% health without killing it. */
    var nearMisses: Long = 0
    var lowestHealth: Double = Double.POSITIVE_INFINITY
    var lowestHealthPct: Double = 1.0
    var endWave: Int = 1
    var endEnemy: String = ""
    var wavesCleared: Int = 0
    var riftLeaps: Int = 0
    var wavesLeapt: Int = 0
    var largestLeap: Int = 0
    // Economy
    var cashEarned: Double = 0.0
    var cashSpent: Double = 0.0
    var interestEarned: Double = 0.0
    var freeUpgrades: Long = 0
    val boughtByTab = LongArray(WorkshopTab.entries.size)
    val boughtByUpgrade = LongArray(Upgrade.entries.size)
    var cashAtEnd: Double = 0.0
    // Progress / time
    var realMs: Long = 0
    var activeRealMs: Long = 0
    var pausedMs: Long = 0
    var gameSec: Double = 0.0
    val timeAtSpeedMs = LongArray(Stats.SPEED_COUNT)
    val uwActivations = LongArray(Ancient.entries.size)
    var timeToWave100Ms: Long = 0
    var timeToWave100Game: Double = 0.0
    var timeToWave1000Ms: Long = 0
    var timeToWave1000Game: Double = 0.0
    val series = WaveSeries()
    var died: Boolean = true

    val healed get() = healRegen + healDrain + healParcels
    fun avgDps(): Double = if (gameSec <= 0) 0.0 else damageDealt / gameSec
    fun emberPerHour(): Double = if (activeRealMs <= 0) 0.0 else emberEarned / (activeRealMs / 3_600_000.0)
    fun critRate(): Double = if (shotsHit <= 0) 0.0 else (crits + superCrits).toDouble() / shotsHit
    fun hitRate(): Double = if (shotsAttempted <= 0) 0.0 else shotsHit.toDouble() / shotsAttempted
    fun healRatio(): Double = if (damageTaken <= 0) if (healed > 0) Double.POSITIVE_INFINITY else 0.0 else healed / damageTaken
    fun emberPerWave(): Double = if (wavesCleared <= 0) emberEarned else emberEarned / wavesCleared
    fun diamondsPerWave(): Double = if (wavesCleared <= 0) diamondsEarned.toDouble() else diamondsEarned.toDouble() / wavesCleared
    fun mithrilPerWave(): Double = if (wavesCleared <= 0) mithrilEarned.toDouble() else mithrilEarned.toDouble() / wavesCleared
    fun avgKillsPerWave(): Double = if (wavesCleared <= 0) kills.toDouble() else kills.toDouble() / wavesCleared
    fun mostBoughtUpgrade(): Upgrade? {
        var b = -1; var n = 0L
        for (i in boughtByUpgrade.indices) if (boughtByUpgrade[i] > n) { n = boughtByUpgrade[i]; b = i }
        return if (b < 0 || n == 0L) null else Upgrade.entries[b]
    }
    fun damagePerActivation(u: Ancient): Double {
        val a = uwActivations[u.ordinal]
        return if (a <= 0) 0.0 else damageByKind[DamageKind.ofAncient(u).ordinal] / a
    }

    fun recordHit(dealt: Double, over: Double, kind: DamageKind, crit: Int, trueAmt: Double, gameTime: Float) {
        if (!Stats.enabled) return
        damageDealt = WaveRules.finiteSum(damageDealt, dealt)
        waveDamage = WaveRules.finiteSum(waveDamage, dealt)
        damageByKind[kind.ordinal] = WaveRules.finiteSum(damageByKind[kind.ordinal], dealt)
        if (dealt > highestHit) highestHit = dealt
        overkill = WaveRules.finiteSum(overkill, over)
        trueDamage = WaveRules.finiteSum(trueDamage, trueAmt)
        if (crit == 1) { crits++; critDamage = WaveRules.finiteSum(critDamage, dealt) }
        if (crit == 2) { superCrits++; superCritDamage = WaveRules.finiteSum(superCritDamage, dealt) }
        dps.record(dealt)
    }

    fun noteKillStreakOnKill() {
        if (!Stats.enabled) return
        killStreak++
        if (killStreak > bestKillStreak) bestKillStreak = killStreak
    }
    /** Streak = consecutive kills without the tower losing health (wall hits do not break it). */
    fun breakKillStreak() { if (Stats.enabled) killStreak = 0 }

    fun addPaused(dt: Float) { if (Stats.enabled) pausedMs += (dt * 1000).toLong() }

    fun closeWave(hp: Double, gameTime: Float, realElapsedMs: Long) {
        if (!Stats.enabled) return
        wavesCleared++
        if (waveDamage > bestWaveDamage) bestWaveDamage = waveDamage
        if (waveKills > bestWaveKills) bestWaveKills = waveKills
        series.add(waveDamage, waveTaken, waveKills, hp)
        waveDamage = 0.0; waveTaken = 0.0; waveKills = 0
        if (wavesCleared >= 100 && timeToWave100Ms == 0L) {
            timeToWave100Ms = realElapsedMs; timeToWave100Game = gameTime.toDouble()
        }
        if (wavesCleared >= 1000 && timeToWave1000Ms == 0L) {
            timeToWave1000Ms = realElapsedMs; timeToWave1000Game = gameTime.toDouble()
        }
    }

    fun finalize(now: Long, gameTime: Float, cash: Double, wave: Int, died: Boolean) {
        realMs = (now - startMs).coerceAtLeast(0)
        gameSec = gameTime.toDouble()
        cashAtEnd = cash
        endWave = wave
        this.died = died
        if (dps.peak > peakDps) peakDps = dps.peak
        if (!lowestHealth.isFinite()) lowestHealth = 0.0
    }

    fun toRecord(): RunRecord = RunRecord().also {
        it.date = Stats.today(); it.stage = stage; it.waves = wavesCleared; it.kills = kills
        it.ember = emberEarned; it.diamonds = diamondsEarned; it.mithril = mithrilEarned
        it.damage = damageDealt; it.taken = damageTaken
        it.realMs = realMs; it.gameSec = gameSec; it.died = died
        it.speed = timeAtSpeedMs.withIndex().maxByOrNull { e -> e.value }?.index?.plus(1) ?: 1
        for (i in 0 until series.points) it.series.add(series.dealt[i], series.taken[i], series.kills[i], series.health[i])
    }
}

class StageBucket {
    var runs: Long = 0
    var kills: Long = 0
    var ember: Double = 0.0
    var diamonds: Long = 0
    var mithril: Long = 0
    var bestWave: Int = 0
    fun toJson() = JSONObject().pd("r", runs).pd("k", kills).pd("e", ember).pd("g", diamonds).pd("m", mithril).pd("b", bestWave)
    companion object {
        fun fromJson(j: JSONObject?) = StageBucket().also {
            if (j == null) return@also
            it.runs = j.optLong("r"); it.kills = j.optLong("k"); it.ember = j.optDouble("e", 0.0)
            it.diamonds = j.optLong("g"); it.mithril = j.optLong("m"); it.bestWave = j.optInt("b")
        }
    }
}

class LifetimeStats {
    // Additive copies of run totals
    var damageDealt: Double = 0.0
    var kills: Long = 0
    var emberEarned: Double = 0.0
    var diamondsEarned: Long = 0
    var mithrilEarned: Long = 0
    val damageByKind = DoubleArray(DamageKind.entries.size)
    var critDamage: Double = 0.0
    var superCritDamage: Double = 0.0
    var trueDamage: Double = 0.0
    var overkill: Double = 0.0
    var highestHit: Double = 0.0
    var crits: Long = 0
    var superCrits: Long = 0
    var shotsFired: Long = 0
    var shotsAttempted: Long = 0
    var shotsHit: Long = 0
    var armorShredded: Double = 0.0
    var burnTicks: Long = 0
    var splashHits: Long = 0
    var ricochetHops: Long = 0
    var peakDps: Double = 0.0
    var bestWaveDamage: Double = 0.0
    var bestWaveKills: Long = 0
    var bestKillStreak: Long = 0
    val killsByShape = LongArray(MobShape.entries.size)
    val damageToPlayerByShape = DoubleArray(MobShape.entries.size)
    var bossesKilled: Long = 0
    var childrenKilled: Long = 0
    var elitesKilled: Long = 0
    var enemiesReached: Long = 0
    var enemiesSlowed: Long = 0
    /** Enemies held in place by Ember Vortex (Ancient crowd control). */
    var enemiesStunned: Long = 0
    var enemiesDegraded: Long = 0
    var closestApproach: Float = Float.POSITIVE_INFINITY
    var fastestBossSec: Double = Double.POSITIVE_INFINITY
    var damageTaken: Double = 0.0
    var damageBlocked: Double = 0.0
    var healRegen: Double = 0.0
    var healDrain: Double = 0.0
    var healParcels: Double = 0.0
    var parcels: Long = 0
    var lastStandSaves: Long = 0
    /** Hits that left the tower under 10% health without killing it. */
    var nearMisses: Long = 0
    var lowestHealth: Double = Double.POSITIVE_INFINITY
    var lowestHealthPct: Double = 1.0
    var wavesCleared: Long = 0
    var riftLeaps: Long = 0
    var wavesLeapt: Long = 0
    var largestLeap: Int = 0
    var cashEarned: Double = 0.0
    var cashSpent: Double = 0.0
    var interestEarned: Double = 0.0
    var freeUpgrades: Long = 0
    val boughtByTab = LongArray(WorkshopTab.entries.size)
    var runsPlayed: Long = 0
    var deaths: Long = 0
    var quits: Long = 0
    var realMs: Long = 0
    var activeRealMs: Long = 0
    var pausedMs: Long = 0
    var gameSec: Double = 0.0
    val timeAtSpeedMs = LongArray(Stats.SPEED_COUNT)
    val uwActivations = LongArray(Ancient.entries.size)
    val uwDamage = DoubleArray(Ancient.entries.size)
    val mithrilSpentByUw = LongArray(Ancient.entries.size)
    var fastestTo100Ms: Long = 0
    var fastestTo100Game: Double = 0.0
    var fastestTo1000Ms: Long = 0
    var fastestTo1000Game: Double = 0.0
    var mostEmberOneRun: Double = 0.0
    var longestRunMs: Long = 0
    var mostKillsOneWave: Long = 0
    var highestDamageOneWave: Double = 0.0
    val highestWaveAtSpeed = IntArray(Stats.SPEED_COUNT)
    val emberSpent = DoubleArray(EmberSpend.entries.size)
    val emberSpentByUpgrade = DoubleArray(Upgrade.entries.size)
    var diamondsSpentRush: Long = 0
    var diamondsSpentSlots: Long = 0
    var mithrilSpentAncients: Long = 0
    var researchLevels: Long = 0
    var researchTimeMs: Long = 0
    var rushTimeSavedMs: Long = 0
    var autoQueued: Long = 0
    var masteryLevels: Long = 0
    val workshopLevelsBought = LongArray(WorkshopTab.entries.size)
    val stages = Array(Stats.STAGE_COUNT) { StageBucket() }
    /** Round-4 lifetime counters, saved under "r4". */
    val r4 = ExtraStats()
    val codex = Array(Stats.CODEX_SIZE) { CodexEntry() }
    val history = ArrayList<RunRecord>()
    val personalBests = ArrayList<PersonalBest>()
    val uwLevelHistory = ArrayList<UwLevelEvent>()
    var lastPlayed: String = ""
    var daysPlayed: Int = 0
    var streak: Int = 0
    var bestStreak: Int = 0
    // Store & Ancients
    var storePurchases: Long = 0
    var mithrilBought: Long = 0
    var diamondsBought: Long = 0
    var diamondsSpentPerks: Long = 0
    var enhancementLevelsBought: Long = 0
    var uwUnlocks: Long = 0
    var uwStatUpgrades: Long = 0
    var uwPlusBought: Long = 0
    var stageMithrilEarned: Long = 0
    var statsSince: String = ""
    /**
     * Wall-clock ms when this player first started the game (shown as "Start Date" on the Lifetime tab).
     * 0 = not stamped yet. Stamped once by [ensureGameStarted]; never overwritten afterwards.
     */
    var gameStartedAtMs: Long = 0L

    /** Stamps [gameStartedAtMs] only when it is unset (<= 0). Returns true if it stamped now. */
    fun ensureGameStarted(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (gameStartedAtMs > 0L) return false
        gameStartedAtMs = if (nowMs > 0L) nowMs else 1L
        return true
    }

    val healed get() = healRegen + healDrain + healParcels
    fun avgDps(): Double = if (gameSec <= 0) 0.0 else damageDealt / gameSec
    fun emberPerHour(): Double = if (activeRealMs <= 0) 0.0 else emberEarned / (activeRealMs / 3_600_000.0)
    fun critRate(): Double = if (shotsHit <= 0) 0.0 else (crits + superCrits).toDouble() / shotsHit
    fun hitRate(): Double = if (shotsAttempted <= 0) 0.0 else shotsHit.toDouble() / shotsAttempted
    fun healRatio(): Double = if (damageTaken <= 0) 0.0 else healed / damageTaken
    fun avgRunMs(): Double = if (runsPlayed <= 0) 0.0 else realMs.toDouble() / runsPlayed
    fun avgWave(): Double = if (runsPlayed <= 0) 0.0 else wavesCleared.toDouble() / runsPlayed
    fun runsPerDay(): Double = if (daysPlayed <= 0) runsPlayed.toDouble() else runsPlayed.toDouble() / daysPlayed
    fun mostUsedSpeed(): Int {
        var b = 0; var n = -1L
        for (i in timeAtSpeedMs.indices) if (timeAtSpeedMs[i] > n) { n = timeAtSpeedMs[i]; b = i }
        return b + 1
    }
    fun damagePerEmber(): Double {
        val spent = emberSpent[EmberSpend.WORKSHOP.ordinal]
        return if (spent <= 0) 0.0 else damageDealt / spent
    }
    fun damagePerActivation(u: Ancient): Double {
        val a = uwActivations[u.ordinal]
        return if (a <= 0) 0.0 else uwDamage[u.ordinal] / a
    }
    fun bestReturnUpgrade(): Pair<Upgrade, Double>? {
        var best: Upgrade? = null; var ratio = 0.0
        for ((u, k) in Stats.UPGRADE_DAMAGE) {
            val spent = emberSpentByUpgrade[u.ordinal]
            if (spent <= 0) continue
            val r = damageByKind[k.ordinal] / spent
            if (r > ratio) { ratio = r; best = u }
        }
        return best?.let { it to ratio }
    }

    fun markPlayed(today: String = Stats.today()) {
        if (statsSince.isEmpty()) statsSince = today
        if (today == lastPlayed) return
        if (lastPlayed.isNotEmpty() && Stats.daysBetween(lastPlayed, today) == 1) streak++ else streak = 1
        if (streak > bestStreak) bestStreak = streak
        lastPlayed = today
        daysPlayed++
    }

    fun recordUwLevel(uw: String, stat: Int, level: Int) {
        uwLevelHistory.add(UwLevelEvent(Stats.today(), uw, stat, level))
        while (uwLevelHistory.size > Stats.UW_HISTORY_CAP) uwLevelHistory.removeAt(0)
    }

    /** Deep copy (used for the onStop run snapshot). */
    fun copy(): LifetimeStats = fromJson(toJson())

    fun spendMithril(uw: Ancient, amount: Long) {
        if (amount <= 0) return
        mithrilSpentAncients += amount
        mithrilSpentByUw[uw.ordinal] += amount
    }

    fun spendEmber(kind: EmberSpend, amount: Double, upgrade: Upgrade? = null) {
        if (amount <= 0 || !amount.isFinite()) return
        emberSpent[kind.ordinal] += amount
        if (upgrade != null) emberSpentByUpgrade[upgrade.ordinal] += amount
    }

    fun record(run: RunStats, died: Boolean) {
        markPlayed()
        runsPlayed++
        if (died) deaths++ else quits++
        damageDealt = WaveRules.finiteSum(damageDealt, run.damageDealt); kills += run.kills
        emberEarned += run.emberEarned; diamondsEarned += run.diamondsEarned; mithrilEarned += run.mithrilEarned
        for (i in damageByKind.indices) damageByKind[i] = WaveRules.finiteSum(damageByKind[i], run.damageByKind[i])
        critDamage = WaveRules.finiteSum(critDamage, run.critDamage); superCritDamage = WaveRules.finiteSum(superCritDamage, run.superCritDamage)
        trueDamage = WaveRules.finiteSum(trueDamage, run.trueDamage); overkill = WaveRules.finiteSum(overkill, run.overkill)
        if (run.highestHit > highestHit) highestHit = run.highestHit
        crits += run.crits; superCrits += run.superCrits
        shotsFired += run.shotsFired; shotsAttempted += run.shotsAttempted; shotsHit += run.shotsHit
        armorShredded += run.armorShredded; burnTicks += run.burnTicks
        splashHits += run.splashHits; ricochetHops += run.ricochetHops
        if (run.dps.peak > peakDps) peakDps = run.dps.peak
        if (run.bestWaveDamage > highestDamageOneWave) highestDamageOneWave = run.bestWaveDamage
        if (run.bestWaveKills > mostKillsOneWave) mostKillsOneWave = run.bestWaveKills
        if (run.bestKillStreak > bestKillStreak) bestKillStreak = run.bestKillStreak
        for (i in killsByShape.indices) {
            killsByShape[i] += run.killsByShape[i]
            damageToPlayerByShape[i] = WaveRules.finiteSum(damageToPlayerByShape[i], run.damageToPlayerByShape[i])
        }
        bossesKilled += run.bossesKilled; childrenKilled += run.childrenKilled; elitesKilled += run.elitesKilled
        enemiesReached += run.enemiesReached; enemiesSlowed += run.enemiesSlowed; enemiesStunned += run.enemiesStunned; enemiesDegraded += run.enemiesDegraded
        if (run.closestApproach < closestApproach) closestApproach = run.closestApproach
        if (run.fastestBossSec < fastestBossSec) fastestBossSec = run.fastestBossSec
        damageTaken = WaveRules.finiteSum(damageTaken, run.damageTaken); damageBlocked = WaveRules.finiteSum(damageBlocked, run.damageBlocked)
        healRegen += run.healRegen; healDrain = WaveRules.finiteSum(healDrain, run.healDrain); healParcels += run.healParcels
        parcels += run.parcels; lastStandSaves += run.lastStandSaves; nearMisses += run.nearMisses
        if (run.lowestHealth < lowestHealth) lowestHealth = run.lowestHealth
        if (run.lowestHealthPct < lowestHealthPct) lowestHealthPct = run.lowestHealthPct
        wavesCleared += run.wavesCleared.toLong()
        riftLeaps += run.riftLeaps.toLong()
        wavesLeapt += run.wavesLeapt.toLong()
        if (run.largestLeap > largestLeap) largestLeap = run.largestLeap
        cashEarned += run.cashEarned; cashSpent += run.cashSpent; interestEarned += run.interestEarned
        freeUpgrades += run.freeUpgrades
        for (i in boughtByTab.indices) boughtByTab[i] += run.boughtByTab[i]
        realMs += run.realMs; activeRealMs += run.activeRealMs; pausedMs += run.pausedMs; gameSec += run.gameSec
        for (i in timeAtSpeedMs.indices) timeAtSpeedMs[i] += run.timeAtSpeedMs[i]
        for (u in Ancient.entries) {
            uwActivations[u.ordinal] += run.uwActivations[u.ordinal]
            uwDamage[u.ordinal] = WaveRules.finiteSum(uwDamage[u.ordinal], run.damageByKind[DamageKind.ofAncient(u).ordinal])
        }
        if (run.timeToWave100Ms > 0 && (fastestTo100Ms == 0L || run.timeToWave100Ms < fastestTo100Ms)) {
            fastestTo100Ms = run.timeToWave100Ms; fastestTo100Game = run.timeToWave100Game
        }
        if (run.timeToWave1000Ms > 0 && (fastestTo1000Ms == 0L || run.timeToWave1000Ms < fastestTo1000Ms)) {
            fastestTo1000Ms = run.timeToWave1000Ms; fastestTo1000Game = run.timeToWave1000Game
        }
        if (run.emberEarned > mostEmberOneRun) mostEmberOneRun = run.emberEarned
        if (run.realMs > longestRunMs) longestRunMs = run.realMs
        val sp = run.timeAtSpeedMs.withIndex().maxByOrNull { it.value }?.index ?: 0
        if (run.wavesCleared > highestWaveAtSpeed[sp]) highestWaveAtSpeed[sp] = run.wavesCleared
        val si = (run.stage - 1).coerceIn(0, stages.lastIndex)
        stages[si].runs++; stages[si].kills += run.kills
        stages[si].ember += run.emberEarned; stages[si].diamonds += run.diamondsEarned; stages[si].mithril += run.mithrilEarned
        if (run.wavesCleared > stages[si].bestWave) stages[si].bestWave = run.wavesCleared
        if (run.wavesCleared > 0) {
            val pb = PersonalBest(Stats.today(), run.stage, run.wavesCleared)
            val prev = personalBests.lastOrNull { it.stage == run.stage }
            if (prev == null || run.wavesCleared > prev.wave) {
                personalBests.add(pb)
                while (personalBests.size > Stats.PB_CAP) personalBests.removeAt(0)
            }
        }
        r4.addRun(run.r4)
        history.add(run.toRecord())
        while (history.size > Stats.HISTORY_CAP) history.removeAt(0)
    }

    fun noteCodexKill(shape: MobShape, wave: Int) {
        val e = codex.getOrNull(shape.ordinal) ?: return
        if (e.firstDate.isEmpty()) { e.firstDate = Stats.today(); e.firstWave = wave }
        e.killed++; if (wave > e.hardestWave) e.hardestWave = wave
    }
    fun noteCodexDamage(shape: MobShape, amount: Double) {
        val e = codex.getOrNull(shape.ordinal) ?: return
        e.damageToPlayer = WaveRules.finiteSum(e.damageToPlayer, amount)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        fun arrD(a: DoubleArray) = JSONArray().also { x -> a.forEach { x.put(finiteOr0(it)) } }
        fun arrL(a: LongArray) = JSONArray().also { x -> a.forEach { x.put(it) } }
        fun arrI(a: IntArray) = JSONArray().also { x -> a.forEach { x.put(it) } }
        pd("damageDealt", damageDealt); pd("kills", kills)
        pd("emberEarned", emberEarned); pd("diamondsEarned", diamondsEarned); pd("mithrilEarned", mithrilEarned)
        pd("damageByKind", arrD(damageByKind))
        pd("critDamage", critDamage); pd("superCritDamage", superCritDamage)
        pd("trueDamage", trueDamage); pd("overkill", overkill); pd("highestHit", highestHit)
        pd("crits", crits); pd("superCrits", superCrits)
        pd("shotsFired", shotsFired); pd("shotsAttempted", shotsAttempted); pd("shotsHit", shotsHit)
        pd("armorShredded", armorShredded); pd("burnTicks", burnTicks)
        pd("splashHits", splashHits); pd("ricochetHops", ricochetHops)
        pd("peakDps", peakDps); pd("bestWaveDamage", bestWaveDamage)
        pd("bestWaveKills", bestWaveKills); pd("bestKillStreak", bestKillStreak)
        pd("killsByShape", arrL(killsByShape)); pd("damageToPlayerByShape", arrD(damageToPlayerByShape))
        pd("bossesKilled", bossesKilled); pd("childrenKilled", childrenKilled); pd("elitesKilled", elitesKilled)
        pd("enemiesReached", enemiesReached); pd("enemiesSlowed", enemiesSlowed); pd("enemiesStunned", enemiesStunned); pd("enemiesDegraded", enemiesDegraded)
        if (closestApproach.isFinite()) pd("closestApproach", closestApproach.toDouble())
        if (fastestBossSec.isFinite()) pd("fastestBossSec", fastestBossSec)
        pd("damageTaken", damageTaken); pd("damageBlocked", damageBlocked)
        pd("healRegen", healRegen); pd("healDrain", healDrain); pd("healParcels", healParcels)
        pd("parcels", parcels); pd("lastStandSaves", lastStandSaves); pd("nearMisses", nearMisses)
        if (lowestHealth.isFinite()) pd("lowestHealth", lowestHealth)
        pd("lowestHealthPct", lowestHealthPct)
        pd("wavesCleared", wavesCleared)
        pd("riftLeaps", riftLeaps); pd("wavesLeapt", wavesLeapt); pd("largestLeap", largestLeap)
        pd("cashEarned", cashEarned); pd("cashSpent", cashSpent); pd("interestEarned", interestEarned)
        pd("freeUpgrades", freeUpgrades); pd("boughtByTab", arrL(boughtByTab))
        pd("runsPlayed", runsPlayed); pd("deaths", deaths); pd("quits", quits)
        pd("realMs", realMs); pd("activeRealMs", activeRealMs); pd("pausedMs", pausedMs); pd("gameSec", gameSec)
        pd("timeAtSpeedMs", arrL(timeAtSpeedMs)); pd("uwActivations", arrL(uwActivations)); pd("uwDamage", arrD(uwDamage))
        pd("mithrilSpentByUw", arrL(mithrilSpentByUw)); pd("mithrilSpentUltimates", mithrilSpentAncients)
        pd("fastestTo100Ms", fastestTo100Ms); pd("fastestTo100Game", fastestTo100Game)
        pd("fastestTo1000Ms", fastestTo1000Ms); pd("fastestTo1000Game", fastestTo1000Game)
        pd("mostEmberOneRun", mostEmberOneRun); pd("longestRunMs", longestRunMs)
        pd("mostKillsOneWave", mostKillsOneWave); pd("highestDamageOneWave", highestDamageOneWave)
        pd("highestWaveAtSpeed", arrI(highestWaveAtSpeed))
        pd("r4", r4.toJson()); pd("emberSpent", arrD(emberSpent)); pd("emberSpentByUpgrade", arrD(emberSpentByUpgrade))
        pd("diamondsSpentRush", diamondsSpentRush); pd("diamondsSpentSlots", diamondsSpentSlots)
        pd("researchLevels", researchLevels); pd("researchTimeMs", researchTimeMs)
        pd("rushTimeSavedMs", rushTimeSavedMs); pd("autoQueued", autoQueued); pd("masteryLevels", masteryLevels)
        pd("workshopLevelsBought", arrL(workshopLevelsBought))
        pd("stages", JSONArray().also { a -> stages.forEach { a.put(it.toJson()) } })
        pd("codex", JSONArray().also { a -> codex.forEach { a.put(it.toJson()) } })
        pd("history", JSONArray().also { a -> history.forEach { a.put(it.toJson()) } })
        pd("personalBests", JSONArray().also { a -> personalBests.forEach { a.put(it.toJson()) } })
        pd("uwLevelHistory", JSONArray().also { a -> uwLevelHistory.forEach { a.put(it.toJson()) } })
        pd("lastPlayed", lastPlayed); pd("daysPlayed", daysPlayed); pd("streak", streak); pd("bestStreak", bestStreak)
        pd("storePurchases", storePurchases); pd("mithrilBought", mithrilBought); pd("diamondsBought", diamondsBought); pd("diamondsSpentPerks", diamondsSpentPerks)
        pd("enhancementLevelsBought", enhancementLevelsBought); pd("uwUnlocks", uwUnlocks); pd("uwStatUpgrades", uwStatUpgrades)
        pd("uwPlusBought", uwPlusBought); pd("stageMithrilEarned", stageMithrilEarned); pd("statsSince", statsSince)
        pd("gameStartedAtMs", gameStartedAtMs)
    }

    companion object {
        fun fromJson(j: JSONObject?): LifetimeStats {
            val s = LifetimeStats()
            if (j == null) return s
            fun dArr(key: String, into: DoubleArray) {
                val a = j.optJSONArray(key) ?: return
                for (i in 0 until minOf(a.length(), into.size)) into[i] = a.optDouble(i, 0.0).let { v -> if (v.isNaN()) 0.0 else v }
            }
            fun lArr(key: String, into: LongArray) {
                val a = j.optJSONArray(key) ?: return
                for (i in 0 until minOf(a.length(), into.size)) into[i] = a.optLong(i)
            }
            fun iArr(key: String, into: IntArray) {
                val a = j.optJSONArray(key) ?: return
                for (i in 0 until minOf(a.length(), into.size)) into[i] = a.optInt(i)
            }
            s.damageDealt = j.optDouble("damageDealt", 0.0); s.kills = j.optLong("kills")
            s.emberEarned = j.optDouble("emberEarned", 0.0); s.diamondsEarned = SaveMigrations.legacyLong(j, "diamondsEarned", "gemsEarned"); s.mithrilEarned = j.optLong("mithrilEarned")
            dArr("damageByKind", s.damageByKind)
            s.critDamage = j.optDouble("critDamage", 0.0); s.superCritDamage = j.optDouble("superCritDamage", 0.0)
            s.trueDamage = j.optDouble("trueDamage", 0.0); s.overkill = j.optDouble("overkill", 0.0); s.highestHit = j.optDouble("highestHit", 0.0)
            s.crits = j.optLong("crits"); s.superCrits = j.optLong("superCrits")
            s.shotsFired = j.optLong("shotsFired"); s.shotsAttempted = j.optLong("shotsAttempted"); s.shotsHit = j.optLong("shotsHit")
            s.armorShredded = j.optDouble("armorShredded", 0.0); s.burnTicks = j.optLong("burnTicks")
            s.splashHits = j.optLong("splashHits"); s.ricochetHops = j.optLong("ricochetHops")
            s.peakDps = j.optDouble("peakDps", 0.0); s.bestWaveDamage = j.optDouble("bestWaveDamage", 0.0)
            s.bestWaveKills = j.optLong("bestWaveKills"); s.bestKillStreak = j.optLong("bestKillStreak")
            lArr("killsByShape", s.killsByShape); dArr("damageToPlayerByShape", s.damageToPlayerByShape)
            s.bossesKilled = j.optLong("bossesKilled"); s.childrenKilled = j.optLong("childrenKilled"); s.elitesKilled = j.optLong("elitesKilled")
            s.enemiesReached = j.optLong("enemiesReached"); s.enemiesSlowed = j.optLong("enemiesSlowed"); s.enemiesStunned = j.optLong("enemiesStunned"); s.enemiesDegraded = j.optLong("enemiesDegraded")
            if (j.has("closestApproach")) s.closestApproach = j.optDouble("closestApproach", 0.0).toFloat()
            if (j.has("fastestBossSec")) s.fastestBossSec = j.optDouble("fastestBossSec", 0.0)
            s.damageTaken = j.optDouble("damageTaken", 0.0); s.damageBlocked = j.optDouble("damageBlocked", 0.0)
            s.healRegen = j.optDouble("healRegen", 0.0); s.healDrain = j.optDouble("healDrain", 0.0); s.healParcels = j.optDouble("healParcels", 0.0)
            s.parcels = j.optLong("parcels"); s.lastStandSaves = j.optLong("lastStandSaves"); s.nearMisses = j.optLong("nearMisses")
            if (j.has("lowestHealth")) s.lowestHealth = j.optDouble("lowestHealth", 0.0)
            s.lowestHealthPct = j.optDouble("lowestHealthPct", 1.0)
            s.wavesCleared = j.optLong("wavesCleared")
            s.riftLeaps = j.optLong("riftLeaps")
            s.wavesLeapt = j.optLong("wavesLeapt")
            s.largestLeap = j.optInt("largestLeap")
            s.cashEarned = j.optDouble("cashEarned", 0.0); s.cashSpent = j.optDouble("cashSpent", 0.0); s.interestEarned = j.optDouble("interestEarned", 0.0)
            s.freeUpgrades = j.optLong("freeUpgrades"); lArr("boughtByTab", s.boughtByTab)
            s.runsPlayed = j.optLong("runsPlayed"); s.deaths = j.optLong("deaths"); s.quits = j.optLong("quits")
            s.realMs = j.optLong("realMs"); s.activeRealMs = j.optLong("activeRealMs"); s.pausedMs = j.optLong("pausedMs"); s.gameSec = j.optDouble("gameSec", 0.0)
            lArr("timeAtSpeedMs", s.timeAtSpeedMs); lArr("uwActivations", s.uwActivations); dArr("uwDamage", s.uwDamage)
            lArr("mithrilSpentByUw", s.mithrilSpentByUw); s.mithrilSpentAncients = j.optLong("mithrilSpentUltimates")
            s.fastestTo100Ms = j.optLong("fastestTo100Ms"); s.fastestTo100Game = j.optDouble("fastestTo100Game", 0.0)
            s.fastestTo1000Ms = j.optLong("fastestTo1000Ms"); s.fastestTo1000Game = j.optDouble("fastestTo1000Game", 0.0)
            s.mostEmberOneRun = j.optDouble("mostEmberOneRun", 0.0); s.longestRunMs = j.optLong("longestRunMs")
            s.mostKillsOneWave = j.optLong("mostKillsOneWave"); s.highestDamageOneWave = j.optDouble("highestDamageOneWave", 0.0)
            iArr("highestWaveAtSpeed", s.highestWaveAtSpeed)
            s.r4.read(j.optJSONObject("r4")); dArr("emberSpent", s.emberSpent); dArr("emberSpentByUpgrade", s.emberSpentByUpgrade)
            s.diamondsSpentRush = SaveMigrations.legacyLong(j, "diamondsSpentRush", "gemsSpentRush"); s.diamondsSpentSlots = SaveMigrations.legacyLong(j, "diamondsSpentSlots", "gemsSpentSlots")
            s.researchLevels = j.optLong("researchLevels"); s.researchTimeMs = j.optLong("researchTimeMs")
            s.rushTimeSavedMs = j.optLong("rushTimeSavedMs"); s.autoQueued = j.optLong("autoQueued"); s.masteryLevels = j.optLong("masteryLevels")
            lArr("workshopLevelsBought", s.workshopLevelsBought)
            j.optJSONArray("stages")?.let { a -> for (i in 0 until minOf(a.length(), s.stages.size)) s.stages[i] = StageBucket.fromJson(a.optJSONObject(i)) }
            j.optJSONArray("codex")?.let { a -> for (i in 0 until minOf(a.length(), s.codex.size)) s.codex[i] = CodexEntry.fromJson(a.optJSONObject(i)) }
            j.optJSONArray("history")?.let { a -> for (i in 0 until minOf(a.length(), Stats.HISTORY_CAP)) a.optJSONObject(i)?.let { s.history += RunRecord.fromJson(it) } }
            j.optJSONArray("personalBests")?.let { a -> for (i in 0 until minOf(a.length(), Stats.PB_CAP)) a.optJSONObject(i)?.let { s.personalBests += PersonalBest.fromJson(it) } }
            j.optJSONArray("uwLevelHistory")?.let { a -> for (i in 0 until minOf(a.length(), Stats.UW_HISTORY_CAP)) a.optJSONObject(i)?.let { s.uwLevelHistory += UwLevelEvent.fromJson(it) } }
            s.lastPlayed = j.optString("lastPlayed"); s.daysPlayed = j.optInt("daysPlayed"); s.streak = j.optInt("streak"); s.bestStreak = j.optInt("bestStreak")
            s.storePurchases = j.optLong("storePurchases"); s.mithrilBought = j.optLong("mithrilBought"); s.diamondsBought = SaveMigrations.legacyLong(j, "diamondsBought", "gemsBought"); s.diamondsSpentPerks = SaveMigrations.legacyLong(j, "diamondsSpentPerks", "gemsSpentPerks")
            s.enhancementLevelsBought = j.optLong("enhancementLevelsBought"); s.uwUnlocks = j.optLong("uwUnlocks"); s.uwStatUpgrades = j.optLong("uwStatUpgrades")
            s.uwPlusBought = j.optLong("uwPlusBought"); s.stageMithrilEarned = j.optLong("stageMithrilEarned"); s.statsSince = j.optString("statsSince")
            s.gameStartedAtMs = j.optLong("gameStartedAtMs", 0L).coerceAtLeast(0L)
            return s
        }
    }
}

/** Holds the in-progress run for the Stats panel (set by GameActivity). */
object StatsSession {
    @Volatile var current: RunStats? = null
    @Volatile var currentCash: Double = 0.0
    @Volatile var currentWave: Int = 1
}
