package com.toasteralley.emberwatch.core

import android.content.Context
import android.content.DialogInterface
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.debug.DebugGrants
import com.toasteralley.emberwatch.debug.DebugMenuActivity
import com.toasteralley.emberwatch.debug.DebugStartupGrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import android.view.View
import android.view.ViewGroup

/** 1.3.72 / 1.3.73: one-time debug startup grant of +1M Ember / Mithril / Diamonds, and the "+1M All" Management Override button. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class DebugMillionGrantTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val app get() = EmberwatchApp.instance
    private val prefs get() = ctx.getSharedPreferences(DebugStartupGrant.PREFS, Context.MODE_PRIVATE)

    @Before fun fresh() {
        ReflectionHelpers.setField(app, "save", SaveData())
        prefs.edit().clear().commit()
    }

    private fun balances(s: SaveData) = Triple(s.ember, s.mithril, s.diamonds)

    @Test fun robolectricIsDetectedAsUnitTestAndAppStartupDoesNotGrant() {
        assertTrue(DebugStartupGrant.isUnitTest())
        // The real app startup path is what Robolectric runs; balances must stay fresh.
        assertEquals(Triple(0.0, 0L, 0L), balances(app.save))
        assertFalse(prefs.getBoolean(DebugStartupGrant.FLAG, false))
    }

    @Test fun grantAppliesOnceToAnExistingSaveAndSurvivesRelaunch() {
        val save = SaveData().apply { ember = 250.0; mithril = 7; diamonds = 3 }   // an existing save from 1.3.70
        assertTrue(DebugStartupGrant.applyOnce(ctx, save, { SaveStore(ctx).save(save) }, debug = true, unitTest = false))
        assertEquals(Triple(1_000_250.0, 1_000_007L, 1_000_003L), balances(save))
        assertTrue(prefs.getBoolean(DebugStartupGrant.FLAG, false))
        val loaded = SaveStore(ctx).load()
        assertEquals(Triple(1_000_250.0, 1_000_007L, 1_000_003L), balances(loaded))
        // Next launch: no second grant.
        assertFalse(DebugStartupGrant.applyOnce(ctx, loaded, { SaveStore(ctx).save(loaded) }, debug = true, unitTest = false))
        assertEquals(Triple(1_000_250.0, 1_000_007L, 1_000_003L), balances(loaded))
    }

    @Test fun releaseBuildsAndUnitTestsNeverGrant() {
        val save = SaveData()
        assertFalse(DebugStartupGrant.applyOnce(ctx, save, {}, debug = false, unitTest = false))
        assertFalse(DebugStartupGrant.applyOnce(ctx, save, {}, debug = true, unitTest = true))
        assertEquals(Triple(0.0, 0L, 0L), balances(save))
        assertFalse(prefs.getBoolean(DebugStartupGrant.FLAG, false))
    }

    @Test fun resetAllWipesToZeroAndTheGrantIsNotReapplied() {
        val save = SaveData()
        assertTrue(DebugStartupGrant.applyOnce(ctx, save, { SaveStore(ctx).save(save) }, debug = true, unitTest = false))
        ReflectionHelpers.setField(app, "save", save)
        val menu = Robolectric.buildActivity(DebugMenuActivity::class.java).setup().get()
        row(menu, "Reset All").performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(Triple(0.0, 0L, 0L), balances(app.save))
        assertTrue("flag survives Reset All", prefs.getBoolean(DebugStartupGrant.FLAG, false))
        // Relaunch after the reset: still zero.
        val reloaded = SaveStore(ctx).load()
        assertFalse(DebugStartupGrant.applyOnce(ctx, reloaded, { SaveStore(ctx).save(reloaded) }, debug = true, unitTest = false))
        assertEquals(Triple(0.0, 0L, 0L), balances(reloaded))
    }

    @Test fun plusOneMillionAllButtonAddsOneMillionOfEachEveryTap() {
        val menu = Robolectric.buildActivity(DebugMenuActivity::class.java).setup().get()
        row(menu, "+1M All").performClick()
        assertEquals(Triple(1_000_000.0, 1_000_000L, 1_000_000L), balances(app.save))
        row(menu, "+1M All").performClick()
        assertEquals(Triple(2_000_000.0, 2_000_000L, 2_000_000L), balances(app.save))
        assertEquals(Triple(2_000_000.0, 2_000_000L, 2_000_000L), balances(SaveStore(ctx).load()))
    }

    @Test fun upgradeFrom1373DebugGetsTheGrantOnceMore() {
        // A 1.3.73-debug install already used its grant: the 1.3.73 flag is set.
        prefs.edit().putBoolean("debug_grant_1m_currencies_v1373", true).commit()
        assertEquals("debug_grant_1m_currencies_v1374", DebugStartupGrant.FLAG)
        val save = SaveData().apply { ember = 1_000_000.0; mithril = 1_000_000; diamonds = 1_000_000 }
        assertTrue(DebugStartupGrant.applyOnce(ctx, save, { SaveStore(ctx).save(save) }, debug = true, unitTest = false))
        assertEquals(Triple(2_000_000.0, 2_000_000L, 2_000_000L), balances(save))
        val loaded = SaveStore(ctx).load()
        assertFalse(DebugStartupGrant.applyOnce(ctx, loaded, { SaveStore(ctx).save(loaded) }, debug = true, unitTest = false))
        assertEquals(Triple(2_000_000.0, 2_000_000L, 2_000_000L), balances(loaded))
    }

    @Test fun grantAllMillionIsAdditive() {
        val s = SaveData().apply { ember = 5.0 }
        DebugGrants.grantAllMillion(s)
        assertEquals(Triple(1_000_005.0, 1_000_000L, 1_000_000L), balances(s))
    }

    @Test fun upgradeFrom1372DebugGetsTheGrantOnceMore() {
        // A 1.3.72-debug install already used its grant: the old flag is set.
        prefs.edit().putBoolean("debug_grant_1m_currencies_v1371", true).commit()
        assertEquals("debug_grant_1m_currencies_v1374", DebugStartupGrant.FLAG)
        val save = SaveData().apply { ember = 1_000_000.0; mithril = 1_000_000; diamonds = 1_000_000 }
        assertTrue(DebugStartupGrant.applyOnce(ctx, save, { SaveStore(ctx).save(save) }, debug = true, unitTest = false))
        assertEquals(Triple(2_000_000.0, 2_000_000L, 2_000_000L), balances(save))
        // Later launches of 1.3.73: no second grant.
        val loaded = SaveStore(ctx).load()
        assertFalse(DebugStartupGrant.applyOnce(ctx, loaded, { SaveStore(ctx).save(loaded) }, debug = true, unitTest = false))
        assertEquals(Triple(2_000_000.0, 2_000_000L, 2_000_000L), balances(loaded))
        // Release builds still never grant, even with the new key unset.
        prefs.edit().clear().commit()
        assertFalse(DebugStartupGrant.applyOnce(ctx, loaded, {}, debug = false, unitTest = false))
        assertEquals(Triple(2_000_000.0, 2_000_000L, 2_000_000L), balances(loaded))
    }

    private fun row(activity: android.app.Activity, title: String): View {
        val v = find(activity.window.decorView, title)
        assertTrue("row '$title' not in the debug list", v != null)
        return v!!
    }
    private fun find(root: View, title: String): View? {
        if (root.tag == title || root.contentDescription == title) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), title)?.let { return it }
        return null
    }
}
