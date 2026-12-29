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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.models.BondReport
import io.github.fate_grand_automata.scripts.prefs.IPerServerConfigPrefs
import io.github.fate_grand_automata.ui.FGATheme
import java.text.NumberFormat

/** The most the launcher's Runs limit can be set to. */
private const val MAX_RUNS = 999

/**
 * Comes up over FGO's Servant Bond screen, with the runs every servant needs for the next bond level. The runs of
 * the picked servant go into the Runs limit with either button; closing the pop-up any other way changes nothing.
 */
@Composable
fun BondPopUp(report: BondReport, limits: IPerServerConfigPrefs, onStayPaused: () -> Unit, onContinue: () -> Unit) {
    var picked by remember { mutableStateOf(report.servants.minByOrNull { it.next }) }
    val runs = picked?.runsLeft?.coerceAtMost(MAX_RUNS)

    // What None leaves in place, so it's read before a button changes the limit
    val runsAsSet = remember { if (limits.shouldLimitRuns) report.runsLeftUntil(limits.limitRuns) else null }

    val saveLimit = {
        if (runs != null) {
            limits.shouldLimitRuns = true
            // The limit counts from the start of the script
            limits.limitRuns = report.runsDone + runs
        }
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
                            onPick = { picked = servant },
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
                        onPick = { picked = null },
                        runs = if (runsAsSet != null) {
                            pluralStringResource(R.plurals.bond_runs, runsAsSet, runsAsSet)
                        } else {
                            stringResource(R.string.bond_no_limit)
                        },
                    )
                }

                Text(
                    if (runs != null) {
                        pluralStringResource(R.plurals.bond_limit, runs, runs)
                    } else {
                        stringResource(R.string.bond_limit_kept)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(16.dp, 8.dp),
                )
            }

            HorizontalDivider()

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(
                    onClick = {
                        saveLimit()
                        onStayPaused()
                    },
                ) {
                    Text(stringResource(R.string.resume_after_turn_stay_paused))
                }

                TextButton(
                    onClick = {
                        saveLimit()
                        onContinue()
                    },
                ) {
                    Text(stringResource(R.string.resume_after_turn_continue))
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
