package io.github.fate_grand_automata.ui.runner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.models.BondReport
import io.github.fate_grand_automata.scripts.models.BondServant
import io.github.fate_grand_automata.scripts.prefs.IPerServerConfigPrefs
import io.github.fate_grand_automata.ui.FGATheme
import io.github.fate_grand_automata.ui.InvalidNumbers
import io.github.fate_grand_automata.ui.LocalInvalidNumbers
import io.github.fate_grand_automata.ui.launcher.LimitItem
import java.text.NumberFormat

/** The most the launcher's Runs limit can be set to. */
private const val MAX_RUNS = 999

/**
 * Comes up over FGO's Servant Bond screen, with the runs every servant needs for the next bond level. Picking
 * one fills in how many more runs to do, and None fills in what's left of the Runs limit. The user can change that
 * number. It goes into the Runs limit with Stay paused or Continue; closing the pop-up any other way changes
 * nothing.
 *
 * @param onMinimize hides the pop-up to show the game's own numbers, and keeps it as it is
 */
@Composable
fun BondPopUp(
    report: BondReport,
    limits: IPerServerConfigPrefs,
    onMinimize: () -> Unit,
    onStayPaused: () -> Unit,
    onContinue: () -> Unit,
) {
    var picked by remember { mutableStateOf(report.servants.minByOrNull { it.next }) }

    // What None fills in, so it's read before a button changes the limit
    val runsAsSet = remember { if (limits.shouldLimitRuns) report.runsLeftUntil(limits.limitRuns) else null }

    // Null for no limit
    fun runsFor(servant: BondServant?) = if (servant != null) servant.runsLeft.coerceAtMost(MAX_RUNS) else runsAsSet

    var shouldLimit by remember { mutableStateOf(runsFor(picked) != null) }
    var moreRuns by remember { mutableIntStateOf(runsFor(picked) ?: 1) }

    fun pick(servant: BondServant?) {
        val runs = runsFor(servant)

        picked = servant
        shouldLimit = runs != null
        moreRuns = runs ?: 1
    }

    val invalidNumbers = remember { InvalidNumbers() }
    val keyboardController = LocalSoftwareKeyboardController.current

    fun saveAnd(close: () -> Unit) {
        // Takes the user to a number that isn't allowed instead
        if (invalidNumbers.showFirst()) return

        keyboardController?.hide()
        limits.shouldLimitRuns = shouldLimit
        // The limit counts from the start of the script
        if (shouldLimit) limits.limitRuns = report.runsDone + moreRuns
        close()
    }

    FGATheme {
        Column {
            Text(
                stringResource(R.string.bond_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )

            Text(
                stringResource(if (report.servants.isEmpty()) R.string.bond_unreadable else R.string.bond_order),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp, 8.dp),
            )

            if (report.servants.isNotEmpty()) {
                val numbers = remember { NumberFormat.getIntegerInstance() }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    for (servant in report.servants) {
                        BondChoice(
                            title = stringResource(R.string.bond_servant, servant.position),
                            isPicked = picked == servant,
                            onPick = { pick(servant) },
                            runs = pluralStringResource(R.plurals.bond_runs, servant.runsLeft, servant.runsLeft),
                            details = stringResource(
                                R.string.bond_details,
                                numbers.format(servant.next),
                                numbers.format(servant.total),
                                servant.bonusPercent,
                            ),
                        )
                    }

                    BondChoice(
                        title = stringResource(R.string.bond_nobody),
                        isPicked = picked == null,
                        onPick = { pick(null) },
                        runs = if (runsAsSet != null) {
                            pluralStringResource(R.plurals.bond_runs, runsAsSet, runsAsSet)
                        } else {
                            stringResource(R.string.bond_no_limit)
                        },
                    )
                }
            }

            HorizontalDivider()

            CompositionLocalProvider(LocalInvalidNumbers provides invalidNumbers) {
                // Another pick closes an open number field
                key(picked) {
                    LimitItem(
                        shouldLimit = shouldLimit,
                        onShouldLimitChange = { shouldLimit = it },
                        text = stringResource(R.string.bond_more_runs),
                        count = moreRuns,
                        onCountChange = { moreRuns = it },
                        valueRange = 0..MAX_RUNS,
                    )
                }
            }

            HorizontalDivider()

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(
                    onClick = {
                        keyboardController?.hide()
                        onMinimize()
                    },
                ) {
                    Text(stringResource(R.string.bond_minimize))
                }

                Row {
                    TextButton(
                        onClick = { saveAnd(onStayPaused) },
                    ) {
                        Text(stringResource(R.string.resume_after_turn_stay_paused))
                    }

                    TextButton(
                        onClick = { saveAnd(onContinue) },
                    ) {
                        Text(stringResource(R.string.resume_after_turn_continue))
                    }
                }
            }
        }
    }
}

@Composable
private fun BondChoice(
    title: String,
    isPicked: Boolean,
    onPick: () -> Unit,
    runs: String? = null,
    details: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isPicked, role = Role.RadioButton, onClick = onPick)
            .padding(16.dp, 8.dp),
    ) {
        // The whole row can be tapped
        RadioButton(
            selected = isPicked,
            onClick = null,
            modifier = Modifier.padding(end = 12.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
            )

            if (details != null) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (runs != null) {
            Text(
                runs,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}
