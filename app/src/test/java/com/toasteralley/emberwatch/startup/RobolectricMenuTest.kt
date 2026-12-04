package com.toasteralley.emberwatch.startup

import android.app.Activity
import org.robolectric.Shadows
import com.toasteralley.emberwatch.R
import android.widget.Button
import android.view.ViewGroup
import android.view.View
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameSpeeds
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.EnhancementActivity
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.MasteryActivity
import com.toasteralley.emberwatch.ui.PerksActivity
import com.toasteralley.emberwatch.ui.ResearchActivity
import com.toasteralley.emberwatch.ui.SettingsActivity
import com.toasteralley.emberwatch.ui.StoreActivity
import com.toasteralley.emberwatch.ui.UltimatesActivity
import com.toasteralley.emberwatch.ui.WorkshopActivity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * Launches the REAL activities (real resources, real SaveStore, real EmberwatchApp.onCreate incl. Billing/Ads init)
 * on the JVM. The 1.3.1 report was "start screen then frozen"; a hang here would trip the timeouts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class RobolectricMenuTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun putRaw(json: JSONObject) {
        ctx.getSharedPreferences("emberwatch_save", Context.MODE_PRIVATE).edit().putString("save", json.toString()).commit()
    }
    /** Re-reads prefs through the real load path and swaps it into the running app. */
    private fun reloadApp(): SaveData {
        val loaded = SaveStore(ctx).load()
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", loaded)
        return loaded
    }
    private fun <T : Activity> launch(cls: Class<T>): T = Robolectric.buildActivity(cls).setup().get().also { assertNotNull(it) }
    private fun launchAllScreens() {
        for (c in listOf(MainMenuActivity::class.java, WorkshopActivity::class.java, UltimatesActivity::class.java, PerksActivity::class.java,
            EnhancementActivity::class.java, ResearchActivity::class.java, MasteryActivity::class.java, StoreActivity::class.java,
            SettingsActivity::class.java)) launch(c)
    }

    @Test(timeout = 60_000) fun freshInstallLaunchesMenuAndEveryScreen() {
        launchAllScreens()
        assertEquals(0, EmberwatchApp.instance.save.speedIndex)
    }

    @Test(timeout = 60_000) fun freshInstallLaunchesGameWithSpeedButton() {
        val g = launch(GameActivity::class.java)
        assertNotNull(g)
    }

    /** A pre-update save: v6 JSON exactly as 1.3.0 wrote it (no speedIndex key at all). */
    private fun v6Json(extra: JSONObject.() -> Unit = {}) = JSONObject().apply {
        put("version", 6); put("bounty", 1.5e12); put("diamonds", 120); put("cores", 40) // pre-v10 currency key; fromJson maps it to ember
        put("bestWave", 640); put("totalRuns", 33); put("selectedStage", 2)
        put("stageBestWave", JSONObject().put("1", 700).put("2", 120))
        put("stageMilestonesClaimed", JSONObject().put("1", 7).put("2", 3))
        put("workshop", JSONObject().put("DAMAGE", 300).put("ATTACK_SPEED", 50).put("HULL_INTEGRITY", 200))
        put("research", JSONObject().put("LIGHT_SPEED_SHOTS", 1).put("BOUNTY_BONUS", 7))
        put("stones", 77); put("uwUnlockOrder", org.json.JSONArray(listOf("DEATH_WAVE", "CHAIN_LIGHTNING")))
        extra()
    }

    @Test(timeout = 90_000) fun v6SaveWithoutSpeedIndexLoadsAndLaunches() {
        putRaw(v6Json())
        val s = reloadApp()
        assertEquals(SaveData.CURRENT_VERSION, s.version); assertEquals(0, s.speedIndex)
        assertEquals(listOf(1), GameSpeeds.unlocked(s))     // 2x/3x/5x are NOT granted free
        launchAllScreens(); launch(GameActivity::class.java)
    }

    @Test(timeout = 90_000) fun v6SavesWithOldSpeedIndexesMapTo1x() {
        for (old in listOf(1, 2, 3, 4, 99, -3)) {                // 2x / 3x / 5x slots of the old intArrayOf(1,2,3,5), plus garbage
            putRaw(v6Json { put("speedIndex", old) })
            val s = reloadApp()
            assertEquals("old index $old", 0, s.speedIndex)
            launch(MainMenuActivity::class.java); launch(GameActivity::class.java)
        }
    }

    @Test(timeout = 90_000) fun v6SaveWithActiveResearchAndLegacyKeysLaunches() {
        putRaw(v6Json {
            put("activeResearch", org.json.JSONArray().put(JSONObject().put("p", "LAB_DAMAGE").put("lvl", 3).put("start", 1L).put("end", 2L))
                .put(JSONObject().put("p", "NOT_A_PROJECT").put("lvl", 1).put("start", 1L).put("end", 2L)))
            put("research", JSONObject().put("LIGHT_SPEED_SHOTS", 1).put("COIN_BONUS", 3))
        })
        reloadApp(); launch(MainMenuActivity::class.java); launch(ResearchActivity::class.java)
    }

    @Test(timeout = 90_000) fun olderSavesAndCorruptJsonNeverBrickStartup() {
        putRaw(JSONObject().put("version", 1).put("coins", 5000.0).put("bestWave", 61).put("unlockedTier", 3).put("selectedTier", 2))
        reloadApp(); launch(MainMenuActivity::class.java)
        putRaw(JSONObject().put("version", 5).put("bounty", 10.0).put("ultimates", JSONObject().put("EMBER_NOVA", 3)))
        assertEquals(54L, reloadApp().gems)   // level-3 Ember Nova refunds 54 Gems (former Diamonds)
        launch(MainMenuActivity::class.java)
        ctx.getSharedPreferences("emberwatch_save", Context.MODE_PRIVATE).edit().putString("save", "{ this is not json").commit()
        val s = reloadApp(); assertEquals(0, s.speedIndex)
        launch(MainMenuActivity::class.java)
    }

    private fun walk(v: View, out: MutableList<View> = mutableListOf()): List<View> {
        out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out)
        return out
    }

    @Test(timeout = 60_000) fun mainMenuHasExactlyOneVisibleBattleButton() {
        val a = launch(MainMenuActivity::class.java)
        val buttons = walk(a.window.decorView).filterIsInstance<Button>().filter { it.visibility == View.VISIBLE }
        assertEquals(buttons.joinToString { it.text.toString() }, 1, buttons.size)
        assertEquals(a.getString(R.string.battle), buttons.single().text.toString())
    }

    @Test(timeout = 60_000) fun pauseMenuOpensEachProgressionScreenAndKeepsTheRunPaused() {
        val g = launch(GameActivity::class.java)
        val engine = org.robolectric.util.ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        engine.paused = true
        g.onPausedChanged(true)
        val panel = g.findViewById<View>(android.R.id.content).findViewWithTag<View>("pausePanel")
        assertNotNull(panel)
        assertEquals(View.VISIBLE, panel!!.visibility)
        assertEquals(true, engine.paused)

        val screens = listOf(
            "Workshop" to WorkshopActivity::class.java,
            "Research Bay" to ResearchActivity::class.java,
            "Research" to MasteryActivity::class.java,
            "Ultimates" to UltimatesActivity::class.java,
            "Gem Perks" to PerksActivity::class.java,
            "Enhancement" to EnhancementActivity::class.java,
            "Store" to StoreActivity::class.java,
            "Settings" to SettingsActivity::class.java,
        )
        for ((title, cls) in screens) {
            val btn = panel.findViewWithTag<View>(title)
            assertNotNull("missing pause button $title", btn)
            Shadows.shadowOf(g).clearNextStartedActivities()
            btn!!.performClick()
            val started = Shadows.shadowOf(g).nextStartedActivity
            assertNotNull("did not start $title", started)
            assertEquals(cls.name, started.component!!.className)
            assertEquals("$title should leave the run paused", true, engine.paused)
            assertEquals("$title should leave the pause panel up", View.VISIBLE, panel.visibility)
        }

        val resume = panel.findViewWithTag<View>("Resume")
        assertNotNull(resume)
        resume!!.performClick()
        assertEquals(false, engine.paused)
        assertEquals(View.GONE, panel.visibility)
    }

}
