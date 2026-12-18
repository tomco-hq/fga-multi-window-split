package io.github.fate_grand_automata.ui.settings

import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardDefaults.cardElevation
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.GameAreaMode
import io.github.fate_grand_automata.prefs.core.Pref
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.root.SuperUser
import io.github.fate_grand_automata.ui.Stepper
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.LanguagePref
import io.github.fate_grand_automata.ui.prefs.ListPreference
import io.github.fate_grand_automata.ui.prefs.Preference
import io.github.fate_grand_automata.ui.prefs.SwitchPreference
import io.github.fate_grand_automata.ui.prefs.remember
import io.github.fate_grand_automata.util.stringRes
import io.github.lib_automata.Size
import rikka.shizuku.Shizuku

fun SettingsEntries.advancedGroup(prefs: PrefsCore, goToFineTune: () -> Unit) {
    item {
        LanguagePref().ListPreference(
            title = stringResource(R.string.p_app_language),
            hint = stringResource(R.string.p_app_language_summary),
            icon = icon(Icons.Default.Language),
            entries = LanguagePref.availableLanguages(),
        )
    }

    item {
        Preference(
            title = stringResource(R.string.p_fine_tune),
            summary = stringResource(R.string.p_fine_tune_summary),
            icon = icon(R.drawable.ic_tune),
            onClick = goToFineTune,
        )
    }

    item {
        prefs.debugMode.SwitchPreference(
            title = stringResource(R.string.p_debug_mode),
            summary = stringResource(R.string.p_debug_mode_summary),
            icon = icon(R.drawable.ic_bug),
        )
    }

    item {
        val debugMode by prefs.debugMode.remember()

        prefs.debugInfoPane.SwitchPreference(
            title = stringResource(R.string.p_debug_info_pane),
            summary = stringResource(R.string.p_debug_info_pane_summary),
            icon = icon(R.drawable.ic_bug),
            enabled = debugMode,
        )
    }

    item {
        val rootForScreenshots by prefs.useRootForScreenshots.remember()
        val useShizuku by prefs.useShizuku.remember()

        val enabled = when {
            useShizuku -> true

            rootForScreenshots -> false

            // MediaProjection recording only works before Android 13
            else -> android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
        }
        if (!enabled) {
            prefs.recordScreen.resetToDefault()
        }
        prefs.recordScreen.SwitchPreference(
            title = stringResource(R.string.p_record_screen),
            summary = stringResource(R.string.p_record_screen_summary),
            icon = icon(R.drawable.ic_video),
            enabled = enabled,
        )
    }

    item {
        RootForScreenshots(prefs.useRootForScreenshots)
    }

    item {
        UseShizuku(prefs.useShizuku)
    }

    item {
        prefs.autoStartService.SwitchPreference(
            title = stringResource(R.string.p_auto_start_service),
            summary = stringResource(R.string.p_auto_start_service_summary),
            icon = icon(R.drawable.ic_launch),
        )
    }

    item(
        below = {
            val gameAreaMode by prefs.gameAreaMode.remember()

            AnimatedVisibility(gameAreaMode == GameAreaMode.Custom) {
                Card(
                    modifier = Modifier.padding(5.dp),
                    elevation = cardElevation(5.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    Column(
                        modifier = Modifier.scale(0.9f),
                    ) {
                        // Opens on the way the phone is held, since that's the area in use
                        val heldInPortrait =
                            LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
                        var portrait by rememberSaveable(heldInPortrait) { mutableStateOf(heldInPortrait) }
                        val screen = if (portrait) PORTRAIT_SCREEN else LANDSCAPE_SCREEN
                        val offsets = prefs.gameOffsets(portrait)

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !portrait,
                                onClick = { portrait = false },
                                label = { Text(stringResource(R.string.p_game_area_landscape)) },
                            )
                            FilterChip(
                                selected = portrait,
                                onClick = { portrait = true },
                                label = { Text(stringResource(R.string.p_game_area_portrait)) },
                            )
                        }
                        SplitPresets(offsets, screen, if (portrait) PORTRAIT_PRESETS else LANDSCAPE_PRESETS)
                        offsets.left.customOffset(stringResource(R.string.p_game_area_custom_left))
                        offsets.right.customOffset(stringResource(R.string.p_game_area_custom_right))
                        offsets.top.customOffset(stringResource(R.string.p_game_area_custom_top))
                        offsets.bottom.customOffset(stringResource(R.string.p_game_area_custom_bottom))
                    }
                }
            }
        },
    ) {
        prefs.gameAreaMode.ListPreference(
            title = stringResource(R.string.p_game_area_mode),
            hint = stringResource(R.string.p_game_area_mode_summary),
            icon = icon(Icons.Default.Fullscreen),
            entries = GameAreaMode.entries
                .associateWith { stringResource(it.stringRes) },
        )
    }

    item {
        prefs.stageCounterNew.SwitchPreference(
            title = stringResource(R.string.p_thresholded_stage_counter),
            summary = stringResource(R.string.p_thresholded_stage_counter_summary),
            icon = icon(R.drawable.ic_counter),
        )
    }

    item {
        prefs.checkForUpdates.SwitchPreference(
            title = stringResource(R.string.p_check_for_updates),
            summary = stringResource(R.string.p_check_for_updates_summary),
            icon = icon(Icons.Default.SystemUpdate),
        )
    }
}

