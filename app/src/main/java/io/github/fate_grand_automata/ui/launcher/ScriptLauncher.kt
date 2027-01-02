package io.github.fate_grand_automata.ui.launcher

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withCompositionLocal
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.GameAreaMode
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.enums.ScriptModeEnum
import io.github.fate_grand_automata.scripts.models.SkillUpgradeState
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.ui.FgaScreen
import io.github.fate_grand_automata.ui.InvalidNumbers
import io.github.fate_grand_automata.ui.LocalInvalidNumbers
import io.github.fate_grand_automata.ui.SplitPresetChips
import io.github.fate_grand_automata.ui.prefs.remember

@Composable
fun ScriptLauncher(
    scriptMode: ScriptModeEnum,
    onResponse: (ScriptLauncherResponse) -> Unit,
    prefs: IPreferences,
    prefsCore: PrefsCore,
    skillUpgradeState: SkillUpgradeState,
) {
    val invalidNumbers = remember { InvalidNumbers() }
    val keyboardController = LocalSoftwareKeyboardController.current

    FgaScreen {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            val modifier = Modifier.weight(1f)

            val responseBuilder = withCompositionLocal(LocalInvalidNumbers provides invalidNumbers) {
                when (scriptMode) {
                    ScriptModeEnum.Battle, ScriptModeEnum.SupportImageMaker ->
                        battleLauncher(prefs, modifier)

                    ScriptModeEnum.FP -> fpLauncher(prefs, modifier)

                    ScriptModeEnum.Lottery -> lotteryLauncher(prefs, modifier)

                    ScriptModeEnum.PresentBox -> giftBoxLauncher(prefs, modifier)

                    ScriptModeEnum.CEBomb -> ceBombLauncher(prefs, modifier)

                    ScriptModeEnum.ServantLevel -> servantLevelLauncher(prefsCore.servantEnhancement, modifier)

                    ScriptModeEnum.Skill -> skillLauncher(skillUpgradeState, modifier)
                }
            }

            HorizontalDivider()

            GameAreaControls(
                prefsCore = prefsCore,
                onFindFgo = { onResponse(ScriptLauncherResponse.FindFgo) },
                onPresetPicked = { onResponse(ScriptLauncherResponse.Reopen) },
            )

            DebugControls(prefsCore)

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Contextual buttons share this row, so Open FGA sits beside them rather than in their place
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val context = LocalContext.current
                    TextButton(
                        onClick = {
                            context.packageManager.getLaunchIntentForPackage(context.packageName)
                                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ?.let { intent -> runCatching { context.startActivity(intent) } }
                            onResponse(ScriptLauncherResponse.Cancel)
                        },
                    ) {
                        Text(stringResource(R.string.launcher_open_fga))
                    }

                    val bondCheckEnabled by prefsCore.bondCheckEnabled.remember()

                    if (scriptMode == ScriptModeEnum.Battle && bondCheckEnabled) {
                        var bondCheck by prefsCore.bondCheck.remember()

                        FilterChip(
                            selected = bondCheck,
                            onClick = { bondCheck = !bondCheck },
                            label = { Text(stringResource(R.string.bond_check_first_run)) },
                        )
                    }

                    if (scriptMode == ScriptModeEnum.SupportImageMaker) {
                        TextButton(onClick = { onResponse(ScriptLauncherResponse.SupportImageMaker) }) {
                            Text(stringResource(R.string.p_script_mode_support_image_maker))
                        }
                    }
                }

                Row {
                    TextButton(onClick = { onResponse(ScriptLauncherResponse.Cancel) }) {
                        Text(stringResource(android.R.string.cancel))
                    }

                    TextButton(
                        onClick = {
                            if (!invalidNumbers.showFirst()) {
                                keyboardController?.hide()
                                onResponse(responseBuilder.build())
                            }
                        },
                        // Stays on for a number that isn't allowed, to take the user to it
                        enabled = responseBuilder.canBuild() || invalidNumbers.any,
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }
}

/**
 * Sets a Custom game area: Find FGO for any phone, and the split presets for the way this one is held when
 * they're switched on in the settings. The game area is fixed when Play is pressed, so both reopen the
 * launcher to make the new one apply to this run.
 */
@Composable
private fun GameAreaControls(prefsCore: PrefsCore, onFindFgo: () -> Unit, onPresetPicked: () -> Unit) {
    val presetsShown by prefsCore.launcherSplitPresets.remember()
    val gameAreaMode by prefsCore.gameAreaMode.remember()

    if (gameAreaMode != GameAreaMode.Custom) return

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        AssistChip(
            onClick = onFindFgo,
            label = { Text(stringResource(R.string.launcher_find_fgo)) },
        )

        if (presetsShown) {
            val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT

            SplitPresetChips(
                prefs = prefsCore.gameOffsets(portrait),
                portrait = portrait,
                onPicked = onPresetPicked,
            )
        }
    }
}

/**
 * Only shown while debug mode is on: turns it off, or the info pane on and off, without going to the
 * settings. Both apply to the overlay straight away.
 */
@Composable
private fun DebugControls(prefsCore: PrefsCore) {
    var debugMode by prefsCore.debugMode.remember()
    var infoPane by prefsCore.debugInfoPane.remember()

    if (!debugMode) return

    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.p_debug_mode))
            Switch(
                checked = debugMode,
                onCheckedChange = { debugMode = it },
                modifier = Modifier.padding(start = 8.dp),
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.launcher_debug_info_pane))
            Switch(
                checked = infoPane,
                onCheckedChange = { infoPane = it },
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
