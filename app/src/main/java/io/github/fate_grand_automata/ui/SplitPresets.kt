package io.github.fate_grand_automata.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.isWide
import io.github.fate_grand_automata.ui.prefs.remember
import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import kotlin.math.abs

/** Size of the Galaxy Z Fold 6 inner screen, the only phone this build is made for. */
val LANDSCAPE_SCREEN = Size(2160, 1856)
val PORTRAIT_SCREEN = Size(1856, 2160)

fun splitScreen(portrait: Boolean) = if (portrait) PORTRAIT_SCREEN else LANDSCAPE_SCREEN

/** Half the 14 pixels between the windows: with the bar in the middle, FGO's window ends this far above it. */
private const val HALF_BAR = 7

/**
 * A height of the top split-screen window, in pixels.
 *
 * @param measuredHeight what the window measures on a screenshot, where that isn't [windowHeight]
 */
class SplitPreset(val label: String, val windowHeight: Int, val measuredHeight: Int = windowHeight)

/**
 * Max and Min were measured from screenshots of the divider dragged to each end, so they can be a few
 * pixels off.
 */
private val LANDSCAPE_PRESETS = listOf(
    SplitPreset("Max", 1279),
    SplitPreset("16:9", LANDSCAPE_SCREEN.width * 9 / 16),
    SplitPreset("50%", LANDSCAPE_SCREEN.height / 2, LANDSCAPE_SCREEN.height / 2 - HALF_BAR),
    SplitPreset("21:9", ultraWideHeight(LANDSCAPE_SCREEN)),
    SplitPreset("Min", 563),
)

private val PORTRAIT_PRESETS = listOf(
    SplitPreset("Max", 1583),
    SplitPreset("50%", PORTRAIT_SCREEN.height / 2, PORTRAIT_SCREEN.height / 2 - HALF_BAR),
    SplitPreset("16:9", PORTRAIT_SCREEN.width * 9 / 16),
    SplitPreset("21:9", ultraWideHeight(PORTRAIT_SCREEN)),
    SplitPreset("Min", 563),
)

fun splitPresets(portrait: Boolean) = if (portrait) PORTRAIT_PRESETS else LANDSCAPE_PRESETS

/** The presets in which FGO uses its wide layout, or the ones in which it uses its 16:9 one. */
fun splitPresetsOfKind(portrait: Boolean, wideLayout: Boolean) = splitPresets(portrait)
    .filter { Size(splitScreen(portrait).width, it.windowHeight).isWide() == wideLayout }

/**
 * The lowest window that is still no wider than 21:9, the widest layout FGO fills without side bars.
 * Rounded up, because a pixel lower already counts as wider than 21:9.
 */
private fun ultraWideHeight(screen: Size) = (screen.width * 9 + 20) / 21

data class Offsets(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * The offsets for FGO in a top window [windowHeight] pixels tall on [screen]: the whole window.
 *
 * FGO's own bars are left in on purpose. It draws 16:9 up to 18:9 windows, stretches its layout to the
 * full width up to 21:9 and draws 21:9 with blue side bars beyond that. The game area works all three
 * out from the window's shape, so cutting the bars off here would make it guess the wrong layout.
 */
fun offsetsFor(screen: Size, windowHeight: Int) =
    Offsets(left = 0, top = 0, right = 0, bottom = screen.height - windowHeight)

/** How far off a window measured on a screenshot can be, in pixels. Screenshots are smaller than the screen. */
private const val MEASURING_ERROR = 4

/** The offsets for FGO in a [window] measured on a screenshot: those of a preset if it is one, else its own. */
fun offsetsAround(window: Region, screen: Size): Offsets {
    val portrait = screen.width < screen.height
    val isTopWindow = window.location == Location() && window.width == screen.width

    val preset = splitPresets(portrait)
        .firstOrNull { abs(it.measuredHeight - window.height) <= MEASURING_ERROR }
        ?.takeIf { isTopWindow && screen == splitScreen(portrait) }

    return if (preset != null) {
        offsetsFor(screen, preset.windowHeight)
    } else {
        Offsets(window.x, window.y, screen.width - window.right, screen.height - window.bottom)
    }
}

fun PrefsCore.GameOffsets.save(offsets: Offsets) {
    left.set(offsets.left)
    top.set(offsets.top)
    right.set(offsets.right)
    bottom.set(offsets.bottom)
}

/**
 * One chip per split preset for [portrait] or landscape. The chip matching the saved offsets is selected;
 * tapping one saves its offsets and then calls [onPicked]. Only the [enabled] ones can be tapped.
 */
@Composable
fun SplitPresetChips(
    prefs: PrefsCore.GameOffsets,
    portrait: Boolean,
    modifier: Modifier = Modifier,
    enabled: (SplitPreset) -> Boolean = { true },
    onPicked: () -> Unit = {},
) {
    val left by prefs.left.remember()
    val top by prefs.top.remember()
    val right by prefs.right.remember()
    val bottom by prefs.bottom.remember()
    val current = Offsets(left, top, right, bottom)
    val screen = splitScreen(portrait)

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.horizontalScroll(rememberScrollState()),
    ) {
        splitPresets(portrait).forEach { preset ->
            val offsets = offsetsFor(screen, preset.windowHeight)

            FilterChip(
                selected = current == offsets,
                onClick = {
                    prefs.save(offsets)
                    onPicked()
                },
                label = { Text(preset.label) },
                enabled = enabled(preset),
            )
        }
    }
}
