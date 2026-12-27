package com.toasteralley.emberwatch.debug

import android.content.Context
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.core.SaveData

/**
 * DEBUG SOURCE SET ONLY - one-time startup grant of +1,000,000 Ember, +1,000,000 Mithril and +1,000,000 Diamonds.
 *
 * 1.3.73: the flag key moved from debug_grant_1m_currencies_v1371 to debug_grant_1m_currencies_v1373, so a save that
 * already received the 1.3.72 grant gets +1M of each currency once more on the first launch of 1.3.73.
 * 1.3.74: the flag key moved to debug_grant_1m_currencies_v1374, so a save that already received the 1.3.73 grant gets
 * +1M of each currency once more on the first launch of 1.3.74.
 * Runs once per install from [com.toasteralley.emberwatch.EmberwatchApp.onCreate], right after the save loads,
 * so an existing save from an older debug build gets the currencies on the first launch of this build.
 * The "already granted" flag lives in its own SharedPreferences file (not in the save JSON), so the debug
 * Reset All wipe never clears it and the grant is never re-applied after a reset.
 * Never runs in release builds (BuildConfig.DEBUG is false and this file is not part of release) and never
 * inside Robolectric unit tests, so existing tests keep their fresh balances.
 */
object DebugStartupGrant {
    const val PREFS = "emberwatch_debug_grants"
    const val FLAG = "debug_grant_1m_currencies_v1374"
    const val AMOUNT = 1_000_000L

    /** True when running under Robolectric (JVM unit tests). Robolectric is never on the device classpath. */
    fun isUnitTest(): Boolean = try {
        Class.forName("org.robolectric.RuntimeEnvironment")
        true
    } catch (t: Throwable) {
        false
    }

    /** Adds +1M of each currency once. Returns true when the grant was applied. */
    fun applyOnce(context: Context, save: SaveData, persist: () -> Unit): Boolean =
        applyOnce(context, save, persist, BuildConfig.DEBUG, isUnitTest())

    /** Testable core: the caller decides [debug] and [unitTest]. */
    fun applyOnce(context: Context, save: SaveData, persist: () -> Unit, debug: Boolean, unitTest: Boolean): Boolean {
        if (!debug || unitTest) return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(FLAG, false)) return false
        DebugGrants.grantAllMillion(save)
        persist()
        prefs.edit().putBoolean(FLAG, true).commit()
        return true
    }
}
