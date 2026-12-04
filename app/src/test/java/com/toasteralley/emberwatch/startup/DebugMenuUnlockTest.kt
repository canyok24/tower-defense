package com.toasteralley.emberwatch.startup

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.GameSpeeds
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.debug.DebugMenuActivity
import com.toasteralley.emberwatch.ui.GameActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class DebugMenuUnlockTest {
    private val app get() = EmberwatchApp.instance
    private val ctx: Context get() = app

    private fun launchMenu(): DebugMenuActivity =
        Robolectric.buildActivity(DebugMenuActivity::class.java).setup().get()

    private fun findTagged(root: View, title: String): View? {
        if (root.tag == title || root.contentDescription == title) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) findTagged(root.getChildAt(i), title)?.let { return it }
        return null
    }
    private fun row(activity: Activity, title: String): View {
        val v = findTagged(activity.window.decorView, title)
        assertNotNull("row '$title' not in the debug list (was it added? is it tappable?)", v)
        return v!!
    }
    private fun assertAllSpeeds(save: com.toasteralley.emberwatch.core.SaveData, where: String) {
        assertTrue("$where: expected all 14 speed projects", GameSpeeds.allUnlocked(save))
        assertEquals(14, GameSpeeds.unlockedCount(save))
        assertEquals((1..15).toList(), GameSpeeds.unlocked(save))
    }
    private fun assertCycle1to15(engine: GameEngine, where: String) {
        val seen = ArrayList<Int>()
        seen += engine.speed
        repeat(15) { engine.cycleSpeed(); seen += engine.speed }
        assertEquals("$where: cycle", (1..15).toList() + 1, seen)
    }
    private fun reloadFromDisk() = SaveStore(ctx).load()

    @Test(timeout = 60_000) fun unlockAllGameSpeedsRowUnlocksAll14AndPersists() {
        // a fresh install has no speeds
        assertEquals(0, GameSpeeds.unlockedCount(app.save))
        val menu = launchMenu()
        val r = row(menu, "Unlock all game speeds")
        assertTrue("the speed-unlock row itself must be clickable, not only a small side button", r.isClickable)
        r.performClick()
        assertEquals("All game speeds unlocked", ShadowToast.getTextOfLatestToast())
        assertAllSpeeds(app.save, "in-memory after click")
        assertAllSpeeds(reloadFromDisk(), "after SaveStore reload")
        // a NEW run must read the CURRENT save (not a snapshot from app start)
        val e = GameEngine(app.save, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertCycle1to15(e, "engine on live save")
        val game = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val engine = ReflectionHelpers.getField<GameEngine>(game, "engine")
        assertCycle1to15(engine, "GameActivity engine after unlock")
    }

    @Test(timeout = 60_000) fun maxAllResearchUnlocksAllSpeedsAndPersists() {
        // start from a clean research map
        app.save.research.clear()
        app.persist()
        val menu = launchMenu()
        row(menu, "Max all research").performClick()
        assertAllSpeeds(app.save, "in-memory after Max all research")
        assertAllSpeeds(reloadFromDisk(), "after SaveStore reload")
        for (p in ResearchProject.entries) assertEquals(p.name, p.maxLevel, app.save.level(p))
        val game = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        assertCycle1to15(ReflectionHelpers.getField(game, "engine"), "GameActivity after Max all research")
    }
}
