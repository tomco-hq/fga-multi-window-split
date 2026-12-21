package io.github.fate_grand_automata.ui.runner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.ui.FGATheme
import io.github.fate_grand_automata.ui.SplitPresetChips
import io.github.fate_grand_automata.ui.splitPresetsOfKind

/**
 * Asks which split preset FGO is in, before a paused run carries on after the screen turned.
 *
 * @param wideLayout the kind of FGO layout the run started in, which it can't leave: presets of the other kind
 * are greyed out
 */
@Composable
fun ResumeAfterTurn(
    prefsCore: PrefsCore,
    portrait: Boolean,
    wideLayout: Boolean,
    onPicked: () -> Unit,
    onStayPaused: () -> Unit,
    onContinue: () -> Unit,
) {
    val usable = splitPresetsOfKind(portrait, wideLayout)

    FGATheme {
        Column {
            Text(
                stringResource(R.string.resume_after_turn_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp),
            )

            SplitPresetChips(
                prefs = prefsCore.gameOffsets(portrait),
                portrait = portrait,
                modifier = Modifier.padding(horizontal = 16.dp),
                enabled = { it in usable },
                onPicked = onPicked,
            )

            Text(
                stringResource(R.string.resume_after_turn_hint),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp),
            )

            HorizontalDivider()

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onStayPaused) {
                    Text(stringResource(R.string.resume_after_turn_stay_paused))
                }

                TextButton(onClick = onContinue) {
                    Text(stringResource(R.string.resume_after_turn_continue))
                }
            }
        }
    }
}
