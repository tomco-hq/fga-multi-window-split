package io.github.fate_grand_automata.scripts.models.battle

/**
 * Works out when a pause asked for with "Pause after this turn" is due.
 *
 * FGO plays on while the script is paused, so the turn can be over by the time the pause has been asked for and
 * the script resumed. Pausing again right away would look like resuming did nothing. So the pause is only due if
 * the script has seen the turn still going since it was asked for; otherwise it is kept for the next turn.
 */
class PauseAfterTurn {
    private var turnInProgress = false
    private var askedForAtLastLook = false
    private var askedForAtThisLook = false

    /** Call before every look at the screen. */
    fun onLook(askedFor: Boolean) {
        askedForAtLastLook = askedForAtThisLook
        askedForAtThisLook = askedFor
    }

    fun onTurnStarted() {
        turnInProgress = true
    }

    /**
     * Call when the look showed a screen that only comes once a turn is over.
     *
     * @return whether to pause now
     */
    fun onTurnOver(): Boolean {
        // The last look can't have shown the end of the turn, or it wouldn't be in progress any more
        val isDue = turnInProgress && askedForAtLastLook && askedForAtThisLook
        turnInProgress = false

        return isDue
    }
}
