package io.github.fate_grand_automata.ui

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import io.github.lib_automata.Region
import io.github.lib_automata.Size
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

    @Test
    fun `a measured window gets a preset's offsets only if it is one`() {
        fun bottomFor(height: Int) = offsetsAround(Region(0, 0, 2160, height), LANDSCAPE_SCREEN).bottom

        assertThat(bottomFor(1281)).isEqualTo(1856 - 1279)
        assertThat(bottomFor(921)).isEqualTo(1856 / 2)
        assertThat(bottomFor(1000)).isEqualTo(856)
    }

    @Test
    fun `a window beside another app keeps its own offsets`() {
        assertThat(offsetsAround(Region(750, 0, 1650, 1080), Size(2400, 1080)))
            .isEqualTo(Offsets(left = 750, top = 0, right = 0, bottom = 0))
    }
}