@Composable
private fun Pref<Int>.customOffset(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        var value by remember()

        Text(text)
        Stepper(
            value = value,
            onValueChange = { value = it },
            valueRange = 0..LANDSCAPE_SCREEN.width,
        )
    }
}

/** Size of the Galaxy Z Fold 6 inner screen, the only phone this build is made for. */
private val LANDSCAPE_SCREEN = Size(2160, 1856)
private val PORTRAIT_SCREEN = Size(1856, 2160)

/** A height of the top split-screen window, in pixels. */
private class SplitPreset(val label: String, val windowHeight: Int)

/**
 * Max and Min were measured from screenshots of the divider dragged to each end, so they can be a few
 * pixels off.
 */
private val LANDSCAPE_PRESETS = listOf(
    SplitPreset("Max", 1279),
    SplitPreset("16:9", LANDSCAPE_SCREEN.width * 9 / 16),
    SplitPreset("50%", LANDSCAPE_SCREEN.height / 2),
    SplitPreset("21:9", ultraWideHeight(LANDSCAPE_SCREEN)),
    SplitPreset("Min", 563),
)

private val PORTRAIT_PRESETS = listOf(
    SplitPreset("Max", 1583),
    SplitPreset("50%", PORTRAIT_SCREEN.height / 2),
    SplitPreset("16:9", PORTRAIT_SCREEN.width * 9 / 16),
    SplitPreset("21:9", ultraWideHeight(PORTRAIT_SCREEN)),
    SplitPreset("Min", 563),
)

/**
 * The lowest window that is still no wider than 21:9, the widest layout FGO fills without side bars.
 * Rounded up, because a pixel lower already counts as wider than 21:9.
 */
private fun ultraWideHeight(screen: Size) = (screen.width * 9 + 20) / 21

private data class Offsets(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * The offsets for FGO in a top window [windowHeight] pixels tall on [screen]: the whole window.
 *
 * FGO's own bars are left in on purpose. It draws 16:9 up to 18:9 windows, stretches its layout to the
 * full width up to 21:9 and draws 21:9 with blue side bars beyond that. The game area works all three
 * out from the window's shape, so cutting the bars off here would make it guess the wrong layout.
 */
private fun offsetsFor(screen: Size, windowHeight: Int) =
    Offsets(left = 0, top = 0, right = 0, bottom = screen.height - windowHeight)

@Composable
private fun SplitPresets(prefs: PrefsCore.GameOffsets, screen: Size, presets: List<SplitPreset>) {
    val left by prefs.left.remember()
    val top by prefs.top.remember()
    val right by prefs.right.remember()
    val bottom by prefs.bottom.remember()
    val current = Offsets(left, top, right, bottom)

    Column {
        Text(stringResource(R.string.p_game_area_split_presets), style = MaterialTheme.typography.labelLarge)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            presets.forEach { preset ->
                val offsets = offsetsFor(screen, preset.windowHeight)

                FilterChip(
                    selected = current == offsets,
                    onClick = {
                        prefs.left.set(offsets.left)
                        prefs.top.set(offsets.top)
                        prefs.right.set(offsets.right)
                        prefs.bottom.set(offsets.bottom)
                    },
                    label = { Text(preset.label) },
                )
            }
        }
        Text(
            stringResource(
                R.string.p_game_area_split_presets_current,
                screen.width - left - right,
                screen.height - top - bottom,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun hasRootAccess() = try {
    SuperUser().close()
    true
} catch (e: Exception) {
    false
}

@Composable
private fun RootForScreenshots(pref: Pref<Boolean>) {
    var state by pref.remember()
    var enabled by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }

    val action: (Boolean) -> Unit = {
        error = false
        enabled = false
        try {
            when {
                !it -> state = false
                hasRootAccess() -> state = true
                else -> error = true
            }
        } finally {
            enabled = true
        }
    }

    PermissionSwitch(
        title = stringResource(R.string.p_root_screenshot),
        summary = stringResource(if (error) R.string.root_failed else R.string.p_root_screenshot_summary),
        checked = state,
        onCheckedChange = action,
        enabled = enabled,
    )
}

private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1

/**
 * Only turns on once Shizuku is running and has granted FGA its permission, asking for it if
 * necessary.
 */
@Composable
private fun UseShizuku(pref: Pref<Boolean>) {
    var state by pref.remember()
    var errorRes: Int? by remember { mutableStateOf(null) }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    state = true
                } else {
                    errorRes = R.string.shizuku_permission_denied
                }
            }
        }

        Shizuku.addRequestPermissionResultListener(listener)
        onDispose { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    val action: (Boolean) -> Unit = { enable ->
        errorRes = null

        when {
            !enable -> state = false
            !Shizuku.pingBinder() -> errorRes = R.string.shizuku_not_running
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> state = true
            else -> Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
        }
    }

    PermissionSwitch(
        title = stringResource(R.string.p_use_shizuku),
        summary = stringResource(errorRes ?: R.string.p_use_shizuku_summary),
        checked = state,
        onCheckedChange = action,
    )
}

/**
 * A switch for a setting that needs a permission first. Unlike [SwitchPreference], it leaves
 * saving the new value to [onCheckedChange], which can refuse it.
 */
@Composable
private fun PermissionSwitch(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Preference(
        title = title,
        summary = summary,
        icon = icon(R.drawable.ic_key),
        enabled = enabled,
        onClick = { onCheckedChange(!checked) },
    ) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
