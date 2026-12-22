package io.github.fate_grand_automata.accessibility

import kotlin.properties.Delegates

/**
 * Decides when FGA holds the mouse.
 *
 * Android hands a service either every mouse event on the screen or none, and while it does, no app sees the
 * mouse at all. So FGA only holds it while the pointer is over FGO, and never while a script is tapping.
 *
 * @param onChange takes the mouse, or hands it back
 */
internal class MouseHold(private val onChange: (held: Boolean) -> Unit) {
    var enabled by updating()
    var overFgo by updating()
    var scriptTapping by updating()

    /** Handing the mouse back restarts Android's input handling, which would cut off a click being replayed. */
    var replaying by updating()

    var held = false
        private set

    private fun updating() = Delegates.observable(false) { _, _, _ -> update() }

    private fun update() {
        val wanted = enabled && overFgo
        val finishing = held && replaying
        val next = (wanted || finishing) && !scriptTapping

        if (next != held) {
            held = next
            onChange(next)
        }
    }
}
