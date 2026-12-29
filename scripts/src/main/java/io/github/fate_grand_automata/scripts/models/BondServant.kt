package io.github.fate_grand_automata.scripts.models

import kotlin.math.roundToInt

/**
 * What FGO's Servant Bond screen says about one servant after a battle.
 *
 * @param position counted from 1 at the left of the screen
 * @param base the bond every servant got
 * @param bonus what this servant got on top of it, which FGO prints in brackets, or 0
 * @param next the bond still missing for the next level. FGO has already taken this battle's [total] off it.
 */
data class BondServant(val position: Int, val base: Int, val bonus: Int, val next: Int) {
    val total get() = base + bonus

    val bonusPercent get() = if (base > 0) (bonus * 100.0 / base).roundToInt() else 0

    /** How many more runs like the last one reach the next level. Needs a [total] above 0. */
    val runsLeft get() = (next + total - 1) / total
}

/**
 * @param servants everyone who can still gain bond, or nobody if the screen couldn't be read
 * @param runsDone the runs of this script so far, with the one that just ended
 */
class BondReport(val servants: List<BondServant>, val runsDone: Int) {
    /** How many more runs fit in a [limit] that counts from the start of the script. */
    fun runsLeftUntil(limit: Int) = (limit - runsDone).coerceAtLeast(0)
}
