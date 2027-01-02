package io.github.fate_grand_automata.imaging

import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.lib_automata.Location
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

/** As [EDGE_SHARE], near the ends of the line. They're short, so a little noise weighs more. */
private const val END_SHARE = 0.9

/** How far off the end of FGO's own bars can be, in pixels. */
private const val OWN_BAR_ERROR = 3

/** How much of a window's width or height a frame around FGO takes up at most, on each side. */
private const val MAX_FRAME = 0.1

/** The shape of FGO's picture, and how far off it can be measured. */
private const val FGO_SHAPE = 16 / 9.0
private const val SHAPE_ERROR = 0.01

/** How much the space on two sides of FGO can differ, in pixels, for it to be in the middle. */
private const val CENTERED_WITHIN = 4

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

    private fun isEdge(line: Int, along: Int) =
        abs(reader.pixel(line + 1, along) - reader.pixel(line - 1, along)) > SAME_LEVEL

    private fun edgeShare(line: Int) = shareOfSamples { isEdge(line, it) }

    /** Whether the edge at [line] goes on near both ends, where that of a box inside FGO has stopped. */
    private fun reachesEnds(line: Int) = listOf(0.015 to 0.04, 0.96 to 0.985).all { (from, to) ->
        val end = (length * from).toInt() until (length * to).toInt()

        end.count { isEdge(line, it) } >= end.count() * END_SHARE
    }

    /**
     * The line where the picture changes the most from end to end, or null if there is none.
     *
     * @param ownBars where FGO's own bars end when it fills the screen, which isn't the edge of a window
     */
    fun findEdge(ownBars: List<Int>): Candidate? = searched
        .filter { line -> ownBars.none { abs(line - it) <= OWN_BAR_ERROR } }
        .map { Candidate(SplitBar(sideBySide, it, it), edgeShare(it)) }
        .filter { it.share >= EDGE_SHARE && reachesEnds(it.bar.start) }
        .maxByOrNull { it.share }

    /** Every place in [range] with an edge from end to end. One edge can show on a few lines in a row. */
    fun edgesIn(range: IntRange): List<Int> {
        val edges = mutableListOf<IntRange>()

        for (line in range) {
            if (edgeShare(line) < EDGE_SHARE) continue

            val previous = edges.lastOrNull()
            if (previous != null && previous.last == line - 1) {
                edges[edges.lastIndex] = previous.first..line
            } else {
                edges += line..line
            }
        }

        return edges.map { (it.first + it.last + 1) / 2 }
    }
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
    val rows = Lines(sideBySide = false, image.height, image.width) { line, along -> image[along, line] }
    val columns = Lines(sideBySide = true, image.width, image.height) { line, along -> image[line, along] }

    val bar = listOfNotNull(rows.findBar(thickness), columns.findBar(thickness)).maxByOrNull { it.share }
    if (bar != null) return bar.bar

    val fullScreen = FgoGameAreaManager(Size(image.width, image.height)) { Location() }.gameArea
    val edges = listOfNotNull(
        rows.findEdge(ownBars = listOf(fullScreen.y, fullScreen.bottom)),
        columns.findEdge(ownBars = listOf(fullScreen.x, fullScreen.right)),
    )

    return edges.maxByOrNull { it.share }?.bar
}

private fun Region.shapeError() = abs(width / height.toDouble() / FGO_SHAPE - 1)

/**
 * Leaves out what is drawn around FGO inside its [window], such as the title bar and toolbar of an emulator.
 *
 * FGO's own bars have to stay in, because the game area is worked out from the shape of the whole window. So
 * this only trims when straight edges frame exactly a 16:9 picture that isn't in the middle, where FGO's own
 * bars would put it.
 *
 * @param window in pixels of [image]
 */
fun withoutFrame(image: GreyImage, window: Region): Region {
    if (window.shapeError() <= SHAPE_ERROR) return window

    val rows = Lines(sideBySide = false, window.height, window.width) { line, along ->
        image[window.x + along, window.y + line]
    }
    val columns = Lines(sideBySide = true, window.width, window.height) { line, along ->
        image[window.x + line, window.y + along]
    }

    val frameWidth = (window.width * MAX_FRAME).toInt()
    val frameHeight = (window.height * MAX_FRAME).toInt()
    val lefts = listOf(0) + columns.edgesIn(1..frameWidth)
    val rights = listOf(window.width) + columns.edgesIn(window.width - frameWidth..window.width - 2)
    val tops = listOf(0) + rows.edgesIn(1..frameHeight)
    val bottoms = listOf(window.height) + rows.edgesIn(window.height - frameHeight..window.height - 2)

    val spans = lefts.flatMap { left -> rights.map { right -> left to right } }
    val picture = tops
        .flatMap { top -> bottoms.map { bottom -> top to bottom } }
        .flatMap { (top, bottom) ->
            spans.map { (left, right) -> Region(window.x + left, window.y + top, right - left, bottom - top) }
        }
        .minBy { it.shapeError() }

    val isCentered = abs((picture.x - window.x) - (window.right - picture.right)) <= CENTERED_WITHIN &&
        abs((picture.y - window.y) - (window.bottom - picture.bottom)) <= CENTERED_WITHIN

    return if (picture.shapeError() <= SHAPE_ERROR && !isCentered) picture else window
}
