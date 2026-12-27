package com.toasteralley.emberwatch.debug

import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData

/**
 * DEBUG SOURCE SET ONLY - currency grants for the Management Override menu.
 * Plain functions so unit tests can call exactly what the menu buttons call.
 */
object DebugGrants {
    const val STEP = 10_000L

    /** "Get 10,000 Diamonds": +10,000 Diamonds. Returns the new balance. */
    fun getDiamonds(save: SaveData, amount: Long = STEP): Long { save.diamonds += amount.coerceAtLeast(0); return save.diamonds }

    /** "Get 10,000 Mithril": +10,000 Mithril. Returns the new balance. */
    fun getMithril(save: SaveData, amount: Long = STEP): Long { save.mithril += amount.coerceAtLeast(0); return save.mithril }

    /** "Get 10,000 Ember": +10,000 Ember. Returns the new balance. */
    fun getEmber(save: SaveData, amount: Double = STEP.toDouble()): Double {
        if (amount.isFinite() && amount > 0) save.ember += amount
        return save.ember
    }

    /**
     * Parses a typed grant amount: plain integers / decimals ("250", "12.5") and scientific notation ("1e15", "2.5E9").
     * Returns null for blank, invalid, non-finite, zero or negative input (caller ignores it).
     */
    fun parseAmount(text: String?): Double? {
        val v = text?.trim()?.replace(",", "")?.toDoubleOrNull() ?: return null
        return if (v.isFinite() && v > 0) v else null
    }

    /** Adds a parsed [amount] of Ember. Returns false (and changes nothing) when [amount] is null / invalid. */
    fun grantEmber(save: SaveData, amount: Double?): Boolean {
        if (amount == null || !amount.isFinite() || amount <= 0) return false
        save.ember += amount; return true
    }

    /** Adds a parsed [amount] of Mithril (whole units). */
    fun grantMithril(save: SaveData, amount: Double?): Boolean {
        if (amount == null || !amount.isFinite() || amount < 1) return false
        save.mithril += amount.coerceAtMost(Long.MAX_VALUE.toDouble()).toLong(); return true
    }

    /** Adds a parsed [amount] of Diamonds (whole units). */
    fun grantDiamonds(save: SaveData, amount: Double?): Boolean {
        if (amount == null || !amount.isFinite() || amount < 1) return false
        save.diamonds += amount.coerceAtMost(Long.MAX_VALUE.toDouble()).toLong(); return true
    }

    /** "Grant Cash": adds [amount] to the active run's Cash. False when there is no active run or the amount is invalid. */
    fun grantCash(engine: GameEngine?, amount: Double?): Boolean {
        if (engine == null || amount == null || !amount.isFinite() || amount <= 0) return false
        synchronized(engine) { engine.debugAddCash(amount) }
        return true
    }

    const val MILLION = 1_000_000L

    /** "+1M All": +1,000,000 Ember, +1,000,000 Mithril and +1,000,000 Diamonds. Can be used any number of times. */
    fun grantAllMillion(save: SaveData) {
        save.ember += MILLION.toDouble()
        save.mithril += MILLION
        save.diamonds += MILLION
    }
}
