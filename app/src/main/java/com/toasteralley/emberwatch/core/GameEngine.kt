package com.toasteralley.emberwatch.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class Mob(
    val look: MobLook,
    val profile: MobProfile,
    val maxHp: Double,
    val damage: Double,
    var x: Float,
    var y: Float,
    val speed: Float,          // world units / s
    val radius: Float,
    val bounty: Double,
    val cash: Double,
    val isBoss: Boolean = false,
    val isChild: Boolean = false,
    /** Wave whose stats this mob uses (lower than the current wave when degraded). */
    val statWave: Int = 0,
    /** Wave this mob spawned on, for Momentum. 0 = unset (older in-memory states), treated as just spawned. */
    val spawnWave: Int = 0,
) {
    var hp = maxHp
    var shield = WaveRules.finite(maxHp * profile.shield)
    val maxShield = shield
    /** Spawn point: every mob travels the straight line from here to the tower. */
    var spawnX = x
    var spawnY = y
    var age = 0f
    var attackTimer = 0f
    var engaged = false        // reached the wall / standoff line
    var alive = true
    var hitFlash = 0f
    /** Slagmelt shred: extra damage taken, e.g. 0.3 = +30%. */
    var rend = 0.0
    var orbCooldown = 0f
    /** Burn leftover seconds and DPS (portion of tower damage); no visual effect. */
    var burnLeft = 0f
    var burnDps = 0.0
    var reachedCounted = false
    /** Seconds of boss contact left until the next Counterfire tick (Dec 18 spec: one tick every 2.0 s). */
    var counterfireTimer = 0f
    /** True while this boss is in contact and its Counterfire tick clock is running. */
    var counterfireContact = false
    var slowedCounted = false
    /** Hollow Eye: charge progress toward its next beam, 0..1 (the slit opens with it). */
    var eyeCharge = 0f
    /** Hollow Eye: seconds the fired beam stays visible. */
    var eyeBeam = 0f
    var bounceMark = 0             // Ricochet chain stamp (see bounce)
    var chainMark = 0              // Firechain chain stamp (see chainLightning)
    /** Set on bosses: per-boss stats for this run. */
    var bossRec: BossRecord? = null
    /** Split children inherit the parent's spawn wave so Momentum carries over; 0 = use [spawnWave]. */
    var inheritedSpawnWave = 0
    /** Spawn wave used for Momentum: the inherited one for split children, otherwise [spawnWave]. */
    val momentumSpawnWave: Int get() = if (inheritedSpawnWave > 0) inheritedSpawnWave else spawnWave
    /** Sniper: laser charge progress toward its next shot, 0..1. */
    var sniperCharge = 0f
    /** Sniper: seconds the fired laser shot stays visible. */
    var sniperBeam = 0f
    /** Detonator: true once its close-range burst has gone off (a burst happens at most once). */
    var detonated = false
    /** The locked roster mob this is, or null for the Hollow Eye or a retired shape. */
    val roster: RosterMob? get() = if (isBoss) RosterMob.BOSS else RosterMob.of(look.shape)
}

class Shot(var x: Float, var y: Float, var target: Mob?, val damage: Double, val crit: Int, val kind: DamageKind = DamageKind.TOWER) {
    var vx = 0f; var vy = -1f; var alive = true
}

class EnemyShot(var x: Float, var y: Float, val vx: Float, val vy: Float, val damage: Double, val piercing: Boolean, val source: Mob?) {
    var alive = true
}

class Mine(val x: Float, val y: Float) { var alive = true }

/** Ancient objects (rendered as simple primitives). */
class DeathWave(var r: Float, var stored: Double) { var alive = true; val hit = HashSet<Mob>() }
class Missile(var x: Float, var y: Float, var target: Mob?, val damage: Double) { var vx = 0f; var vy = -1f; var alive = true }
class UwMine(val x: Float, val y: Float, var charges: Int) { var alive = true }

/** Hive drone: stationary while Hive is active; shoots conversion bolts at random non-boss mobs. */
class HiveDrone(val x: Float, val y: Float) {
    var shotTimer = 0f
    /** Visual phase offset so the drones pulse out of sync. */
    var phase = 0f
}
/** Hive conversion bolt flying from a drone to [target]; converts it on arrival. */
class HiveBolt(var x: Float, var y: Float, val target: Mob) { var alive = true }
/** A mob converted by Hive: hunts the nearest enemy mob and damages it on contact. */
class HiveAlly(
    val look: MobLook,
    var x: Float, var y: Float,
    val radius: Float,
    val speed: Float,
    val damage: Double,
    var hitsLeft: Int,
) {
    var alive = true
    var hitCooldown = 0f
    var target: Mob? = null
}

enum class FxKind { BEAM, NOVA, CHAIN, FIRECHAIN, POP, BOSS_WARN, SHOCK, FREE, LAST_STAND, GOLDEN, SIPHON, CONVERT, WAVE_FREE }
class Fx(val kind: FxKind, val x: Float, val y: Float, val x2: Float, val y2: Float, val maxLife: Float, val color: Int = 0, val label: String = "") {
    var life = maxLife
}

/** Where damage came from: only TOWER hits bounce; TOWER/BOUNCE hits apply Slagmelt, steal life and knock back. */
enum class HitSource { TOWER, BOUNCE, OTHER }

/** Result of trying to buy an in-run (cash) workshop level. */
enum class BuyResult { BOUGHT, FREE, NO_CASH, MAXED, LOCKED }

/**
 * Pure-Kotlin simulation (no Android). World units: playfield width = 1,
 * height = [worldH] (set from the view's aspect ratio). Fixed 1/60 s steps;
 * speed-ups run more steps per frame, never a bigger dt.
 *
 * [save] is read-only here: permanent workshop levels, perks and research come
 * from it; in-run (cash) workshop levels live in [runLevels] and reset each run.
 */
