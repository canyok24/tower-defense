package com.toasteralley.emberwatch.core

/**
 * Android-free pieces of the Stats panel and Live stats setting, so unit tests can
 * cover the pause / continue logic, the refresh throttle, the background stepping
 * thread and the run snapshot.
 */

/** Open / close bookkeeping for the full-screen Stats panel. */
class StatsPanelState {
    var isOpen = false; private set
    /** True when opening the panel paused a run that was running (Live stats OFF). */
    var pausedByPanel = false; private set
    var lastRefreshMs = 0L; private set
    /** Number of rebuilds since the panel opened (tests / perf). */
    var refreshes = 0; private set

    /** Returns true when the caller must pause the engine now. */
    fun open(liveStats: Boolean, enginePaused: Boolean): Boolean {
        isOpen = true; lastRefreshMs = 0L; refreshes = 0
        pausedByPanel = LiveStatsPolicy.pauseWhenPanelOpens(liveStats) && !enginePaused
        return pausedByPanel
    }

    /** Returns true when the caller must un-pause the engine (only if the panel paused it). */
    fun close(): Boolean {
        val resume = pausedByPanel
        isOpen = false; pausedByPanel = false; lastRefreshMs = 0L
        return resume
    }

    /** True when the panel should rebuild at [nowMs]; records the refresh. */
    fun tryRefresh(liveStats: Boolean, nowMs: Long): Boolean {
        val ok = LiveStatsPolicy.shouldRefresh(liveStats, isOpen, lastRefreshMs, nowMs)
        if (ok) { lastRefreshMs = nowMs.coerceAtLeast(1L); refreshes++ }
        return ok
    }
}

/**
 * Steps a [GameEngine] on a background thread while the app is backgrounded with Live stats ON.
 * Every engine access is inside synchronized(engine), the same lock the render thread and UI use.
 * [stop] is idempotent and joins the thread. The loop stops by itself when the run ends and then
 * calls [onEnded] (from the background thread; the host posts to its UI thread).
 */
class HeadlessRunner(
    private val engine: GameEngine,
    private val frameMs: Long = 16L,
    private val onEnded: () -> Unit = {},
) {
    @Volatile private var running = false
    private var thread: Thread? = null
    @Volatile var frames: Long = 0L; private set
    val isRunning: Boolean get() = running

    fun start() {
        synchronized(this) {
            if (running) return
            running = true
            thread = Thread({ loop() }, "EmberHeadless").also { it.isDaemon = true; it.start() }
        }
    }

    fun stop() {
        val t: Thread?
        synchronized(this) { running = false; t = thread; thread = null }
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            try { t.join(2000) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
    }

    private fun loop() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = (now - last) / 1e9f; last = now
            var over: Boolean
            synchronized(engine) {
                engine.advance(dt, STEP_BUDGET_NS)
                over = engine.gameOver
            }
            frames++
            if (over) { running = false; onEnded(); return }
            try { Thread.sleep(frameMs) } catch (_: InterruptedException) { if (!running) return }
        }
    }

    companion object { const val STEP_BUDGET_NS = 10_000_000L }
}

/** onStop snapshot and cold-start recovery of an unfinished run. */
object StatsRecovery {
    /**
     * Stores [save.lifetime] with [run] folded in (as a quit) into [SaveData.pendingLifetime].
     * The live [save.lifetime] is untouched, so a run that later ends normally is counted once.
     */
    fun snapshot(save: SaveData, run: RunStats, nowMs: Long, gameTime: Float, cash: Double, wave: Int) {
        run.finalize(nowMs, gameTime, cash, wave, died = false)
        val copy = save.lifetime.copy()
        copy.record(run, died = false)
        save.pendingLifetime = copy.toJson().toString()
    }

    /** At app start: adopt a snapshot left by a run whose process died. Returns true if adopted. */
    fun recover(save: SaveData): Boolean {
        val raw = save.pendingLifetime ?: return false
        save.pendingLifetime = null
        val started = save.lifetime.gameStartedAtMs
        return runCatching {
            val adopted = LifetimeStats.fromJson(org.json.JSONObject(raw))
            // A snapshot written before Start Date existed must not erase the stamped start.
            if (adopted.gameStartedAtMs <= 0L && started > 0L) adopted.gameStartedAtMs = started
            save.lifetime = adopted
            true
        }.getOrDefault(false)
    }

    /** Normal run end: fold the run in and drop the snapshot. */
    fun endRun(save: SaveData, run: RunStats, nowMs: Long, gameTime: Float, cash: Double, wave: Int, died: Boolean) {
        run.finalize(nowMs, gameTime, cash, wave, died)
        save.lifetime.record(run, died)
        save.pendingLifetime = null
    }
}
