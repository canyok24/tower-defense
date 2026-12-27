package com.toasteralley.emberwatch.stats

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.core.LifetimeStats
import com.toasteralley.emberwatch.core.ProgressionReset
import com.toasteralley.emberwatch.core.RunStats
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StatsContext
import com.toasteralley.emberwatch.core.StatsRecovery
import com.toasteralley.emberwatch.core.StatsReport
import com.toasteralley.emberwatch.data.SaveStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Start Date: persistent first-start timestamp on the Lifetime tab (Dec 27, 2026). */
@RunWith(RobolectricTestRunner::class)
class GameStartedStatTest {
    private fun store() = SaveStore(ApplicationProvider.getApplicationContext<Context>())
    private fun prefs() = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("emberwatch_save", Context.MODE_PRIVATE)

    @Test fun freshSaveStampsStartDateOnFirstLoad() {
        prefs().edit().clear().commit()
        val before = System.currentTimeMillis()
        val d = store().load()
        val after = System.currentTimeMillis()
        assertTrue(d.lifetime.gameStartedAtMs > 0L)
        assertTrue(d.lifetime.gameStartedAtMs in before..after)
        // Persisted right away, so the next launch reads the same stamp.
        val again = store().load()
        assertEquals(d.lifetime.gameStartedAtMs, again.lifetime.gameStartedAtMs)
    }

    @Test fun olderSaveWithoutStartDateIsStampedOnceOnLoad() {
        prefs().edit().clear().commit()
        val old = SaveData().apply { lifetime.kills = 1234; lifetime.wavesCleared = 77 }
        val json = SaveStore.toJson(old)
        json.getJSONObject("lifetimeStats").remove("gameStartedAtMs")
        prefs().edit().putString("save", json.toString()).commit()
        val before = System.currentTimeMillis()
        val loaded = store().load()
        assertTrue(loaded.lifetime.gameStartedAtMs >= before)
        assertEquals(1234L, loaded.lifetime.kills)
        val stamped = loaded.lifetime.gameStartedAtMs
        Thread.sleep(5)
        assertEquals(stamped, store().load().lifetime.gameStartedAtMs)
    }

    @Test fun jsonRoundTripPreservesExactStartDate() {
        val l = LifetimeStats().apply { gameStartedAtMs = 1_700_000_123_456L }
        val back = LifetimeStats.fromJson(JSONObject(l.toJson().toString()))
        assertEquals(1_700_000_123_456L, back.gameStartedAtMs)
        val d = SaveData().apply { lifetime.gameStartedAtMs = 1_650_000_000_001L }
        val backSave = SaveStore.fromJson(JSONObject(SaveStore.toJson(d).toString()))
        assertEquals(1_650_000_000_001L, backSave.lifetime.gameStartedAtMs)
        assertEquals(0L, LifetimeStats.fromJson(JSONObject()).gameStartedAtMs)
    }

    @Test fun runsReloadsAndResetsNeverOverwriteStartDate() {
        val stamp = 1_600_000_000_000L
        val d = SaveData().apply { lifetime.gameStartedAtMs = stamp }
        assertFalse(d.lifetime.ensureGameStarted(System.currentTimeMillis()))
        d.lifetime.record(RunStats().apply { kills = 5 }, died = true)
        d.lifetime.record(RunStats().apply { kills = 9 }, died = false)
        assertEquals(stamp, d.lifetime.gameStartedAtMs)
        assertEquals(stamp, d.lifetime.copy().gameStartedAtMs)

        val s = store()
        s.save(d)
        val loaded = s.load()
        assertEquals(stamp, loaded.lifetime.gameStartedAtMs)
        s.save(loaded)
        assertEquals(stamp, s.load().lifetime.gameStartedAtMs)

        // Snapshot recovery from an older snapshot without the field keeps the stamp.
        val snap = SaveData().apply { lifetime.gameStartedAtMs = stamp }
        StatsRecovery.snapshot(snap, RunStats(), 1000L, 1f, 0.0, 1)
        val pj = JSONObject(snap.pendingLifetime!!)
        pj.remove("gameStartedAtMs")
        snap.pendingLifetime = pj.toString()
        assertTrue(StatsRecovery.recover(snap))
        assertEquals(stamp, snap.lifetime.gameStartedAtMs)

        // Full wipe keeps the first start.
        ProgressionReset.resetAll(loaded)
        assertEquals(stamp, loaded.lifetime.gameStartedAtMs)
    }

    @Test fun lifetimeReportShowsStartDateRow() {
        val tz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Anchorage"))
            val ms = SimpleDateFormat("h:mm a, MMMM d, yyyy", Locale.US).apply { timeZone = TimeZone.getDefault() }
                .parse("3:42 PM, December 27, 2026")!!.time
            assertEquals("3:42 PM, December 27, 2026", StatsReport.startDate(ms))
            val l = LifetimeStats().apply { gameStartedAtMs = ms }
            val habits = StatsReport.lifetime(l, StatsContext()).first { it.title == StatsReport.HABITS }
            val row = habits.rows.first { it.label == "Start Date" }
            assertEquals("3:42 PM, December 27, 2026", row.value)
            val since = habits.rows.indexOfFirst { it.label == "Stats since" }
            assertEquals(since + 1, habits.rows.indexOf(row))
            assertEquals(Date(ms).time, ms)

            val unset = StatsReport.lifetime(LifetimeStats(), StatsContext()).first { it.title == StatsReport.HABITS }
            assertEquals("—", unset.rows.first { it.label == "Start Date" }.value)
        } finally {
            TimeZone.setDefault(tz)
        }
    }
}
