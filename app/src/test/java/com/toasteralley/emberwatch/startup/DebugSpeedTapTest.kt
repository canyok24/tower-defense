package com.toasteralley.emberwatch.startup

import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.DebugGate
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.GameSpeeds
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.game.GameView
import com.toasteralley.emberwatch.ui.GameActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** Debug builds only: holding the in-run speed button for 3 s unlocks all game speeds; short taps still cycle. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class DebugSpeedTapTest {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private val looper get() = shadowOf(Looper.getMainLooper())

    @Before fun freshSave() { ReflectionHelpers.setField(app, "save", SaveData()); app.persist(); ShadowToast.reset() }

    private fun game(debugHost: Boolean = true): Triple<GameActivity, GameView, GameEngine> {
        val a = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val v = ReflectionHelpers.getField<GameView>(a, "view")
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        if (!debugHost) v.listener = object : GameView.Listener by a { override fun debugAvailable() = false }
        return Triple(a, v, ReflectionHelpers.getField<GameEngine>(a, "engine"))
    }

    private fun btn(v: GameView) = ReflectionHelpers.getField<RectF>(v, "speedBtn").also { assertTrue("speed button laid out", it.width() > 0f) }
    private fun ev(action: Int, r: RectF) = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, r.centerX(), r.centerY(), 0)
    private fun down(v: GameView) { val r = btn(v); v.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, r)) }
    private fun up(v: GameView) { val r = btn(v); v.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, r)); looper.idle() }
    private fun hold(v: GameView, ms: Long) { down(v); looper.idleFor(Duration.ofMillis(ms)) }
    private fun tap(v: GameView) { down(v); looper.idleFor(Duration.ofMillis(60)); up(v) }
    private fun disk(a: GameActivity) = SaveStore(a).load()

    @Test(timeout = 60_000) fun debugHold3sUnlocksAllSpeedsAndPersists() {
        assertEquals(0, GameSpeeds.unlockedCount(save))
        val (a, v, e) = game()
        hold(v, 2_900)
        assertEquals("not unlocked before 3 s", 0, GameSpeeds.unlockedCount(save))
        looper.idleFor(Duration.ofMillis(150))
        assertTrue("all speeds unlocked at 3 s, while still held", GameSpeeds.allUnlocked(save))
        assertEquals(15, GameSpeeds.unlockedCount(save))
        assertTrue(GameSpeeds.allUnlocked(disk(a)))
        assertEquals("All game speeds unlocked (debug)", ShadowToast.getTextOfLatestToast())
        val before = e.speed
        up(v)
        assertEquals("release after the unlock does not also cycle", before, e.speed, 0f)
        // taps now cycle through every unlocked speed
        val seen = ArrayList<Float>(); seen += e.speed
        repeat(16) { tap(v); seen += e.speed }
        assertEquals(listOf(1f, 1.5f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f, 15f, 1f), seen)
    }

    @Test(timeout = 60_000) fun debugReleaseAfter1sDoesNotUnlockAndShortTapsStillCycle() {
        val (a, v, e) = game()
        hold(v, 1_000); up(v)
        looper.idleFor(Duration.ofMillis(4_000))
        assertEquals("early release does not unlock", 0, GameSpeeds.unlockedCount(save))
        assertFalse(GameSpeeds.allUnlocked(disk(a)))
        repeat(3) { tap(v); assertEquals(1f, e.speed, 0f) }
        assertEquals(0, GameSpeeds.unlockedCount(save))
    }

    @Test(timeout = 60_000) fun debugShortTapsCycleUnlockedSpeedsWithoutUnlockingMore() {
        save.research[ResearchProject.GAME_SPEED.saveKey] = 2
        app.persist()
        val (_, v, e) = game()
        tap(v); assertEquals(1.5f, e.speed, 0f)
        tap(v); assertEquals(2f, e.speed, 0f)
        tap(v); assertEquals(1f, e.speed, 0f)
        assertEquals(2, GameSpeeds.unlockedCount(save))
    }

    @Test(timeout = 60_000) fun releaseGateHold3sDoesNotUnlockLockedSpeeds() {
        // Release builds: BuildConfig.DEBUG is false, and the release DebugTools stub reports AVAILABLE = false.
        assertFalse(DebugGate.speedHoldUnlock(isDebugBuild = false, debugToolsAvailable = false))
        assertFalse(DebugGate.speedHoldUnlock(isDebugBuild = false, debugToolsAvailable = true))
        assertFalse(DebugGate.speedHoldUnlock(isDebugBuild = true, debugToolsAvailable = false))
        assertTrue(DebugGate.speedHoldUnlock(isDebugBuild = true, debugToolsAvailable = true))
        val s = SaveData()
        assertFalse(GameSpeeds.debugHoldUnlockAll(DebugGate.speedHoldUnlock(false, false), s))
        assertEquals(0, GameSpeeds.unlockedCount(s))

        // Real touch path with a host that reports no debug tools (as release does).
        val (a, v, e) = game(debugHost = false)
        hold(v, 3_500)
        assertEquals("release gate: 3 s hold does not unlock", 0, GameSpeeds.unlockedCount(save))
        up(v)
        looper.idleFor(Duration.ofMillis(4_000))
        assertEquals(0, GameSpeeds.unlockedCount(save))
        assertFalse(GameSpeeds.allUnlocked(disk(a)))
        assertEquals(1f, e.speed, 0f)
    }
}
