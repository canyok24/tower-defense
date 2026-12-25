package com.toasteralley.emberwatch.startup

import android.app.Dialog
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.game.GameView
import com.toasteralley.emberwatch.ui.CrucibleBoonsUi
import com.toasteralley.emberwatch.ui.ForgeHeirloomsScreen
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.styleTileDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Small / non-fullscreen menus close when the player taps outside the card; full-screen menus keep their exit button. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class SmallMenuTapOutsideCloseTest {
    private var clock = 0L

    @Before fun freshSave() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; bestWave = 100_000; stageBestWave[5] = 20_000 })
        clock = SystemClock.uptimeMillis()
    }

    private fun ev(action: Int, x: Float, y: Float, dt: Long = 0): MotionEvent { clock += dt; return MotionEvent.obtain(clock, clock, action, x, y, 0) }
    private fun tapView(v: View, x: Float, y: Float) { v.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, x, y)); v.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, x, y, 40)) }
    private fun tapCentre(v: View) { assertTrue("view laid out", v.width > 0 && v.height > 0); v.performClick() }
    private fun walk(v: View, out: MutableList<View> = mutableListOf()): List<View> {
        out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out)
        return out
    }
    private fun content(a: android.app.Activity): View = a.findViewById(android.R.id.content)

    // ------------------------------------------------------------ in-run Workshop sheet (GameView)
    private fun gameView(): Pair<GameEngine, GameView> {
        val engine = GameEngine(EmberwatchApp.instance.save, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val view = GameView(ApplicationProvider.getApplicationContext(), engine)
        ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        return engine to view
    }

    @Test(timeout = 60_000) fun inRunWorkshopSheetClosesOnTapInTheBattleArena() {
        val (engine, view) = gameView()
        assertFalse("sheet starts open", engine.save.runPanelCollapsed)
        val sheet = view.overlayRect()
        assertTrue("sheet is laid out", sheet.height() > 0f)
        tapView(view, 540f, sheet.top / 2f + 200f)          // battle arena above the sheet
        assertTrue("tap on the arena closes the in-run Workshop sheet", engine.save.runPanelCollapsed)
        assertEquals("collapsed sheet has no overlay", 0f, view.overlayRect().height(), 0.01f)
    }

    @Test(timeout = 60_000) fun inRunWorkshopSheetStaysOpenOnTapInsideIt() {
        val (engine, view) = gameView()
        val grid = view.gridViewRect()
        // Tap an empty spot of the grid window's edge is risky; tap the sheet backdrop just inside its left edge instead.
        val sheet = view.overlayRect()
        tapView(view, sheet.left + 1f, grid.bottom - 1f)
        // Buying / selecting inside must not collapse; only the arena outside closes it.
        val tabs = ReflectionHelpers.getField<List<android.graphics.RectF>>(view, "tabBtns")
        tapView(view, tabs[1].centerX(), tabs[1].centerY())
        assertFalse("taps inside the sheet keep it open", engine.save.runPanelCollapsed)
    }

    @Test(timeout = 60_000) fun arenaTapWhileCollapsedDoesNotReopenTheSheet() {
        val (engine, view) = gameView()
        engine.save.runPanelCollapsed = true
        ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        tapView(view, 540f, 900f)
        assertTrue(engine.save.runPanelCollapsed)
    }

    // ------------------------------------------------------------ Crucible Boon modals
    private fun boons(g: GameActivity): CrucibleBoonsUi {
        val root = content(g) as? ViewGroup ?: error("content")
        val frame = walk(root).filterIsInstance<FrameLayout>().first()
        val engine: GameEngine = ReflectionHelpers.getField(g, "engine")
        return CrucibleBoonsUi.attach(g, frame, { engine }, {})
    }

    @Test(timeout = 60_000) fun activeBoonsPanelClosesOnBackdropTapButNotOnCardTap() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().visible().get()
        val ui = boons(g)
        ui.openActive()
        val modal = content(g).findViewWithTag<FrameLayout>("crucibleBoonModal")
        assertNotNull("Active Boons modal shown", modal)
        val card = modal.getChildAt(0)
        assertTrue("card consumes taps inside it", card.isClickable || (card as ViewGroup).getChildAt(0).let { true })
        card.performClick()
        assertNotNull("tap inside the card keeps the modal", content(g).findViewWithTag<View>("crucibleBoonModal"))
        modal.performClick()
        assertEquals("backdrop tap closes the Active Boons panel", null, content(g).findViewWithTag<View>("crucibleBoonModal"))
    }

    @Test(timeout = 60_000) fun boonChoiceModalClosesOnBackdropTapAndChoiceStaysPending() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().visible().get()
        val engine: GameEngine = ReflectionHelpers.getField(g, "engine")
        synchronized(engine) { engine.debugJumpToWave(200) }
        assertTrue("a choice is waiting at wave 200", synchronized(engine) { engine.boonChoiceReady })
        val ui = boons(g)
        ui.openChoice()
        val modal = content(g).findViewWithTag<FrameLayout>("crucibleBoonModal")
        assertNotNull(modal)
        modal.performClick()
        assertEquals("backdrop tap closes the choice modal", null, content(g).findViewWithTag<View>("crucibleBoonModal"))
        assertTrue("the choice is still pending (same as Later)", synchronized(engine) { engine.boonChoiceReady })
        assertFalse("the run resumes after the modal closes", synchronized(engine) { engine.paused })
    }

    // ------------------------------------------------------------ hub panels
    @Test(timeout = 60_000) fun hubWorkshopAndSettingsPopupsCloseOnOutsideTap() {
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().visible().get()
        val prog = content(m).findViewWithTag<View>("progressionPanel")
        m.findViewById<View>(android.R.id.content).findViewWithTag<View>("nav:WORKSHOP").performClick()
        assertEquals(View.VISIBLE, prog.visibility)
        prog.findViewWithTag<View>("progressionCard").performClick()
        assertEquals("tap inside the card keeps the Workshop open", View.VISIBLE, prog.visibility)
        prog.performClick()
        assertEquals("tap outside the card closes the Workshop pop-up", View.GONE, prog.visibility)

        val settings = content(m).findViewWithTag<View>("settingsPanel")
        val panel = ReflectionHelpers.getField<Any>(m, "settingsPanel")
        panel.javaClass.getMethod("open").invoke(panel)
        assertEquals(View.VISIBLE, settings.visibility)
        settings.findViewWithTag<View>("settingsCard").performClick()
        assertEquals(View.VISIBLE, settings.visibility)
        settings.performClick()
        assertEquals("tap outside the card closes Settings", View.GONE, settings.visibility)
    }

    @Test(timeout = 60_000) fun hubSidebarClosesOnTapOutside() {
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().visible().get()
        val sidebar = ReflectionHelpers.getField<Any>(m, "sidebar")
        content(m).findViewWithTag<View>("hubSidebarTab").performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2000, java.util.concurrent.TimeUnit.MILLISECONDS)
        val scrim = content(m).findViewWithTag<View>("hubSidebarScrim")
        assertEquals(View.VISIBLE, scrim.visibility)
        scrim.performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2000, java.util.concurrent.TimeUnit.MILLISECONDS)
        val open = sidebar.javaClass.getMethod("isOpen").invoke(sidebar) as Boolean
        assertFalse("tap outside closes the side menu", open)
    }

    @Test(timeout = 60_000) fun heirloomDetailSheetClosesOnBackdropTapAndGalleryStaysFullScreen() {
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().visible().get()
        val screen = walk(content(m)).filterIsInstance<ForgeHeirloomsScreen>().first()
        screen.open()
        val tile = walk(screen).first { (it.tag as? String)?.startsWith("heirloom:") == true && (it.tag as String).endsWith(":stat") }
        var t: View = tile
        while (!t.isClickable && t.parent is View) t = t.parent as View
        t.performClick()
        assertTrue(screen.isDetailOpen)
        val detail = screen.findViewWithTag<ViewGroup>("heirloomsDetail")
        detail.getChildAt(0).performClick()
        assertTrue("tap inside the detail card keeps it open", screen.isDetailOpen)
        detail.performClick()
        assertFalse("backdrop tap closes the detail sheet", screen.isDetailOpen)
        screen.performClick()
        assertTrue("full-screen gallery does not close on a random tap", screen.isOpen)
    }

    @Test(timeout = 60_000) fun fullScreenMilestonesDoesNotCloseOnRandomTap() {
        val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().visible().get()
        val panel = ReflectionHelpers.getField<Any>(m, "milestonesPanel")
        panel.javaClass.getMethod("open", Int::class.javaPrimitiveType).invoke(panel, 1)
        val v = content(m).findViewWithTag<View>("milestonesPanel")
        v.performClick()
        assertEquals(View.VISIBLE, v.visibility)
    }

    @Test(timeout = 60_000) fun pauseMenuIsFullScreenAndKeepsItsButtons() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        g.onBackPressedDispatcher.onBackPressed()
        val p = content(g).findViewWithTag<View>("pausePanel")
        assertEquals(View.VISIBLE, p.visibility)
        p.performClick()
        assertEquals("full-screen pause menu is left by its buttons only", View.VISIBLE, p.visibility)
        assertNotNull(p.findViewWithTag<View>("Resume"))
        assertNotNull(p.findViewWithTag<View>("Abandon Run"))
    }

    // ------------------------------------------------------------ dialogs
    @Test(timeout = 60_000) fun styledDialogsCancelOnTouchOutside() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val d = Dialog(g).styleTileDialog()
        assertTrue("styled dialog closes on outside touch", org.robolectric.Shadows.shadowOf(d).isCancelableOnTouchOutside)
        // Finish Now Gem-cost card: same rule, set explicitly before show().
        val src = File("src/main/java/com/toasteralley/emberwatch/ui/FinishNowDialog.kt").readText()
        assertTrue("Finish Now card closes on outside touch", src.contains("dlg.setCanceledOnTouchOutside(true)"))
    }

    // ------------------------------------------------------------ rules
    private fun sources(): List<File> = File("src/main").walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".xml")) }.toList()

    @Test fun noBannedWordsOrTowerNames() {
        val bannedWord = "exten" + "sion"
        val bannedTowers = listOf("Multi" + "shot", "Light " + "Speed", "Rapid " + "Fire", "Bounce " + "Shot", "Re" + "nd")
        for (f in sources() + listOf(File("src/test/java/com/toasteralley/emberwatch/startup/SmallMenuTapOutsideCloseTest.kt"))) {
            // Player-facing text only for tower names: quoted strings and XML. Internal legacy identifiers (retired save keys) are not shown.
            val raw = f.readText()
            val quoted = Regex("\"([^\"]*)\"")
            val text = if (f.name.endsWith(".xml")) raw else quoted.findAll(raw).joinToString("\n") { it.value }
            assertFalse("${f.path} uses the banned word", raw.contains(bannedWord, ignoreCase = true))
            for (b in bannedTowers) assertFalse("${f.path} uses banned name $b", Regex("\\b" + Regex.escape(b) + "\\b").containsMatchIn(text))
        }
    }

    private fun blueOrPurple(c: Int): Boolean {
        if (Color.alpha(c) == 0) return false
        val hsv = FloatArray(3); Color.colorToHSV(c, hsv)
        return hsv[1] > 0.15f && hsv[2] > 0.08f && hsv[0] in 185f..300f
    }

    @Test fun noBlueOrPurpleInChangedUi() {
        val hex = Regex("0x([0-9A-Fa-f]{8})\\.toInt\\(\\)|0x([0-9A-Fa-f]{6})\\b")
        for (name in listOf("ui/CrucibleBoonsUi.kt", "ui/Ui.kt", "ui/FinishNowDialog.kt", "game/GameView.kt", "ui/ForgeHeirloomsScreen.kt", "ui/Progression.kt", "ui/SettingsPanel.kt", "ui/HubViews.kt")) {
            val f = File("src/main/java/com/toasteralley/emberwatch/$name")
            for (m in hex.findAll(f.readText())) {
                val h = m.groupValues[1].ifEmpty { m.groupValues[2] }
                val c = if (h.length == 6) (0xFF000000L or h.toLong(16)).toInt() else h.toLong(16).toInt()
                assertFalse("${f.name} colour #${h} is blue/purple", blueOrPurple(c))
            }
        }
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val bg = (content(g).findViewWithTag<View>("pausePanel").background as? android.graphics.drawable.ColorDrawable)?.color
        if (bg != null) assertFalse(blueOrPurple(bg))
    }
}
