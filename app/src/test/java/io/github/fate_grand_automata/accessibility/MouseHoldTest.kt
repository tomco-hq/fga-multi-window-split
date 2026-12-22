package io.github.fate_grand_automata.accessibility

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.Test

class MouseHoldTest {
    private val changes = mutableListOf<Boolean>()
    private val hold = MouseHold { changes += it }

    @Test
    fun `the mouse is held only while the pointer is over FGO`() {
        hold.enabled = true
        assertThat(changes).isEmpty()

        hold.overFgo = true
        hold.overFgo = true
        hold.overFgo = false

        assertThat(changes).containsExactly(true, false)
    }

    @Test
    fun `nothing happens while switched off`() {
        hold.overFgo = true
        hold.scriptTapping = true
        hold.scriptTapping = false

        assertThat(changes).isEmpty()
    }

    @Test
    fun `a script gets its taps to itself, and the mouse comes back after it`() {
        hold.enabled = true
        hold.overFgo = true

        hold.scriptTapping = true
        assertThat(hold.held).isFalse()

        hold.scriptTapping = false
        assertThat(hold.held).isTrue()
    }

    @Test
    fun `a click is finished before the mouse is handed back`() {
        hold.enabled = true
        hold.overFgo = true

        hold.replaying = true
        hold.overFgo = false
        assertThat(hold.held).isTrue()

        hold.replaying = false
        assertThat(hold.held).isFalse()
    }

    @Test
    fun `a script doesn't wait for a click`() {
        hold.enabled = true
        hold.overFgo = true
        hold.replaying = true

        hold.scriptTapping = true

        assertThat(hold.held).isFalse()
    }

    @Test
    fun `replaying alone never takes the mouse`() {
        hold.enabled = true
        hold.replaying = true

        assertThat(changes).isEmpty()
    }
}
