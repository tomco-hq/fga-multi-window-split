package io.github.fate_grand_automata.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Longest input accepted; more digits than any range in the app, and safe from Int overflow. */
private const val MAX_DIGITS = 6

/**
 * What the user typed into a [NumberField], as a value, or null if it can't be used.
 *
 * Only plain digits count: Samsung's number pad also offers "-", "." and ",", and those are
 * refused rather than guessed at. A value outside [valueRange] is refused too, not moved to the
 * nearest end, so a typo like 9280 for 928 doesn't slip through as 2160.
 */
fun parseTypedNumber(text: String, valueRange: IntRange): Int? {
    val digits = text.trim()

    if (digits.isEmpty() || digits.length > MAX_DIGITS || !digits.all { it in '0'..'9' }) {
        return null
    }

    return digits.toInt().takeIf { it in valueRange }
}

/** [value] as text with all of it selected, so the first digit typed replaces it. */
private fun selectedNumber(value: Int): TextFieldValue {
    val text = value.toString()

    return TextFieldValue(text, selection = TextRange(0, text.length))
}

/**
 * A short field for typing a whole number on the phone's number pad, with cancel and confirm
 * buttons. It takes focus and opens the keyboard as soon as it appears.
 *
 * An allowed number is in use as soon as it's typed, so what's on the screen is what counts whether
 * or not the user confirms it here; confirming only closes the field. While the text isn't an
 * allowed number, the one from before is in use, the field and the range hint turn red, confirm is
 * disabled and [LocalInvalidNumbers] has the field.
 *
 * @param onValueChange called with every number to put in use, also when cancelling brings the old
 * one back
 * @param onClose called when the user confirms or cancels
 * @param snap moves an allowed number to the nearest one that can be used
 */
@Composable
fun NumberField(
    value: Int,
    valueRange: IntRange,
    onValueChange: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    snap: (Int) -> Int = { it },
) {
    val draft = remember { NumberDraft(value) }
    var textFieldValue by remember { mutableStateOf(selectedNumber(value)) }
    val isValid = parseTypedNumber(textFieldValue.text, valueRange) != null

    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    fun close() {
        keyboardController?.hide()
        onClose()
    }

    SideEffect {
        if (draft.follow(value)) {
            textFieldValue = selectedNumber(value)
        }
    }

    // Without this, scrolling a list past the field would drop it along with what's typed
    val pinnableContainer = LocalPinnableContainer.current
    DisposableEffect(pinnableContainer) {
        val pinned = pinnableContainer?.pin()
        onDispose { pinned?.release() }
    }

    val invalidNumbers = LocalInvalidNumbers.current
    if (!isValid && invalidNumbers != null) {
        DisposableEffect(invalidNumbers) {
            val show: () -> Unit = {
                focusRequester.requestFocus()
                keyboardController?.show()
                scope.launch { bringIntoViewRequester.bringIntoView() }
            }

            invalidNumbers.add(show)
            onDispose { invalidNumbers.remove(show) }
        }
    }

    val color = if (isValid) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error
    val underlineColor = if (isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.bringIntoViewRequester(bringIntoViewRequester),
    ) {
        BasicTextField(
            value = textFieldValue,
            onValueChange = {
                // Also called when only the cursor or the selection moves
                val edited = it.text != textFieldValue.text
                textFieldValue = it

                if (edited) {
                    draft.type(parseTypedNumber(it.text, valueRange)?.let(snap))?.let(onValueChange)
                }
            },
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = color, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(underlineColor),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { if (isValid) close() }),
            modifier = Modifier
                .widthIn(min = 56.dp)
                .focusRequester(focusRequester)
                .drawBehind {
                    val y = size.height + 2.dp.toPx()
                    drawLine(underlineColor, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                }
                .padding(horizontal = 4.dp),
        )

        Text(
            "${valueRange.first}–${valueRange.last}",
            style = MaterialTheme.typography.bodySmall,
            color = if (isValid) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f) else color,
            modifier = Modifier.padding(start = 6.dp),
        )

        IconButton(
            onClick = {
                draft.type(null)?.let(onValueChange)
                close()
            },
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(android.R.string.cancel),
                tint = MaterialTheme.colorScheme.error,
            )
        }

        IconButton(
            onClick = { close() },
            enabled = isValid,
        ) {
            Icon(
                Icons.Default.Check,
                contentDescription = stringResource(android.R.string.ok),
            )
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
}
