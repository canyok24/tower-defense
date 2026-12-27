package com.toasteralley.emberwatch

import android.app.Application
import com.toasteralley.emberwatch.billing.BillingManager
import com.toasteralley.emberwatch.billing.EntitlementStore
import com.toasteralley.emberwatch.core.EmberMultipliers
import com.toasteralley.emberwatch.core.DebugGate
import com.toasteralley.emberwatch.core.Products
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.data.SaveStore

/** Process-wide singletons: the save and billing. */
class EmberwatchApp : Application() {
    lateinit var saveStore: SaveStore; private set
    lateinit var save: SaveData; private set
    lateinit var billing: BillingManager; private set

    val sessions = com.toasteralley.emberwatch.core.SessionTracker { save.lifetime.r4 }

    override fun onCreate() {
        super.onCreate()
        instance = this
        saveStore = SaveStore(this)
        save = saveStore.load()                       // never throws: a bad save falls back to defaults (see SaveStore.load)
        // Debug builds only: one-time +1M Ember / Mithril / Diamonds on the first launch of this build (no-op in release and unit tests).
        com.toasteralley.emberwatch.debug.DebugTools.applyStartupGrant(this, save) { persist() }
        // A run whose process died while backgrounded left a lifetime snapshot; adopt it once.
        if (com.toasteralley.emberwatch.core.StatsRecovery.recover(save)) saveStore.save(save)
        // Heirlooms: retroactively unlock every heirloom whose career milestone is already cleared.
        if (com.toasteralley.emberwatch.core.ForgeHeirlooms.evaluateOnLoad(save).isNotEmpty()) saveStore.save(save)
        // Guilds / Hearth Festivals: pay any shop reward still waiting in the save.
        if (com.toasteralley.emberwatch.core.LiveProgress.drainRewards(save)) saveStore.save(save)
        // Sessions: first activity started -> last activity stopped (Habits > Sessions).
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: android.app.Activity) { sessions.onStart(System.currentTimeMillis()) }
            override fun onActivityStopped(a: android.app.Activity) { if (sessions.onStop(System.currentTimeMillis())) persist() }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        billing = BillingManager(this, EntitlementStore(this))
        billing.stoneGrant = { token, ids -> com.toasteralley.emberwatch.core.StonePacks.grant(save, token, ids).also { if (it > 0) persist() } }
        billing.crateGrant = { token, ids -> com.toasteralley.emberwatch.core.StonePacks.grantCrate(save, token, ids).also { if (it.granted) persist() } }
        billing.diamondGrant = { token, ids -> com.toasteralley.emberwatch.core.DiamondPacks.grant(save, token, ids).also { if (it > 0) persist() } }
        // Billing is optional: a failure here must never stop the game from starting.
        try { billing.startConnection() } catch (t: Throwable) { android.util.Log.w("EmberwatchApp", "billing start failed", t) }
    }

    fun persist() = saveStore.save(save)

    /** A fresh run on [stage] with the player's current loadout. Used by the game screen and by the Ghost Garrison host. */
    fun newEngine(stage: Int) = com.toasteralley.emberwatch.core.GameEngine(
        save = save,
        ancients = com.toasteralley.emberwatch.core.AncientLoadout.from(save),
        emberMultiplier = emberMultiplier(),
        stage = stage,
        enhancementLevel = save.enhancement,
        startWave = DebugGate.startWave(BuildConfig.DEBUG, save),
        godMode = DebugGate.godMode(BuildConfig.DEBUG, save),
        bypassGates = bypassGates,
    )
    val owned: Set<String> get() = billing.owned.value
    val bypassGates: Boolean get() = DebugGate.bypassGates(BuildConfig.DEBUG, save)
    /** Ember multiplier passed to the engine (Ember Gain is applied by the engine from workshop levels). */
    fun emberMultiplier(now: Long = System.currentTimeMillis()) = EmberMultipliers.total(save, owned, now)
    /** For menus: includes the permanent Ledger Ember Gain level. */
    fun displayEmberMultiplier(now: Long = System.currentTimeMillis()) =
        emberMultiplier(now) * com.toasteralley.emberwatch.core.TowerStats.resolve(save).emberGain
    fun research() = ResearchBay(save)

    fun masteryLab() = com.toasteralley.emberwatch.core.MasteryLab(save)
    val researchTabDebugUnlocked: Boolean get() = DebugGate.researchTabUnlocked(BuildConfig.DEBUG, save)

    /** Completes finished Research Bay and Research tab timers (wall clock); persists if anything changed. */
    fun tickResearch(): Boolean {
        val done = research().tick().size + masteryLab().tick().size
        if (done > 0) persist(); return done > 0
    }

    companion object { lateinit var instance: EmberwatchApp; private set }
}
