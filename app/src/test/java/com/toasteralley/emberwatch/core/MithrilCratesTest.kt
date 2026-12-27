package com.toasteralley.emberwatch.core

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.StoreActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The five locked Mithril Crates: prices, Mithril, bonus Diamonds, idempotent grants, and the Store display. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MithrilCratesTest {

    private val expected = listOf(
        Triple("mithril_crate_1", "$9.99", 75L to 250L),
        Triple("mithril_crate_2", "$19.99", 160L to 550L),
        Triple("mithril_crate_3", "$29.99", 250L to 850L),
        Triple("mithril_crate_4", "$59.99", 625L to 1_250L),
        Triple("mithril_crate_5", "$99.99", 1_100L to 1_750L),
    )

    @Test fun fiveCratesWithLockedPricesMithrilAndBonusDiamonds() {
        assertEquals(5, StonePacks.ALL.size)
        assertEquals(listOf("Crate 1", "Crate 2", "Crate 3", "Crate 4", "Crate 5"), StonePacks.ALL.map { it.title })
        expected.forEachIndexed { i, (id, price, amounts) ->
            val c = StonePacks.ALL[i]
            assertEquals(id, c.id)
            assertEquals(price, c.listPrice)
            assertEquals("mithril of $id", amounts.first, c.mithril)
            assertEquals("bonus diamonds of $id", amounts.second, c.bonusDiamonds)
            assertEquals(c, StonePacks.byId(id))
        }
        // Bigger crates are never worse per dollar than smaller ones.
        val perDollar = StonePacks.ALL.map { it.mithril / it.listPrice.removePrefix("$").toDouble() }
        for (i in 1 until perDollar.size) assertTrue(perDollar[i] >= perDollar[i - 1])
    }

    @Test fun crateIdsAreUniqueAndDoNotClashWithOtherProducts() {
        val crateIds = StonePacks.ALL.map { it.id }
        assertEquals(crateIds.size, crateIds.toSet().size)
        assertTrue(crateIds.none { it in Products.IDS || it in DiamondPacks.IDS })
        assertTrue(StonePacks.IDS.containsAll(crateIds))
        assertEquals(StonePacks.IDS.size, StonePacks.IDS.toSet().size)
    }

    @Test fun eachCrateGrantsMithrilAndBonusDiamondsExactlyOnce() {
        for ((id, _, amounts) in expected) {
            val s = SaveData()
            s.mithril = 10; s.diamonds = 7
            val first = StonePacks.grantCrate(s, "tok-$id", listOf(id))
            assertEquals(CrateGrant(amounts.first, amounts.second), first)
            assertTrue(first.granted)
            assertEquals(10 + amounts.first, s.mithril)
            assertEquals(7 + amounts.second, s.diamonds)
            // Replays of the same token (restart, restore, pending -> purchased) grant nothing more.
            repeat(3) {
                val again = StonePacks.grantCrate(s, "tok-$id", listOf(id))
                assertEquals(CrateGrant(0, 0), again)
                assertFalse(again.granted)
            }
            assertEquals(10 + amounts.first, s.mithril)
            assertEquals(7 + amounts.second, s.diamonds)
            assertEquals(1, s.lifetime.storePurchases)
            assertEquals(amounts.first, s.lifetime.mithrilBought)
            assertEquals(amounts.second, s.lifetime.diamondsBought)
        }
    }

    @Test fun differentTokensEachGrantAndStayIdempotentAcrossBothApis() {
        val s = SaveData()
        assertEquals(75L, StonePacks.grant(s, "a", listOf("mithril_crate_1")))
        assertEquals(250L, s.diamonds)
        assertEquals(CrateGrant(0, 0), StonePacks.grantCrate(s, "a", listOf("mithril_crate_1")))
        assertEquals(CrateGrant(1_100, 1_750), StonePacks.grantCrate(s, "b", listOf("mithril_crate_5")))
        assertEquals(0L, StonePacks.grant(s, "b", listOf("mithril_crate_5")))
        assertEquals(1_175L, s.mithril)
        assertEquals(2_000L, s.diamonds)
    }

    @Test fun unknownEmptyAndDiamondPackTokensGrantNothing() {
        val s = SaveData()
        assertEquals(CrateGrant(0, 0), StonePacks.grantCrate(s, "x", listOf("unknown_product")))
        assertEquals(CrateGrant(0, 0), StonePacks.grantCrate(s, "y", listOf("gems_750")))
        assertEquals(CrateGrant(0, 0), StonePacks.grantCrate(s, "", listOf("mithril_crate_3")))
        assertEquals(0L, s.mithril); assertEquals(0L, s.diamonds)
        assertTrue(s.processedStoneTokens.isEmpty())
        // A Diamond pack token already processed cannot be reused by a crate grant.
        assertEquals(750L, DiamondPacks.grant(s, "g", listOf("gems_750")))
        assertEquals(CrateGrant(0, 0), StonePacks.grantCrate(s, "g", listOf("mithril_crate_3")))
        assertEquals(750L, s.diamonds); assertEquals(0L, s.mithril)
    }

    @Test fun retiredPacksAreNotSoldButUnconsumedPurchasesStillGrant() {
        assertTrue(StonePacks.LEGACY.none { it in StonePacks.ALL })
        assertEquals(listOf("stones_small", "stones_medium", "stones_large"), StonePacks.LEGACY.map { it.id })
        val s = SaveData()
        assertEquals(CrateGrant(300, 0), StonePacks.grantCrate(s, "old", listOf("stones_medium")))
        assertEquals(CrateGrant(0, 0), StonePacks.grantCrate(s, "old", listOf("stones_medium")))
        assertEquals(300L, s.mithril); assertEquals(0L, s.diamonds)
    }

    @Test fun appBillingHookGrantsBothCurrenciesAndPersists() {
        val app = ApplicationProvider.getApplicationContext<EmberwatchApp>()
        app.save.mithril = 0; app.save.diamonds = 0
        val hook = app.billing.crateGrant!!
        assertEquals(CrateGrant(625, 1_250), hook("bill-1", listOf("mithril_crate_4")))
        assertEquals(CrateGrant(0, 0), hook("bill-1", listOf("mithril_crate_4")))
        assertEquals(625L, app.save.mithril)
        assertEquals(1_250L, app.save.diamonds)
        val loaded = SaveStore(app).load()
        assertEquals(625L, loaded.mithril)
        assertEquals(1_250L, loaded.diamonds)
        assertTrue("bill-1" in loaded.processedStoneTokens)
    }

    private fun texts(v: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (v is TextView) out += v.text.toString()
        if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    @Test fun storeShowsFiveCratesWithMithrilAndBonusDiamonds() {
        val app = ApplicationProvider.getApplicationContext<EmberwatchApp>()
        app.save.mithril = 1_234
        val a = Robolectric.buildActivity(StoreActivity::class.java).setup().get()
        val t = texts(a.window.decorView)
        val all = t.joinToString("\n")
        assertTrue(all, "MITHRIL CRATES" in t)
        assertFalse(all, "STONES" in t)
        assertTrue(all, all.contains("You have 1,234 Mithril"))
        val rows = listOf(
            "75 Mithril + 250 Bonus Diamonds · $9.99 crate",
            "160 Mithril + 550 Bonus Diamonds · $19.99 crate",
            "250 Mithril + 850 Bonus Diamonds · $29.99 crate",
            "625 Mithril + 1,250 Bonus Diamonds · $59.99 crate",
            "1,100 Mithril + 1,750 Bonus Diamonds · $99.99 crate",
        )
        for ((i, row) in rows.withIndex()) {
            assertTrue("$row missing\n$all", t.any { it.startsWith(row) })
            assertTrue("Crate ${i + 1} title missing", "Crate ${i + 1}" in t)
        }
        for (old in listOf("Handful of Mithril", "Pouch of Mithril", "Chest of Mithril")) assertFalse(old, old in t)
        // Diamond packs are untouched.
        for (p in DiamondPacks.ALL) assertTrue(p.title, all.contains("${p.title} · $${p.usd} pack"))
    }
}
