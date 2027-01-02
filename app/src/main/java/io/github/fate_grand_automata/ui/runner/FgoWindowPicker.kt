package io.github.fate_grand_automata.ui.runner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.imaging.SplitBar
import io.github.fate_grand_automata.ui.FGATheme
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Size as DrawSize

/** Without a bar between two windows, the whole screen is one. */
private fun windowsOf(screen: Size, bar: SplitBar?) =
    bar?.windows(screen) ?: listOf(Region(0, 0, screen.width, screen.height))

/**
 * Shows a screenshot with the two split-screen windows outlined, to tap the one FGO is in. The line between
 * them can be dragged, for when it was found in the wrong place.
 *
 * Without a line, the whole screen is outlined. That's how it starts when no bar was found, because FGO then
 * most likely fills the screen, as it does on PC emulators.
 *
 * @param found the bar between the windows in screen pixels, or null if there doesn't seem to be one
 */
@Composable
fun FgoWindowPicker(
    screenshot: ImageBitmap,
    screen: Size,
    found: SplitBar?,
    onPicked: (Region) -> Unit,
    onCancel: () -> Unit,
) {
    var bar by remember { mutableStateOf(found) }

    FGATheme {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(if (bar != null) R.string.find_fgo_title else R.string.find_fgo_title_no_line),
                style = MaterialTheme.typography.titleLarge,
            )

            Text(
                stringResource(if (bar != null) R.string.find_fgo_hint else R.string.find_fgo_hint_no_line),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            WindowsPicture(
                screenshot = screenshot,
                screen = screen,
                bar = { bar },
                onBarMoved = { bar = it },
                onPicked = onPicked,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .weight(1f, fill = false),
            )

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val line = bar

                if (line == null) {
                    TextButton(
                        onClick = { bar = SplitBar.inMiddleOf(screen, sideBySide = screen.width > screen.height) },
                    ) {
                        Text(stringResource(R.string.find_fgo_add_line))
                    }
                } else {
                    TextButton(onClick = { bar = null }) {
                        Text(stringResource(R.string.find_fgo_no_split))
                    }

                    TextButton(onClick = { bar = SplitBar.inMiddleOf(screen, !line.sideBySide) }) {
                        Text(stringResource(R.string.find_fgo_turn_line))
                    }
                }

                TextButton(onClick = onCancel) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        }
    }
}

/** @param bar read while drawing and touching, so dragging doesn't restart the gesture */
@Composable
private fun WindowsPicture(
    screenshot: ImageBitmap,
    screen: Size,
    bar: () -> SplitBar?,
    onBarMoved: (SplitBar) -> Unit,
    onPicked: (Region) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .aspectRatio(screen.width / screen.height.toFloat())
            .pointerInput(screen) {
                detectTapGestures { tap ->
                    val toScreen = screen.width / size.width.toFloat()
                    val windows = windowsOf(screen, bar())
                    val tapped = windows.lastOrNull { it.x <= tap.x * toScreen && it.y <= tap.y * toScreen }

                    onPicked(tapped ?: windows.first())
                }
            }
            .pointerInput(screen) {
                // Kept apart from the bar, which only moves by whole pixels and stops near the edges
                var position = 0f

                detectDragGestures(
                    onDragStart = { bar()?.let { position = it.start.toFloat() } },
                ) { change, moved ->
                    change.consume()

                    bar()?.let { line ->
                        val toScreen = screen.width / size.width.toFloat()
                        position += (if (line.sideBySide) moved.x else moved.y) * toScreen
                        onBarMoved(line.movedTo(position.roundToInt(), screen))
                    }
                }
            },
    ) {
        Image(
            bitmap = screenshot,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.matchParentSize(),
        )

        Canvas(modifier = Modifier.matchParentSize()) {
            val toPicture = size.width / screen.width
            val outline = 3.dp.toPx()

            for (window in windowsOf(screen, bar())) {
                drawRect(
                    color = lineColor,
                    topLeft = Offset(window.x * toPicture + outline / 2, window.y * toPicture + outline / 2),
                    size = DrawSize(window.width * toPicture - outline, window.height * toPicture - outline),
                    style = Stroke(outline),
                )
            }
        }
    }
}
