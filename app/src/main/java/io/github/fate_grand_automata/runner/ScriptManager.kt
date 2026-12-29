package io.github.fate_grand_automata.runner

import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.Composable
import dagger.hilt.EntryPoints
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.accessibility.MouseInFgo
import io.github.fate_grand_automata.accessibility.TapperService
import io.github.fate_grand_automata.di.script.ScriptComponent
import io.github.fate_grand_automata.di.script.ScriptComponentBuilder
import io.github.fate_grand_automata.di.script.ScriptEntryPoint
import io.github.fate_grand_automata.di.service.ServiceCoroutineScope
import io.github.fate_grand_automata.prefs.core.GameAreaMode
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.scripts.RefittableGameAreaManager
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.entrypoints.AutoCEBomb
import io.github.fate_grand_automata.scripts.entrypoints.AutoFriendGacha
import io.github.fate_grand_automata.scripts.entrypoints.AutoGiftBox
import io.github.fate_grand_automata.scripts.entrypoints.AutoLottery
import io.github.fate_grand_automata.scripts.entrypoints.AutoServantLevel
import io.github.fate_grand_automata.scripts.entrypoints.AutoSkillUpgrade
import io.github.fate_grand_automata.scripts.entrypoints.SupportImageMaker
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.enums.ScriptModeEnum
import io.github.fate_grand_automata.scripts.isWide
import io.github.fate_grand_automata.scripts.models.BondReport
import io.github.fate_grand_automata.scripts.models.SkillUpgradeState
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.scripts.widerThan
import io.github.fate_grand_automata.shizuku.ShizukuConnection
import io.github.fate_grand_automata.ui.exit.BattleExit
import io.github.fate_grand_automata.ui.exit.SkillExit
import io.github.fate_grand_automata.ui.highlight.GameAreaDebugInfo
import io.github.fate_grand_automata.ui.highlight.HighlightManager
import io.github.fate_grand_automata.ui.launcher.ScriptLauncher
import io.github.fate_grand_automata.ui.launcher.ScriptLauncherResponse
import io.github.fate_grand_automata.ui.runner.BondPopUp
import io.github.fate_grand_automata.ui.runner.ResumeAfterTurn
import io.github.fate_grand_automata.ui.runner.ScriptRunnerUIState
import io.github.fate_grand_automata.ui.runner.ScriptRunnerUIStateHolder
import io.github.fate_grand_automata.ui.splitPresetsOfKind
import io.github.fate_grand_automata.ui.support_img_namer.showSupportImageNamer
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fate_grand_automata.util.FakedComposeView
import io.github.fate_grand_automata.util.ImageLoader
import io.github.fate_grand_automata.util.KnownException
import io.github.fate_grand_automata.util.ScriptMessages
import io.github.fate_grand_automata.util.ScriptState
import io.github.fate_grand_automata.util.StorageProvider
import io.github.fate_grand_automata.util.displayMessage
import io.github.fate_grand_automata.util.messageAndStackTrace
import io.github.fate_grand_automata.util.set
import io.github.fate_grand_automata.util.showOverlayDialog
import io.github.lib_automata.EntryPoint
import io.github.lib_automata.GameAreaManager
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.Region
import io.github.lib_automata.ScreenshotManager
import io.github.lib_automata.ScreenshotService
import io.github.lib_automata.ScriptAbortException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@ServiceScoped
class ScriptManager @Inject constructor(
    private val service: Service,
    @param:ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
    private val preferences: IPreferences,
    private val prefsCore: PrefsCore,
    private val storageProvider: StorageProvider,
    private val messages: ScriptMessages,
    private val uiStateHolder: ScriptRunnerUIStateHolder,
    private val clipboardManager: ClipboardManager,
    private val messageBox: ScriptRunnerMessageBox,
    @param:ServiceCoroutineScope private val scope: CoroutineScope,
    private val launcherResponseHandler: ScriptLauncherResponseHandler,
    private val shizukuConnection: ShizukuConnection,
    private val highlightManager: HighlightManager,
    private val platformImpl: PlatformImpl,
    private val screenshotServiceHolder: ScreenshotServiceHolder,
    private val displayHelper: DisplayHelper,
    private val mouseInFgo: MouseInFgo,
) {
    var scriptState: ScriptState = ScriptState.Stopped
        private set

    /**
     * Native resources of the current [ScriptComponent], such as the Tesseract context and the
     * cached screenshot. Held so they can be freed as soon as the run ends instead of waiting on
     * the finalizer.
     */
    @Volatile
    private var runResources: List<AutoCloseable> = emptyList()

    /** The parts of the current run that depend on the size of FGO's window. */
    private class RunGeometry(val gameAreaManager: RefittableGameAreaManager, val screenshots: ScreenshotManager) {
        /** Only while the script isn't searching or tapping, see [RefittableGameAreaManager.refit]. */
        fun refit(window: Region) {
            if (gameAreaManager.refit(window.size)) {
                // Shows the screen before it turned, and a search may be about to use it again
                screenshots.close()
            }
        }
    }

    @Volatile
    private var runGeometry: RunGeometry? = null

    private var resumeDialog: DialogInterface? = null
    private var bondDialog: AlertDialog? = null
    private var isBondDialogMinimized = false

    /**
     * Set while [startScript] prepares a run. [scriptState] stays [ScriptState.Stopped] until the
     * script thread starts, and the play button is enabled again before that.
     */
    private val isStarting = AtomicBoolean(false)

    @Synchronized
    fun releaseRunResources() {
        val resources = runResources
        runResources = emptyList()
        runGeometry = null

        for (resource in resources) {
            runCatching { resource.close() }
                .onFailure { e -> Timber.w(e, "Failed to release $resource") }
        }
    }

    /**
     * Frees the run's resources now, unless a run is being prepared or a script is running: those
     * are still using them and free them themselves when they end.
     */
    fun releaseRunResourcesUnlessRunning() {
        if (scriptState is ScriptState.Stopped && !isStarting.get()) {
            releaseRunResources()
        }
    }

    private suspend fun showBattleExit(context: Context, exception: AutoBattle.ExitException) =
        showExitDialog(context) { onClose ->
            BattleExit(
                exception = exception,
                prefs = preferences,
                prefsCore = prefsCore,
                onClose = onClose,
                onCopy = {
                    clipboardManager.set(context, exception)
                },
            )
        }

    private suspend fun showSkillExit(context: Context, exception: AutoSkillUpgrade.ExitException) =
        showExitDialog(context) { onClose ->
            SkillExit(
                exception = exception,
                onClose = onClose,
                onCopy = { clipboardManager.set(context, exception) },
            )
        }

    /**
     * Shows [content] in an overlay dialog and suspends until the dialog is dismissed.
     * @param content receives a callback that dismisses the dialog
     */
    private suspend fun showExitDialog(context: Context, content: @Composable (onClose: () -> Unit) -> Unit) =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                var dialog: DialogInterface? = null

                val composeView = FakedComposeView(context) {
                    content { dialog?.dismiss() }
                }

                dialog = showOverlayDialog(context) {
                    setView(composeView.view)

                    setOnDismissListener {
                        composeView.close()
                        continuation.resume(Unit)
                    }
                }
            }
        }

    private fun onScriptExit(e: Exception) = scope.launch {
        uiStateHolder.uiState = ScriptRunnerUIState.Idle
        setScriptTapping(false)
        uiStateHolder.isPlayButtonEnabled = false
        imageLoader.clearSupportCache()

        // Stop recording
        scriptState.let { state ->
            if (state is ScriptState.Started) {
                scriptState = ScriptState.Stopping(state)
            }

            val recording = when (state) {
                ScriptState.Stopped -> null
                is ScriptState.Started -> state.recording
                is ScriptState.Stopping -> state.start.recording
            }

            if (recording != null) {
                // A little bit of delay so the exit message can be recorded
                launch {
                    try {
                        delay(500.milliseconds)
                        withContext(Dispatchers.Main) {
                            recording.close()
                        }
                    } catch (e: Exception) {
                        val msg = context.getString(R.string.cannot_stop_recording)
                        Timber.e(e, msg)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(service, "$msg: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }

                    uiStateHolder.isRecording = false
                }
            }
        }

        val scriptExitedString by lazy { context.getString(R.string.script_exited) }

        when (e) {
            is SupportImageMaker.ExitException -> {
                when (e.reason) {
                    SupportImageMaker.ExitReason.NotFound -> {
                        val msg = context.getString(R.string.support_img_maker_not_found)

                        messages.notify(msg)
                        messageBox.show(scriptExitedString, msg)
                    }

                    SupportImageMaker.ExitReason.Success -> showSupportImageNamer(context, storageProvider)
                }
            }

            is AutoLottery.ExitException -> {
                val msg = when (e.reason) {
                    AutoLottery.ExitReason.PresentBoxFull -> context.getString(R.string.present_box_full)
                    AutoLottery.ExitReason.RanOutOfCurrency -> context.getString(R.string.lottery_currency_depleted)
                }

                messages.notify(msg)
                messageBox.show(scriptExitedString, msg)
            }

            is AutoGiftBox.ExitException -> {
                val msg = when (val reason = e.reason) {
                    is AutoGiftBox.ExitReason.CannotSelectAnyMore -> context.getString(
                        R.string.picked_exp_stacks,
                        reason.pickedStacks,
                        reason.pickedGoldEmbers,
                    )

                    AutoGiftBox.ExitReason.NoEmbersFound -> context.getString(R.string.no_embers_found)
                }

                messages.notify(msg)
                messageBox.show(scriptExitedString, msg)
            }

            is AutoFriendGacha.ExitException -> {
                val msg = when (val reason = e.reason) {
                    AutoFriendGacha.ExitReason.InventoryFull -> context.getString(R.string.inventory_full)
                    is AutoFriendGacha.ExitReason.Limit -> context.getString(R.string.times_rolled, reason.count)
                }

                messages.notify(msg)
                messageBox.show(scriptExitedString, msg)
            }

            is AutoBattle.ExitException -> {
                preferences.hidePlayButton = false

                if (e.reason !is AutoBattle.ExitReason.Abort) {
                    messages.notify(scriptExitedString)
                }

                showBattleExit(service, e)
            }

            is AutoServantLevel.ExitException -> {
                val msg = when (val reason = e.reason) {
                    AutoServantLevel.ExitReason.NoServantSelected ->
                        context.getString(R.string.servant_enhancement_none_selected)

                    is AutoServantLevel.ExitReason.Unexpected -> reason.exception.displayMessage(context)

                    AutoServantLevel.ExitReason.MaxLevelAchieved ->
                        context.getString(R.string.servant_enhancement_max_level)

                    AutoServantLevel.ExitReason.NoEmbersOrQPLeft ->
                        context.getString(R.string.servant_enhancement_no_embers_or_qp_left)

                    AutoServantLevel.ExitReason.Abort ->
                        context.getString(R.string.servant_enhancement_aborted)

                    AutoServantLevel.ExitReason.RedirectAscension ->
                        context.getString(R.string.servant_enhancement_redirect_ascension_success)

                    AutoServantLevel.ExitReason.RedirectGrail ->
                        context.getString(R.string.servant_enhancement_redirect_grail_success)

                    AutoServantLevel.ExitReason.UnableToPerformAscension ->
                        context.getString(R.string.servant_enhancement_perform_ascension_failed)
                }
                messageBox.show(scriptExitedString, msg)
            }

            is AutoSkillUpgrade.ExitException -> {
                if (e.reason !is AutoSkillUpgrade.ExitReason.Abort) {
                    messages.notify(scriptExitedString)
                }

                showSkillExit(service, e)
            }

            is ScriptAbortException -> {
                // user aborted. do nothing
            }

            is AutoCEBomb.ExitException -> {
                val msg = when (e.reason) {
                    AutoCEBomb.ExitReason.NoSuitableTargetCEFound -> context.getString(
                        R.string.error_no_suitable_target_ce_found,
                    )
                }

                messages.notify(msg)
                messageBox.show(scriptExitedString, msg)
            }

            is KnownException -> {
                messages.notify(scriptExitedString)

                messageBox.show(scriptExitedString, e.reason.msg(context))
            }

            else -> {
                println(e.messageAndStackTrace)

                val msg = context.getString(R.string.unexpected_error)
                messages.notify(msg)

                messageBox.show(msg, e.messageAndStackTrace, e)
            }
        }

        scriptState = ScriptState.Stopped
        delay(250.milliseconds)
        uiStateHolder.isPlayButtonEnabled = true
    }

    private fun getEntryPoint(entryPoint: ScriptEntryPoint): EntryPoint = when (preferences.scriptMode) {
        ScriptModeEnum.Battle -> entryPoint.battle()
        ScriptModeEnum.FP -> entryPoint.fp()
        ScriptModeEnum.Lottery -> entryPoint.lottery()
        ScriptModeEnum.PresentBox -> entryPoint.giftBox()
        ScriptModeEnum.SupportImageMaker -> entryPoint.supportImageMaker()
        ScriptModeEnum.CEBomb -> entryPoint.ceBomb()
        ScriptModeEnum.ServantLevel -> entryPoint.servantLevel()
        ScriptModeEnum.Skill -> entryPoint.skill()
    }

    /** While a script taps, the info pane and the mouse stay out of its way. */
    private fun setScriptTapping(tapping: Boolean) {
        highlightManager.setInfoDraggable(!tapping)
        mouseInFgo.setScriptTapping(tapping)
    }

    enum class PauseAction {
        Pause,
        Resume,
        Toggle,
    }

    /**
     * @param beforeContinuing when this resumes the script, runs on its thread before its next step
     */
    fun pause(action: PauseAction, beforeContinuing: (() -> Unit)? = null): Boolean {
        scriptState.let { state ->
            if (state is ScriptState.Started) {
                if (state.paused && action != PauseAction.Pause) {
                    uiStateHolder.uiState = ScriptRunnerUIState.Running
                    setScriptTapping(true)
                    state.entryPoint.exitManager.resume(beforeContinuing)

                    state.paused = false

                    return true
                } else if (!state.paused && action != PauseAction.Resume) {
                    state.entryPoint.exitManager.pause()
                    uiStateHolder.uiState = ScriptRunnerUIState.Paused(state.entryPoint.pausedStatus())
                    setScriptTapping(false)

                    state.paused = true

                    return true
                }
            }
        }

        return false
    }

    /**
     * For a script that pauses itself after a turn, on the script's own thread. The button is pressed on the
     * main thread, so the pause is made there too, and the script waits for it before its next step.
     */
    private fun pauseAfterTurn() {
        val paused = runBlocking(Dispatchers.Main) { pause(PauseAction.Pause) }

        if (paused) messages.notify(context.getString(R.string.script_paused_after_turn))
    }

    /** As [pauseAfterTurn], with a pop-up of the bond the servants still need. */
    private fun pauseForBond(report: BondReport) {
        runBlocking(Dispatchers.Main) {
            pause(PauseAction.Pause)

            // It may just have been stopped
            if (scriptState is ScriptState.Started) showBondDialog(report)
        }

        messages.notify(context.getString(R.string.script_paused_bond_check))
    }

    private fun showBondDialog(report: BondReport) {
        val composeView = FakedComposeView(service) {
            BondPopUp(
                report = report,
                limits = preferences.selectedServerConfigPref,
                onMinimize = {
                    isBondDialogMinimized = true
                    bondDialog?.hide()
                },
                onStayPaused = { bondDialog?.dismiss() },
                onContinue = {
                    bondDialog?.dismiss()
                    resume()
                },
            )
        }

        bondDialog = showOverlayDialog(service, acceptsTyping = true) {
            setView(composeView.view)

            setOnDismissListener {
                composeView.close()
                bondDialog = null
                isBondDialogMinimized = false
            }
        }
    }

    /** Brings back a minimized bond pop-up as it was left. Returns false if there is none. */
    private fun restoreBondDialog(): Boolean {
        if (!isBondDialogMinimized) return false

        isBondDialogMinimized = false
        bondDialog?.show()

        return true
    }

    /**
     * Carries on with the paused script. After the screen turned, this first asks which split preset FGO is
     * in now, if presets are shown in the launcher: the one saved for this orientation may be an old one.
     * With the bond pop-up minimized, it only brings that back.
     */
    fun resume() {
        val state = scriptState as? ScriptState.Started ?: return
        val geometry = runGeometry

        if (!state.paused || resumeDialog != null || restoreBondDialog()) return

        val asksForPreset = prefsCore.launcherSplitPresets.get() &&
            prefsCore.gameAreaMode.get() == GameAreaMode.Custom &&
            !screenshotServiceHolder.isForCurrentScreen()

        if (geometry != null && asksForPreset) {
            showResumeDialog(geometry)
        } else {
            fitAndResume(geometry)
        }
    }

    private fun showResumeDialog(geometry: RunGeometry) {
        val composeView = FakedComposeView(service) {
            ResumeAfterTurn(
                prefsCore = prefsCore,
                portrait = isPortrait(),
                wideLayout = geometry.gameAreaManager.isWide,
                onPicked = { redrawGameArea() },
                onStayPaused = { resumeDialog?.dismiss() },
                onContinue = {
                    resumeDialog?.dismiss()
                    fitAndResume(geometry)
                },
            )
        }

        resumeDialog = showOverlayDialog(service) {
            setView(composeView.view)

            setOnDismissListener {
                composeView.close()
                resumeDialog = null
            }
        }
    }

    /**
     * Fits screenshots and the run to the screen and offsets as they are now, then resumes. Stays paused if
     * the run can't carry on in that window.
     */
    private fun fitAndResume(geometry: RunGeometry?) {
        val window = currentWindow()

        if (window == null) {
            showStillPaused(context.getString(R.string.resume_area_off_screen))
            return
        }

        /* FGO's other layout moves every button, and the servant portraits this run tells servants apart by
           would no longer match. */
        if (geometry != null && window.size.isWide() != geometry.gameAreaManager.isWide) {
            val fitting = splitPresetsOfKind(isPortrait(), geometry.gameAreaManager.isWide)
                .joinToString { it.label }

            showStillPaused(context.getString(R.string.resume_other_layout, fitting))
            return
        }

        screenshotServiceHolder.matchCurrentScreen()
        redrawGameArea()

        val mouseWasHeld = mouseInFgo.isHeld
        pause(
            PauseAction.Resume,
            beforeContinuing = {
                geometry?.refit(window)

                // Handing the mouse back could cut off a tap that comes right after it
                if (mouseWasHeld) Thread.sleep(MouseInFgo.HANDOVER_MILLIS)
            },
        )
    }

    private fun showStillPaused(message: String) {
        scope.launch { messageBox.show(context.getString(R.string.script_paused), message) }
    }

    private fun isPortrait() = displayHelper.metrics.let { it.widthPixels < it.heightPixels }

    /** Where FGO's window is according to the offsets, or null if they leave nothing of this screen. */
    private fun currentWindow(): Region? = try {
        platformImpl.windowRegion
    } catch (e: IllegalArgumentException) {
        Timber.w(e, "The game area doesn't fit this screen")
        null
    }

    /**
     * Call when the screen may have turned: closes a question that was about the old orientation, and moves
     * the debug outlines along so the new area can be checked before resuming.
     */
    fun onScreenConfigChanged() {
        resumeDialog?.dismiss()

        // A running script keeps the area it has, whatever was changed in the settings since
        val isRunning = (scriptState as? ScriptState.Started)?.paused == false
        if (!isRunning) redrawGameArea()
    }

    private fun redrawGameArea() {
        val window = currentWindow() ?: return

        showGameAreaInfo(FgoGameAreaManager(window.size) { window.location })
    }

    /**
     * Sets [IPreferences.gameServer] from the Game Server setting.
     *
     * @return false if the setting is auto-detect and no FGO app has been detected,
     * in which case the server is left unchanged.
     */
    private suspend fun updateGameServer(): Boolean {
        val server = prefsCore.gameServerRaw.get()

        if (server == PrefsCore.GAME_SERVER_AUTO_DETECT) {
            val detected = detectFgoServer()
                ?: return false

            Timber.d("Using auto-detected Game Server: $detected")
            preferences.gameServer = detected

            return true
        }

        preferences.gameServer =
            try {
                GameServers.deserialize(server)?.also {
                    Timber.d("Using Game Server: $it")
                } ?: GameServers.default
            } catch (e: Exception) {
                Timber.e(e, "Game Server: Falling back to NA")

                GameServers.default
            }

        return true
    }

    /**
     * The server of the FGO app in the foreground. With Shizuku this asks for the foreground app
     * right now; the accessibility service remembers the last FGO app it saw.
     */
    private suspend fun detectFgoServer(): GameServer? {
        if (!prefsCore.useShizuku.get()) {
            return TapperService.instance?.detectedFgoServer
        }

        // Waits for the binding off the main thread, which also covers a restarted Shizuku server
        val foregroundPackage = withContext(Dispatchers.IO) {
            try {
                shizukuConnection.call { it.foregroundPackage() }
            } catch (e: KnownException) {
                Timber.e(e, "Failed to get the foreground app from Shizuku")
                null
            }
        }

        return foregroundPackage?.let { GameServers.fromPackageName(it) }
    }

    fun startScript(context: Context, screenshotService: ScreenshotService, componentBuilder: ScriptComponentBuilder) {
        if (scriptState !is ScriptState.Stopped || !isStarting.compareAndSet(false, true)) {
            return
        }

        uiStateHolder.isPlayButtonEnabled = false

        scope.launch {
            val failure = try {
                prepareAndRun(context, screenshotService, componentBuilder)
            } finally {
                /*
                 * On success, scriptState is already Started by now and the script frees the
                 * resources when it exits. Otherwise, this is the only place that frees them, also
                 * when the service's scope was canceled.
                 */
                if (scriptState is ScriptState.Stopped) {
                    releaseRunResources()
                }
                isStarting.set(false)
            }

            // Shown after releasing the reservation, so Play works again while it's open
            failure?.let { messageBox.show(it.title, it.message) }

            if (reopenLauncher) {
                reopenLauncher = false

                // A split preset was picked in the launcher: fit the screenshots to it, as Play does
                val matched = withContext(Dispatchers.Main) {
                    screenshotServiceHolder.matchCurrentScreen()
                    screenshotServiceHolder.screenshotService
                }
                matched?.let { startScript(context, it, componentBuilder) }
            }
        }
    }

    /** Set when the launcher closed because a split preset was picked in it, so it opens again. */
    @Volatile
    private var reopenLauncher = false

    private class StartFailure(val title: String, val message: String)

    /**
     * Draws the window and game area this run will use, with their sizes, so a wrong offset or an
     * overlay that wasn't restarted after changing one is visible at a glance.
     */
    private fun showGameAreaInfo(gameAreaManager: GameAreaManager) {
        val window = platformImpl.windowRegion
        val gameArea = gameAreaManager.gameArea
        val preparedSize = screenshotServiceHolder.preparedGameSize

        // Rounded to whole ninths, which is how FGO's layouts are told apart. The next line says which one
        // applies, since a window just under 21:9 rounds to 21:9 but is still stretched.
        val ninths = (window.width * 9.0 / window.height).roundToInt()

        val layout = when {
            window.size.widerThan(21, 9) -> "FGO shows 21:9 with blue side bars"
            window.size.isWide() -> "FGO stretches to fill the window"
            window.width * 9 == window.height * 16 -> "FGO fills it exactly"
            window.size.widerThan(16, 9) -> "FGO shows 16:9 with blue side bars"
            else -> "FGO shows 16:9 with bars above and below"
        }

        val gameAreaText = if (gameArea == window) {
            "Game area (cyan): the whole window"
        } else {
            "Game area (cyan): ${gameArea.width} × ${gameArea.height} at ${gameArea.x}, ${gameArea.y}"
        }

        val lines = buildList {
            add("Window (dashed): ${window.width} × ${window.height} at ${window.x}, ${window.y}, about $ninths:9")
            add(layout)
            add(gameAreaText)
            // A paused run's screenshots are only fitted when it resumes
            val waitsForResume = (scriptState as? ScriptState.Started)?.paused == true
            if (preparedSize != null && preparedSize != window.size && !waitsForResume) {
                add("! Screenshots are set up for ${preparedSize.width} × ${preparedSize.height}: restart the overlay")
            }
        }

        Timber.i("Game area debug info: ${lines.joinToString(" | ")}")
        highlightManager.showGameAreaInfo(GameAreaDebugInfo(window, gameArea, lines))
    }

    /**
     * Prepares a run, lets the user pick the script and starts it.
     *
     * @return why the run couldn't start, or null if it started or the user canceled
     */
    private suspend fun prepareAndRun(
        context: Context,
        screenshotService: ScreenshotService,
        componentBuilder: ScriptComponentBuilder,
    ): StartFailure? {
        if (!updateGameServer()) {
            Timber.w("Game Server: auto-detect found no FGO app, not starting")

            uiStateHolder.isPlayButtonEnabled = true

            return StartFailure(
                context.getString(R.string.p_game_server),
                context.getString(
                    R.string.error_game_server_not_detected,
                    context.getString(R.string.settings),
                    context.getString(R.string.p_script_mode_battle),
                    context.getString(R.string.p_game_server),
                ),
            )
        }

        val scriptComponent = componentBuilder
            .screenshotService(screenshotService)
            .build()

        val hiltEntryPoint = EntryPoints.get(scriptComponent, ScriptEntryPoint::class.java)

        // A fresh ScriptComponent comes with fresh resources; drop the previous ones first
        releaseRunResources()
        runResources = listOf(
            hiltEntryPoint.ocrService(),
            hiltEntryPoint.screenshotManager(),
            AutoCloseable(screenshotService::releaseBetweenRuns),
        )

        val geometry = RunGeometry(hiltEntryPoint.gameAreaManager(), hiltEntryPoint.screenshotManager())
        runGeometry = geometry

        // Also without debug mode, so turning it on mid-session shows the last run's info right away
        showGameAreaInfo(geometry.gameAreaManager)

        /*
         * Screen detection needs a screenshot, which can fail when the projection never
         * delivered a frame. Don't let that take the whole app down.
         */
        val detectedMode = try {
            hiltEntryPoint.autoDetect().get()
        } catch (e: Exception) {
            Timber.e(e, "Screen detection failed")

            val msg = e.displayMessage(context)

            uiStateHolder.isPlayButtonEnabled = true

            return StartFailure(context.getString(R.string.unexpected_error), msg)
        }

        val skillUpgradeState = hiltEntryPoint.skillUpgradeState()
        val resp = scriptPicker(context, detectedMode, skillUpgradeState)

        uiStateHolder.isPlayButtonEnabled = true

        if (resp is ScriptLauncherResponse.Reopen) {
            reopenLauncher = true
            return null
        }
        launcherResponseHandler.handle(resp)
        if (resp is ScriptLauncherResponse.Skill) {
            skillUpgradeState.targetLevels = resp.targetLevels
        }

        if (resp !is ScriptLauncherResponse.Cancel) {
            // Before the script's first tap, so taps on the game under the info pane get through
            setScriptTapping(true)
            delay(500.milliseconds)

            // The phone may have been turned while the launcher was open
            withContext(Dispatchers.Main) {
                screenshotServiceHolder.matchCurrentScreen()
                currentWindow()?.let { geometry.refit(it) }
            }

            runEntryPoint(
                screenshotService = screenshotService,
                entryPointProvider = { getEntryPoint(hiltEntryPoint) },
            )
        }

        return null
    }

    fun stopScript() {
        scriptState.let { state ->
            if (state is ScriptState.Started) {
                resumeDialog?.dismiss()
                bondDialog?.dismiss()
                uiStateHolder.isPlayButtonEnabled = false
                scriptState = ScriptState.Stopping(state)
                state.entryPoint.stop()
            }
        }
    }

    private suspend fun runEntryPoint(screenshotService: ScreenshotService, entryPointProvider: () -> EntryPoint) {
        if (scriptState !is ScriptState.Stopped) {
            setScriptTapping(false)
            return
        }

        val recording = try {
            if (preferences.recordScreen) {
                withContext(Dispatchers.Main) {
                    screenshotService.startRecording()
                }
            } else {
                null
            }
        } catch (e: Exception) {
            val msg = context.getString(R.string.cannot_start_recording)
            Timber.e(e, msg)
            withContext(Dispatchers.Main) {
                Toast.makeText(service, "$msg: ${e.message}", Toast.LENGTH_SHORT).show()
            }

            null
        }

        val entryPoint = entryPointProvider().apply {
            scriptExitListener = {
                // Runs on the script's thread once it stopped using the resources, and also when
                // the service's scope was already canceled
                releaseRunResources()
                onScriptExit(it)
            }
            pauseListener = { pauseAfterTurn() }
            if (this is AutoBattle) {
                bondListener = { pauseForBond(it) }
            }
        }

        scriptState = ScriptState.Started(entryPoint, recording)
        uiStateHolder.uiState = ScriptRunnerUIState.Running

        if (recording != null) {
            uiStateHolder.isRecording = true
        }

        entryPoint.run()
    }

    private suspend fun scriptPicker(
        context: Context,
        detectedMode: ScriptModeEnum,
        skillUpgradeState: SkillUpgradeState,
    ) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->

            var dialog: DialogInterface? = null

            val composeView = FakedComposeView(context) {
                ScriptLauncher(
                    scriptMode = detectedMode,
                    onResponse = {
                        continuation.resume(it)
                        dialog?.dismiss()
                    },
                    prefs = preferences,
                    prefsCore = prefsCore,
                    skillUpgradeState = skillUpgradeState,
                )
            }

            // Launcher numbers can be typed, so this dialog needs the keyboard.
            dialog = showOverlayDialog(context, acceptsTyping = true) {
                setView(composeView.view)

                setOnDismissListener {
                    uiStateHolder.isPlayButtonEnabled = true
                    composeView.close()
                    try {
                        continuation.resume(ScriptLauncherResponse.Cancel)
                    } catch (e: IllegalStateException) {
                        // Ignore exception on resuming twice
                    }
                }
            }
        }
    }

    fun showStatus(status: Exception) {
        if (restoreBondDialog()) return

        if (status is AutoBattle.ExitException) {
            scope.launch { showBattleExit(service, status) }
        }
    }
}
