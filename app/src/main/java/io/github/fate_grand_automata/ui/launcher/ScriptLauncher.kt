package io.github.fate_grand_automata.ui.launcher

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.enums.ScriptModeEnum
import io.github.fate_grand_automata.scripts.models.SkillUpgradeState
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.ui.FgaScreen

@Composable
fun ScriptLauncher(
    scriptMode: ScriptModeEnum,
    onResponse: (ScriptLauncherResponse) -> Unit,
    prefs: IPreferences,
    prefsCore: PrefsCore,
    skillUpgradeState: SkillUpgradeState,
) {
    FgaScreen {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            val modifier = Modifier.weight(1f)

            val responseBuilder = when (scriptMode) {
                ScriptModeEnum.Battle, ScriptModeEnum.SupportImageMaker ->
                    battleLauncher(prefs, modifier)

                ScriptModeEnum.FP -> fpLauncher(prefs, modifier)

                ScriptModeEnum.Lottery -> lotteryLauncher(prefs, modifier)

                ScriptModeEnum.PresentBox -> giftBoxLauncher(prefs, modifier)

                ScriptModeEnum.CEBomb -> ceBombLauncher(prefs, modifier)

                ScriptModeEnum.ServantLevel -> servantLevelLauncher(prefsCore.servantEnhancement, modifier)

                ScriptModeEnum.Skill -> skillLauncher(skillUpgradeState, modifier)
            }

            HorizontalDivider()

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Contextual buttons share this row, so Open FGA sits beside them rather than in their place
                Row {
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
                        onClick = { onResponse(responseBuilder.build()) },
                        enabled = responseBuilder.canBuild(),
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }
}
