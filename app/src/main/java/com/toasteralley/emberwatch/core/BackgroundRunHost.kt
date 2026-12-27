package com.toasteralley.emberwatch.core

import java.util.Collections
import java.util.WeakHashMap

/**
 * Run bookkeeping shared by the foreground screen ([com.toasteralley.emberwatch.ui.GameActivity]) and the
 * Ghost Garrison host: banking Ember, applying Mithril events and settling a finished run exactly once.
 * Pure JVM; every engine access takes the engine's own monitor, the same lock the render thread uses.
 */
object RunSettlement {
    private val settled: MutableSet<GameEngine> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    fun isSettled(engine: GameEngine) = engine in settled

    /** Applies Mithril events raised by the engine (boss kills). Returns the Mithril gained. */
    fun drainStones(save: SaveData, engine: GameEngine, countInRun: Boolean = true): Long {
        val events = synchronized(engine) { engine.stoneEvents.toList().also { engine.stoneEvents.clear() } }
        if (events.isEmpty()) return 0
        var n = GameEvents.handleAll(save, events)
        if (events.any { it is GameEvent.BossKill }) n += GameEvents.handle(save, GameEvent.Achievement(GameAchievement.FIRST_BOSS))
        if (n > 0 && countInRun) synchronized(engine) { engine.runStats.mithrilEarned += n }
        return n
    }

    /** Moves Ember earned since the last bank into the save, then applies Mithril events. */
    fun bank(save: SaveData, engine: GameEngine): Long {
        synchronized(engine) { save.ember += engine.takeUnbankedEmber() }
        return drainStones(save, engine)
    }

    /**
     * Pays the end-of-run rewards and records the run in the lifetime stats. Runs once per engine: later
     * calls return null. [died] defaults to the engine's own game-over flag (false for an abandoned run).
     */
    fun settle(save: SaveData, engine: GameEngine, nowMs: Long): StageReward? {
        if (!settled.add(engine)) return null
        drainStones(save, engine)
        var reward: StageReward? = null
        synchronized(engine) {
            save.ember += engine.takeUnbankedEmber()
            save.diamonds += engine.runDiamonds
            val wasCleared = Stages.isComplete(save, engine.stage)
            reward = RunRewards.applyRunEnd(save, engine.wave, engine.stage)
            val newlyCleared = !wasCleared && Stages.isComplete(save, engine.stage)
            val finalEmber = StageDefinitions.get(engine.stage).milestones.lastOrNull()?.reward?.ember ?: 0L
            val r = engine.runStats
            reward?.let { rw ->
                r.diamondsEarned += rw.diamonds
                val (ms, clear) = EmberSplit.of(rw.ember, newlyCleared, finalEmber)
                r.addRunEndEmber(ms, clear); r.mithrilEarned += rw.stones.toLong()
            }
            StatsRecovery.endRun(save, r, nowMs, engine.time, engine.cash, engine.wave, died = engine.gameOver)
            // Heirlooms: record any heirloom whose milestone this run reached.
            ForgeHeirlooms.evaluate(save)
        }
        return reward
    }
}

/**
 * Steps a live run while the app is in the background (Ghost Garrison). It owns the [GameEngine] from the
 * moment the screen hands it over until [stop] gives it back, so a run keeps going even if Android destroys the
 * Activity. It also settles a fallen tower and, when Auto Restart is active, runs the countdown and starts the
 * next run on the same stage. All logic lives in [tick] (one frame), so tests can drive it without a thread.
 */
