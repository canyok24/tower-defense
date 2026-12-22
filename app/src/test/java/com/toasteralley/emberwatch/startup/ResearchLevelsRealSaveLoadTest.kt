package com.toasteralley.emberwatch.startup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.core.BulkBuy
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.data.SaveStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Dec 22, 2026: buy Chain Barrage to 60 through the Workshop buy path, save and load through the real SaveStore. */
@RunWith(RobolectricTestRunner::class)
class ResearchLevelsRealSaveLoadTest {
    @Test fun boughtChainBarrage60SurvivesRealSaveAndLoad() {
        val store = SaveStore(ApplicationProvider.getApplicationContext<Context>())
        val s = SaveData().apply {
            ember = 1e30
            research[ResearchProject.CHAIN_BARRAGE_EXT.saveKey] = ResearchProject.CHAIN_BARRAGE_EXT.maxLevel
        }
        while (s.level(Upgrade.CHAIN_BARRAGE) < 60) assertEquals(1, BulkBuy.buyWorkshop(Upgrade.CHAIN_BARRAGE, s, true, BulkTier.X1))
        assertEquals(60, s.level(Upgrade.CHAIN_BARRAGE))
        store.save(s)
        val l = store.load()
        assertEquals(60, l.level(Upgrade.CHAIN_BARRAGE))
        store.save(l)
        assertEquals(60, store.load().level(Upgrade.CHAIN_BARRAGE))
    }
}
