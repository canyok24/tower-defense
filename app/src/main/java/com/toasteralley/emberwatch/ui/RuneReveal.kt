package com.toasteralley.emberwatch.ui

import com.toasteralley.emberwatch.core.CinderRune
import com.toasteralley.emberwatch.core.CinderRunes

/** One drawn Cinder Rune as shown on its reveal card. */
data class RuneRevealCard(
    val rune: CinderRune,
    /** Copies owned after this draw landed (including earlier cards of the same rune in a 10x draw). */
    val copiesAfter: Int,
    val rankAfter: Int,
    /** First copy ever of this rune. */
    val isNew: Boolean,
    /** This copy raised the rune's rank (and it was already owned). */
    val rankUp: Boolean,
) {
    val badge: String? get() = when {
        isNew -> "NEW"
        rankUp -> "RANK UP!"
        else -> null
    }

    /** Copies needed for the next rank (cumulative), or [CinderRunes.MAX_COPIES] at Rank 7. */
    val nextRankCopies: Int
        get() = if (rankAfter >= CinderRunes.MAX_RANK) CinderRunes.MAX_COPIES else CinderRunes.RANK_COPIES[rankAfter.coerceAtLeast(0)]

    val progressText: String
        get() = if (rankAfter >= CinderRunes.MAX_RANK) "MAX" else copiesAfter.toString() + "/" + nextRankCopies

    /** 0..1 fill of the copy progress bar toward the next rank. */
    val progress: Float
        get() {
            if (rankAfter >= CinderRunes.MAX_RANK) return 1f
            val floor = if (rankAfter <= 0) 0 else CinderRunes.RANK_COPIES[rankAfter - 1]
            val span = (nextRankCopies - floor).coerceAtLeast(1)
            return ((copiesAfter - floor).toFloat() / span).coerceIn(0f, 1f)
        }
}

/** What a tap on the reveal overlay did. */
enum class RevealTap { SKIPPED_TO_REVEALED, DISMISSED, IGNORED }

/**
 * Draw reveal state machine (pure Kotlin, no Android): CLOSED -> REVEALING -> REVEALED -> CLOSED.
 * A tap while the staggered reveal is playing snaps every card to revealed and never closes the overlay.
 * Once every card is revealed, a tap outside the card grid and buttons (or CONTINUE) closes it.
 */
class RuneRevealSession {
    enum class Phase { CLOSED, REVEALING, REVEALED }

    var phase: Phase = Phase.CLOSED; private set
    var cards: List<RuneRevealCard> = emptyList(); private set
    /** 1 or 10: which draw opened this reveal (used by DRAW AGAIN). */
    var drawCount: Int = 1; private set
    /** How many cards have flipped face-up so far. */
    var revealedCount: Int = 0; private set

    val isOpen get() = phase != Phase.CLOSED
    val isRevealing get() = phase == Phase.REVEALING
    val isRevealed get() = phase == Phase.REVEALED
    /** The CONTINUE / DRAW AGAIN bar shows only once every card is revealed. */
    val showsActions get() = phase == Phase.REVEALED

    fun open(cards: List<RuneRevealCard>, drawCount: Int) {
        this.cards = cards
        this.drawCount = if (drawCount >= 10) 10 else 1
        revealedCount = 0
        phase = if (cards.isEmpty()) Phase.REVEALED else Phase.REVEALING
    }

    /** One more card finished its flip. */
    fun cardRevealed() {
        if (phase != Phase.REVEALING) return
        revealedCount = (revealedCount + 1).coerceAtMost(cards.size)
        if (revealedCount >= cards.size) phase = Phase.REVEALED
    }

    /** The whole animation finished on its own. */
    fun animationEnded() {
        if (phase != Phase.REVEALING) return
        revealedCount = cards.size
        phase = Phase.REVEALED
    }

    fun isCardRevealed(index: Int): Boolean = phase == Phase.REVEALED || (phase == Phase.REVEALING && index < revealedCount)

    /**
     * Tap anywhere on the overlay. [outsideGridAndButtons] only matters once every card is revealed:
     * then a tap outside the cards and the action bar closes, a tap on a card or button does nothing here.
     */
    fun tap(outsideGridAndButtons: Boolean): RevealTap = when (phase) {
        Phase.REVEALING -> {
            revealedCount = cards.size
            phase = Phase.REVEALED
            RevealTap.SKIPPED_TO_REVEALED
        }
        Phase.REVEALED -> if (outsideGridAndButtons) { close(); RevealTap.DISMISSED } else RevealTap.IGNORED
        Phase.CLOSED -> RevealTap.IGNORED
    }

    /** CONTINUE button. Ignored while the reveal is still playing. */
    fun continuePressed(): Boolean {
        if (phase != Phase.REVEALED) return false
        close()
        return true
    }

    fun close() {
        phase = Phase.CLOSED
        revealedCount = 0
    }

    companion object {
        /**
         * Classifies each drawn rune against the copies owned before the draw, walking the draw in order so a
         * rune drawn twice in one 10x draw is judged on its running copy count.
         */
        fun classify(copiesBefore: Map<String, Int>, drawn: List<CinderRune>): List<RuneRevealCard> {
            val running = HashMap(copiesBefore)
            return drawn.map { r ->
                val prev = (running[r.id] ?: 0).coerceIn(0, CinderRunes.MAX_COPIES)
                val after = (prev + 1).coerceAtMost(CinderRunes.MAX_COPIES)
                running[r.id] = after
                val prevRank = CinderRunes.rankForCopies(prev)
                val newRank = CinderRunes.rankForCopies(after)
                RuneRevealCard(
                    rune = r,
                    copiesAfter = after,
                    rankAfter = newRank,
                    isNew = prev == 0,
                    rankUp = prev > 0 && newRank > prevRank,
                )
            }
        }

        /** Row sizes for a staggered reveal grid of [count] cards (portrait): 1 -> [1], 10 -> [2, 3, 3, 2]. */
        fun rowLayout(count: Int): List<Int> = when {
            count <= 0 -> emptyList()
            count == 1 -> listOf(1)
            count <= 3 -> listOf(count)
            count <= 6 -> listOf((count + 1) / 2, count / 2)
            count <= 8 -> listOf(3, 2, count - 5)
            count == 9 -> listOf(3, 3, 3)
            count == 10 -> listOf(2, 3, 3, 2)
            else -> List((count + 2) / 3) { i -> minOf(3, count - i * 3) }
        }
    }
}
