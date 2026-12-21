package io.github.fate_grand_automata.ui

import assertk.assertThat
import assertk.assertions.containsExactly
import kotlin.test.Test

class SplitPresetsTest {
    private fun labels(portrait: Boolean, wideLayout: Boolean) =
        splitPresetsOfKind(portrait, wideLayout).map { it.label }

    @Test
    fun `presets are sorted by the layout FGO uses in them`() {
        assertThat(labels(portrait = false, wideLayout = true)).containsExactly("50%", "21:9", "Min")
        assertThat(labels(portrait = false, wideLayout = false)).containsExactly("Max", "16:9")
        assertThat(labels(portrait = true, wideLayout = true)).containsExactly("21:9", "Min")
        assertThat(labels(portrait = true, wideLayout = false)).containsExactly("Max", "50%", "16:9")
    }
}
