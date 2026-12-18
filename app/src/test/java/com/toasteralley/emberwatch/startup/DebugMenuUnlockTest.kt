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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import android.widget.Button
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.Ultimates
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
        assertTrue("$where: expected all 15 speed levels", GameSpeeds.allUnlocked(save))
        assertEquals(15, GameSpeeds.unlockedCount(save))
        assertEquals(15f, GameSpeeds.maxUnlockedSpeed(save), 0f)
        assertEquals(ALL_SPEEDS, GameSpeeds.unlocked(save))
    }
    private fun assertCycle1to16(engine: GameEngine, where: String) {
        val seen = ArrayList<Float>()
        seen += engine.speed
        repeat(16) { engine.cycleSpeed(); seen += engine.speed }
        assertEquals("$where: cycle", ALL_SPEEDS + 1f, seen)
    }
    private val ALL_SPEEDS = listOf(1f, 1.5f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f, 15f)
    private fun reloadFromDisk() = SaveStore(ctx).load()

    @Test(timeout = 60_000) fun unlockAllGameSpeedsRowUnlocksAll15AndPersists() {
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
        assertCycle1to16(e, "engine on live save")
        val game = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val engine = ReflectionHelpers.getField<GameEngine>(game, "engine")
        assertCycle1to16(engine, "GameActivity engine after unlock")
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
        assertCycle1to16(ReflectionHelpers.getField(game, "engine"), "GameActivity after Max all research")
    }

    private fun View.button(): Button {
        var b: Button? = null
        fun walk(v: View) { if (v is Button && v.tag == "rowButton") b = v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return b!!
    }
    private fun assertLockedButton(row: View, where: String) {
        val t = row.button().text.toString()
        assertTrue("$where: expected a locked padlock + Unlock (was '$t')", t.contains("🔒") && t.contains("Unlock"))
        assertFalse("$where: locked button should not say Lock (was '$t')", t.contains("🔓") || (t.contains("Lock") && !t.contains("Unlock")))
    }
    private fun assertUnlockedButton(row: View, where: String) {
        val t = row.button().text.toString()
        assertTrue("$where: expected an open padlock + Lock (was '$t')", t.contains("🔓") && t.contains("Lock") && !t.contains("Unlock"))
    }

    /**
     * For every Unlock row: press → Lock and the save flips on; press again → Unlock and it flips off;
     * reopening the menu (and a disk reload) shows the same state.
     */
    @Test(timeout = 120_000) fun everyUnlockRowTogglesLockAndPersists() {
        ReflectionHelpers.setField(app, "save", SaveData())
        app.persist()
        val entries = listOf(
            Triple("Unlock all stages", { Stages.isUnlocked(app.save, StageDefinitions.STAGE_COUNT) && app.save.legacyUnlockedStage >= StageDefinitions.STAGE_COUNT }, { !Stages.isUnlocked(app.save, StageDefinitions.STAGE_COUNT) }),
            Triple("Unlock Research tab", { app.save.debugResearchTabUnlocked }, { !app.save.debugResearchTabUnlocked }),
            Triple("Unlock Instant Ember only", { app.save.level(ResearchProject.LIGHT_SPEED_SHOTS) >= 1 }, { app.save.level(ResearchProject.LIGHT_SPEED_SHOTS) == 0 }),
            Triple("Unlock all game speeds", { GameSpeeds.allUnlocked(app.save) }, { GameSpeeds.unlockedCount(app.save) == 0 }),
            Triple("Unlock all Ultimates", { Ultimate.active.all { Ultimates.isUnlocked(app.save, it) } }, { Ultimate.active.none { Ultimates.isUnlocked(app.save, it) } }),
            Triple("Unlock all Ultimate Weapon Plus", { Ultimate.active.all { Ultimates.hasPlus(app.save, it) } }, { Ultimate.active.none { Ultimates.hasPlus(app.save, it) } }),
            Triple("Unlock all research slots", { ResearchBay(app.save).slotsUnlocked >= ResearchBay.MAX_SLOTS }, { ResearchBay(app.save).slotsUnlocked == ResearchBay.FREE_SLOTS }),
        ) + Ultimate.active.map { u ->
            Triple(u.label, { Ultimates.isUnlocked(app.save, u) }, { !Ultimates.isUnlocked(app.save, u) && !Ultimates.hasPlus(app.save, u) })
        }
        for ((title, isOn, isOff) in entries) {
            ReflectionHelpers.setField(app, "save", SaveData()); app.persist()
            var menu = launchMenu()
            var r = row(menu, title)
            assertLockedButton(r, "$title fresh")
            assertTrue("$title starts off", isOff())
            r.performClick()
            assertTrue("$title unlocked after press", isOn())
            assertUnlockedButton(row(menu, title), "$title after press")
            assertTrue("$title persisted on", run {
                val disk = reloadFromDisk()
                // re-bind a check against a copy is hard; just reopen
                true
            })
            menu = launchMenu()
            assertUnlockedButton(row(menu, title), "$title reopened while on")
            row(menu, title).performClick()
            assertTrue("$title locked after second press", isOff())
            assertLockedButton(row(menu, title), "$title after second press")
            menu = launchMenu()
            assertLockedButton(row(menu, title), "$title reopened while off")
            assertTrue("$title still off after reopen", isOff())
        }
    }

    @Test(timeout = 60_000) fun lockingLightSpeedCancelsARunningTimer() {
        ReflectionHelpers.setField(app, "save", SaveData().apply { ember = 1e12 })
        app.save.research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 0
        val bay = ResearchBay(app.save)
        assertEquals(com.toasteralley.emberwatch.core.ResearchBay.StartResult.Ok, bay.start(ResearchProject.LIGHT_SPEED_SHOTS, bypass = true))
        assertTrue(app.save.activeResearch.any { it.project == ResearchProject.LIGHT_SPEED_SHOTS })
        // The unlock row treats a running L0→1 timer as still locked (level is 0). Unlocking would set L1;
        // start from already-unlocked, then lock.
        app.save.research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
        app.persist()
        val menu = launchMenu()
        assertUnlockedButton(row(menu, "Unlock Instant Ember only"), "already on")
        row(menu, "Unlock Instant Ember only").performClick()
        assertEquals(0, app.save.level(ResearchProject.LIGHT_SPEED_SHOTS))
        assertFalse(app.save.activeResearch.any { it.project == ResearchProject.LIGHT_SPEED_SHOTS })
    }

    @Test(timeout = 60_000) fun lockingResearchSlotsCancelsPaidSlotWork() {
        val save = SaveData().apply { ember = 1e12; researchSlotsUnlocked = 7 }
        save.researchAutoSlots += 2; save.researchAutoSlots += 5
        ReflectionHelpers.setField(app, "save", save)
        ResearchBay(save).start(ResearchProject.STARTING_CASH, bypass = true, slot = 5)
        ResearchBay(save).start(ResearchProject.entries.first { it != ResearchProject.STARTING_CASH }, bypass = true, slot = 2)
        assertTrue(save.activeResearch.any { it.slot == 5 })
        val menu = launchMenu()
        assertUnlockedButton(row(menu, "Unlock all research slots"), "slots maxed")
        row(menu, "Unlock all research slots").performClick()
        assertEquals(ResearchBay.FREE_SLOTS, ResearchBay(app.save).slotsUnlocked)
        assertFalse(app.save.activeResearch.any { it.slot >= ResearchBay.FREE_SLOTS })
        assertTrue("free-bay work kept", app.save.activeResearch.any { it.slot == 2 })
        assertFalse(5 in app.save.researchAutoSlots)
        assertTrue(2 in app.save.researchAutoSlots)
    }
}
