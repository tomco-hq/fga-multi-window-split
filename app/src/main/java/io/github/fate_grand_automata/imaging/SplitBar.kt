package io.github.fate_grand_automata.imaging

import io.github.lib_automata.Region
import io.github.lib_automata.Size
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The bar between two split-screen windows. It runs from [start] up to [end], in pixels from the top of the
 * screen, or from its left side when the windows are [sideBySide].
 */
data class SplitBar(val sideBySide: Boolean, val start: Int, val end: Int) {
    operator fun times(scale: Double) = copy(start = (start * scale).roundToInt(), end = (end * scale).roundToInt())

    /** The same bar starting at [position], as far as that leaves room for both windows. */
    fun movedTo(position: Int, screen: Size): SplitBar {
        val length = if (sideBySide) screen.width else screen.height
        val thickness = end - start
        val smallest = (length * MIN_WINDOW).toInt()
        val newStart = position.coerceIn(smallest, length - smallest - thickness)

        return copy(start = newStart, end = newStart + thickness)
    }

    fun windows(screen: Size) = if (sideBySide) {
        listOf(
            Region(0, 0, start, screen.height),
            Region(end, 0, screen.width - end, screen.height),
        )
    } else {
        listOf(
            Region(0, 0, screen.width, start),
            Region(0, end, screen.width, screen.height - end),
        )
    }

    companion object {
        fun inMiddleOf(screen: Size, sideBySide: Boolean): SplitBar {
            val middle = (if (sideBySide) screen.width else screen.height) / 2

            return SplitBar(sideBySide, middle, middle)
        }
    }
}

/** How much of the screen each window takes up at least. */
private const val MIN_WINDOW = 0.15

/** As shares of the screen's shorter side. On the Z Fold 6 the bar is 0.0075. */
private val THICKNESS = 0.003..0.05

/** How far a pixel can be from the bar's usual brightness, and how many have to be that close. */
private const val EVEN_WITHIN = 8
private const val EVEN_SHARE = 0.97

/** How far a line can be from the bar's average brightness. Screenshots aren't perfectly clean. */
private const val SAME_LEVEL = 6

/** How much of the line next to the bar has to differ from it. Gaps between lines of text are even as well. */
private const val BORDER_SHARE = 0.6

/** How much of a line has to be the edge between two colours to count as a window's edge. */
private const val EDGE_SHARE = 0.96

/** Reads a pixel by its [line], which runs along the bar that is looked for, and its place on that line. */
private fun interface PixelReader {
    fun pixel(line: Int, along: Int): Int
}

private class Candidate(val bar: SplitBar, val share: Double)

/** The lines of a screenshot in one direction, from top to bottom or from left to right. */
private class Lines(
    private val sideBySide: Boolean,
    private val count: Int,
    private val length: Int,
    private val reader: PixelReader,
) {
    // Leaves out the windows' rounded corners at the ends and the bar's handle in the middle
    private val samples = (part(0.04, 0.4) + part(0.6, 0.96)).toIntArray()

    private val searched = (count * MIN_WINDOW).toInt() until (count * (1 - MIN_WINDOW)).toInt()

    private fun part(from: Double, to: Double) = (length * from).toInt() until (length * to).toInt() step 2

    private inline fun shareOfSamples(matches: (Int) -> Boolean) = samples.count(matches) / samples.size.toDouble()

    /** The brightness of a line that is even from end to end, or null for any other line. */
    private fun levelOf(line: Int): Int? {
        val pixels = IntArray(samples.size) { reader.pixel(line, samples[it]) }.apply { sort() }
        val median = pixels[pixels.size / 2]

        return median.takeIf { pixels.count { abs(it - median) <= EVEN_WITHIN } >= pixels.size * EVEN_SHARE }
    }

    /** The highest of a few lines, because a resized screenshot blends the bar's edge with the window. */
    private fun borderShare(level: Int, nextTo: IntRange) = nextTo.maxOf { line ->
        shareOfSamples { abs(reader.pixel(line, it) - level) > SAME_LEVEL }
    }

    fun findBar(thickness: ClosedFloatingPointRange<Double>): Candidate? {
        var best: Candidate? = null
        var line = searched.first

        while (line <= searched.last) {
            val start = line++
            var total = levelOf(start) ?: continue

            while (line <= searched.last) {
                val level = levelOf(line) ?: break
                if (abs(level - total / (line - start)) > SAME_LEVEL) break

                total += level
                line++
            }

            if ((line - start).toDouble() !in thickness) continue

            val level = total / (line - start)
            val share = min(borderShare(level, start - 4..start - 2), borderShare(level, line + 1..line + 3))
            if (share >= BORDER_SHARE && share > (best?.share ?: 0.0)) {
                best = Candidate(SplitBar(sideBySide, start, line), share)
            }
        }

        return best
    }

    /** The line where the picture changes along most of its length. */
    fun findEdge(): Candidate = searched
        .map { line ->
            val share = shareOfSamples { abs(reader.pixel(line + 1, it) - reader.pixel(line - 1, it)) > SAME_LEVEL }

            Candidate(SplitBar(sideBySide, line, line), share)
        }
        .maxBy { it.share }
}

/**
 * Finds the bar between two split-screen windows in a screenshot of the whole screen. Phones draw it in their
 * own colour, thickness and with their own handle, so none of those are assumed: the bar is one even colour
 * from end to end, apart from its middle, and differs from the windows on both sides.
 *
 * Without such a bar, or when it has the colour of the window next to it, a straight edge from end to end is
 * the next best sign of where a window ends.
 *
 * @return the bar in pixels of [image], without any thickness if it's an edge, or null if there is neither
 */
fun findSplitBar(image: GreyImage): SplitBar? {
    val thickness = min(image.width, image.height).let { it * THICKNESS.start..it * THICKNESS.endInclusive }
    val directions = listOf(
        Lines(sideBySide = false, image.height, image.width) { line, along -> image[along, line] },
        Lines(sideBySide = true, image.width, image.height) { line, along -> image[line, along] },
    )

    val found = directions.mapNotNull { it.findBar(thickness) }.maxByOrNull { it.share }
        ?: directions.map { it.findEdge() }.maxBy { it.share }.takeIf { it.share >= EDGE_SHARE }

    return found?.bar
}