class BackgroundRunHost(
    private val save: SaveData,
    engine: GameEngine,
    private val engineFactory: (stage: Int) -> GameEngine,
    private val persist: () -> Unit = {},
    private val clock: Clock = SystemClock,
    /** Longest time away; [Long.MAX_VALUE] = unlimited. */
    val limitMs: Long = BackgroundPlay.limitMs(save) ?: 0L,
    initialCountdown: AutoRestart.Countdown? = null,
    finished: Boolean = false,
    lastReward: StageReward? = null,
    private val onChange: () -> Unit = {},
    private val frameMs: Long = 25L,
) {
    enum class State { RUNNING, RESTARTING, ENDED, LIMIT_REACHED }

    /** What the screen gets back when the player returns. */
    class Handoff(val engine: GameEngine, val finished: Boolean, val lastReward: StageReward?,
                  val countdown: AutoRestart.Countdown?, val state: State, val restarts: Int)

    @Volatile var engine: GameEngine = engine; private set
    @Volatile var state: State; private set
    @Volatile var restarts = 0; private set
    @Volatile var countdown: AutoRestart.Countdown? = initialCountdown; private set
    @Volatile private var finished = finished
    @Volatile private var lastReward = lastReward
    val startedAtMs = clock.now()
    @Volatile private var lastBankMs = startedAtMs
    private val tally = BackgroundTally()
    @Volatile private var running = false
    private var thread: Thread? = null
    val isRunning get() = running

    init {
        state = when {
            finished && initialCountdown != null -> State.RESTARTING
            finished -> State.ENDED
            else -> State.RUNNING
        }
        if (state == State.RUNNING) beginTally()
    }

    fun elapsedMs() = (clock.now() - startedAtMs).coerceAtLeast(0)
    /** Time left before the run pauses, or null when unlimited. */
    fun remainingMs(): Long? = if (limitMs == Long.MAX_VALUE) null else (limitMs - elapsedMs()).coerceAtLeast(0)
    val stage get() = engine.stage
    val wave get() = engine.wave
    /** "Auto restart in 0:25" while a restart is pending, else null. */
    fun restartText(): String? = countdown?.takeIf { state == State.RESTARTING }?.text()

    private fun beginTally() = synchronized(engine) { tally.begin(engine.runStats.wavesCleared, engine.runStats.emberEarned, clock.now()) }
    private fun endTally() {
        if (!tally.isActive) return
        synchronized(engine) { tally.end(engine.runStats.wavesCleared, engine.runStats.emberEarned, clock.now(), engine.runStats.r4) }
    }

    /** One frame of [dtSec] real seconds. Safe to call from any single thread. */
    fun tick(dtSec: Float) {
        when (state) {
            State.ENDED, State.LIMIT_REACHED -> return
            else -> {}
        }
        if (limitMs != Long.MAX_VALUE && elapsedMs() >= limitMs) { hitLimit(); return }
        if (state == State.RESTARTING) {
            val c = countdown
            if (c == null) { state = State.ENDED; onChange() }
            else if (c.poll()) restart()
            return
        }
        var over: Boolean
        synchronized(engine) {
            engine.advance(dtSec, STEP_BUDGET_NS)
            engine.takeRiftLeap()
            over = engine.gameOver
        }
        if (over) { towerFell(); return }
        val now = clock.now()
        if (now - lastBankMs >= BANK_EVERY_MS) {
            lastBankMs = now
            RunSettlement.bank(save, engine)
            synchronized(engine) {
                StatsRecovery.snapshot(save, engine.runStats, now, engine.time, engine.cash, engine.wave)
                persist()
            }
            onChange()
        }
    }

    private fun hitLimit() {
        synchronized(engine) { if (!engine.gameOver) engine.paused = true }
        RunSettlement.bank(save, engine)
        endTally()
        state = State.LIMIT_REACHED
        synchronized(engine) { persist() }
        onChange()
    }

    private fun towerFell() {
        endTally()
        finished = true
        lastReward = RunSettlement.settle(save, engine, clock.now())
        synchronized(engine) { persist() }
        countdown = AutoRestart.begin(save, clock)
        state = if (countdown != null) State.RESTARTING else State.ENDED
        onChange()
    }

    private fun restart() {
        val stage = engine.stage
        if (StatsSession.current === engine.runStats) StatsSession.current = null
        val fresh = engineFactory(stage)
        engine = fresh
        finished = false; lastReward = null; countdown = null
        restarts++
        StatsSession.current = fresh.runStats
        save.lifetime.markPlayed()
        beginTally()
        lastBankMs = clock.now()
        state = State.RUNNING
        synchronized(fresh) { persist() }
        onChange()
    }

    fun start() {
        synchronized(this) {
            if (running) return
            running = true
            thread = Thread({ loop() }, "EmberGarrison").also { it.isDaemon = true; it.start() }
        }
    }

    /** Stops stepping and hands the run back. Idempotent; joins the loop thread. */
    fun stop(): Handoff {
        val t: Thread?
        synchronized(this) { running = false; t = thread; thread = null }
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            try { t.join(2000) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
        endTally()
        if (state == State.RUNNING) RunSettlement.bank(save, engine)
        return Handoff(engine, finished, lastReward, countdown, state, restarts)
    }

    private fun loop() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = (now - last) / 1e9f; last = now
            try { tick(dt) } catch (t: Throwable) { android.util.Log.w("BackgroundRunHost", "tick failed", t) }
            val sleep = if (state == State.RUNNING) frameMs else IDLE_MS
            try { Thread.sleep(sleep) } catch (_: InterruptedException) { if (!running) return }
        }
    }

    companion object {
        const val STEP_BUDGET_NS = 10_000_000L
        const val BANK_EVERY_MS = 5_000L
        const val IDLE_MS = 250L
    }
}

/**
 * The one run (if any) the Ghost Garrison host is stepping right now. The foreground service watches this to
 * decide whether to stay alive; the game screen [park]s a run here when it goes to the background and
 * [reclaim]s it when the player comes back (also after Android destroyed the old screen).
 */
object RunRegistry {
    @Volatile var host: BackgroundRunHost? = null; private set

    /** Hands [h] the run and starts it. A host already parked is stopped first (its run is kept by the new one's caller). */
    @Synchronized fun park(h: BackgroundRunHost) { host?.stop(); host = h; h.start() }

    /** Stops the host and returns the run, or null when nothing is parked. */
    @Synchronized fun reclaim(): BackgroundRunHost.Handoff? {
        val h = host ?: return null
        host = null
        return h.stop()
    }

    val isParked get() = host != null

    /** The engine of the foreground game screen, if one exists (set by GameActivity). */
    @Volatile var liveEngine: GameEngine? = null

    /** The run a debug currency grant applies to: the parked Ghost Garrison run, else the live game screen's run. */
    val activeEngine: GameEngine? get() = host?.engine ?: liveEngine
}
