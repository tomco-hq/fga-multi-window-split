package io.github.fate_grand_automata.ui.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.enums.SupportSelectionModeEnum
import io.github.fate_grand_automata.scripts.prefs.ISupportPreferences
import io.github.fate_grand_automata.ui.DimmedIcon
import io.github.fate_grand_automata.ui.VectorIcon
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.util.SupportNameResources.getLocalizedCEName
import io.github.fate_grand_automata.util.SupportNameResources.getLocalizedServantName
import io.github.fate_grand_automata.util.stringRes
import java.io.File

/**
 * The support Servant and CE the selected battle config looks for, to check before starting. With a selection
 * mode that doesn't look for any, this shows the mode instead.
 */
@Composable
fun LauncherSupport(support: ISupportPreferences) {
    val context = LocalContext.current
    val mode = remember(support) { support.selectionMode }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 5.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
        ) {
            Text(
                "${stringResource(R.string.p_battle_config_support)}:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
            )

            if (mode != SupportSelectionModeEnum.Preferred) {
                Text(
                    stringResource(mode.stringRes),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (mode == SupportSelectionModeEnum.Preferred) {
            val servants = remember(support) {
                support.preferredServants.map { getLocalizedServantName(context, it) }
            }
            val ces = remember(support) {
                support.preferredCEs.map { getLocalizedCEName(context, File(it).nameWithoutExtension) }
            }
            val mlb = remember(support) { support.mlb }

            if (servants.isEmpty() && ces.isEmpty()) {
                // The run would stop at the support screen with this same message
                Text(
                    stringResource(R.string.support_selection_preferred_not_set),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                SupportNames(icon(R.drawable.ic_crown), "Servant", servants)
                SupportNames(icon(R.drawable.ic_card), "CE", ces, mlb = mlb && ces.isNotEmpty())
            }
        }

        HorizontalDivider(modifier = Modifier.padding(top = 4.dp, bottom = 5.dp))
    }
}

@Composable
private fun SupportNames(icon: VectorIcon, description: String, names: List<String>, mlb: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp),
    ) {
        DimmedIcon(
            icon,
            contentDescription = description,
            modifier = Modifier.size(20.dp),
        )

        Text(
            if (names.isEmpty()) stringResource(R.string.battle_config_support_any) else names.joinToString(),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        )

        if (mlb) {
            Icon(
                Icons.Default.Star,
                contentDescription = "MLB",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
