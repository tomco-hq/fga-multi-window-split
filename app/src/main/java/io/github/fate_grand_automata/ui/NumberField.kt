package io.github.fate_grand_automata.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Longest input accepted; more digits than any range in the app, and safe from Int overflow. */
private const val MAX_DIGITS = 6

/**
 * What the user typed into a [NumberField], as a value, or null if it can't be used.
 *
 * Only plain digits count: Samsung's number pad also offers "-", "." and ",", and those are
 * refused rather than guessed at. A value outside [valueRange] is refused too, not moved to the
 * nearest end, so a typo like 9280 for 928 doesn't slip through as 2160.
 *
 * With a [step] above 1 the value snaps to the nearest step counted from the start of the range,
 * the way the Fine-tune sliders do.
 */
fun parseTypedNumber(text: String, valueRange: IntRange, step: Int = 1): Int? {
    val digits = text.trim()

    if (digits.isEmpty() || digits.length > MAX_DIGITS || !digits.all { it in '0'..'9' }) {
        return null
    }

    val value = digits.toInt()

    if (value !in valueRange) {
        return null
    }

    if (step <= 1) {
        return value
    }

    val stepsFromStart = (value - valueRange.first + step / 2) / step

    return (valueRange.first + stepsFromStart * step).coerceIn(valueRange)
}

/**
 * A short field for typing a whole number on the phone's number pad, with cancel and confirm
 * buttons. It takes focus and opens the keyboard as soon as it appears, with the current value
 * selected so the first digit typed replaces it.
 *
 * While the text isn't a usable value, the field and the range hint turn red and confirm is
 * disabled.
 *
 * @param onSubmit called with the parsed value when the user confirms
 * @param onCancel called when the user cancels; the value is left as it was
 */
@Composable
fun NumberField(
    value: Int,
    valueRange: IntRange,
    onSubmit: (Int) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    step: Int = 1,
) {
    val initialText = value.toString()
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(initialText, selection = TextRange(0, initialText.length)))
    }
    val parsed = parseTypedNumber(textFieldValue.text, valueRange, step)
    val isValid = parsed != null

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val submit: () -> Unit = {
        if (parsed != null) {
            keyboardController?.hide()
            onSubmit(parsed)
        }
    }

    val color = if (isValid) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error
    val underlineColor = if (isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        BasicTextField(
            value = textFieldValue,
            onValueChange = { textFieldValue = it },
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = color, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(underlineColor),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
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
                keyboardController?.hide()
                onCancel()
            },
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(android.R.string.cancel),
                tint = MaterialTheme.colorScheme.error,
            )
        }

        IconButton(
            onClick = { submit() },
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
