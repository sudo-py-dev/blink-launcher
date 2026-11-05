package com.blink.launcher.core.prediction

/**
 * Turns probabilities into stable slots. Slot 0 is the easiest to reach.
 * - Empty slots fill with the best unassigned app, easiest slot first.
 * - A holder loses its slot only when a challenger beats it by ≥ [margin] relative probability
 *   on [streak] consecutive scorings.
 * - Pinned slots never move; excluded apps never appear.
 * Callers must not call [update] while the arc, row or search is visible (freeze while visible).
 */
class SlotAssigner(
    private val slotCount: Int = SLOT_COUNT,
    private val margin: Double = 0.2,
    private val streak: Int = 3,
) {
    private val slots = arrayOfNulls<String>(slotCount)
    private val challenger = arrayOfNulls<String>(slotCount)
    private val wins = IntArray(slotCount)

    /** Slot changes since creation; the stats screen divides this by days. */
    var changes: Int = 0
        private set

    fun current(): List<String?> = slots.toList()

    fun update(
        probabilities: Map<String, Double>,
        pinned: Map<Int, String> = emptyMap(),
        excluded: Set<String> = emptySet(),
    ): List<String?> {
        val p = { id: String? -> id?.let { probabilities[it] } ?: 0.0 }
        val pinnedIds = pinned.values.toSet()
        for (i in 0 until slotCount) {
            val pin = pinned[i]
            if (pin != null) {
                slots[i] = pin
            } else if (slots[i] != null &&
                (slots[i] !in probabilities || slots[i] in excluded || slots[i] in pinnedIds)
            ) {
                slots[i] = null
            }
        }
        val ranked =
            probabilities.entries
                .filter { it.key !in excluded }
                .sortedByDescending { it.value }
                .map { it.key }

        fun unassigned() = ranked.asSequence().filter { it !in slots }

        for (i in 0 until slotCount) {
            if (slots[i] == null) {
                slots[i] = unassigned().firstOrNull() ?: continue
                resetChallenge(i)
            }
        }

        val best = unassigned().firstOrNull() ?: return current()
        val weakest =
            (0 until slotCount)
                .filter { it !in pinned }
                .minByOrNull { p(slots[it]) } ?: return current()
        for (i in 0 until slotCount) if (i != weakest) resetChallenge(i)
        if (p(best) >= p(slots[weakest]) * (1 + margin)) {
            if (challenger[weakest] == best) {
                wins[weakest]++
            } else {
                challenger[weakest] = best
                wins[weakest] = 1
            }
            if (wins[weakest] >= streak) {
                slots[weakest] = best
                changes++
                resetChallenge(weakest)
            }
        } else {
            resetChallenge(weakest)
        }
        return current()
    }

    private fun resetChallenge(i: Int) {
        challenger[i] = null
        wins[i] = 0
    }
}