class GameEngine(
    val save: SaveData,
    /** Ancients (Mithril): unlocked set, stat values and Plus abilities. */
    val ancients: AncientLoadout = AncientLoadout.from(save),
    /** Packs x research x enhancement x stage x Ember Siphon (Ember Gain is applied separately). */
    var emberMultiplier: Double = 1.0,
    val stage: Int = 1,
    /** Enhancement (The Forge) level. No longer decides the normal-mob pool: that is gated by wave (see EnemyPool). */
    var enhancementLevel: Int = save.enhancement,
    startWave: Int = 1,
    seed: Long = System.nanoTime(),
    var godMode: Boolean = false,
    val bypassGates: Boolean = false,
) {
    companion object {
        const val STEP = 1f / 60f
        /** Lean v1.0 launch: base Ember drops never multiply by less than x1. */
        const val BASE_EMBER_MULTIPLIER_FLOOR = 1.0
        const val MAX_SHOTS_PER_STEP = 4
        /** Above this many shots/s the tower fires in batches: no projectile objects, damage is resolved per tick. */
        const val BATCH_FIRE_RATE = 60.0
        /** Batched bursts larger than this use the expected crit multiplier instead of per-shot rolls. */
        const val EXACT_BATCH_ROLLS = 4096L
        /**
         * Health starts at 12 (was 100), so all enemy damage is scaled by 0.12 to keep the early
         * game identical. Counterfire reflects in pre-scale units and Drain heals in post-scale units, so
         * both keep their old balance relative to enemy HP and tower HP. (Counterfire no longer uses the raw hit;
         * see [Counterfire].)
         */
        const val ENEMY_DAMAGE_SCALE = 0.12
        val SPEEDS = GameSpeeds.SPEEDS
        /** Ceiling so a 0.1 s hitch at 15x (90 steps) still catches up. Fixed dt stays 1/60 s. */
        const val MAX_STEPS_PER_FRAME = 120
        /** Largest real frame time accepted, against a stalled or jumping clock. */
        const val MAX_FRAME_DT = 1f
        /** Most combat time kept owed before the excess goes to the wave schedule only. */
        const val MAX_COMBAT_BACKLOG_SECONDS = 1f
        /**
         * Safe ceiling on live mobs on screen. The live limit in a run follows the wave length
         * (see [WaveTempo.liveMobCapacity] and [liveMobCap]); this is the most it can ever be.
         */
        const val MAX_MOBS = WaveTempo.LIVE_MOB_CEILING
        /** Flight time of the round Instant Ember orb. */
        const val BEAM_SECONDS = 0.24f
        const val MAX_FX = 1024
        /** Batched mode: most distinct stream targets recorded per volley (primary + every Chain Barrage extra). */
        const val MAX_STREAM_TARGETS = 64
        const val MAX_MINES = 6
        const val TOWER_RADIUS = 0.07f
        /** World units from the bottom of the field (the upgrade bar) to the tower centre: the ring's outer edge
         *  (TOWER_RADIUS) plus a 0.002 hairline margin, so the tower sits flush at the bottom of the playfield. */
        const val TOWER_Y_OFFSET = 0.072f
        const val WAVE_SPAWN_SECONDS = WaveTempo.BASE_WAVE_SECONDS
        const val WAVE_OVERTIME = WaveTempo.BASE_OVERTIME
        const val SPAWN_PAUSE_INTERVAL = WaveTempo.SPAWN_PAUSE_INTERVAL_SECONDS
        const val SPAWN_PAUSE_DURATION = WaveTempo.SPAWN_PAUSE_DURATION_SECONDS
        const val ORBIT_RADIUS = 0.17f
        const val ORB_RADIUS = 0.022f
        const val SHOCK_RADIUS = 0.5f
        const val MINE_RADIUS = 0.03f
        const val MINE_SPLASH = 0.12f
        const val BOUNCE_RANGE = 0.35f
        const val WALL_OFFSET = 0.14f
        /** Default field height (width = 1). Range and menus use this until the view sets the aspect. */
        const val DEFAULT_WORLD_H = 2.1f
        /** L0 attack range is this fraction of the tower-to-top-edge distance (towerY = worldH - TOWER_Y_OFFSET). */
        const val RANGE_BASE_FRAC = 0.25
        /** Workshop Strike Distance cap level. */
        const val RANGE_WORKSHOP_CAP = 200
        /** Workshop Strike Distance L200 reaches 85% of the way from the tower to the top edge (0.85 x towerY). */
        const val RANGE_MAX_FRAC = 0.85
        /** Mobs spawn this far above the top edge of the field and charge straight at the tower. */
        const val SPAWN_MARGIN = 0.06f
        /** Side inset for top-edge spawns: wider than the boss radius (0.046 since 1.3.44, was 0.11) so even the boss is not clipped at the sides. */
        const val SPAWN_X_MARGIN = 0.12f
        /** Every top-edge spawn point is at least this far from the tower (nothing appears on top of it). */
        const val MIN_SPAWN_DIST = 0.45f
        /** Highest purchasable Strike Distance level: Workshop L200 + Strike Distance Research (40 Research Bay levels x 2 = 80 extra). */
        const val RANGE_RESEARCH_MAX_LEVEL = 280
        /** Hard ceiling for the total effective Strike Distance, including Strike Distance Research and Strike Distance Overdrive: 95% of towerY. */
        const val RANGE_HARD_CAP_FRAC = 0.95
        /**
         * Strike Distance as a fraction of towerY (tower centre = 0%, top edge = 100%): 25% at L0, 85% at Workshop L200
         * (+0.30% of towerY per level). Strike Distance Research levels L201..L280 carry it on to 95% at L280
         * (+0.125% of towerY per level), and it never goes past 95%, so the top 5% stays clear for spotting incoming enemies.
         */
        fun rangeFrac(l: Int): Double {
            val level = l.coerceAtLeast(0)
            if (level <= RANGE_WORKSHOP_CAP) {
                return RANGE_BASE_FRAC + (RANGE_MAX_FRAC - RANGE_BASE_FRAC) * (level / RANGE_WORKSHOP_CAP.toDouble())
            }
            val t = ((level - RANGE_WORKSHOP_CAP) / (RANGE_RESEARCH_MAX_LEVEL - RANGE_WORKSHOP_CAP).toDouble()).coerceAtMost(1.0)
            return RANGE_MAX_FRAC + (RANGE_HARD_CAP_FRAC - RANGE_MAX_FRAC) * t
        }
        fun rangeRadius(l: Int, worldH: Float): Double = rangeFrac(l) * (worldH - TOWER_Y_OFFSET)
        /** Hard ceiling on the total effective Strike Distance for this field: 95% of towerY. */
        fun strikeDistanceCap(worldH: Float): Double = RANGE_HARD_CAP_FRAC * (worldH - TOWER_Y_OFFSET)
        /** Farthest reach needed to cover the top spawn edge and upper side corners. */
        fun fieldCoverRange(worldH: Float): Double {
            val towerY = worldH - TOWER_Y_OFFSET
            return sqrt((0.5 + SPAWN_MARGIN) * (0.5 + SPAWN_MARGIN) + (towerY + SPAWN_MARGIN).toDouble() * (towerY + SPAWN_MARGIN).toDouble())
                .coerceAtLeast((worldH - TOWER_Y_OFFSET).toDouble())
        }
        /**
         * Ranged mobs stop and shoot with their front edge at this fraction of the distance from the tower centre
         * to the top edge ([towerY]): 26% on the scale where 0% is the tower centre and 100% is the top edge.
         * That is just outside the Distance L0 ring (25% of towerY), so the tower cannot hit them at L0 and
         * Distance L4 (26.2% of towerY) reaches them. Their centre stops at 0.26 x towerY + mobRadius.
         */
        const val RANGED_STANDOFF_TOWER_Y_FRAC = 0.26f
        /** Smallest gap kept between a ranged mob's edge and the tower circle. */
        const val RANGED_STANDOFF_MARGIN = 0.01f
        /** Seconds between contact hits while a melee mob touches the tower (bosses: [BOSS_CONTACT_COOLDOWN]). */
        const val CONTACT_COOLDOWN = 1f
        const val BOSS_CONTACT_COOLDOWN = 1.5f
        // Ancients
        const val CHRONO_RADIUS = 0.6f
        const val SWAMP_RADIUS = 0.18f
        /** How long a wave-end "FREE +1 <upgrade>" notice stays on screen. */
        const val WAVE_FREE_NOTICE_SECONDS = 2.5f
        const val CHAIN_RANGE = 0.4f
        const val EMBER_VORTEX_PULL = 0.35f       // world units/s
        const val EMBER_VORTEX_DPS = 5.0          // x tower damage per second
        const val INFERNO_RING_SPEED = 0.6f       // x worldH per second
        const val INFERNO_RING_SPACING = 0.5f
        const val INFERNO_RING_STORE = 0.25       // fraction of a victim's max HP stored per kill
        const val MISSILE_SPEED = 0.9f
        const val MISSILE_SPLASH = 0.1f
        const val UW_MINE_RING = 0.25f
        const val UW_MINE_RADIUS = 0.03f
        const val UW_MINE_SPLASH = 0.12f
        // Requisition / Hive
        /** Seconds between conversion shots of each Hive drone. */
        const val HIVE_SHOT_INTERVAL = 1.5f
        const val HIVE_BOLT_SPEED = 1.1f
        /** Friendly-unit contact damage, x tower damage. */
        const val HIVE_ALLY_DAMAGE = 3.0
        const val HIVE_ALLY_HIT_COOLDOWN = 0.5f
        /** World-unit tolerance for friendly-unit contact with its target. */
        const val HIVE_ALLY_CONTACT_EPS = 0.002f
        /** Contact hits a friendly unit lands before it burns out. */
        const val HIVE_ALLY_HITS = 4
        /** Hive+: splash radius of a friendly unit's final-hit explosion (world units). */
        const val HIVE_PLUS_SPLASH = 0.14f
        /** Hive+: final-hit explosion damage, x the friendly unit's contact damage. */
        const val HIVE_PLUS_SPLASH_MULT = 2.0
    }

    /** Drone positions for [n] Hive drones, spread on a honeycomb lattice over the upper-middle field. */
    fun hiveDroneLayout(n: Int, worldH: Float): List<Pair<Float, Float>> {
        val count = n.coerceIn(1, Ancients.HIVE_MAX_DRONES)
        val out = ArrayList<Pair<Float, Float>>(count)
        // Candidate lattice: rows top -> bottom, columns staggered; pick evenly spread candidates.
        val cand = ArrayList<Pair<Float, Float>>()
        val rows = 5
        val top = worldH * 0.10f
        val bottom = worldH * 0.62f
        for (r in 0 until rows) {
            val y = top + (bottom - top) * r / (rows - 1)
            val cols = if (r % 2 == 0) 4 else 5
            for (c in 0 until cols) {
                val x = if (cols == 4) 0.14f + 0.72f * c / 3 else 0.08f + 0.84f * c / 4
                cand += x to y
            }
        }
        if (count >= cand.size) return cand
        // Evenly spaced picks along a serpentine ordering keep 2..20 drones spread across the field.
        val order = cand.sortedWith(compareBy({ Math.round(it.second * 1000f) }, { if (Math.round(it.second * 1000f) % 2 == 0) it.first else -it.first }))
        for (i in 0 until count) {
            val idx = if (count == 1) order.size / 2 else Math.round(i * (order.size - 1).toFloat() / (count - 1))
            out += order[idx]
        }
        return out
    }

    private val rng = Random(seed)
    val stageDef = StageDefinitions.get(stage)
    var worldH = DEFAULT_WORLD_H
        set(v) {
            // 1.3.55: the half-height in-run panel leaves a field shorter than 1.2 world units on a 360x800 dp phone
            // (about 0.93), so the floor is 0.8; otherwise the tower (worldH - 0.125) and its boss bar fall under the panel.
            val n = v.coerceIn(0.8f, 3f)
            if (n == field) return
            field = n
            refreshStats()
        }
    val towerX = 0.5f
    val towerY get() = worldH - TOWER_Y_OFFSET
    /** Combat range in this field's world units (L0 = a quarter of the tower-to-top-edge distance). */
    val attackRange get() = stats.range
    /**
     * Distance from the tower centre at which a ranged mob with [mobRadius] stops and shoots: its front edge sits at
     * [RANGED_STANDOFF_TOWER_Y_FRAC] x [towerY] (26%), just outside the Distance L0 ring (25% of towerY). Targeting
     * counts a mob in range when its centre is within attackRange + mobRadius, i.e. when its front edge is within
     * attackRange, so the front-edge placement keeps it out of reach at L0 on every field size. Kept outside melee
     * tower contact (TOWER_RADIUS + mobRadius + [RANGED_STANDOFF_MARGIN]).
     */
    fun rangedStopDistance(mobRadius: Float): Float {
        val clearOfTower = TOWER_RADIUS + mobRadius + RANGED_STANDOFF_MARGIN
        return maxOf(RANGED_STANDOFF_TOWER_Y_FRAC * blessingEffects.rangedDistanceMult.toFloat() * towerY + mobRadius, clearOfTower)
    }

    /** Radius of the Wall (Shield tab): a ring around the tower; mobs press on it while it stands. */
    val wallRadius get() = TOWER_RADIUS + 0.02f + WALL_OFFSET
    /** True while [m] is inside the visible field (off-field spawns cannot be targeted or hit by Ancients). */
    fun onField(m: Mob) = m.x > -m.radius && m.x < 1f + m.radius && m.y > -m.radius && m.y < worldH + m.radius

    val mobs = ArrayList<Mob>()
    val shots = ArrayList<Shot>()
    val enemyShots = ArrayList<EnemyShot>()
    val mines = ArrayList<Mine>()
    val fx = ArrayList<Fx>()

    // tower state
    val runLevels = IntArray(Upgrade.entries.size)
    /** Blessings picked this run (per-run; a new engine is a new run). */
    val blessings = BlessingRun(save, startWave.coerceAtLeast(1))
    private val blessingRng = Random(seed xor 0x0C0B_0051L)
    /** Resolved enemy-side and ancient blessing effects for this run. */
    var blessingEffects: BlessingEffects = Blessings.effects(blessings, save); private set
    /** Blessings Auto-Pick chose since the UI last collected them (toast text source). */
    private val blessingAutoPicked = ArrayList<Blessing>()

    var stats: TowerStats = TowerStats.resolve(save, runLevels, worldH); private set
    /** Runes: bonuses of the equipped runes (identity when none are equipped). */
    var runeBonuses: RuneBonuses = Runes.bonuses(save); private set
    /** Rune of the Ward: energy shield charges left this run; each absorbs one damaging hit. */
    var wardCharges = runeBonuses.wardCharges; private set
    /** Rune of the Phoenix: revive once per run still available. */
    var phoenixReady = runeBonuses.phoenixHealth > 0.0; private set
    /** Rune of Hellfire: hits landed on bosses this run (every 5th sets off a Hellfire burst). */
    private var hellfireHits = 0
    /**
     * Emberplate (1.3.64): shared block pool. Emberplate blocks TOTAL incoming damage across all enemies,
     * not a flat amount from every hit. Starts full, is spent by hits, and refills continuously at
     * [TowerStats.defenseAbs] per second, never above defenseAbs.
     */
    internal var platingBudget: Double = stats.defenseAbs
        private set
    val maxHealth get() = stats.maxHealth
    var health = stats.maxHealth; private set
    var cash = stats.startingCash; private set
    private var fireCooldown = 0f
    /** Fractional shots carried between ticks in batched (minigun) mode. */
    private var fireAccum = 0.0
    /** True for ~0.1 s after a batched volley; the view draws a continuous tracer + muzzle flash to ([streamX], [streamY]). */
    var streamTimer = 0f; private set
    var streamX = 0f; private set
    var streamY = 0f; private set
    /**
     * Batched mode: every distinct target hit by the latest volley (primary + every Chain Barrage extra), in hit order.
     * Preallocated; [streamTargetCount] entries are valid. The view draws one Instant Ember shot per entry.
     */
    val streamTargetX = FloatArray(MAX_STREAM_TARGETS)
    val streamTargetY = FloatArray(MAX_STREAM_TARGETS)
    var streamTargetCount = 0; private set
    private val streamTargetMobs = arrayOfNulls<Mob>(MAX_STREAM_TARGETS)
    // Batched-fire scratch state (reused every tick: no per-shot allocation).
    private val batchExclude = ArrayList<Mob>(8)
    private var rollCrit = 0
    private var rapidTimer = 0f
    var wallHp = stats.wallMaxHp; private set
    private var wallDownTimer = 0f
    val wallUp get() = stats.wallMaxHp > 0 && wallHp > 0
    private var shockTimer = 0f
    private var mineTimer = 0f
    var deathDefies = 0; private set
    var freePurchases = 0; private set
    /** Free levels granted by the wave-end Free Assault / Free Shield / Free Vault rolls this run (not counted in [freePurchases]). */
    var waveEndFreeUpgrades = 0; private set
    /** The upgrades granted by the most recent wave-end free upgrade rolls (for tests / the view). */
    var lastWaveEndFreeUpgrades: List<Upgrade> = emptyList(); private set
    /**
     * Test hook: when non-null, every wave-end free upgrade roll uses this result instead of [rng] (sticky).
     * A roll still needs the tab's chance to be above 0.
     */
    internal var testForceWaveFree: Boolean? = null
    /** Tower shots fired this run (for tests / stats). */
    var shotsFired = 0L; private set

    // wave state
    var wave = startWave.coerceAtLeast(1); private set
    private var toSpawn = 0
    private var spawnTimer = 0f
    private var spawnInterval = 1f
    private var waveElapsed = 0f
    /** Unused since the 26 s + 7 s wave timing replaced continuous waves (kept for source compatibility). */
    private var spawnPauseRemaining = 0f
    /** Unused since the 26 s + 7 s wave timing replaced continuous waves (kept for source compatibility). */
    private var spawnPauseClock = 0f
    /** Always false now: the periodic 0.5 s top-edge spawn pause of continuous-wave mode is off. */
    val isSpawnPaused: Boolean get() = spawnPauseRemaining > 1e-4f
    /** Silent breather (wave cooldown) after the spawn window before the next wave starts: 7.00 s. Never shown in the UI. */
    private var waveOvertimeSeconds = WAVE_OVERTIME
    /** True once this wave's spawn window has ended and the silent breather is running. */
    private var inBreather = false
    /** Wave Tempo research level in effect. */
    val tempoLevel: Int get() = WaveTempo.level(save)
    /** Live-mob limit for the current wave length (at least 100, at most [MAX_MOBS]). */
    val liveMobCap: Int get() = WaveTempo.liveMobCapacity(waveSpawnSeconds)
    /** Walking-speed multiplier for the current wave length (see [WaveTempo.walkSpeedMultiplier]). */
    val walkSpeedMultiplier: Float get() = WaveTempo.walkSpeedMultiplier(waveSpawnSeconds)
    var waveSpawnSeconds = WAVE_SPAWN_SECONDS; private set
    /** Full wave cycle at 1x: the spawn window plus the silent 7.00 s breather. */
    val waveDurationSeconds: Float get() = waveSpawnSeconds + waveOvertimeSeconds
    /** True during the silent 7.00 s breather after this wave's spawn window (internal only, never drawn). */
    val inWaveCooldown: Boolean get() = waveElapsed + 1e-4f >= waveSpawnSeconds
    val waveOvertime: Float get() = waveOvertimeSeconds
    private var bossPending = false
    /** True when the current wave is a boss wave that has not yet spawned. */
    val bossIncoming: Boolean get() = bossPending
    /**
     * Test hook: when non-null, a rift roll uses this instead of [rng] (sticky).
     * A leap still requires both research lines to be at least rank 1.
     */
    internal var testForceLeap: Boolean? = null
    /** Test hook: when non-null, the rolled leap size is this, clamped to 1..max (sticky). */
    internal var testForceLeapSize: Int? = null
    private var pendingRiftLeap = 0
    private val pendingRiftLeapToasts = ArrayList<String>()
    fun takeRiftLeap(): Int { val n = pendingRiftLeap; pendingRiftLeap = 0; pendingRiftLeapToasts.clear(); return n }
    /** Toast texts ("RIFT LEAP +N", "RARE RIFT LEAP +N", "LUCKY RIFT LEAP +N") for leaps not yet shown, oldest first. */
    fun takeRiftLeapToasts(): List<String> { pendingRiftLeap = 0; val t = pendingRiftLeapToasts.toList(); pendingRiftLeapToasts.clear(); return t }
    var bossAlive = false; private set

    // ancients
    val uwCooldown = HashMap<Ancient, Float>()
    var goldenTimer = 0f; private set
    var blackHoleTimer = 0f; private set
    var blackHoleX = 0.5f; private set
    var blackHoleY = 0.5f; private set
    var chronoTimer = 0f; private set
    var swampTimer = 0f; private set
    var swampX = 0.5f; private set
    var swampY = 0.5f; private set
    private var swampTick = 0f
    private var pendingDeathWaves = 0
    private var deathWaveDelay = 0f
    val deathWaves = ArrayList<DeathWave>()
    val missiles = ArrayList<Missile>()
    val uwMines = ArrayList<UwMine>()
    var requisitionTimer = 0f; private set
    /** Mob deaths while Requisition is active (Requisition+ burst counter). */
    var requisitionDeaths = 0; private set
    /** Cash paid out by Requisition this run (siphon bonus + Plus bursts), for tests / stats. */
    var requisitionCash = 0.0; private set
    var hiveTimer = 0f; private set
    val hiveDrones = ArrayList<HiveDrone>()
    val hiveBolts = ArrayList<HiveBolt>()
    val hiveAllies = ArrayList<HiveAlly>()
    /** Mobs converted by Hive this run. */
    var hiveConversions = 0; private set
    /** Mithril events raised during the run (wave-clear awards); the host drains and applies them. */
    val stoneEvents = ArrayList<GameEvent>()
    var bossKills = 0; private set

    // results
    var runEmber = 0.0; private set

    var runDiamonds = 0L; private set
    var kills = 0; private set
    val runStats = RunStats()
    var gameOver = false; private set
    var paused = false
    var speedIndex = GameSpeeds.clampIndex(save, save.speedIndex)
    var time = 0f; private set
    private var accumulator = 0f

    val speed get() = SPEEDS[GameSpeeds.clampIndex(save, speedIndex)]

    /** Cycle the speed button through researched speeds only (1x plus unlocks), wrapping to 1x. */
    fun cycleSpeed() {
        speedIndex = GameSpeeds.cycleIndex(save, speedIndex)
        save.speedIndex = speedIndex
    }
    val rapidActive get() = rapidTimer > 0f

    init {
        runStats.startMs = System.currentTimeMillis()
        runStats.stage = stage
        runStats.startWave = startWave.coerceAtLeast(1)
        runStats.lowestHealth = health
        runStats.lowestHealthPct = 1.0
        save.speedIndex = speedIndex
        for (uw in ancients.unlocked) cooldownOf(uw)?.let { uwCooldown[uw] = it * 0.5f }
        shockTimer = stats.shockPeriod.toFloat()
        mineTimer = stats.mineInterval.toFloat()
        startWave(wave, resetCadence = true)
        refreshBlessingOffer()
        if (blessings.picked.isNotEmpty()) refreshStats()
    }

    // ------------------------------------------------------------------ Blessings
    /** Ancients owned for Ancient Blessings (debug force-unlocks count once the engine is fully built). */
    private fun ownsAncient(u: Ancient) = ancients.has(u) || debugUnlockedSafe(u)
    private fun debugUnlockedSafe(u: Ancient): Boolean {
        @Suppress("SENSELESS_COMPARISON")
        return debugUnlocked != null && u in debugUnlocked
    }

    private fun refreshBlessingOffer() {
        // Lean v1.0 launch: Blessings are locked out, so no offers and no Auto-Pick while locked.
        if (!LaunchConfig.blessingsAvailable(bypassGates)) return
        blessingAutoPicked += blessings.refreshOffer(::ownsAncient, blessingRng)
    }

    /** Notes the current wave for the blessing cadence and refreshes the waiting offer. */
    private fun noteBlessingWave() {
        blessings.noteWave(wave)
        refreshBlessingOffer()
    }

    /** True while a Blessing choice is waiting for the player. */
    val blessingChoiceReady: Boolean get() {
        // Lean v1.0 launch: Blessings are locked out, so no in-run Blessing selection prompt appears.
        if (!LaunchConfig.blessingsAvailable(bypassGates)) return false
        refreshBlessingOffer(); return blessings.ready
    }

    /** The blessings offered for the waiting choice (empty when none waits). */
    fun blessingOffer(): List<Blessing> {
        if (!LaunchConfig.blessingsAvailable(bypassGates)) return emptyList()
        refreshBlessingOffer(); return blessings.offer
    }

    /** Picks [b] from the waiting Blessing choice. */
    fun chooseBlessing(b: Blessing): Boolean {
        refreshBlessingOffer()
        if (!blessings.choose(b, ::ownsAncient)) return false
        blessings.noteWave(wave)
        blessingEffects = Blessings.effects(blessings, save)
        refreshStats()
        refreshBlessingOffer()
        if (blessings.picked.isNotEmpty()) blessingEffects = Blessings.effects(blessings, save)
        return true
    }

    fun takeAutoPickedBlessings(): List<Blessing> { refreshBlessingOffer(); val t = blessingAutoPicked.toList(); blessingAutoPicked.clear(); return t }

    /** Snapshot / restore of this run's blessing state. */
    fun encodeBlessings(): String = blessings.encode()
    fun restoreBlessings(encoded: String) {
        blessings.restore(encoded)
        blessings.noteWave(wave)
        refreshBlessingOffer()
        blessingEffects = Blessings.effects(blessings, save)
        refreshStats()
    }

    // ------------------------------------------------------------------ stepping
    /**
     * Advances the fixed-step simulation by [frameDt] x speed. The real frame time is used as measured (capped only
     * at [MAX_FRAME_DT] against a stalled clock), so no owed game time is lost to a slow frame.
     *
     * Combat runs in fixed 1/60 s steps while the wall-clock [budgetNanos] and [MAX_STEPS_PER_FRAME] allow. Time the
     * combat steps could not run stays owed in [accumulator] and is carried to the next frames (bounded by
     * [MAX_COMBAT_BACKLOG_SECONDS]). Once that bound is passed, or once at least one whole wave of combat is owed, the
     * excess goes to the wave schedule only ([advanceWaveSchedule]): waves, wave rewards and spawns keep the pace of
     * the selected speed even when a full field makes combat too slow to keep up. Combat itself then runs behind,
     * but no wave and no wave reward is dropped.
     */
    fun advance(frameDt: Float, budgetNanos: Long = Long.MAX_VALUE) {
        if (paused || gameOver) { accumulator = 0f; return }
        val dt = if (frameDt.isFinite()) frameDt.coerceIn(0f, MAX_FRAME_DT) else 0f
        if (Stats.enabled) {
            val ms = (dt * 1000).toLong()
            runStats.activeRealMs += ms
            val si = GameSpeeds.statsBucket(speed)
            runStats.timeAtSpeedMs[si] += ms
        }
        accumulator += dt * speed
        var n = 0
        val t0 = if (budgetNanos == Long.MAX_VALUE) 0L else System.nanoTime()
        while (accumulator >= STEP && n < MAX_STEPS_PER_FRAME && !gameOver) {
            step(); accumulator -= STEP; n++
            if (budgetNanos != Long.MAX_VALUE && System.nanoTime() - t0 >= budgetNanos) break
        }
        if (gameOver) { accumulator = 0f; return }
        // Wave schedule catch-up for combat time that cannot be run: keep at most [waveLimit] owed for combat and
        // hand the rest to the wave schedule, in whole steps.
        val waveLimit = minOf(MAX_COMBAT_BACKLOG_SECONDS, waveSpawnSeconds)
        if (accumulator > waveLimit) {
            val owed = kotlin.math.floor((accumulator - waveLimit) / STEP) * STEP
            if (owed >= STEP) {
                accumulator -= owed
                advanceWaveSchedule(owed)
            }
        }
    }

    /**
     * Advances only the wave schedule (wave timer, wave-end rewards, free upgrades, Rift Leap, spawns) by [seconds]
     * of game time, in 1/60 s slices like normal steps. Used for game time that combat could not simulate in time.
     */
    private fun advanceWaveSchedule(seconds: Float) {
        var left = seconds
        while (left >= STEP && !gameOver) {
            time += STEP
            if (Stats.enabled) runStats.gameSec = time.toDouble()
            platingBudget = minOf(stats.defenseAbs, platingBudget + stats.defenseAbs * STEP.toDouble())
            updateWave(STEP)
            mobs.removeAll { !it.alive }
            left -= STEP
        }
        waveScheduleCatchUpSeconds += seconds - left
    }

    /** Game seconds the wave schedule was advanced without combat because combat fell behind (tests / stats). */
    var waveScheduleCatchUpSeconds = 0f; private set

    fun step() {
        if (gameOver) return
        val dt = STEP
        time += dt
        // Emberplate pool refills continuously: defenseAbs per second of game time.
        platingBudget = minOf(stats.defenseAbs, platingBudget + stats.defenseAbs * dt.toDouble())
        if (Stats.enabled) { runStats.gameSec = time.toDouble(); runStats.dps.tick(dt); if (runStats.dps.peak > runStats.peakDps) runStats.peakDps = runStats.dps.peak; noteUwUptime(dt) }
        updateWave(dt)
        tickLegendaryCue(dt)
        updateMobs(dt)
        updateTower(dt)
        updateShots(dt)
        updateEnemyShots(dt)
        updateDefenses(dt)
        updateAncients(dt)
        updateFx(dt)
        mobs.removeAll { !it.alive }
        mines.removeAll { !it.alive }
        if (health <= 0 && !godMode) { health = 0.0; gameOver = true }
    }

    // ------------------------------------------------------------------ waves
    private fun startWave(w: Int, resetCadence: Boolean = false) {
        wave = w
        // Rune of Swarm: more mobs per wave (mob density bonus).
        toSpawn = Runes.swarmCount(WaveRules.mobCount(w), runeBonuses.swarm)
        // Wave Tempo research shortens the spawn window from 26.00 s (L0) to 13.00 s (L25) at 1x; the 7.00 s breather is fixed.
        val tempo = WaveTempo.level(save)
        // Rune of Tempo: Wave Tempo runs faster (shorter waves), never below half the researched length.
        waveSpawnSeconds = (WaveTempo.waveSeconds(tempo) / (1.0 + runeBonuses.tempo).toFloat()).coerceAtLeast(WaveTempo.waveSeconds(tempo) * 0.5f)
        waveOvertimeSeconds = WaveTempo.overtimeSeconds(tempo)
        // A new wave always begins in its spawn window (also after a debug jump made during a breather).
        if (resetCadence) inBreather = false
        // Spawns are spread over the spawn window minus a two-step margin, so the whole wave appears before the breather.
        spawnInterval = spawnWindowSeconds() / toSpawn.coerceAtLeast(1)
        spawnTimer = if (resetCadence) minOf(0.5f, spawnInterval) else spawnTimer.coerceIn(0f, spawnInterval)
        if (resetCadence) waveElapsed = 0f
        bossPending = WaveRules.isBossWave(w, WaveRules.bossInterval(save))
    }

    /** Seconds of a wave over which its mobs are spread: the wave minus the 0.5 s pause and a two-step margin. */
    private fun spawnWindowSeconds(): Float =
        (waveSpawnSeconds - 2f * STEP).coerceAtLeast(waveSpawnSeconds * 0.5f)

    private fun updateWave(dt: Float) {
        // Wave cycle: spawn window (waveSpawnSeconds), then a silent 7.00 s breather (waveOvertimeSeconds) with no new
        // wave spawns, then the next wave. Waves advance strictly on the timer, even while mobs are still alive, and
        // never end early when the field is clear. The breather is internal only: no UI shows it.
        waveElapsed += dt
        val cycle = waveSpawnSeconds + waveOvertimeSeconds
        while (waveElapsed + 1e-4f >= cycle) {
            waveElapsed = (waveElapsed - cycle).coerceAtLeast(0f)
            inBreather = false
            completeWave()
        }

        if (!inBreather && waveElapsed + 1e-4f >= waveSpawnSeconds) {
            // Spawn window over: anything still owed (held back by a full field) is dropped, as at the old wave end.
            inBreather = true
            toSpawn = 0
            bossPending = false
        }
        if (inBreather) {
            updateHollowEyeSpawn(dt)
            return
        }

        // Spawn bosses and wave mobs across the spawn window.
        if (bossPending && waveElapsed >= waveSpawnSeconds * 0.5f && mobs.size < liveMobCap) {
            spawnBoss()
            bossPending = false
        }
        if (toSpawn > 0) {
            spawnTimer -= dt
            // A pending boss keeps one slot free, so live mobs never pass the live limit.
            val room = liveMobCap - (if (bossPending) 1 else 0)
            while (spawnTimer <= 0f && toSpawn > 0) {
                // No room: keep the mob owed and try again next step (it is lost only if the spawn window ends first).
                if (mobs.size >= room) break
                spawnTimer += spawnInterval
                toSpawn--
                spawnMob(WaveRules.pickShape(wave, rng))
            }
        }
        updateHollowEyeSpawn(dt)
    }

    private var eyeSpawnTimer = 0f
    /** Hollow Eye beams fired this run (tests / stats). */
    var hollowEyeBeams = 0; private set

    /** Hollow Eye: from wave [HollowEye.START_WAVE], at most one alive; spawned from the top edge like other mobs. */
    private fun updateHollowEyeSpawn(dt: Float) {
        if (wave < HollowEye.START_WAVE) return
        if (mobs.count { it.alive && it.look.shape == MobShape.HOLLOW_EYE } >= HollowEye.MAX_ALIVE) return
        eyeSpawnTimer -= dt
        if (eyeSpawnTimer > 0f) return
        eyeSpawnTimer = HollowEye.RESPAWN_SECONDS
        // Its own slot: a full field (MAX_MOBS other mobs) must not keep the Hollow Eye from appearing.
        spawnMob(MobShape.HOLLOW_EYE)
    }

    private fun completeWave() {
        val completed = wave
        settleWave(completed)
        grantWaveEndFreeUpgrades()
        startWave(maybeRiftLeap(completed))
        noteBlessingWave()
        LiveProgress.waveCleared(save, wave)
        flushMobProgress()
    }

    /** Tabs whose Free Assault / Free Shield / Free Vault chance is rolled when each wave advances, in roll order. */
    private val waveFreeTabs = listOf(WorkshopTab.ASSAULT, WorkshopTab.SHIELD, WorkshopTab.LEDGER)

    /**
     * Wave-end free upgrades. Called once each time the continuous wave timer advances the wave.
     * For each of the Assault, Shield and Vault tabs, rolls that tab's effective Free Assault / Free Shield /
     * Free Vault chance ([TowerStats.freeChance], which includes Workshop, Research Bay and Enhancement).
     * On a hit, one random eligible in-run upgrade of that tab (shown in the in-run panel, not retired, not maxed)
     * gains +1 level for free. Never spends Cash or Ember. An all-maxed or fully locked tab simply grants nothing.
     * Each grant shows a brief "FREE +1 <upgrade>" notice on the field.
     */
    private fun grantWaveEndFreeUpgrades() {
        val granted = ArrayList<Upgrade>(3)
        for (tab in waveFreeTabs) {
            val chance = stats.freeChance[tab] ?: 0.0
            if (chance <= 0.0) continue
            val hit = testForceWaveFree ?: (rng.nextDouble() < chance)
            if (!hit) continue
            val eligible = Upgrade.ofTab(tab).filter { isRunUpgradeOpen(it) && !isRunUpgradeMaxed(it) }
            if (eligible.isEmpty()) continue
            val u = eligible[rng.nextInt(eligible.size)]
            runLevels[u.ordinal]++
            waveEndFreeUpgrades++
            runStats.freeUpgrades++
            granted += u
        }
        lastWaveEndFreeUpgrades = granted
        if (granted.isEmpty()) return
        refreshStats()
        granted.forEachIndexed { i, u ->
            addFx(Fx(FxKind.WAVE_FREE, 0.5f, worldH * 0.30f + i * 0.07f, 0f, 0f, WAVE_FREE_NOTICE_SECONDS, 0, "FREE +1 ${u.label}"))
        }
    }

    /**
     * Ordinary (non-boss) clear rewards for wave [w]: wave Ember and cash, interest,
     * recovery, the +1 Ember every 5 waves, and the Mithril stone every 100.
     * Boss bounty and boss diamonds are not granted here — they only come from a boss kill.
     */
    private fun settleWave(w: Int) {
        earnEmber(WaveRules.bountyScale(w) * 4, EmberSource.WAVES)
        earnCash(WaveRules.cashScale(w) * 3)
        // waveEmber is already enhancement-scaled; the income pipeline also includes
        // Enhancement, so divide it out once and keep a single application.
        if (stats.waveEmber > 0) {
            val enh = stats.enhancement
            earnEmber(if (enh > 0.0) stats.waveEmber / enh else stats.waveEmber, EmberSource.WAVES)
        }
        if (stats.waveStipend > 0) earnCash(stats.waveStipend)
        val freeOverflow = stats.freeOverflowCashBonus.values.sum()
        if (freeOverflow > 0.0) earnCash(WaveRules.cashScale(w) * freeOverflow)
        // Interest Per Wave: on held cash, capped at a multiple of the wave's base cash.
        if (stats.interest > 0) {
            val cap = WaveRules.cashScale(w) * stats.interestCapWaveCash
            val g = minOf(cash * stats.interest, cap)
            runStats.r4.noteInterest(capped = cash * stats.interest >= cap)
            cash += g; runStats.interestEarned += g; runStats.cashEarned += g
        }
        // Rekindle, capped by Rekindle Cap. Always applies (L0 Parcel Chance is 0 extra).
        fun applyRecovery(parcel: Boolean) {
            // 1.3.63: ashdrops heal at least the Rekindle Cap L0 share (10%), so they work with Rekindle at 0.
            val amount = if (parcel) maxOf(stats.recoveryAmount, stats.parcelHealFloor) else stats.recoveryAmount
            val heal = minOf(amount, stats.maxRecovery) * maxHealth
            if (heal > 0) {
                val gain = minOf(maxHealth - health, heal).coerceAtLeast(0.0)
                health += gain
                if (parcel) { runStats.parcels++; runStats.healParcels += gain } else runStats.healRegen += gain
            }
        }
        applyRecovery(false)
        // 1.3.63: Rekindle or Rekindle Cap past a 100% heal, and Rekindle held below its heal by the cap,
        // pay extra cash at wave end (2% of the wave's base cash per excess percent).
        val excessHeal = (stats.recoveryAmount - stats.maxRecovery).coerceAtLeast(0.0)
        val overflowCash = stats.rekindleCapOverflow +
            TowerStats.REKINDLE_OVERFLOW_CASH_PER_PERCENT * excessHeal * 100.0
        if (overflowCash > 0.0) earnCash(WaveRules.cashScale(w) * overflowCash)
        if (stats.parcelChance > 0 && rng.nextDouble() < stats.parcelChance) applyRecovery(true)
        if (w % 5 == 0) earnEmber(1.0, EmberSource.WAVES)
        // Farmable Mithril: 1 for each cleared multiple of 100 (reaching the next wave), not boss kills.
        if (w > 0 && w % GameEvents.FARM_WAVE_STEP == 0) stoneEvents += GameEvent.WaveCleared(w)
        if (Stats.enabled) {
            runStats.closeWave(health, time, System.currentTimeMillis() - runStats.startMs)
            val si = GameSpeeds.statsBucket(speed)
            if (runStats.wavesCleared > 0) { /* highest wave at this speed is recorded at run end too */ }
        }
    }

    /** After actually clearing [completed], maybe jump ahead. Returns the wave to start. */
    private fun maybeRiftLeap(completed: Int): Int {
        val next = completed + 1
        if (!RiftLeap.unlocked(save)) return next
        val max = RiftLeap.maxWaves(save.level(ResearchProject.CHRONO_LEAP))
        // Rune of the Rift: raises the Rift Leap chance (still needs the Rift Leap research).
        val chance = (RiftLeap.chance(save.level(ResearchProject.RIFT_ODDS)) * (1.0 + runeBonuses.riftChance)).coerceAtMost(1.0)
        if (max < 1 || chance <= 0.0) return next
        val hit = when (testForceLeap) {
            true -> true
            false -> false
            null -> rng.nextDouble() < chance
        }
        if (!hit) return next
        val rolled = testForceLeapSize?.coerceIn(1, max) ?: RiftLeap.rollSize(max, rng)
        val land = RiftLeap.destination(completed, rolled, stageDef.fullRewardWave)
        val jumped = RiftLeap.jumpedCount(completed, land)
        if (jumped <= 0) return next
        for (w in (completed + 1) until land) {
            // Skipped waves pay the ordinary non-boss mob-kill Ember and Cash of the mobs they would have spawned,
            // before the wave-end settle so Interest Per Wave sees that Cash like it would in a played wave.
            grantSkippedMobLoot(w)
            settleWave(w)
        }
        runStats.riftLeaps++
        runStats.wavesLeapt += jumped
        if (jumped > runStats.largestLeap) runStats.largestLeap = jumped
        pendingRiftLeap += jumped
        pendingRiftLeapToasts += RiftLeap.toast(jumped, rolled)
        return land
    }

    /** Ordinary non-boss mob-kill Ember and Cash expected for skipped wave [w] (see [RiftLeap.ordinaryMobKillUnits]). */
    private fun grantSkippedMobLoot(w: Int) {
        val units = RiftLeap.ordinaryMobKillUnits(w)
        if (units <= 0.0) return
        earnEmber(WaveRules.bountyScale(w) * units, EmberSource.KILLS)
        // Lean v1.0 launch: skipped waves also drop the Ember Tokens their ordinary mobs would have dropped.
        runEmberTokens += WaveRules.mobCount(w).toLong() * LaunchConfig.EMBER_TOKENS_PER_MOB
        earnCash(WaveRules.cashScale(w) * units)
    }

    /**
     * Ember pipeline: base x emberMultiplier (packs, research, enhancement, stage, siphon) x Ember Gain.
     * Lean v1.0 launch (Dec 26, 2026): the combined multiplier is floored at x1, so a positive base Ember drop
     * always pays at least its base amount even if Ember Gain or the Ember Multiplier is 0 (or not finite).
     */
    private fun earnEmber(base: Double, src: EmberSource): Double {
        val raw = emberMultiplier * stats.emberGain * goldenMult()
        val mult = if (raw.isFinite()) maxOf(raw, BASE_EMBER_MULTIPLIER_FLOOR) else BASE_EMBER_MULTIPLIER_FLOOR
        val v = base * mult
        runEmber += v
        runStats.emberEarned += v
        runStats.r4.earn(src, v)
        return v
    }
    /** Cash pipeline: base x stage reward multiplier (1.6x..7.9x, same as Ember) x Tribute. */
    private fun earnCash(base: Double): Double {
        val v = base * stageDef.bountyMult * stats.tribute * goldenMult()
        cash += v
        runStats.cashEarned += v
        return v
    }

    /**
     * D-Wave: with chance stats.degradeChance a spawning enemy uses the
     * stats of 1..degradeMaxWaves earlier waves (never below wave 1). Rewards
     * still use the current wave.
     */
    fun rollStatWave(): Int {
        if (stats.degradeChance <= 0 || rng.nextDouble() >= stats.degradeChance) return wave
        runStats.enemiesDegraded++
        return (wave - (1 + rng.nextInt(stats.degradeMaxWaves.coerceAtLeast(1)))).coerceAtLeast(1)
    }

    /**
     * Random spawn just above the top edge: every mob and boss enters from the top at a random x
     * between [SPAWN_X_MARGIN] and 1 - [SPAWN_X_MARGIN], so shapes are not clipped by the side edges.
     * Nothing spawns from the sides or the bottom. Ghost Garrison uses this same engine.
     */
    private fun topSpawn(): Pair<Float, Float> {
        val px = SPAWN_X_MARGIN + rng.nextFloat() * (1f - 2f * SPAWN_X_MARGIN)
        return px to -SPAWN_MARGIN
    }

    /**
     * Spawns a mob. With neither [x] nor [y] it appears at a random point just above the top edge and
     * charges the tower; tests and splitting pass explicit coordinates.
     */
    fun spawnMob(shape: MobShape, x: Float? = null, y: Float? = null, child: Boolean = false): Mob {
        val (px, py) = if (x == null && y == null) topSpawn()
            else (x ?: (0.08f + rng.nextFloat() * 0.84f)) to (y ?: -0.05f)
        val sw = rollStatWave()
        val hpWave = if (stats.bulkSkip > 0 && rng.nextDouble() < stats.bulkSkip) (sw - 1).coerceAtLeast(1) else sw
        val dmgWave = if (stats.forceSkip > 0 && rng.nextDouble() < stats.forceSkip) (sw - 1).coerceAtLeast(1) else sw
        // The Hollow Eye keeps its own profile (no veteran shield / split / regen added).
        val prof = (if (shape == MobShape.HOLLOW_EYE) MobProfiles.of(shape) else WaveRules.veteran(MobProfiles.of(shape), sw))
            .let { if (child) it.copy(splits = false) else it }
        val look = MobLook.random(shape, rng).let { if (child) it.copy(size = SizeTier.SMALL) else it }
            .let {
                when (shape) {
                    MobShape.HEPTAGON -> it.copy(size = SizeTier.SMALL)   // Scout: small
                    MobShape.OCTAGON -> it.copy(size = SizeTier.LARGE)    // Crusher: big
                    else -> it
                }
            }
            .let {
                // Elite and Legendary roster mobs use a fixed medium tier so Boss > Legendary > Elite > Crusher always holds.
                if (MobSize.fixedTier(shape)) it.copy(size = SizeTier.MEDIUM) else it
            }
        val hp = WaveRules.finiteProduct(WaveRules.hpScale(hpWave), prof.hp, stageDef.hpMult, if (child) 0.35 else 1.0)
        val m = Mob(
            look = look, profile = prof, maxHp = hp,
            damage = WaveRules.finiteProduct(WaveRules.damageScale(dmgWave), prof.damage, stageDef.damageMult, ENEMY_DAMAGE_SCALE),
            x = px, y = py,
            speed = prof.speed * WaveRules.speedScale(sw) * stageDef.speedMult.toFloat() * worldH,
            radius = prof.radius * look.size.scale,
            bounty = WaveRules.bountyScale(wave) * prof.bounty * (if (child) 0.3 else 1.0),
            cash = WaveRules.cashScale(wave) * prof.bounty * (if (child) 0.3 else 1.0),
            isChild = child,
            statWave = sw,
            spawnWave = wave,
        )
        m.age = rng.nextFloat() * 10f
        mobs += m
        if (!child) noteLegendaryArrival(m)
        return m
    }

    /** Legendary arrival cue: seconds left of the subtle cue, and the name shown in the tiny fading label. */
    var legendaryCueLeft = 0f; private set
    var legendaryCueName = ""; private set
    /** Increments on every Legendary arrival, so the view can play the soft low chime once per arrival. */
    var legendaryCueSeq = 0; private set

    private fun noteLegendaryArrival(m: Mob) {
        val r = m.roster ?: return
        if (r.rosterTier != RosterTier.LEGENDARY) return
        legendaryCueLeft = RosterMob.LEGENDARY_CUE_SECONDS
        legendaryCueName = r.label
        legendaryCueSeq++
    }

    private fun tickLegendaryCue(dt: Float) {
        if (legendaryCueLeft > 0f) legendaryCueLeft = (legendaryCueLeft - dt).coerceAtLeast(0f)
    }

    // ------------------------------------------------------------------ roster abilities

    private fun isRoster(m: Mob, r: RosterMob) = !m.isBoss && m.look.shape == r.shape

    /** Centurion Unstoppable March: immune to slows, stuns and Repulse / knockback while above 50% HP. */
    fun ccImmune(m: Mob): Boolean =
        isRoster(m, RosterMob.CENTURION) && m.hp > m.maxHp * RosterMob.CENTURION_IMMUNE_ABOVE

    /** True while any Shatterer is alive: the tower's Shield damage reduction is cut by 25%. */
    fun shattererAlive(): Boolean = mobs.any { it.alive && isRoster(it, RosterMob.SHATTERER) }

    /** True while a Suppressing Beam touches the tower (any engaged Suppressor alive). */
    fun suppressorActive(): Boolean = mobs.any { it.alive && it.engaged && isRoster(it, RosterMob.SUPPRESSOR) }

    /** Sovereign Warlord Haste-Core: 2x speed while inside a living Warlord's continuous field. */
    private fun hasteFactor(m: Mob): Float {
        for (w in mobs) {
            if (!w.alive || w === m || !isRoster(w, RosterMob.SOVEREIGN_WARLORD)) continue
            if (within(m.x - w.x, m.y - w.y, RosterMob.HASTE_RADIUS)) return RosterMob.HASTE_MULT
        }
        return 1f
    }

    /** Cleric: static circular continuous-heal aura; every mob inside (the Cleric included) regenerates. */
    private fun applyClericAuras(dt: Float) {
        val clerics = mobs.filter { it.alive && isRoster(it, RosterMob.CLERIC) }
        if (clerics.isEmpty()) return
        for (m in mobs) {
            if (!m.alive || m.hp >= m.maxHp) continue
            if (clerics.any { within(m.x - it.x, m.y - it.y, RosterMob.CLERIC_AURA_RADIUS + m.radius) }) {
                m.hp = (m.hp + m.maxHp * RosterMob.CLERIC_HEAL_PER_SEC * dt).coerceAtMost(m.maxHp)
            }
        }
    }

    /** Sniper: parked near the top edge, it charges a thin laser sightline, then fires one heavy shot, and repeats. */
    private fun updateSniper(m: Mob, dt: Float) {
        if (m.sniperBeam > 0f) m.sniperBeam = (m.sniperBeam - dt).coerceAtLeast(0f)
        if (!m.alive || !m.engaged) return
        m.sniperCharge += dt / RosterMob.SNIPER_CHARGE_SECONDS
        if (m.sniperCharge >= 1f - 1e-5f) {
            m.sniperCharge = 0f
            m.sniperBeam = RosterMob.SNIPER_SHOT_VISIBLE
            hurtTower(m.damage * RosterMob.SNIPER_SHOT_MULT, true, m)
        }
    }

    /** Detonator closeness 0..1: 0 at the edge of its blast radius, 1 at the tower. */
    fun detonatorHeat(m: Mob): Float {
        val blast = (attackRange.toFloat() * RosterMob.DETONATOR_BLAST_RANGE_SHARE).coerceAtLeast(1e-3f)
        val gap = (len(m.x - towerX, m.y - towerY) - TOWER_RADIUS - m.radius).coerceAtLeast(0f)
        return (1f - gap / blast).coerceIn(0f, 1f)
    }

    /**
     * Detonator burst, anchored to the current wave's enemy attack: nothing outside 35% of tower range,
     * 1.5x at the edge rising linearly to 4x at the tower, 5x on tower contact. Normal defenses apply.
     */
    private fun detonate(m: Mob, contact: Boolean) {
        if (m.detonated) return
        m.detonated = true
        val mult: Double
        if (contact) {
            mult = RosterMob.DETONATOR_CONTACT_MULT
        } else {
            val gap = len(m.x - towerX, m.y - towerY) - TOWER_RADIUS - m.radius
            if (gap > attackRange.toFloat() * RosterMob.DETONATOR_BLAST_RANGE_SHARE) return
            val heat = detonatorHeat(m)
            mult = RosterMob.DETONATOR_MIN_MULT + (RosterMob.DETONATOR_MAX_MULT - RosterMob.DETONATOR_MIN_MULT) * heat
        }
        val waveAttack = WaveRules.finiteProduct(WaveRules.damageScale(wave), stageDef.damageMult, ENEMY_DAMAGE_SCALE)
        hurtTower(waveAttack * mult, false, null)
        addFx(Fx(FxKind.POP, m.x, m.y, m.radius * 3f, 0f, 0.35f, MobPalette.of(m.look.shape)))
    }

    fun spawnBoss(): Mob {
        val prof = MobProfiles.of(MobShape.SPIRAL)
        // Plain look: drawn as a thick hollow regular octagon outline only (1.3.45) (see ShapeRenderer.drawBoss).
        val look = MobLook(MobShape.SPIRAL, SizeTier.LARGE)
        val hp = WaveRules.finiteProduct(WaveRules.bossHealth(wave, stageDef.hpMult), blessingEffects.bossHpMult)
        val (bx, by) = topSpawn()
        val m = Mob(
            look, prof, hp, WaveRules.bossDamage(wave, stageDef.damageMult, ENEMY_DAMAGE_SCALE),
            x = bx, y = by, speed = prof.speed * worldH, radius = prof.radius,
            bounty = WaveRules.bossReward(wave), cash = WaveRules.cashScale(wave) * 25, isBoss = true, statWave = wave,
            spawnWave = wave,
        )
        mobs += m
        bossAlive = true
        runStats.bossSpawnTime = time
        // Extra boss: a boss wave only because Boss Frequency research shortened the interval.
        val extra = !WaveRules.isBossWave(wave, WaveRules.BOSS_EVERY)
        m.bossRec = BossRecord(wave, stage, extra, time).also { runStats.r4.bossSpawned(it) }
        addFx(Fx(FxKind.BOSS_WARN, 0.5f, 0f, 0f, 0f, 2f))
        return m
    }

    // ------------------------------------------------------------------ mobs
    private fun updateMobs(dt: Float) {
        // Snapshot by index: kills (burn ticks) can add split children to [mobs] mid-loop; they are appended,
        // and dead mobs are only removed at the end of the step, so indices below the starting size stay valid.
        val mobCount = mobs.size
        for (mi in 0 until mobCount) {
            val m = mobs[mi]
            if (!m.alive) continue
            m.age += dt
            if (Stats.enabled) {
                val dist = len(m.x - towerX, m.y - towerY)
                if (dist < runStats.closestApproach) runStats.closestApproach = dist
                if (!m.slowedCounted) {
                    val held = blackHoleTimer > 0f && len(m.x - blackHoleX, m.y - blackHoleY) < 0.4f
                    if (held) { m.slowedCounted = true; runStats.enemiesStunned++ }
                    else if (inChrono(m) || inSwamp(m)) { m.slowedCounted = true; runStats.enemiesSlowed++ }
                }
            }
            if (m.hitFlash > 0) m.hitFlash -= dt
            if (m.orbCooldown > 0) m.orbCooldown -= dt
            if (m.burnLeft > 0f && m.burnDps > 0) {
                val tick = m.burnDps * dt
                m.burnLeft -= dt
                if (tick > 0) { runStats.burnTicks++; hit(m, tick, HitSource.OTHER, DamageKind.BURN) }
                if (!m.alive) continue
            }
            if (m.profile.regen > 0 && m.hp < m.maxHp) m.hp = (m.hp + m.maxHp * m.profile.regen * dt).coerceAtMost(m.maxHp)
            // Radial seek: every mob heads straight for the tower centre. It stops when its circle touches the
            // tower (or the Wall ring while the Wall stands); ranged mobs stop at a standoff distance and shoot.
            val dx = towerX - m.x; val dy = towerY - m.y
            val dist = len(dx, dy)
            val stopDist = when {
                isRoster(m, RosterMob.SNIPER) -> (len(m.spawnX - towerX, m.spawnY - towerY) - RosterMob.SNIPER_EDGE_DEPTH).coerceAtLeast(rangedStopDistance(m.radius))
                m.profile.ranged -> rangedStopDistance(m.radius)
                else -> (if (wallUp) wallRadius else TOWER_RADIUS) + m.radius
            }
            // Knocked back (or the Wall fell): a mob that is no longer at its stop distance resumes its charge.
            // Ranged mobs included, so a knockback can never leave a shooter parked outside tower range.
            if (m.engaged && dist > stopDist + 0.005f) m.engaged = false
            if (!m.engaged) {
                var v = m.speed * slowFactor(m) * walkSpeedMultiplier * momentumSpeedFactor(m) * blessingEffects.enemySpeedMult.toFloat() * hasteFactor(m)
                if (m.profile.movement == Movement.DASH_PAUSE) v *= if ((m.age % 1.2f) < 0.6f) 2.2f else 0.05f
                val step = minOf(v * dt, (dist - stopDist).coerceAtLeast(0f))
                if (dist > 1e-5f) { m.x += dx / dist * step; m.y += dy / dist * step }
                if (dist - step <= stopDist + 1e-4f) {
                    m.engaged = true; m.attackTimer = 0.2f
                    if (!m.reachedCounted) { m.reachedCounted = true; runStats.enemiesReached++ }
                    if (isRoster(m, RosterMob.DETONATOR)) {
                        // Reaches the tower: close-range burst (5x on contact), then the Detonator is spent.
                        detonate(m, contact = true)
                        kill(m)
                        continue
                    }
                }
            } else {
                m.attackTimer -= dt * slowFactor(m)
                if (m.attackTimer <= 0f) {
                    if (m.look.shape == MobShape.HOLLOW_EYE || isRoster(m, RosterMob.SNIPER) || isRoster(m, RosterMob.SUPPRESSOR)) {
                        // Handled by their own updates (beam / charge shot) after movement.
                    } else if (m.profile.ranged) {
                        m.attackTimer = 2.2f
                        val d = dist.coerceAtLeast(0.01f)
                        val s = 0.55f * worldH
                        enemyShots += EnemyShot(m.x, m.y, dx / d * s, dy / d * s, m.damage, m.profile.damageType == DamageType.PIERCING, m)
                    } else {
                        // Contact damage: keeps hitting on a cooldown while touching (no kamikaze).
                        m.attackTimer = if (m.isBoss) BOSS_CONTACT_COOLDOWN else CONTACT_COOLDOWN
                        hurtTower(m.damage, m.profile.damageType == DamageType.PIERCING, m)
                    }
                }
            }
            // Boss Counterfire: a separate 2.0 s clock while the boss touches the tower / fortification,
            // independent of the boss contact-attack cooldown (1.5 s). Leaving contact resets the clock.
            if (m.isBoss) updateBossCounterfire(m, dt)
            if (m.look.shape == MobShape.HOLLOW_EYE) updateHollowEye(m, dt)
            if (isRoster(m, RosterMob.SNIPER)) updateSniper(m, dt)
        }
        applyClericAuras(dt)
    }

    /**
     * Hollow Eye: while hovering at range it charges for [HollowEye.CHARGE_SECONDS] of game time, then fires one
     * beam straight at the tower (past the Wall, Barrier and Emberplate). A Repulse push does not reset the charge.
     */
    private fun updateHollowEye(m: Mob, dt: Float) {
        if (m.eyeBeam > 0f) m.eyeBeam = (m.eyeBeam - dt).coerceAtLeast(0f)
        if (!m.alive || !m.engaged) return
        m.eyeCharge += dt / HollowEye.CHARGE_SECONDS
        if (m.eyeCharge >= 1f - 1e-5f) {
            m.eyeCharge = 0f
            m.eyeBeam = HollowEye.BEAM_SECONDS
            hollowEyeBeams++
            hurtTower(m.damage, false, m)
        }
    }

    /**
     * Counterfire damage to [m]: exactly [amount], not scaled by armor shred, Ashfall or Watchfire,
     * routed through [hit] so shields, kills, rewards and stats behave as for any other hit.
     */
    private fun counterfireHit(m: Mob, amount: Double) {
        if (!m.alive || !(amount > 0.0)) return
        val mult = (1 + m.rend) * chronoVulnerability(m) * watchfireMultiplierOn(m)
        hit(m, if (mult > 0.0) amount / mult else amount, HitSource.OTHER, DamageKind.THORNS)
    }

    private fun updateBossCounterfire(m: Mob, dt: Float) {
        if (!m.alive || !m.engaged || !(stats.thorns > 0.0)) {
            m.counterfireContact = false
            m.counterfireTimer = 0f
            return
        }
        if (!m.counterfireContact) {
            m.counterfireContact = true
            m.counterfireTimer = Counterfire.BOSS_TICK_SECONDS
        }
        m.counterfireTimer -= dt
        while (m.alive && m.counterfireTimer <= 1e-4f) {
            m.counterfireTimer += Counterfire.BOSS_TICK_SECONDS
            counterfireHit(m, WaveRules.finite(m.maxHp * Counterfire.bossTickFraction(stats.thorns)))
        }
    }

    /**
     * Damage to the tower. Order: Barrier % (halved vs piercing) -> Emberplate (shared total-damage block pool
     * that refills at defenseAbs per second across all enemies; never below 0) -> Counterfire (non-boss attacker loses Counterfire% of its max health)
     * -> Wall absorbs first -> Death Defy roll on a lethal hit -> health.
     * Every source of tower damage (melee contact, boss contact, ranged enemy shots) comes through here.
     */
    fun hurtTower(raw: Double, piercing: Boolean, attacker: Mob? = null) {
        if (godMode) return
        // Hollow Eye beam: ignores Barrier and Emberplate and hits Health directly.
        val beam = attacker != null && attacker.look.shape == MobShape.HOLLOW_EYE
        // Blessings: Trade-Off Blessings scale enemy strike damage (and ranged enemy strike separately).
        val blessingEnemy = blessingEffects.enemyStrikeMult * (if (attacker != null && attacker.profile.ranged) blessingEffects.rangedStrikeMult else 1.0)
        val rawHit = raw * blessingEnemy
        // Shatterer: while any Shatterer lives, the tower's Shield damage reduction is 25% lower.
        val shieldDr = if (shattererAlive()) stats.defense * (1.0 - RosterMob.SHATTERER_SHIELD_CUT) else stats.defense
        val def = if (beam) 0.0 else if (piercing) shieldDr / 2 else shieldDr
        val afterPct = rawHit * (1 - def)
        val blocked = if (beam) 0.0 else minOf(afterPct, platingBudget).coerceAtLeast(0.0)
        platingBudget = (platingBudget - blocked).coerceAtLeast(0.0)
        var d = (afterPct - blocked).coerceAtLeast(0.0)
        // Dec 18 spec: non-boss attackers lose Counterfire% of their own max health per hit.
        // Bosses are handled by the 2.0 s Counterfire tick in [updateBossCounterfire].
        if (attacker != null && attacker.alive && !attacker.isBoss && stats.thorns > 0) counterfireHit(attacker, WaveRules.finite(attacker.maxHp * stats.thorns))
        if (wallUp && !beam) {
            val a = minOf(wallHp, d)
            wallHp -= a; d -= a
            if (Stats.enabled) runStats.r4.wallAbsorbed = WaveRules.finiteSum(runStats.r4.wallAbsorbed, a)
            if (wallHp <= 0) { wallHp = 0.0; wallDownTimer = stats.wallRebuildSec.toFloat(); if (Stats.enabled) runStats.r4.wallBreaks++ }
        }
        if (Stats.enabled) {
            runStats.damageBlocked = WaveRules.finiteSum(runStats.damageBlocked, (rawHit - d).coerceAtLeast(0.0))
            if (attacker != null) {
                runStats.damageToPlayerByShape[attacker.look.shape.ordinal] = WaveRules.finiteSum(runStats.damageToPlayerByShape[attacker.look.shape.ordinal], d)
                attacker.bossRec?.let { runStats.r4.bossHurtYou(it, d) }
                save.lifetime.noteCodexDamage(attacker.look.shape, d)
            }
        }
        if (d <= 0) return
        // Rune of the Ward: a Ward charge absorbs this hit completely.
        if (wardCharges > 0) { wardCharges--; return }
        if (health - d <= 0 && stats.deathDefy > 0 && rng.nextDouble() < stats.deathDefy) {
            health = maxOf(1.0, maxHealth * 0.01)
            deathDefies++
            runStats.lastStandSaves++
            addFx(Fx(FxKind.LAST_STAND, towerX, towerY, 0f, 0f, 0.8f))
            noteLowestHealth()
            return
        }
        // Rune of the Phoenix: once per run, a lethal hit revives the tower at a share of Health.
        if (health - d <= 0 && phoenixReady && !godMode) {
            phoenixReady = false
            health = maxOf(1.0, maxHealth * runeBonuses.phoenixHealth)
            addFx(Fx(FxKind.LAST_STAND, towerX, towerY, 0f, 0f, 0.8f))
            return
        }
        val before = health
        health -= d
        if (Stats.enabled) {
            if (health > 0 && maxHealth > 0 && health / maxHealth < 0.10 && before / maxHealth >= 0.10) runStats.nearMisses++
            runStats.damageTaken = WaveRules.finiteSum(runStats.damageTaken, d)
            runStats.waveTaken = WaveRules.finiteSum(runStats.waveTaken, d)
            runStats.breakKillStreak()
            if (attacker != null) runStats.endEnemy = attacker.look.shape.name
            noteLowestHealth()
        }
    }
    private fun noteLowestHealth() {
        if (health < runStats.lowestHealth) runStats.lowestHealth = health
        val pct = if (maxHealth <= 0) 0.0 else (health / maxHealth).coerceIn(0.0, 1.0)
        if (pct < runStats.lowestHealthPct) runStats.lowestHealthPct = pct
    }

    // ------------------------------------------------------------------ tower
    val effectiveDamage get() = stats.damage
    /** Firestrike: bonus damage by enemy distance from the tower, capped at the Firestrike value (L0 = 0). */
    fun firestrikeDamage(base: Double, mx: Float, my: Float): Double {
        if (stats.damagePerMeter <= 0) return base
        val dist = len(mx - towerX, my - towerY).toDouble()
        return base * (1.0 + stats.damagePerMeter * dist.coerceAtMost(1.0))
    }
    /** Shots/s right now: the sustained Strike Rate (capped at 198/s), quadrupled during a Firestorm burst (not clipped). */
    val effectiveFireRate get() = stats.fireRate * (if (rapidActive) stats.rapidMult else 1.0) *
        (if (suppressorActive()) 1.0 - RosterMob.SUPPRESSOR_STRIKE_RATE_CUT else 1.0)

    /**
     * Euclidean length, sqrt(dx*dx + dy*dy). Used instead of Math.hypot, whose overflow-safe algorithm is many
     * times slower; field coordinates are a few units at most, so the two agree to float rounding.
     */
    private fun len(dx: Float, dy: Float): Float = sqrt(dx * dx + dy * dy)
    private fun len2(dx: Float, dy: Float): Float = dx * dx + dy * dy
    /** len(dx, dy) < r, without the square root (r >= 0). */
    private fun within(dx: Float, dy: Float, r: Float): Boolean = dx * dx + dy * dy < r * r

    /** Scratch list for area hits (reused; never nested). */
    private val scratchMobs = ArrayList<Mob>()

    /** Nearest live mob to ([x], [y]); ties go to the earlier mob, like filter{alive}.minByOrNull. */
    private fun nearestAlive(x: Float, y: Float): Mob? {
        var best: Mob? = null
        var bestD2 = Float.POSITIVE_INFINITY
        for (i in mobs.indices) {
            val m = mobs[i]
            if (!m.alive) continue
            val d2 = len2(m.x - x, m.y - y)
            if (best == null || d2 < bestD2) { best = m; bestD2 = d2 }
        }
        return best
    }

    private fun boltTargets(m: Mob): Boolean {
        for (i in hiveBolts.indices) { val b = hiveBolts[i]; if (b.alive && b.target === m) return true }
        return false
    }

    private fun distToTower(m: Mob) = len(m.x - towerX, m.y - towerY)
    private fun inRange(m: Mob): Boolean {
        val reach = attackRange + m.radius
        return len2(m.x - towerX, m.y - towerY) <= reach * reach
    }

    private fun pickTarget(exclude: Collection<Mob> = emptyList()): Mob? {
        var best: Mob? = null
        var bestD2 = Float.POSITIVE_INFINITY
        val hasExclude = exclude.isNotEmpty()
        val list = mobs
        for (i in list.indices) {
            val m = list[i]
            if (!m.alive || !onField(m)) continue
            val dx = m.x - towerX; val dy = m.y - towerY
            val d2 = dx * dx + dy * dy
            val reach = attackRange + m.radius
            if (d2 > reach * reach) continue
            if (hasExclude && m in exclude) continue
            // Nearest to the tower; on equal distances the earlier mob in [mobs] wins (strict <), as before.
            if (best == null || d2 < bestD2) { best = m; bestD2 = d2 }
        }
        return best
    }

    private fun updateTower(dt: Float) {
        if (rapidTimer > 0) rapidTimer -= dt
        if (stats.regenPerSec > 0 && health < maxHealth) {
            val gain = minOf(maxHealth - health, stats.effectiveRegen(maxHealth) * dt).coerceAtLeast(0.0)
            health += gain
            runStats.healRegen += gain
        }
        if (streamTimer > 0f) streamTimer -= dt
        if (effectiveFireRate > BATCH_FIRE_RATE) { fireBatched(dt); return }
        fireAccum = 0.0
        fireCooldown -= dt
        // Several shots per 1/60 s step at high rates (40/s workshop, x3 Firestorm, research):
        // up to MAX_SHOTS_PER_STEP per step, i.e. 240 shots/s max at 1x speed.
        var fired = 0
        while (fireCooldown <= 0f && fired < MAX_SHOTS_PER_STEP) {
            val target = pickTarget() ?: break
            fireCooldown += (1f / effectiveFireRate.toFloat()).coerceAtLeast(STEP / MAX_SHOTS_PER_STEP)
            fired++
            if (stats.rapidChance > 0 && !rapidActive && rng.nextDouble() < stats.rapidChance) rapidTimer = stats.rapidDuration
            val targets = arrayListOf(target)
            // 1.3.64: guaranteed extra shots (chance 1.0) skip the dice roll entirely.
            if (stats.multishotChance >= 1.0 || (stats.multishotChance > 0 && rng.nextDouble() < stats.multishotChance)) {
                repeat(stats.multishotTargets) { pickTarget(targets)?.let { targets += it } }
            }
            for ((ti, t) in targets.withIndex()) {
                val (dmg, crit) = rollDamage(firestrikeDamage(effectiveDamage, t.x, t.y))
                val kind = if (ti == 0) DamageKind.TOWER else DamageKind.MULTISHOT
                runStats.shotsAttempted++
                if (stats.lightSpeed) {
                    // Instant Ember: every shot of every volley in the step gets its own effect, primary and Chain Barrage extras alike.
                    addFx(Fx(FxKind.BEAM, towerX, towerY, t.x, t.y, BEAM_SECONDS, crit))
                    hit(t, dmg, HitSource.TOWER, kind, crit)
                } else {
                    shots += Shot(towerX, towerY, t, dmg, crit, kind)
                }
            }
        }
        if (fireCooldown < -STEP) fireCooldown = 0f
        shotsFired += fired
        if (Stats.enabled) runStats.shotsFired += fired
    }

    /** Number of proc events for [shots] independent rolls at [chance] (floor + Bernoulli remainder; no allocation). */
    private fun procEvents(chance: Double, shots: Int): Int {
        if (chance <= 0.0 || shots <= 0) return 0
        val expected = chance * shots
        val whole = expected.toInt()
        return minOf(shots, whole + if (rng.nextDouble() < expected - whole) 1 else 0)
    }

    /** Total damage of [n] shots of [base] with per-shot crit / super-crit rolls; sets [rollCrit] to the highest crit level. */
    private fun rollBatch(base: Double, n: Int): Double {
        var total = 0.0; rollCrit = 0
        for (i in 0 until n) {
            if (rng.nextDouble() >= stats.critChance) { total += base; continue }
            val c = base * stats.critFactor
            if (rng.nextDouble() < stats.superCritChance) { total += c * stats.superCritFactor; rollCrit = 2 }
            else { total += c; if (rollCrit < 1) rollCrit = 1 }
        }
        return total
    }

    /**
     * Minigun mode (> [BATCH_FIRE_RATE] shots/s). Fractional shots accumulate each tick; k = floor(accum) shots are
     * resolved as hitscan damage on the nearest targets, with no projectile objects. Each target takes only as many
     * shots as it needs to die (the rest go to the next), crits are rolled per shot, and bounce / chain / splash /
     * Chain Barrage / Firestorm / knockback / Slagmelt procs scale with the number of shots.
     */
    private fun fireBatched(dt: Float) {
        fireAccum += effectiveFireRate * dt
        // Long shot counts: at extreme rates a tick can hold more shots than an Int.
        var k = floor(fireAccum).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong()
        fireAccum -= k
        if (k <= 0L) return
        if (pickTarget() == null) { fireAccum = 0.0; return }   // nothing in range: do not bank shots
        fireCooldown = 0f
        clearStreamTargets()
        shotsFired += k
        if (Stats.enabled) runStats.shotsFired += k
        if (stats.rapidChance > 0 && !rapidActive && rng.nextDouble() < 1.0 - (1.0 - stats.rapidChance).pow(k.toDouble())) rapidTimer = stats.rapidDuration
        // Every iteration finishes at least one target (or uses up the burst), so the mob count bounds the loop.
        var guard = mobs.size + 2
        while (k > 0L && guard-- > 0) {
            val target = pickTarget() ?: break
            val perShot = firestrikeDamage(effectiveDamage, target.x, target.y)
            val eff = perShot * (1 + target.rend) * chronoVulnerability(target) * watchfireMultiplierOn(target) * averageCritMultiplier()
            val needD = WaveRules.finiteSum(target.hp, target.shield) / eff.coerceAtLeast(1e-12)
            val need = if (needD.isNaN() || needD >= k.toDouble()) k else floor(needD).toLong() + 1
            val n = need.coerceIn(1L, k)
            k -= n
            hitBatch(target, perShot, n, DamageKind.TOWER)
            // Chain Barrage: extra targets get the same number of shots, scaled by its chance.
            val extra = if (stats.multishotChance >= 1.0) n else procEventsLong(stats.multishotChance, n)
            if (extra > 0L) {
                batchExclude.clear(); batchExclude += target
                repeat(stats.multishotTargets) {
                    val t = pickTarget(batchExclude) ?: return@repeat
                    batchExclude += t
                    hitBatch(t, firestrikeDamage(effectiveDamage, t.x, t.y), extra, DamageKind.MULTISHOT)
                }
            }
        }
        streamTimer = 0.1f
    }

    /** Expected crit multiplier per shot (crit chance may exceed 1, which means every shot crits). */
    private fun averageCritMultiplier(): Double {
        val p = stats.critChance.coerceIn(0.0, 1.0)
        val sc = stats.superCritChance.coerceIn(0.0, 1.0)
        return (1 - p) + p * (1 - sc) * stats.critFactor + p * sc * stats.critFactor * stats.superCritFactor
    }

    /** [procEvents] for Long shot counts; the result is capped at Int.MAX_VALUE procs. */
    private fun procEventsLong(chance: Double, shots: Long): Long {
        if (chance <= 0.0 || shots <= 0L) return 0L
        if (shots <= Int.MAX_VALUE) return procEvents(chance, shots.toInt()).toLong()
        val expected = chance * shots
        val whole = floor(expected)
        val r = whole + if (rng.nextDouble() < expected - whole) 1.0 else 0.0
        return r.coerceAtMost(shots.toDouble()).coerceAtMost(Int.MAX_VALUE.toDouble()).toLong()
    }

    private fun hitBatch(t: Mob, perShot: Double, n: Long, kind: DamageKind) {
        if (Stats.enabled) runStats.shotsAttempted += n
        val dmg = rollBatchLong(perShot, n)
        if (Stats.enabled && n > 1) runStats.shotsHit += n - 1   // hit() counts the first
        streamX = t.x; streamY = t.y
        recordStreamTarget(t)
        // hit() takes an Int shot count (used for proc scaling); procs are already capped long before that.
        hit(t, dmg, HitSource.TOWER, kind, rollCrit, n.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    /**
     * Batch damage for [n] shots. Up to [EXACT_BATCH_ROLLS] shots each crit is rolled individually (as before);
     * bigger bursts use the expected crit multiplier, so the work per tick stays constant however high the
     * fire rate is, while damage still counts every shot.
     */
    private fun rollBatchLong(base: Double, n: Long): Double {
        if (n <= EXACT_BATCH_ROLLS) return rollBatch(base, n.toInt())
        rollCrit = when {
            stats.critChance <= 0.0 -> 0
            stats.superCritChance > 0.0 -> 2
            else -> 1
        }
        return base * n * averageCritMultiplier()
    }

    /** Returns damage and crit level (0 none, 1 crit, 2 super crit). */
    fun rollDamage(base: Double): Pair<Double, Int> {
        if (rng.nextDouble() >= stats.critChance) return base to 0
        val c = base * stats.critFactor
        return if (rng.nextDouble() < stats.superCritChance) c * stats.superCritFactor to 2 else c to 1
    }

    private fun updateShots(dt: Float) {
        val sp = (stats.projectileSpeed * worldH).toFloat()
        for (s in shots) {
            val t = s.target
            if (t != null && t.alive) {
                val dx = t.x - s.x; val dy = t.y - s.y
                val d = len(dx, dy)
                if (d <= sp * dt + t.radius) {
                    if (inRange(t)) hit(t, s.damage, HitSource.TOWER, s.kind, s.crit)
                    s.alive = false; continue
                }
                s.vx = dx / d; s.vy = dy / d
            } else {
                s.target = null
                val mobCount = mobs.size
                for (mi in 0 until mobCount) {
                    val m = mobs[mi]
                    if (m.alive && inRange(m) && abs(m.x - s.x) < m.radius && abs(m.y - s.y) < m.radius) {
                        hit(m, s.damage, HitSource.TOWER, s.kind, s.crit); s.alive = false; break
                    }
                }
            }
            s.x += s.vx * sp * dt; s.y += s.vy * sp * dt
            val travelled = len(s.x - towerX, s.y - towerY)
            if (travelled > attackRange || s.y < -0.2f || s.y > worldH + 0.2f || s.x < -0.1f || s.x > 1.1f) s.alive = false
        }
        shots.removeAll { !it.alive }
    }

    private fun updateEnemyShots(dt: Float) {
        for (e in enemyShots) {
            e.x += e.vx * dt; e.y += e.vy * dt
            val ed = len(e.x - towerX, e.y - towerY)
            val hitWall = wallUp && ed <= wallRadius
            if (hitWall || ed < TOWER_RADIUS) { hurtTower(e.damage, e.piercing, e.source); e.alive = false }
            else if (e.y > worldH + 0.1f || e.y < -0.2f || e.x < -0.2f || e.x > 1.2f) e.alive = false
        }
        enemyShots.removeAll { !it.alive }
    }

    /** Damage kinds dealt by the ancients (Heirlooms' Super Crit / Ancient Damage bonus applies to these). */
    private val ANCIENT_DAMAGE_KINDS = setOf(
        DamageKind.EMBER_VORTEX, DamageKind.INFERNO_RING, DamageKind.FIRECHAIN, DamageKind.INNER_LAND_MINES,
        DamageKind.SMART_MISSILES, DamageKind.HIVE,
    )

    /** [shots] > 1 means [dmg] is the sum of that many tower shots (batched fire): per-shot procs scale with it. */
    private val ancientKinds = setOf(
        DamageKind.EMBER_TOWER, DamageKind.EMBER_VORTEX, DamageKind.INFERNO_RING, DamageKind.LIGHTHOUSE,
        DamageKind.FIRECHAIN, DamageKind.SMART_MISSILES, DamageKind.INNER_LAND_MINES,
        DamageKind.MAGMA_POOL, DamageKind.ASHFALL, DamageKind.HIVE,
    )

    /** Runes damage multipliers for a hit on [m]: Cataclysm (bosses / elites), Incineration (ancients and Burn). */
    private fun runeHitMultiplier(m: Mob, kind: DamageKind): Double {
        val b = runeBonuses
        var mult = 1.0
        if (b.cataclysm != 1.0 && (m.isBoss || m.look.shape.tier == MobTier.ENDGAME)) mult *= b.cataclysm
        if (b.incineration != 1.0 && (kind == DamageKind.BURN || kind in ancientKinds)) mult *= b.incineration
        return mult
    }

    /** Rune of Hellfire: every 5th hit on a boss sets off a Hellfire burst that splashes nearby enemies. */
    private fun hellfireBurst(m: Mob) {
        val b = runeBonuses
        if (b.hellfire <= 0.0 || !m.isBoss) return
        hellfireHits++
        if (hellfireHits % 5 != 0) return
        val burst = stats.damage * b.hellfire
        val radius = 0.25f
        addFx(Fx(FxKind.NOVA, m.x, m.y, radius, 0f, 0.3f))
        val mobCount = mobs.size
        val targets = ArrayList<Mob>()
        for (i in 0 until mobCount) { val o = mobs[i]; if (o.alive && within(o.x - m.x, o.y - m.y, radius + o.radius)) targets += o }
        for (o in targets) if (o.alive) hit(o, burst, HitSource.OTHER, DamageKind.OTHER)
    }

    fun hit(m: Mob, dmg: Double, source: HitSource = HitSource.OTHER, kind: DamageKind = DamageKind.OTHER, crit: Int = 0, shots: Int = 1) {
        if (!m.alive) return
        var d = dmg * (1 + m.rend) * chronoVulnerability(m) * watchfireMultiplierOn(m)
        // Heirlooms: Super Crit / Ancient Damage heirlooms also raise ancient damage.
        if (stats.heirloomAncientMult != 1.0 && kind in ANCIENT_DAMAGE_KINDS) d *= stats.heirloomAncientMult
        d *= runeHitMultiplier(m, kind)
        // Magma Pool: tower hits (and their bounces) on enemies standing in the lava deal x Damage, and x1.5 more with Magma Pool+.
        if (source == HitSource.TOWER || source == HitSource.BOUNCE) d *= magmaAmplify(m)
        val truePct = if (source == HitSource.TOWER || source == HitSource.BOUNCE) stats.trueDamage.coerceIn(0.0, 1.0) else 0.0
        val bypass = d * truePct
        var rest = d - bypass
        val remaining = WaveRules.finiteSum(m.hp, m.shield)
        val dealt = minOf(d, remaining)
        val over = (d - remaining).coerceAtLeast(0.0)
        if (Stats.enabled) {
            runStats.recordHit(dealt, over, kind, crit, bypass, time)
            if (kind == DamageKind.TOWER || kind == DamageKind.MULTISHOT) runStats.shotsHit++
        }
        if (m.shield > 0 && rest > 0) { val a = minOf(m.shield, rest); m.shield -= a; rest -= a }
        m.hp -= rest + bypass
        m.hitFlash = 0.06f
        if (source != HitSource.OTHER) {
            if (stats.rendPerHit > 0) {
                val add = minOf(stats.rendPerHit * shots, stats.rendMax - m.rend)
                m.rend = minOf(stats.rendMax, m.rend + stats.rendPerHit * shots)
                runStats.armorShredded += add
            }
            if (stats.lifesteal > 0) {
                val h = dealt * stats.lifesteal * ENEMY_DAMAGE_SCALE
                val room = maxHealth - health
                val gain = minOf(room, h).coerceAtLeast(0.0)
                health += gain
                runStats.healDrain = WaveRules.finiteSum(runStats.healDrain, gain)
            }
            val repulseChance = repulseChanceAtWave()
            if (repulseChance > 0 && m.hp > 0 && rng.nextDouble() < (if (shots == 1) repulseChance else 1.0 - (1.0 - repulseChance).pow(shots)) &&
                !repulseNegated(m)
            ) knockBack(m, (stats.knockbackForce * repulseMomentumMassScale(m)).toFloat())
            if (stats.burnDps > 0 && stats.burnDuration > 0f) {
                m.burnDps = stats.burnDps * stats.damage
                m.burnLeft = stats.burnDuration
            }
        }
        if (m.hp <= 0) kill(m) else if (source != HitSource.OTHER) hellfireBurst(m)
        if (shots == 1) {
            if (source == HitSource.TOWER && stats.bounceChance > 0 && rng.nextDouble() < stats.bounceChance) bounce(m, dmg)
            if (source == HitSource.TOWER) chainLightning(m)
        } else if (source == HitSource.TOWER) {
            val per = dmg / shots
            val bounces = procEvents(stats.bounceChance, shots)
            if (bounces > 0) bounce(m, per * bounces)
            chainLightning(m, shots)
        }
        // Splash is numerical only (no particles/rings). Does not chain.
        val splashEvents = when {
            !(source == HitSource.TOWER || source == HitSource.BOUNCE) || stats.splashChance <= 0 -> 0
            shots == 1 -> if (rng.nextDouble() < stats.splashChance) 1 else 0
            else -> procEvents(stats.splashChance, shots)
        }
        if ((source == HitSource.TOWER || source == HitSource.BOUNCE) && stats.splashChance > 0 &&
            splashEvents > 0 && stats.splashPortion > 0) {
            val r = stats.splashRadius
            val splash = dmg / shots * splashEvents * stats.splashPortion
            // Snapshot by index: a splash kill can split a mob, which adds children to [mobs] (was a ConcurrentModificationException).
            val mobCount = mobs.size
            for (oi in 0 until mobCount) {
                val o = mobs[oi]
                if (o.alive && o !== m && within(o.x - m.x, o.y - m.y, r + o.radius)) {
                    runStats.splashHits++; hit(o, splash, HitSource.OTHER, DamageKind.SPLASH)
                }
            }
        }
    }

    /**
     * Elite Repulse negation, rolled once per Repulse push event (after the Repulse chance procs, so a batched
     * burst above 60 shots/s is one event and the elite still shrugs off its tier share). Only the Repulse
     * upgrade's pushes are affected; Pulse and other knockBack callers are not.
     */
    /** Repulse chance against mobs at the current wave: eroded Workshop part plus the full Research bonus. */
    fun repulseChanceAtWave(): Double =
        (stats.knockbackWorkshopChance * WaveRules.repulseWorkshopShare(wave) + stats.knockbackResearchBonus).coerceIn(0.0, 1.0)

    internal fun repulseNegated(m: Mob): Boolean {
        if (m.isBoss) return false
        val negate = m.profile.eliteTier.repulseNegateChance
        return negate > 0.0 && rng.nextDouble() < negate
    }

    /** Momentum + mass multiplier on a Repulse push for [m] at the current wave (Dec 23, 2026). */
    internal fun repulseMomentumMassScale(m: Mob): Double =
        MomentumMass.repulsePushScale(wave, m.momentumSpawnWave, m.look.shape, m.isBoss)

    /** Momentum forward-speed multiplier for [m] at the current wave: +3% per wave alive, capped at 3x. */
    internal fun momentumSpeedFactor(m: Mob): Float =
        MomentumMass.momentumSpeedFactor(MomentumMass.wavesAlive(wave, m.momentumSpawnWave)).toFloat()

    /** Pushes [m] away from the tower. The Repulse hit path passes a force already scaled by Momentum and mass. */
    internal fun knockBack(m: Mob, force: Float) {
        if (ccImmune(m)) return
        if (Stats.enabled) runStats.r4.knockbacks++
        // Repulse pushes the mob straight away from the tower.
        val dx = m.x - towerX; val dy = m.y - towerY; val d = len(dx, dy)
        val push = if (m.isBoss) force * 0.2f else force
        if (d > 1e-4f) { m.x += dx / d * push; m.y += dy / d * push } else m.y -= push
        m.engaged = false
    }

    // Ricochet / Firechain scratch marks: a mob already struck in the current chain carries that chain's stamp.
    // Each chain takes a new stamp, so nothing is cleared between chains and no per-jump list is built.
    private var bounceStamp = 0
    private var chainStamp = 0

    /**
     * Nearest live mob to ([px], [py]) strictly closer than [range] that is not yet stamped with [stamp]
     * ([bounce] selects the Ricochet stamp, otherwise the Firechain stamp). One pass, no allocation.
     * Same choice as the old "filter then minByOrNull": on equal distances the earlier mob in [mobs] wins.
     */
    private fun nearestUnstamped(px: Float, py: Float, range: Float, stamp: Int, bounce: Boolean): Mob? {
        var best: Mob? = null
        var bestD = Float.POSITIVE_INFINITY
        val list = mobs
        for (i in list.indices) {
            val o = list[i]
            if (!o.alive) continue
            if ((if (bounce) o.bounceMark else o.chainMark) == stamp) continue
            val d = len2(o.x - px, o.y - py)
            if (d < range * range && (best == null || d < bestD)) { best = o; bestD = d }
        }
        return best
    }

    private fun bounce(from: Mob, dmg: Double) {
        var px = from.x; var py = from.y
        if (bounceStamp == Int.MAX_VALUE) { bounceStamp = 0; for (o in mobs) o.bounceMark = 0 }
        val stamp = ++bounceStamp
        from.bounceMark = stamp
        repeat(stats.bounces) {
            val next = nearestUnstamped(px, py, stats.bounceRange, stamp, bounce = true) ?: return
            addFx(Fx(FxKind.CHAIN, px, py, next.x, next.y, 0.2f))
            next.bounceMark = stamp; px = next.x; py = next.y
            runStats.ricochetHops++; hit(next, dmg, HitSource.BOUNCE, DamageKind.BOUNCE)
        }
    }

    /**
     * Base Ember drop table (Dec 26, 2026), before multipliers: Trooper 1 at 20%, Scout / Crusher 1, Archer / Cleric 2,
     * Elites 4, Legendaries 5, Boss 10. Scaled by the wave bounty scale as before, so later waves pay more.
     * The drop never depends on owning an Ember Multiplier: with none, the multipliers are x1 and the base still pays.
     */
    private fun baseEmberDrop(m: Mob): Double {
        val child = if (m.isChild) 0.3 else 1.0
        val r = m.roster
        if (r == null) return WaveRules.bountyScale(wave) * (if (m.isBoss) RosterMob.BOSS.baseEmber else 1.0) * child
        if (r.dropChance < 1.0 && rng.nextDouble() >= r.dropChance) return 0.0
        return WaveRules.bountyScale(wave) * r.baseEmber * child
    }

    private fun kill(m: Mob) {
        m.alive = false
        kills++
        if (Stats.enabled) {
            runStats.kills++
            runStats.waveKills++
            runStats.killsByShape[m.look.shape.ordinal]++
            runStats.noteKillStreakOnKill()
            if (m.isChild) runStats.childrenKilled++
            if (m.look.shape.tier == MobTier.ENDGAME) runStats.elitesKilled++
            save.lifetime.noteCodexKill(m.look.shape, wave)
        }
        val src = if (m.isBoss) EmberSource.BOSSES else EmberSource.KILLS
        var lootEmber = earnEmber(baseEmberDrop(m), src)
        // Lean v1.0 launch: every mob kill drops Ember Tokens (saved when the run banks its Ember).
        runEmberTokens += LaunchConfig.EMBER_TOKENS_PER_MOB
        var lootCash = earnCash(m.cash)
        // Rune of Spoils: bonus Tribute and Ember on kills. Rune of Fortune: chance of Critical Ember (kill Ember again).
        if (runeBonuses.spoils != 1.0) {
            val e = lootEmber * (runeBonuses.spoils - 1.0); val c = lootCash * (runeBonuses.spoils - 1.0)
            if (e > 0.0 && e.isFinite()) { runEmber += e; runStats.emberEarned += e; lootEmber += e }
            if (c > 0.0 && c.isFinite()) { cash += c; runStats.cashEarned += c; lootCash += c }
        }
        if (runeBonuses.fortuneChance > 0.0 && lootEmber > 0.0 && rng.nextDouble() < runeBonuses.fortuneChance) {
            runEmber += lootEmber; runStats.emberEarned += lootEmber; lootEmber += lootEmber
        }
        // Magma Pool: while the lava is on the field, mob kills pay Ember x Ember Multiplier (x1.0 .. x4.0) and +25% Tribute.
        if (swampTimer > 0f && has(Ancient.MAGMA_POOL)) {
            val emberBonus = lootEmber * (uv(Ancient.MAGMA_POOL, 3).coerceAtLeast(1.0) - 1.0)
            if (emberBonus > 0.0 && emberBonus.isFinite()) { runEmber += emberBonus; runStats.emberEarned += emberBonus; lootEmber += emberBonus }
            val cashBonus = lootCash * (Ancients.MAGMA_TRIBUTE_BONUS - 1.0)
            if (cashBonus > 0.0 && cashBonus.isFinite()) { cash += cashBonus; runStats.cashEarned += cashBonus; lootCash += cashBonus }
        }
        // Requisition: while active, every mob death pays extra cash so the death pays x Cash Siphon in total.
        if (requisitionTimer > 0f) {
            val siphon = 1.0 + (uv(Ancient.REQUISITION, 0).coerceAtLeast(1.0) - 1.0) * blessingEffects.requisitionSiphonMult
            val bonus = lootCash * (siphon - 1.0)
            if (bonus > 0.0 && bonus.isFinite()) { cash += bonus; runStats.cashEarned += bonus; requisitionCash += bonus }
            requisitionDeaths++
            if (ancients.plus(Ancient.REQUISITION) && requisitionDeaths % Ancients.REQUISITION_BURST_EVERY == 0) {
                val burst = lootCash * siphon
                if (burst > 0.0 && burst.isFinite()) { cash += burst; runStats.cashEarned += burst; requisitionCash += burst }
                addFx(Fx(FxKind.SIPHON, m.x, m.y, towerX, towerY, 0.6f, 1))
            }
            addFx(Fx(FxKind.SIPHON, m.x, m.y, towerX, towerY, 0.45f))
        }
        // Ember Tower+: every kill during the effect pays +100% of its base Ember
        if (goldenTimer > 0f && ancients.plus(Ancient.EMBER_TOWER)) lootEmber += earnEmber(baseEmberDrop(m), src)
        if (stats.chargeDropChance > 0 && rng.nextDouble() < stats.chargeDropChance && mines.size < MAX_MINES) {
            mines += Mine(m.x, m.y)
        }
        if (m.isBoss && stats.bossParcelChance > 0 && rng.nextDouble() < stats.bossParcelChance) {
            // 1.3.63: boss ashdrops heal at least the 10% floor (works with Rekindle at 0); past L80 they heal more.
            val heal = minOf(maxOf(stats.recoveryAmount, stats.parcelHealFloor), stats.maxRecovery) * stats.bossParcelMult * maxHealth
            if (heal > 0) {
                val gain = minOf(maxHealth - health, heal).coerceAtLeast(0.0)
                health += gain; runStats.parcels++; runStats.healParcels += gain
            }
        }
        if (isRoster(m, RosterMob.DETONATOR)) detonate(m, contact = m.engaged)
        addFx(Fx(FxKind.POP, m.x, m.y, m.radius, 0f, 0.25f, MobPalette.of(if (m.isBoss) MobShape.SPIRAL else m.look.shape)))
        if (m.isBoss) {
            bossAlive = mobs.any { it.alive && it.isBoss }
            runDiamonds += 1 + wave / 50
            runStats.diamondsEarned += 1 + wave / 50
            lootEmber += earnEmber((1 + wave / 20).toDouble(), EmberSource.BOSSES)
            bossKills++
            LiveProgress.bossFelled(save)
            m.bossRec?.let { rec ->
                runStats.r4.bossKilled(rec, time)
                if (rec.extra) runStats.r4.extraLoot(lootEmber, (1 + wave / 50).toLong(), lootCash)
            }
            runStats.bossesKilled++
            if (runStats.bossSpawnTime >= 0f) {
                val t = (time - runStats.bossSpawnTime).toDouble()
                if (t < runStats.fastestBossSec) runStats.fastestBossSec = t
            }
            stoneEvents += GameEvent.BossKill(stage)
        }
        if (m.profile.splits && !m.isChild && mobs.size + 2 <= liveMobCap) {
            for (s in listOf(-1, 1)) {
                val c = spawnMob(m.look.shape, (m.x + s * 0.04f).coerceIn(0.05f, 0.95f), m.y, child = true)
                // Split children carry the parent's spawn wave, so splitting does not reset Momentum.
                if (m.momentumSpawnWave > 0) c.inheritedSpawnWave = m.momentumSpawnWave
                c.spawnX = c.x; c.spawnY = c.y
            }
        }
    }

    // ------------------------------------------------------------------ shield-tab defenses
    fun orbPosition(i: Int): Pair<Float, Float> {
        val a = time * stats.orbSpeed + i * (2 * Math.PI.toFloat() / stats.orbs.coerceAtLeast(1))
        return (towerX + cos(a) * ORBIT_RADIUS) to (towerY + sin(a) * ORBIT_RADIUS)
    }

    private fun updateDefenses(dt: Float) {
        // Wall rebuild / regen
        if (stats.wallMaxHp > 0) {
            if (wallHp <= 0) {
                wallDownTimer -= dt
                if (wallDownTimer <= 0) { wallHp = stats.wallMaxHp; if (Stats.enabled) runStats.r4.wallRebuilds++ }
            } else if (wallHp < stats.wallMaxHp) {
                wallHp = minOf(stats.wallMaxHp, wallHp + stats.wallMaxHp * stats.wallRegenPerSec * dt)
            }
        }
        // Orbs
        for (i in 0 until stats.orbs) {
            val (ox, oy) = orbPosition(i)
            val mobCount = mobs.size
            for (mi in 0 until mobCount) {
                val m = mobs[mi]
                if (m.alive && m.orbCooldown <= 0 && within(m.x - ox, m.y - oy, m.radius + ORB_RADIUS)) {
                m.orbCooldown = 0.4f; if (Stats.enabled) runStats.r4.orbHits++
                hit(m, stats.orbDamage, HitSource.OTHER, DamageKind.SATELLITE)
                }
            }
        }
        // Shockwave
        if (stats.shockPeriod > 0) {
            shockTimer -= dt
            if (shockTimer <= 0) {
                // Same set and order as the old filter snapshot (split children are appended past mobCount).
                val near = scratchMobs
                near.clear()
                val mobCount = mobs.size
                for (mi in 0 until mobCount) {
                    val m = mobs[mi]
                    if (m.alive && within(m.x - towerX, m.y - towerY, stats.shockRadius + m.radius)) near += m
                }
                if (near.isNotEmpty()) {
                    shockTimer = stats.shockPeriod.toFloat()
                    addFx(Fx(FxKind.SHOCK, towerX, towerY, stats.shockRadius, 0f, 0.4f))
                    for (ni in near.indices) { val m = near[ni]; hit(m, stats.shockDamage, HitSource.OTHER, DamageKind.PULSE); if (m.alive) knockBack(m, 0.06f) }
                } else shockTimer = 0f
            }
        }
        // Land mines
        if (stats.mineInterval > 0) {
            mineTimer -= dt
            if (mineTimer <= 0) {
                mineTimer = stats.mineInterval.toFloat()
                if (mines.size < MAX_MINES) mines += Mine(0.1f + rng.nextFloat() * 0.8f, worldH * (0.35f + rng.nextFloat() * 0.3f))
            }
            val mineCount = mines.size   // snapshot by index: a kill inside this loop can lay a new mine
            for (mineIdx in 0 until mineCount) {
                val mine = mines[mineIdx]
                if (!mine.alive) continue
                var triggered = false
                for (mi in mobs.indices) { val m = mobs[mi]; if (m.alive && within(m.x - mine.x, m.y - mine.y, m.radius + MINE_RADIUS)) { triggered = true; break } }
                if (triggered) {
                    mine.alive = false
                    if (Stats.enabled) runStats.r4.minesTriggered++
                    addFx(Fx(FxKind.NOVA, mine.x, mine.y, stats.mineRadius, 0f, 0.3f))
                    val hitList = scratchMobs
                    hitList.clear()
                    val mobCount = mobs.size
                    for (mi in 0 until mobCount) { val m = mobs[mi]; if (m.alive && within(m.x - mine.x, m.y - mine.y, stats.mineRadius + m.radius)) hitList += m }
                    for (hi in hitList.indices) hit(hitList[hi], stats.mineDamage, HitSource.OTHER, DamageKind.CHARGE)
                }
            }
        }
    }

    // ------------------------------------------------------------------ ancients (Mithril)
    /** Management override: Ancients force-enabled for this run (stats at the save's levels). */
    private val debugUnlocked = HashSet<Ancient>()
    fun has(u: Ancient) = ancients.has(u) || u in debugUnlocked
    private fun uv(u: Ancient, i: Int) = ancients.v(u, i)

    /** Cooldown of a cooldown-based Ancient (null for the always-on Watchfire and per-hit Firechain). */
    fun cooldownOf(u: Ancient): Float? = when (u) {
        Ancient.EMBER_TOWER, Ancient.EMBER_VORTEX, Ancient.INFERNO_RING, Ancient.ASHFALL,
        Ancient.SMART_MISSILES, Ancient.INNER_LAND_MINES -> uv(u, 2).toFloat()
        Ancient.MAGMA_POOL -> ancients.magmaCooldown.toFloat()   // Mithril Cooldown minus Magma Pool Cooldown Research (min 10 s)
        Ancient.REQUISITION, Ancient.HIVE -> Ancients.effectiveCooldown(save, u).toFloat()
        Ancient.LIGHTHOUSE, Ancient.FIRECHAIN -> null
    }

    /** Uptime of one activation of Requisition / Hive (Mithril Duration + Research Bay Duration Research). */
    fun longHaulDuration(u: Ancient) = Ancients.effectiveDuration(save, u).toFloat()

    /** Seconds of Requisition / Hive uptime left. */
    fun activeLeft(u: Ancient) = when (u) {
        Ancient.REQUISITION -> requisitionTimer
        Ancient.HIVE -> hiveTimer
        else -> 0f
    }

    /** Hive drones per activation at the current Drones level (2 at L0 .. 20 at L18). */
    val hiveDroneCount: Int get() = (Math.round(uv(Ancient.HIVE, 0)).toInt().coerceIn(Ancients.HIVE_MIN_DRONES, Ancients.HIVE_MAX_DRONES) + blessingEffects.hiveExtraDrones).coerceAtMost(Ancients.HIVE_MAX_DRONES + 2)

    /** Ancient uptime, O(1) per Ancient per step (mines check stops at the first live one). */
    private fun noteUwUptime(dt: Float) {
        val a = runStats.r4.uwActiveSec
        for (u in Ancient.entries) {
            if (!ancients.has(u)) continue
            val on = when (u) {
                Ancient.EMBER_TOWER -> goldenTimer > 0f
                Ancient.EMBER_VORTEX -> blackHoleTimer > 0f
                Ancient.INFERNO_RING -> deathWaves.isNotEmpty() || pendingDeathWaves > 0
                Ancient.LIGHTHOUSE -> true          // always-on sweeping lights
                Ancient.ASHFALL -> chronoTimer > 0f
                Ancient.FIRECHAIN -> true     // passive on every tower hit
                Ancient.SMART_MISSILES -> missiles.isNotEmpty()
                Ancient.INNER_LAND_MINES -> uwMines.any { it.alive }
                Ancient.MAGMA_POOL -> swampTimer > 0f
                Ancient.REQUISITION -> requisitionTimer > 0f
                Ancient.HIVE -> hiveTimer > 0f
            }
            if (on) a[u.ordinal] += dt
        }
    }

    fun goldenMult(): Double {
        if (goldenTimer <= 0f) return 1.0
        val m = uv(Ancient.EMBER_TOWER, 0)
        return 1.0 + (m - 1.0) * blessingEffects.emberTowerBonusMult   // Blessings: Ember Tower Blessing
    }

    /**
     * Top edge (world y) of a band covering [coverage] of the field, measured upward from the tower line
     * (the field runs from y = 0 at the top to the tower line at towerY). Coverage 1 reaches the top edge.
     */
    fun bandTop(coverage: Double): Float = (towerY * (1.0 - coverage.coerceIn(0.0, 1.0))).toFloat()
    /** Ashfall coverage of the field: Coverage stat (20% .. 60%) plus Ashfall Coverage Research, up to 85%. */
    val ashfallCoverage: Double get() = ancients.ashfallCoverage.coerceIn(0.0, Ancients.ASHFALL_MAX_COVERAGE)
    /** Magma Pool lava coverage of the field: 35% at Damage L0 rising evenly to 85% at Damage L30. */
    val magmaCoverage: Double get() = (Ancients.magmaCoverage(ancients.magmaDamageLevel) + blessingEffects.magmaCoverageBonus).coerceAtMost(1.0)
    val ashfallBandTop: Float get() = bandTop(ashfallCoverage)
    val magmaBandTop: Float get() = bandTop(magmaCoverage)
    private fun inBand(m: Mob, top: Float) = m.y + m.radius >= top && m.y - m.radius <= towerY + TOWER_RADIUS * 4f

    private fun inChrono(m: Mob) = chronoTimer > 0f && inBand(m, ashfallBandTop)
    private fun inSwamp(m: Mob) = swampTimer > 0f && inBand(m, magmaBandTop)
    /** Test / view hook: is [m] inside the active Ashfall band? */
    fun inAshfall(m: Mob) = inChrono(m)
    /** Test / view hook: is [m] inside the active Magma Pool lava? */
    fun inMagmaPool(m: Mob) = inSwamp(m)
    /** Magma Pool damage multiplier on tower hits inside the lava (x1 outside it or while inactive); Magma Pool+ adds x1.5. */
    fun magmaAmplify(m: Mob): Double {
        if (!inSwamp(m)) return 1.0
        val mult = uv(Ancient.MAGMA_POOL, 0).coerceAtLeast(1.0)
        val withPlus = if (ancients.plus(Ancient.MAGMA_POOL)) mult * 1.5 else mult
        return withPlus * blessingEffects.magmaDamageMult
    }
    /** Ashfall slows enemies inside its covered band. */
    fun slowFactor(m: Mob): Float {
        if (ccImmune(m)) return 1f
        var f = 1f
        // Rune of Mire: every enemy moves slower.
        if (runeBonuses.enemySlow > 0.0) f *= (1.0 - runeBonuses.enemySlow).coerceAtLeast(0.2).toFloat()
        if (inChrono(m)) f *= (1 - (uv(Ancient.ASHFALL, 1) * blessingEffects.ashfallSlowMult).coerceAtMost(0.95)).toFloat()
        return f
    }
    /** Ashfall+: enemies in the covered band take +50% damage. */
    private fun chronoVulnerability(m: Mob) = (if (inChrono(m) && ancients.plus(Ancient.ASHFALL)) 1.5 else 1.0) * (if (inChrono(m)) blessingEffects.ashfallDamageMult else 1.0)

    // ---- Watchfire: sweeping cones from the tower (1–4 lights; overlapping stacks multiplicatively)
    private val LIGHT_SPEEDS = floatArrayOf(0.80f, 0.58f, -0.72f, 1.05f)
    val watchfireLights: Int get() = if (has(Ancient.LIGHTHOUSE)) uv(Ancient.LIGHTHOUSE, 2).toInt().coerceIn(1, Ancient.MAX_LIGHTS) else 0
    val watchfireConverged: Boolean get() = save.level(ResearchProject.WATCHFIRE_CONVERGENCE) > 0
    /** Shared per-cone damage multiplier (x1.5 at L0 … x5 at max). */
    val watchfireMult: Double get() = if (has(Ancient.LIGHTHOUSE)) uv(Ancient.LIGHTHOUSE, 0) * blessingEffects.watchfireMultBonus else 1.0
    /** Cone width in degrees, including Watchfire+ and Convergence (360°). */
    val watchfireAngleDeg: Double get() {
        if (!has(Ancient.LIGHTHOUSE)) return 0.0
        if (watchfireConverged) return 360.0
        val bonus = if (ancients.plus(Ancient.LIGHTHOUSE)) Ancient.PLUS_ANGLE_BONUS else 0.0
        return ((uv(Ancient.LIGHTHOUSE, 1) + bonus) * blessingEffects.watchfireAngleMult).coerceIn(0.0, 360.0)
    }
    /** Direction (radians, 0 = up) of light [i]. Lights are evenly spaced and sweep at different speeds. */
    fun lightDirection(i: Int): Float {
        val n = watchfireLights.coerceAtLeast(1)
        return time * LIGHT_SPEEDS[i % LIGHT_SPEEDS.size] + i * (2 * Math.PI.toFloat() / n)
    }
    fun conesCovering(m: Mob): Int {
        val n = watchfireLights
        if (n == 0) return 0
        val ang = watchfireAngleDeg
        if (ang >= 360.0 - 1e-9) return n
        val half = Math.toRadians(ang / 2).toFloat()
        val a = kotlin.math.atan2(m.x - towerX, towerY - m.y)   // 0 = straight up
        var k = 0
        for (i in 0 until n) {
            var d = (a - lightDirection(i)) % (2 * Math.PI.toFloat())
            if (d > Math.PI) d -= 2 * Math.PI.toFloat(); if (d < -Math.PI) d += 2 * Math.PI.toFloat()
            if (abs(d) <= half) k++
        }
        return k
    }
    /** Watchfire multiplier on [m] (x1 when unlit). Overlapping cones stack as mult^k. */
    fun watchfireMultiplierOn(m: Mob) = Ancients.watchfireMultiplier(watchfireMult, conesCovering(m))

    // ---- Firechain: chance per tower hit
    private fun chainLightning(from: Mob, shots: Int = 1) {
        if (!has(Ancient.FIRECHAIN)) return
        val plus = ancients.plus(Ancient.FIRECHAIN)
        val chance = uv(Ancient.FIRECHAIN, 2) + if (plus) 0.10 else 0.0
        val events = if (shots == 1) (if (rng.nextDouble() < chance) 1 else 0) else procEvents(chance, shots)
        if (events == 0) return
        val dmg = effectiveDamage * uv(Ancient.FIRECHAIN, 0) * (if (plus) 2.0 else 1.0) * blessingEffects.firechainDamageMult * events
        var px = from.x; var py = from.y
        if (chainStamp == Int.MAX_VALUE) { chainStamp = 0; for (o in mobs) o.chainMark = 0 }
        val stamp = ++chainStamp
        from.chainMark = stamp
        repeat(uv(Ancient.FIRECHAIN, 1).toInt() + blessingEffects.firechainExtraTargets) {
            val next = nearestUnstamped(px, py, CHAIN_RANGE, stamp, bounce = false) ?: return
            addFx(Fx(FxKind.FIRECHAIN, px, py, next.x, next.y, 0.32f))
            next.chainMark = stamp; px = next.x; py = next.y
            hit(next, dmg, HitSource.OTHER, DamageKind.FIRECHAIN)
        }
    }

    private fun updateAncients(dt: Float) {
        if (goldenTimer > 0) goldenTimer -= dt
        if (chronoTimer > 0) chronoTimer -= dt
        if (requisitionTimer > 0) requisitionTimer = (requisitionTimer - dt).coerceAtLeast(0f)
        updateHive(dt)
        var anyMob = false
        for (mi in mobs.indices) { val m = mobs[mi]; if (m.alive && onField(m)) { anyMob = true; break } }
        for (uw in ancients.unlocked) {
            if (uw.isRetired) continue
            val full = cooldownOf(uw) ?: continue
            val cd = (uwCooldown[uw] ?: 0f) - dt
            uwCooldown[uw] = cd
            if (cd > 0f || !anyMob) continue
            if (trigger(uw)) uwCooldown[uw] = full
        }
        // Watchfire is always-on: it multiplies damage in hit(); no own damage tick.
        // Ember Vortex: pull to the point and crush
        if (blackHoleTimer > 0) {
            blackHoleTimer -= dt
            val r = (uv(Ancient.EMBER_VORTEX, 0) * blessingEffects.vortexRadiusMult).toFloat()
            val plus = ancients.plus(Ancient.EMBER_VORTEX)
            val mobCount = mobs.size
            for (mi in 0 until mobCount) {
                val m = mobs[mi]
                if (!m.alive || (m.isBoss && !plus)) continue
                if (ccImmune(m)) {
                    // Unstoppable March: held by nothing, but still takes the vortex damage.
                    hit(m, effectiveDamage * EMBER_VORTEX_DPS * (if (plus) 5.0 else 1.0) * blessingEffects.vortexDamageMult * dt, HitSource.OTHER, DamageKind.EMBER_VORTEX)
                    continue
                }
                val dx = blackHoleX - m.x; val dy = blackHoleY - m.y; val d = len(dx, dy)
                if (d > r + m.radius) continue
                if (d > 0.005f) { val pull = minOf(d, EMBER_VORTEX_PULL * dt); m.x += dx / d * pull; m.y += dy / d * pull }
                m.engaged = false
                hit(m, effectiveDamage * EMBER_VORTEX_DPS * (if (plus) 5.0 else 1.0) * blessingEffects.vortexDamageMult * dt, HitSource.OTHER, DamageKind.EMBER_VORTEX)
            }
        }
        // Inferno Ring
        if (pendingDeathWaves > 0) {
            deathWaveDelay -= dt
            if (deathWaveDelay <= 0f) { deathWaves += DeathWave(TOWER_RADIUS, 0.0); pendingDeathWaves--; deathWaveDelay = INFERNO_RING_SPACING }
        }
        for (w in deathWaves) {
            // Inferno Ring is an expanding ring centred on the tower (it used to sweep up the lane).
            w.r += INFERNO_RING_SPEED * worldH * dt
            val dmg = effectiveDamage * uv(Ancient.INFERNO_RING, 0) * blessingEffects.infernoDamageMult
            val mobCount = mobs.size
            for (mi in 0 until mobCount) {
              val m = mobs[mi]
              if (m.alive && m !in w.hit && abs(distToTower(m) - w.r) < m.radius + 0.02f) {
                w.hit += m
                hit(m, dmg + w.stored, HitSource.OTHER, DamageKind.INFERNO_RING)
                if (!m.alive) w.stored = minOf(Ancients.MAX_MULT, w.stored + m.maxHp * INFERNO_RING_STORE * (if (ancients.plus(Ancient.INFERNO_RING)) 3.0 else 1.0))
            }
            }
            if (w.r > len(1f, worldH) + 0.1f) w.alive = false
        }
        deathWaves.removeAll { !it.alive }
        // Ember Seekers
        val msp = MISSILE_SPEED * worldH
        for (ms in missiles) {
            val t = ms.target?.takeIf { it.alive } ?: nearestAlive(ms.x, ms.y)
            ms.target = t
            if (t == null) { ms.alive = false; continue }
            val dx = t.x - ms.x; val dy = t.y - ms.y; val d = len(dx, dy)
            if (d <= msp * dt + t.radius) {
                ms.alive = false
                if (ancients.plus(Ancient.SMART_MISSILES)) {
                    addFx(Fx(FxKind.NOVA, t.x, t.y, MISSILE_SPLASH, 0f, 0.25f))
                    val hitList = scratchMobs
                    hitList.clear()
                    val mobCount = mobs.size
                    for (mi in 0 until mobCount) { val m = mobs[mi]; if (m.alive && within(m.x - t.x, m.y - t.y, MISSILE_SPLASH + m.radius)) hitList += m }
                    for (hi in hitList.indices) hit(hitList[hi], ms.damage, HitSource.OTHER, DamageKind.SMART_MISSILES)
                } else hit(t, ms.damage, HitSource.OTHER, DamageKind.SMART_MISSILES)
                continue
            }
            ms.vx = dx / d; ms.vy = dy / d
            ms.x += ms.vx * msp * dt; ms.y += ms.vy * msp * dt
        }
        missiles.removeAll { !it.alive }
        // Cinder Traps
        for (mine in uwMines) {
            if (!mine.alive) continue
            var trig: Mob? = null
            for (mi in mobs.indices) { val m = mobs[mi]; if (m.alive && within(m.x - mine.x, m.y - mine.y, UW_MINE_RADIUS + m.radius)) { trig = m; break } }
            if (trig == null) continue
            if (Stats.enabled) runStats.r4.minesTriggered++
            addFx(Fx(FxKind.NOVA, mine.x, mine.y, UW_MINE_SPLASH, 0f, 0.3f))
            val dmg = effectiveDamage * uv(Ancient.INNER_LAND_MINES, 0)
            val hitList = scratchMobs
            hitList.clear()
            val uwCount = mobs.size
            for (mi in 0 until uwCount) { val m = mobs[mi]; if (m.alive && within(m.x - mine.x, m.y - mine.y, UW_MINE_SPLASH + m.radius)) hitList += m }
            for (hi in hitList.indices) hit(hitList[hi], dmg, HitSource.OTHER, DamageKind.INNER_LAND_MINES)
            if (trig.alive) knockBack(trig, 0.02f)
            if (--mine.charges <= 0) mine.alive = false
        }
        uwMines.removeAll { !it.alive }
        // Magma Pool: no passive ticks any more; the lava amplifies tower hits on enemies inside it (see hit()).
        if (swampTimer > 0) {
            swampTimer -= dt
        }
    }

    // ------------------------------------------------------------------ Requisition / Hive
    private fun hiveTargetable(m: Mob) = m.alive && !m.isBoss && onField(m)

    private fun updateHive(dt: Float) {
        if (hiveTimer > 0f) {
            hiveTimer -= dt
            if (hiveTimer <= 0f) { hiveTimer = 0f; hiveDrones.clear(); hiveBolts.clear() }
        }
        if (hiveTimer > 0f) {
            for (d in hiveDrones) {
                d.shotTimer -= dt
                if (d.shotTimer > 0f) continue
                d.shotTimer += HIVE_SHOT_INTERVAL
                // Random non-boss enemy not already targeted by a bolt in flight.
                // Same pool and order as the old filter: pick the rng.nextInt(count)-th eligible mob without a list.
                var poolCount = 0
                for (mi in mobs.indices) { val m = mobs[mi]; if (hiveTargetable(m) && !boltTargets(m)) poolCount++ }
                if (poolCount == 0) continue
                var pick = rng.nextInt(poolCount)
                var chosen: Mob? = null
                for (mi in mobs.indices) {
                    val m = mobs[mi]
                    if (hiveTargetable(m) && !boltTargets(m)) { if (pick == 0) { chosen = m; break }; pick-- }
                }
                hiveBolts += HiveBolt(d.x, d.y, chosen!!)
            }
        }
        for (b in hiveBolts) {
            if (!b.alive) continue
            val t = b.target
            if (!hiveTargetable(t)) { b.alive = false; continue }
            val dx = t.x - b.x; val dy = t.y - b.y; val dist = len(dx, dy)
            val step = HIVE_BOLT_SPEED * dt
            if (dist <= step + t.radius) { b.alive = false; convertToAlly(t) }
            else { b.x += dx / dist * step; b.y += dy / dist * step }
        }
        hiveBolts.removeAll { !it.alive }
        updateHiveAllies(dt)
    }

    /** Turns non-boss enemy [m] into a friendly unit (no kill rewards: it left the enemy side alive). */
    private fun convertToAlly(m: Mob) {
        if (!m.alive || m.isBoss) return
        m.alive = false
        hiveConversions++
        hiveAllies += HiveAlly(m.look, m.x, m.y, m.radius, maxOf(m.speed, 0.12f * worldH) * 1.3f,
            effectiveDamage * HIVE_ALLY_DAMAGE, HIVE_ALLY_HITS)
        addFx(Fx(FxKind.CONVERT, m.x, m.y, m.radius, 0f, 0.4f))
    }

    private fun updateHiveAllies(dt: Float) {
        if (hiveAllies.isEmpty()) return
        val plus = ancients.plus(Ancient.HIVE)
        for (a in hiveAllies) {
            if (!a.alive) continue
            a.hitCooldown -= dt
            var t = a.target?.takeIf { it.alive }
            if (t == null) { t = nearestAlive(a.x, a.y); a.target = t }
            if (t == null) continue
            val dx = t.x - a.x; val dy = t.y - a.y; val dist = len(dx, dy)
            val touch = t.radius + a.radius
            // Contact tolerance: chasing a moving mob settles at dist == touch, where float rounding can leave
            // dist a hair above touch forever; treat that as contact so the friendly unit actually strikes.
            if (dist > touch + HIVE_ALLY_CONTACT_EPS) {
                val step = minOf(a.speed * dt, dist - touch)
                if (dist > 1e-5f) { a.x += dx / dist * step; a.y += dy / dist * step }
            } else if (a.hitCooldown <= 0f) {
                a.hitCooldown = HIVE_ALLY_HIT_COOLDOWN
                a.hitsLeft--
                hit(t, a.damage, HitSource.OTHER, DamageKind.HIVE)
                if (a.hitsLeft <= 0) {
                    a.alive = false
                    if (plus) {
                        addFx(Fx(FxKind.NOVA, a.x, a.y, HIVE_PLUS_SPLASH, 0f, 0.3f))
                        val mobCount = mobs.size
                        for (oi in 0 until mobCount) {
                            val o = mobs[oi]
                            if (o.alive && within(o.x - a.x, o.y - a.y, HIVE_PLUS_SPLASH + o.radius)) {
                                hit(o, a.damage * HIVE_PLUS_SPLASH_MULT, HitSource.OTHER, DamageKind.HIVE)
                            }
                        }
                    }
                }
            }
        }
        hiveAllies.removeAll { !it.alive }
    }

    /** Fires a cooldown-based ancient now. Returns false if it had nothing to do. */
    fun trigger(uw: Ancient): Boolean {
        if (uw.isRetired || !has(uw)) return false
        var front: Mob? = null
        var frontD = Float.POSITIVE_INFINITY
        for (mi in mobs.indices) {
            val m = mobs[mi]
            if (m.alive && onField(m)) { val dd = distToTower(m); if (front == null || dd < frontD) { front = m; frontD = dd } }
        }
        when (uw) {
            Ancient.EMBER_TOWER -> { goldenTimer = (uv(uw, 1) * blessingEffects.emberTowerDurationMult).toFloat(); addFx(Fx(FxKind.GOLDEN, towerX, towerY, 0f, 0f, 0.8f)) }
            Ancient.EMBER_VORTEX -> {
                front ?: return false
                blackHoleX = front.x; blackHoleY = front.y; blackHoleTimer = uv(uw, 1).toFloat()
            }
            Ancient.INFERNO_RING -> { pendingDeathWaves += uv(uw, 1).toInt(); deathWaveDelay = 0f }
            Ancient.ASHFALL -> chronoTimer = uv(uw, 0).toFloat()
            Ancient.SMART_MISSILES, Ancient.INNER_LAND_MINES -> return false
            Ancient.MAGMA_POOL -> {
                swampTimer = uv(uw, 1).toFloat(); swampTick = 0f
            }
            Ancient.LIGHTHOUSE, Ancient.FIRECHAIN -> return false
            Ancient.REQUISITION -> {
                requisitionTimer = (longHaulDuration(uw) * blessingEffects.requisitionDurationMult).toFloat(); requisitionDeaths = 0
                addFx(Fx(FxKind.GOLDEN, towerX, towerY, 0f, 0f, 0.8f))
            }
            Ancient.HIVE -> {
                hiveTimer = (longHaulDuration(uw) * blessingEffects.hiveDurationMult).toFloat()
                hiveDrones.clear(); hiveBolts.clear()
                val layout = hiveDroneLayout(hiveDroneCount, worldH)
                layout.forEachIndexed { i, (x, y) -> hiveDrones += HiveDrone(x, y).also { it.phase = i * 0.7f; it.shotTimer = 0.3f + 0.1f * (i % 5) } }
            }
        }
        if (Stats.enabled) runStats.uwActivations[uw.ordinal]++
        return true
    }

    /** Management override: fire any unlocked Ancient immediately and reset its cooldown. */
    fun debugTrigger(uw: Ancient, forceUnlock: Boolean = false): Boolean {
        if (forceUnlock && !has(uw)) debugUnlocked += uw
        val ok = trigger(uw)
        if (ok) cooldownOf(uw)?.let { uwCooldown[uw] = it }
        return ok
    }

    private fun clearStreamTargets() {
        for (i in 0 until streamTargetCount) streamTargetMobs[i] = null
        streamTargetCount = 0
    }

    /** Adds [t] to the volley's stream targets unless it is already recorded (same mob hit again in this tick). */
    private fun recordStreamTarget(t: Mob) {
        val n = streamTargetCount
        for (i in 0 until n) if (streamTargetMobs[i] === t) return
        if (n >= MAX_STREAM_TARGETS) return
        streamTargetMobs[n] = t
        streamTargetX[n] = t.x; streamTargetY[n] = t.y
        streamTargetCount = n + 1
    }

    private fun addFx(f: Fx) { if (fx.size < MAX_FX) fx += f }
    private fun updateFx(dt: Float) {
        for (f in fx) f.life -= dt
        fx.removeAll { it.life <= 0 }
    }


    // ------------------------------------------------------------------ in-run workshop levels (cash)
    fun permanentLevel(u: Upgrade) = save.level(u)
    fun runLevel(u: Upgrade) = runLevels[u.ordinal]
    fun totalLevel(u: Upgrade) = (permanentLevel(u) + runLevel(u)).let { if (u.uncapped) it else it.coerceAtMost(WorkshopLabs.effectiveMax(u, save)) }
    fun runUpgradeCost(u: Upgrade) = u.cashCost(runLevel(u))
    fun isRunUpgradeOpen(u: Upgrade) = Workshop.gateOpen(u, save, bypassGates) &&
        // Lean v1.0 launch: in-run Vault upgrades stay closed until the Vault opens (Ember Tokens saved).
        (u.tab != WorkshopTab.LEDGER || LaunchConfig.vaultOpen(save, bypassGates))
    fun isRunUpgradeMaxed(u: Upgrade) = permanentLevel(u) + runLevel(u) >= WorkshopLabs.effectiveMax(u, save)

    /**
     * Buys one in-run level with Cash. The tab's Free Assault / Free Shield /
     * Free Ledger chance may make it free (no cash spent).
     */
    fun buyRunUpgrade(u: Upgrade): BuyResult {
        if (gameOver) return BuyResult.LOCKED
        if (!isRunUpgradeOpen(u)) return BuyResult.LOCKED
        if (isRunUpgradeMaxed(u)) return BuyResult.MAXED
        val c = runUpgradeCost(u)
        if (cash < c) return BuyResult.NO_CASH
        val free = rng.nextDouble() < (stats.freeChance[u.tab] ?: 0.0)
        if (!free) { cash -= c; runStats.cashSpent += c } else { freePurchases++; runStats.freeUpgrades++; addFx(Fx(FxKind.FREE, towerX, towerY - 0.2f, 0f, 0f, 0.8f)) }
        runStats.boughtByTab[u.tab.ordinal]++
        runStats.boughtByUpgrade[u.ordinal]++
        runLevels[u.ordinal]++
        LiveProgress.upgradesBought(save, 1)
        refreshStats()
        return if (free) BuyResult.FREE else BuyResult.BOUGHT
    }

    /**
     * Re-resolve tower stats from [save] after a mid-run progression buy (Enhancement,
     * workshop, perks, research). [emberMultiplier] is the income pipeline (packs ×
     * research × enhancement × stage × siphon).
     */
    fun refreshFromSave(emberMultiplier: Double = this.emberMultiplier) {
        this.emberMultiplier = emberMultiplier
        this.enhancementLevel = save.enhancement
        refreshStats()
    }

    private fun refreshStats() {
        runeBonuses = Runes.bonuses(save)
        val oldAbs = stats.defenseAbs
        val oldMax = stats.maxHealth
        val oldWallMax = stats.wallMaxHp
        val oldShock = stats.shockPeriod; val oldMine = stats.mineInterval
        stats = Blessings.applyToStats(TowerStats.resolve(save, runLevels, worldH), blessings, save)
        // Emberplate bought mid-run adds the gained block to the pool right away; a lower value clamps it.
        val newAbs = stats.defenseAbs
        platingBudget = if (newAbs > oldAbs) minOf(newAbs, platingBudget + (newAbs - oldAbs)) else minOf(platingBudget, newAbs)
        if (stats.maxHealth > oldMax) health += stats.maxHealth - oldMax
        if (health > stats.maxHealth) health = stats.maxHealth   // Blessings: a Trade-Off can lower Health
        if (stats.wallMaxHp > oldWallMax && (wallHp > 0 || oldWallMax == 0.0)) wallHp += stats.wallMaxHp - oldWallMax
        if (oldShock == 0.0 && stats.shockPeriod > 0) shockTimer = stats.shockPeriod.toFloat()
        if (oldMine == 0.0 && stats.mineInterval > 0) mineTimer = stats.mineInterval.toFloat()
    }

    // ------------------------------------------------------------------ management override hooks
    fun debugSkipWaves(n: Int) = debugJumpToWave(wave + n)
    fun debugJumpToWave(n: Int) {
        mobs.clear(); shots.clear(); enemyShots.clear(); bossAlive = false
        startWave(n.coerceAtLeast(1), resetCadence = true)
        noteBlessingWave()
    }
    /** Settle the current wave immediately (tests). */
    fun debugFinishWave() {
        mobs.clear(); shots.clear(); enemyShots.clear()
        toSpawn = 0; bossAlive = false; waveElapsed = 0f
        completeWave()
    }
    fun debugSpawnBoss() { spawnBoss() }
    fun debugAddCash(v: Double) { cash += v }
    fun debugHeal() { health = maxHealth }

    /** Ember earned so far that the host hasn't banked yet. */
    private var banked = 0.0
    /** Kills already reported to the Festival Missions. */
    private var reportedKills = 0
    private fun flushMobProgress() {
        LiveProgress.mobsDefeated(save, kills - reportedKills)
        reportedKills = kills
    }

    fun takeUnbankedEmber(): Double {
        flushMobProgress()
        val d = runEmber - banked; banked = runEmber
        // Lean v1.0 launch: Ember Tokens dropped by mobs are saved together with the Ember they came with.
        val tokens = runEmberTokens - bankedTokens
        bankedTokens = runEmberTokens
        if (tokens > 0) save.emberTokens += tokens
        return d
    }

    /** Ember Tokens dropped by mobs so far this run (saved into [SaveData.emberTokens] when banked). */
    var runEmberTokens: Long = 0; private set
    private var bankedTokens = 0L
    /** Ember Tokens from this run not yet saved. */
    val unsavedEmberTokens: Long get() = runEmberTokens - bankedTokens

    // ------------------------------------------------------------------ mid-run pause-to-hub (JSON fallback)

    /** Seconds elapsed inside the current wave (the wave timer's progress). */
    val waveTimerSeconds: Float get() = waveElapsed

    /**
     * Rebuilds a paused run from its explicit [PausedRunSnapshot] after a process restart: jumps to the saved
     * wave (fresh spawns for that wave), then restores the wave timer, in-run upgrade levels, Blessings,
     * cash, tower HP ratio, wall, run earnings and run stats on top of the CURRENT [save], so permanent
     * Workshop / Research Bay / Runes / Heirlooms upgrades bought on the hub apply.
     */
    fun restorePausedSnapshot(s: PausedRunSnapshot) {
        if (s.wave != wave) debugJumpToWave(s.wave)
        mobs.clear(); shots.clear(); enemyShots.clear()
        for (i in runLevels.indices) runLevels[i] = s.runLevels.getOrElse(i) { 0 }.coerceAtLeast(0)
        if (s.blessings.isNotEmpty()) restoreBlessings(s.blessings)
        blessingEffects = Blessings.effects(blessings, save)
        refreshFromSave()
        waveElapsed = s.waveTimer.coerceIn(0f, waveSpawnSeconds + waveOvertimeSeconds)
        inBreather = waveElapsed + 1e-4f >= waveSpawnSeconds
        if (inBreather) { toSpawn = 0; bossPending = false }
        cash = s.cash.coerceAtLeast(0.0)
        health = (maxHealth * s.healthRatio).coerceIn(maxHealth * 0.01, maxHealth)
        if (stats.wallMaxHp > 0) wallHp = (stats.wallMaxHp * s.wallRatio).coerceIn(0.0, stats.wallMaxHp)
        platingBudget = stats.defenseAbs * s.platingRatio.coerceIn(0.0, 1.0)
        runEmber = s.runEmber
        banked = s.runEmber            // already banked into the save when the run was paused
        bankedTokens = runEmberTokens  // Ember Tokens were saved together with that Ember
        runDiamonds = s.runDiamonds
        kills = s.kills
        reportedKills = kills          // already reported when the run was paused
        bossKills = s.bossKills
        time = s.time
        speedIndex = s.speedIndex
        deathDefies = s.deathDefies
        PausedRunSnapshot.restoreStats(runStats, s.stats)
        for ((name, cd) in s.uwCooldowns) AncientSaveKeys.fromSavedName(name)?.let { uwCooldown[it] = cd }
        gameOver = false
        paused = true
    }
}
