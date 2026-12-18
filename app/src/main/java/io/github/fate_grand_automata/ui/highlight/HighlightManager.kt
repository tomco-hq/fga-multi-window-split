package io.github.fate_grand_automata.ui.highlight

import android.annotation.SuppressLint
import android.app.Service
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.di.service.ServiceCoroutineScope
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fate_grand_automata.util.overlayType
import io.github.lib_automata.HighlightColor
import io.github.lib_automata.Location
import io.github.lib_automata.Region
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Debug mode's overlays: a full-screen layer with the outlines, and a small info pane that can be dragged
 * while no script is running.
 *
 * Android 12+ blocks touches, FGA's own taps included, under overlays of one app whose combined opacity is
 * above 0.8. Combined opacity is 1 − (1 − a1)(1 − a2), so the two windows' alphas are kept low enough that
 * the spot where the pane sits over the outlines stays under that limit.
 */
@ServiceScoped
class HighlightManager @Inject constructor(
    private val service: Service,
    private val prefsCore: PrefsCore,
    private val display: DisplayHelper,
    @param:ServiceCoroutineScope private val scope: CoroutineScope,
) {
    private val regionsToHighlight = mutableMapOf<Region, HighlightColor>()
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var highlightView: HighlightView? = null

    private var infoPane: TextView? = null

    private var debugModeWatcher: Job? = null

    @Volatile
    private var gameAreaInfo: GameAreaDebugInfo? = null

    @Volatile
    private var infoDraggable = true

    private val highlightLayoutParams = WindowManager.LayoutParams().apply {
        type = overlayType
        format = PixelFormat.TRANSLUCENT
        flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        width = WindowManager.LayoutParams.MATCH_PARENT
        height = WindowManager.LayoutParams.MATCH_PARENT

        // With the info pane's 0.55 this makes 0.775 where they overlap, under Android 12's 0.8
        alpha = 0.5f

        // Regions are in screen coordinates, so the window has to start at the screen's corner
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
        }
    }

    private val infoLayoutParams = WindowManager.LayoutParams().apply {
        type = overlayType
        format = PixelFormat.TRANSLUCENT
        flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        width = WindowManager.LayoutParams.WRAP_CONTENT
        height = WindowManager.LayoutParams.WRAP_CONTENT

        @SuppressLint("RtlHardcoded")
        gravity = Gravity.LEFT or Gravity.TOP

        alpha = 0.55f

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
        }
    }

    /**
     * Shows the outlines whenever debug mode is on, and the info pane when its own setting is on too,
     * until [hide], following both settings as they change.
     */
    fun show() {
        if (debugModeWatcher != null) return

        debugModeWatcher = scope.launch(Dispatchers.Main) {
            combine(prefsCore.debugMode.asFlow(), prefsCore.debugInfoPane.asFlow()) { debug, pane -> debug to pane }
                .distinctUntilChanged()
                .collect { (debug, pane) ->
                    if (debug) attachOutlines() else detachOutlines()
                    if (debug && pane) attachInfoPane() else detachInfoPane()
                }
        }
    }

    fun hide() {
        debugModeWatcher?.cancel()
        debugModeWatcher = null

        runOnMain {
            detachOutlines()
            detachInfoPane()
        }
    }

    private fun attachOutlines() {
        if (highlightView != null) return

        val view = HighlightView(service, regionsToHighlight)
        view.gameAreaInfo = gameAreaInfo

        try {
            windowManager.addView(view, highlightLayoutParams)
        } catch (e: Exception) {
            // Some OEM ROMs reject overlays for their own reasons. Debug highlights aren't worth a crash.
            Timber.w(e, "Failed to add the highlight overlay")
            return
        }

        highlightView = view
    }

    private fun attachInfoPane() {
        if (infoPane != null) return

        val pane = createInfoPane()
        prefsCore.debugInfoLocation.get().let {
            infoLayoutParams.x = it.x
            infoLayoutParams.y = it.y
        }
        clampInfoPane()
        applyInfoTouchable()

        try {
            windowManager.addView(pane, infoLayoutParams)
            infoPane = pane
        } catch (e: Exception) {
            Timber.w(e, "Failed to add the debug info pane")
        }
    }

    private fun detachOutlines() {
        highlightView?.let { view ->
            highlightView = null

            runCatching { windowManager.removeView(view) }
                .onFailure { Timber.w(it, "Failed to remove the highlight overlay") }
        }
    }

    private fun detachInfoPane() {
        infoPane?.let { pane ->
            infoPane = null

            runCatching { windowManager.removeView(pane) }
                .onFailure { Timber.w(it, "Failed to remove the debug info pane") }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createInfoPane() = TextView(service).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        val padding = (8 * resources.displayMetrics.density).roundToInt()
        setPadding(padding, padding, padding, padding)
        background = GradientDrawable().apply {
            setColor(Color.BLACK)
            cornerRadius = 6 * resources.displayMetrics.density
        }
        text = infoText(gameAreaInfo)

        var downRawX = 0f
        var downRawY = 0f
        var downX = 0
        var downY = 0

        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downX = infoLayoutParams.x
                    downY = infoLayoutParams.y
                }

                MotionEvent.ACTION_MOVE -> {
                    infoLayoutParams.x = downX + (event.rawX - downRawX).roundToInt()
                    infoLayoutParams.y = downY + (event.rawY - downRawY).roundToInt()
                    clampInfoPane()
                    runCatching { windowManager.updateViewLayout(this, infoLayoutParams) }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefsCore.debugInfoLocation.set(Location(infoLayoutParams.x, infoLayoutParams.y))
                }
            }
            true
        }
    }

    private fun infoText(info: GameAreaDebugInfo?): String {
        val lines = info?.lines ?: listOf("Shown after the next Play")
        val hint = if (infoDraggable) "Drag to move" else "Drag while stopped or paused"

        return (listOf("FGA debug") + lines + hint).joinToString("\n")
    }

    /** Keeps the pane on screen, also after rotating or unfolding moved the screen's edges. */
    private fun clampInfoPane() {
        val metrics = display.metrics
        val paneWidth = infoPane?.width?.takeIf { it > 0 } ?: 0
        val paneHeight = infoPane?.height?.takeIf { it > 0 } ?: 0

        infoLayoutParams.x = infoLayoutParams.x.coerceIn(0, (metrics.widthPixels - paneWidth).coerceAtLeast(0))
        infoLayoutParams.y = infoLayoutParams.y.coerceIn(0, (metrics.heightPixels - paneHeight).coerceAtLeast(0))
    }

    private fun applyInfoTouchable() {
        infoLayoutParams.flags = if (infoDraggable) {
            infoLayoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            infoLayoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
    }

    /**
     * While a script runs the pane lets every touch through to the game, so FGA can tap what's under it.
     * It only takes touches, and can be dragged, while the script is stopped or paused.
     */
    fun setInfoDraggable(draggable: Boolean) {
        infoDraggable = draggable

        runOnMain {
            val pane = infoPane ?: return@runOnMain

            applyInfoTouchable()
            pane.text = infoText(gameAreaInfo)
            runCatching { windowManager.updateViewLayout(pane, infoLayoutParams) }
        }
    }

    /** Outlines the game area and lists what was detected about it, until replaced or cleared with null. */
    fun showGameAreaInfo(info: GameAreaDebugInfo?) {
        gameAreaInfo = info

        runOnMain {
            highlightView?.let {
                it.gameAreaInfo = info
                it.invalidate()
            }

            infoPane?.let { pane ->
                pane.text = infoText(info)
                clampInfoPane()
                runCatching { windowManager.updateViewLayout(pane, infoLayoutParams) }
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun add(region: Region, color: HighlightColor) {
        val view = highlightView ?: return

        view.post {
            regionsToHighlight[region] = color

            view.invalidate()
        }
    }

    fun remove(region: Region) {
        val view = highlightView ?: return

        view.post {
            regionsToHighlight.remove(region)

            view.invalidate()
        }
    }
}
