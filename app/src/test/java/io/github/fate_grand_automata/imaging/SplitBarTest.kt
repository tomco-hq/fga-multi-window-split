package io.github.fate_grand_automata.imaging

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import kotlin.test.Test

class SplitBarTest {
    private val long = 1400
    private val short = 800

    /** Two busy windows with an even bar between them, and a [handle] in the middle of it. */
    private fun splitScreen(sideBySide: Boolean, bar: IntRange, level: Int, handle: Int? = null): GreyImage {
        val width = if (sideBySide) long else short
        val height = if (sideBySide) short else long

        val pixels = ByteArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val line = if (sideBySide) x else y
            val along = if (sideBySide) y else x

            when {
                line !in bar -> (x * 7 + y * 13) % 256
                handle != null && along in short * 45 / 100..short * 55 / 100 -> handle
                else -> level
            }.toByte()
        }

        return GreyImage(width, height, pixels)
    }

    @Test
    fun `finds the bar whatever it looks like`() {
        for (sideBySide in listOf(false, true)) {
            val thinWithHandle = splitScreen(sideBySide, bar = 600..605, level = 52, handle = 220)
            val thickBlack = splitScreen(sideBySide, bar = 500..535, level = 0)

            assertThat(findSplitBar(thinWithHandle)).isEqualTo(SplitBar(sideBySide, 600, 606))
            assertThat(findSplitBar(thickBlack)).isEqualTo(SplitBar(sideBySide, 500, 536))
        }
    }

    @Test
    fun `a bar that isn't perfectly even is still one bar`() {
        val noise = intArrayOf(61, 58, 58, 60, 56, 56, 59, 60, 58, 60)
        val screenshot = GreyImage(
            short,
            long,
            ByteArray(short * long) { i ->
                (noise.getOrNull(i / short - 600) ?: ((i % short * 7 + i / short * 13) % 256)).toByte()
            },
        )

        assertThat(findSplitBar(screenshot)).isEqualTo(SplitBar(sideBySide = false, 600, 610))
    }

    @Test
    fun `windows without a bar are told apart by the edge between them`() {
        // Bright on the left and dark on the right, both with a little noise
        val screenshot = GreyImage(
            long,
            short,
            ByteArray(long * short) { i ->
                ((if (i % long < 500) 150 else 20) + (i % long * 7 + i / long * 13) % 4).toByte()
            },
        )

        assertThat(findSplitBar(screenshot)).isEqualTo(SplitBar(sideBySide = true, 499, 499))
    }

    @Test
    fun `gaps between lines of text are not a bar`() {
        // A third of each line of text is dark, on the page's own colour
        val page = GreyImage(
            short,
            long,
            ByteArray(short * long) { i -> (if (i / short % 40 < 25 && i % 3 == 0) 20 else 250).toByte() },
        )

        assertThat(findSplitBar(page)).isNull()
    }

    /** A bright, slightly noisy picture on a dark screen. */
    private fun framed(width: Int, height: Int, picture: Region) = GreyImage(
        width,
        height,
        ByteArray(width * height) { i ->
            val isInside = Region(i % width, i / width, 1, 1) in picture

            ((if (isInside) 150 else 30) + i % 3).toByte()
        },
    )

    @Test
    fun `an emulator's title bar and toolbar are left out`() {
        val picture = Region(500, 37, 1280, 720)
        val screenshot = framed(1810, 757, picture)

        assertThat(withoutFrame(screenshot, Region(500, 0, 1310, 757))).isEqualTo(picture)
    }

    @Test
    fun `there is no split when FGO fills the screen`() {
        val withOwnBars = framed(1280, 1100, picture = Region(0, 190, 1280, 720))
        val withWideBox = framed(1280, 720, picture = Region(52, 215, 1176, 300))

        assertThat(findSplitBar(withOwnBars)).isNull()
        assertThat(findSplitBar(withWideBox)).isNull()
    }

    @Test
    fun `FGO's own bars stay in the window`() {
        val window = Region(0, 0, 1280, 800)
        val screenshot = framed(1280, 800, picture = Region(0, 40, 1280, 720))

        assertThat(withoutFrame(screenshot, window)).isEqualTo(window)
    }

    @Test
    fun `the windows are what the bar leaves of the screen`() {
        val screen = Size(2400, 1080)

        assertThat(SplitBar(sideBySide = true, 720, 750).windows(screen))
            .containsExactly(Region(0, 0, 720, 1080), Region(750, 0, 1650, 1080))
        assertThat(SplitBar(sideBySide = false, 500, 520).windows(screen))
            .containsExactly(Region(0, 0, 2400, 500), Region(0, 520, 2400, 560))
    }

    @Test
    fun `dragging leaves room for both windows`() {
        val screen = Size(1000, 2000)
        val bar = SplitBar(sideBySide = false, 900, 920)

        assertThat(bar.movedTo(1200, screen)).isEqualTo(SplitBar(sideBySide = false, 1200, 1220))
        assertThat(bar.movedTo(-50, screen)).isEqualTo(SplitBar(sideBySide = false, 300, 320))
        assertThat(bar.movedTo(5000, screen)).isEqualTo(SplitBar(sideBySide = false, 1680, 1700))
    }
}
