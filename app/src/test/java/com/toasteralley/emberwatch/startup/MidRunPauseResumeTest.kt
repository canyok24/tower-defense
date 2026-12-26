package com.toasteralley.emberwatch.startup

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkBuy
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.PausedRunManager
import com.toasteralley.emberwatch.core.PausedRunSnapshot
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Mid-run pause-to-hub: the in-run "Emberwatch" button parks the run, the hub shows "RESUME RUN". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class MidRunPauseResumeTest {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save

    @Before fun freshSave() {
        ReflectionHelpers.setField(app, "save", SaveData())
        PausedRunManager.clear(save)
    }

    private fun walk(v: View, out: MutableList<View> = mutableListOf()): List<View> {
        out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out)
        return out
    }
    private fun engine(g: GameActivity): GameEngine = ReflectionHelpers.getField(g, "engine")
    private fun root(a: android.app.Activity): View = a.findViewById(android.R.id.content)

    /** Starts a run, plays it forward, buys in-run upgrades, pauses and taps "Emberwatch". */
    private fun playAndPauseToHub(): Pair<GameActivity, GameEngine> {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val e = engine(g)
        synchronized(e) {
            e.debugSkipWaves(6)
            repeat(240) { e.step() }
            e.debugAddCash(50_000.0)
            e.buyRunUpgrade(Upgrade.DAMAGE)
            e.buyRunUpgrade(Upgrade.DAMAGE)
            e.buyRunUpgrade(Upgrade.ATTACK_SPEED)
            e.health.let { }
        }
        g.onBackPressedDispatcher.onBackPressed()
        val panel = root(g).findViewWithTag<View>("pausePanel")
        assertEquals(View.VISIBLE, panel.visibility)
        panel.findViewWithTag<View>("Emberwatch").performClick()
        return g to e
    }

    @Test(timeout = 60_000) fun pauseMenuHasEmberwatchBetweenResumeAndAbandonRun() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        g.onBackPressedDispatcher.onBackPressed()
        val panel = root(g).findViewWithTag<View>("pausePanel")
        val buttons = walk(panel).filterIsInstance<Button>().map { it.text.toString() }
        assertEquals(listOf("Resume", "Emberwatch", "Abandon Run"), buttons)
    }

    @Test(timeout = 60_000) fun emberwatchParksTheRunWithoutEndingItAndHubShowsResumeRun() {
        val runsBefore = save.totalRuns
        val (g, e) = playAndPauseToHub()
        assertTrue("game screen closes back to the hub", g.isFinishing)
        assertFalse("the run is not settled", ReflectionHelpers.getField<Boolean>(g, "finished"))
        assertEquals("no run recorded as ended", runsBefore, save.totalRuns)
        assertTrue(PausedRunManager.hasPausedRun(save))
        assertTrue("live engine held in memory", PausedRunManager.holdsLiveEngine(save))
        assertNotNull("JSON fallback written", save.pausedRunSnapshot)
        assertTrue(synchronized(e) { e.paused })

        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        val battle = root(m).findViewWithTag<Button>("battle")
        val text = battle.text.toString()
        assertTrue(text, text.startsWith("RESUME RUN"))
        assertTrue(text, text.contains("Stage " + e.stage + " · Wave " + e.wave))
        assertNotNull(root(m).findViewWithTag<View>("abandonPausedRun"))
        // Hub entries stay usable while paused.
        assertNotNull(root(m).findViewWithTag<View>("cinderRunes"))
    }

    @Test(timeout = 60_000) fun resumeInSameProcessReturnsTheExactLiveRun() {
        val (_, e) = playAndPauseToHub()
        val wave = e.wave; val cash = e.cash; val hp = e.health; val timer = e.waveTimerSeconds
        val levels = e.runLevels.toList(); val mobs = e.mobs.size; val blessings = e.encodeBlessings()
        val kills = e.runStats.kills; val dmg = e.runStats.damageDealt
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        root(m).findViewWithTag<View>("battle").performClick()
        val next = shadowOf(m).nextStartedActivity
        assertNotNull(next)
        assertEquals(GameActivity::class.java.name, next.component!!.className)
        assertTrue(next.getBooleanExtra(GameActivity.EXTRA_RESUME_PAUSED, false))

        val g2 = Robolectric.buildActivity(GameActivity::class.java, next).setup().get()
        val r = engine(g2)
        assertSame("same live engine", e, r)
        assertEquals(wave, r.wave); assertEquals(cash, r.cash, 0.0); assertEquals(hp, r.health, 0.0)
        assertEquals(timer, r.waveTimerSeconds, 0f); assertEquals(levels, r.runLevels.toList())
        assertEquals(mobs, r.mobs.size); assertEquals(blessings, r.encodeBlessings())
        assertEquals(kills, r.runStats.kills); assertEquals(dmg, r.runStats.damageDealt, 0.0)
        assertTrue("comes back paused, pause menu shown", r.paused)
        assertEquals(View.VISIBLE, root(g2).findViewWithTag<View>("pausePanel").visibility)
        assertFalse("paused state cleared once resumed", PausedRunManager.hasPausedRun(save))
        assertNull(save.pausedRunSnapshot)
    }

    @Test(timeout = 60_000) fun hubWorkshopAndResearchBuysApplyOnResumeAndKeepInRunProgress() {
        val (_, e) = playAndPauseToHub()
        val wave = e.wave; val cash = e.cash; val levels = e.runLevels.toList()
        val hpRatio = e.health / e.maxHealth
        val dmgBefore = e.stats.damage
        save.ember = 1e12
        val bought = BulkBuy.buyWorkshopGrid(Upgrade.DAMAGE, save, BulkTier.X1)
        assertTrue("workshop buy", bought > 0)
        val wsLevel = save.level(Upgrade.DAMAGE)
        save.research[ResearchProject.LAB_HEALTH.saveKey] = 3
        val maxBefore = e.maxHealth

        val g2 = Robolectric.buildActivity(GameActivity::class.java, Intent(RuntimeEnvironment.getApplication(), GameActivity::class.java)
            .putExtra(GameActivity.EXTRA_RESUME_PAUSED, true)).setup().get()
        val r = engine(g2)
        assertSame(e, r)
        assertEquals(wsLevel, save.level(Upgrade.DAMAGE))
        assertEquals(3, save.level(ResearchProject.LAB_HEALTH))
        assertTrue("workshop Strike applies on resume", r.stats.damage > dmgBefore)
        assertTrue("Hull Integrity Research applies on resume", r.maxHealth > maxBefore)
        assertEquals("HP ratio kept", hpRatio, r.health / r.maxHealth, 1e-6)
        assertEquals(wave, r.wave); assertEquals(cash, r.cash, 0.0)
        assertEquals("in-run upgrades kept", levels, r.runLevels.toList())
    }

    @Test(timeout = 60_000) fun jsonFallbackSurvivesProcessRestartAndSaveRoundTrip() {
        val (_, e) = playAndPauseToHub()
        val wave = e.wave; val cash = e.cash; val stage = e.stage
        val levels = e.runLevels.toList(); val blessings = e.encodeBlessings(); val nextBlessing = e.blessings.nextChoiceWave
        val hpRatio = e.health / e.maxHealth; val kills = e.runStats.kills; val timer = e.waveTimerSeconds
        // Save to SharedPreferences and reload, as a restarted process would.
        val store = SaveStore(RuntimeEnvironment.getApplication())
        store.save(save)
        val loaded = store.load()
        assertNotNull(loaded.pausedRunSnapshot)
        val snap = PausedRunSnapshot.fromJson(loaded.pausedRunSnapshot)!!
        assertEquals(stage, snap.stage); assertEquals(wave, snap.wave)

        ReflectionHelpers.setField(app, "save", loaded)
        PausedRunManager.dropLiveForProcessRestart()
        assertFalse(PausedRunManager.holdsLiveEngine(loaded))
        assertTrue(PausedRunManager.hasPausedRun(loaded))
        loaded.ember = 1e12
        BulkBuy.buyWorkshopGrid(Upgrade.DAMAGE, loaded, BulkTier.X1)

        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        val battle = root(m).findViewWithTag<Button>("battle")
        assertTrue(battle.text.toString().startsWith("RESUME RUN"))
        val g2 = Robolectric.buildActivity(GameActivity::class.java, Intent(RuntimeEnvironment.getApplication(), GameActivity::class.java)
            .putExtra(GameActivity.EXTRA_RESUME_PAUSED, true)).setup().get()
        val r = engine(g2)
        assertNotSame("rebuilt from JSON", e, r)
        assertSame("bound to the loaded save", loaded, r.save)
        assertEquals(stage, r.stage); assertEquals(wave, r.wave)
        assertEquals(cash, r.cash, 1e-6)
        assertEquals(levels, r.runLevels.toList())
        assertEquals(blessings, r.encodeBlessings()); assertEquals(nextBlessing, r.blessings.nextChoiceWave)
        assertEquals(hpRatio, r.health / r.maxHealth, 1e-6)
        assertEquals(kills, r.runStats.kills)
        assertEquals(timer, r.waveTimerSeconds, 1e-3f)
        assertTrue(r.paused)
        assertNull(loaded.pausedRunSnapshot)
    }

    @Test(timeout = 60_000) fun activeBlessingsSurviveTheJsonFallback() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val e = engine(g)
        synchronized(e) {
            e.debugSkipWaves(e.blessings.nextChoiceWave - e.wave + 1)
            val offer = e.blessingOffer()
            assertTrue("a blessing choice is waiting", offer.isNotEmpty())
            assertTrue(e.chooseBlessing(offer.first()))
        }
        val picked = e.blessings.activeSummary().map { it.first.name to it.second }
        assertTrue(picked.isNotEmpty())
        g.onBackPressedDispatcher.onBackPressed()
        root(g).findViewWithTag<View>("pausePanel").findViewWithTag<View>("Emberwatch").performClick()
        PausedRunManager.dropLiveForProcessRestart()
        val g2 = Robolectric.buildActivity(GameActivity::class.java, Intent(RuntimeEnvironment.getApplication(), GameActivity::class.java)
            .putExtra(GameActivity.EXTRA_RESUME_PAUSED, true)).setup().get()
        val r = engine(g2)
        assertNotSame(e, r)
        assertEquals(picked, r.blessings.activeSummary().map { it.first.name to it.second })
        assertEquals(e.blessings.nextChoiceWave, r.blessings.nextChoiceWave)
    }

    @Test(timeout = 60_000) fun abandoningThePausedRunFromTheHubClearsIt() {
        playAndPauseToHub()
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        val runsBefore = save.totalRuns
        ReflectionHelpers.callInstanceMethod<Unit>(m, "abandonPausedRun")
        assertFalse(PausedRunManager.hasPausedRun(save))
        assertNull(save.pausedRunSnapshot)
        assertEquals("abandoned paused run is settled", runsBefore + 1, save.totalRuns)
        m.recreate()
        val m2 = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        assertFalse(root(m2).findViewWithTag<Button>("battle").text.toString().startsWith("RESUME RUN"))
        assertNull(root(m2).findViewWithTag<View>("abandonPausedRun"))
    }

    @Test(timeout = 60_000) fun abandoningOrFinishingTheResumedRunClearsTheSnapshot() {
        playAndPauseToHub()
        val g2 = Robolectric.buildActivity(GameActivity::class.java, Intent(RuntimeEnvironment.getApplication(), GameActivity::class.java)
            .putExtra(GameActivity.EXTRA_RESUME_PAUSED, true)).setup().get()
        assertNull(save.pausedRunSnapshot)
        // Park it again, then abandon from the pause menu.
        g2.onBackPressedDispatcher.onBackPressed()
        root(g2).findViewWithTag<View>("pausePanel").findViewWithTag<View>("Emberwatch").performClick()
        assertNotNull(save.pausedRunSnapshot)
        val g3 = Robolectric.buildActivity(GameActivity::class.java, Intent(RuntimeEnvironment.getApplication(), GameActivity::class.java)
            .putExtra(GameActivity.EXTRA_RESUME_PAUSED, true)).setup().get()
        g3.onQuit()
        assertNull(save.pausedRunSnapshot)
        assertFalse(PausedRunManager.hasPausedRun(save))
    }

    private fun blueOrPurple(c: Int): Boolean {
        if (Color.alpha(c) == 0) return false
        val hsv = FloatArray(3); Color.colorToHSV(c, hsv)
        return hsv[1] > 0.15f && hsv[0] in 185f..300f
    }

    @Test(timeout = 60_000) fun newPauseAndHubControlsUseNoBlueOrPurple() {
        playAndPauseToHub()
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        val battle = root(m).findViewWithTag<Button>("battle")
        assertFalse(blueOrPurple(battle.currentTextColor))
        val abandon = root(m).findViewWithTag<TextView>("abandonPausedRun")
        assertFalse(blueOrPurple(abandon.currentTextColor))
        (abandon.background as? ColorDrawable)?.let { assertFalse(blueOrPurple(it.color)) }
        val g = Robolectric.buildActivity(GameActivity::class.java, Intent(RuntimeEnvironment.getApplication(), GameActivity::class.java)
            .putExtra(GameActivity.EXTRA_RESUME_PAUSED, true)).setup().get()
        val b = root(g).findViewWithTag<Button>("Emberwatch")
        assertNotNull(b)
        assertFalse(blueOrPurple(b.currentTextColor))
    }

    @Test fun newCodeAndStringsAvoidBannedWords() {
        val banned = listOf("exten" + "sion", "Multi" + "shot", "Light " + "Speed", "Rapid " + "Fire", "Bounce " + "Shot", "Re" + "nd")
        val files = listOf(
            "src/main/java/com/toasteralley/emberwatch/core/PausedRun.kt",
        ).map { File(it) }
        for (f in files) {
            assertTrue(f.path, f.exists())
            val text = f.readText()
            for (w in banned) assertFalse(f.path + " contains " + w, text.contains(w, ignoreCase = w != "Re" + "nd"))
        }
        playAndPauseToHub()
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        val texts = walk(root(m)).filterIsInstance<TextView>().map { it.text.toString() }
        for (t in texts) for (w in banned) assertFalse(t, t.contains(w))
    }
}
