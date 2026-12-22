package io.github.fate_grand_automata.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.di.service.ServiceCoroutineScope
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.util.ScriptMessages
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.Region
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/**
 * Lets a mouse play FGO, which only listens to fingers: left clicks, holds and drags over FGO are repeated as
 * finger gestures once the button is released.
 *
 * FGO tells [TapperService] when the pointer enters it. After that FGA gets the mouse instead of FGO, so the
 * game area is what tells that the pointer has left again. FGA doesn't look at any window to find out.
 *
 * Everything but [setScriptTapping] belongs to the main thread.
 */
@ServiceScoped
class MouseInFgo @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val prefsCore: PrefsCore,
    private val platformImpl: PlatformImpl,
    private val messages: ScriptMessages,
    @param:ServiceCoroutineScope private val scope: CoroutineScope,
) : TapperService.MouseListener {
    private val hold = MouseHold(::onHoldChanged)
    private val slop = SLOP_DP * context.resources.displayMetrics.density

    private var press: MousePress? = null
    private var lastReplay = 0
    private var announced = false

    private var gameArea: Region? = null
    private var gameAreaReadAt = 0L

    /** Whether FGA gets the mouse right now, instead of the apps. */
    val isHeld get() = hold.held

    fun start() {
        if (!isSupported) return

        scope.launch(Dispatchers.Main) {
            prefsCore.mouseInFgo.asFlow().collect { enabled ->
                TapperService.mouseListener = if (enabled) this@MouseInFgo else null
                hold.enabled = enabled

                // Nothing reports the pointer leaving FGO while this is off
                if (!enabled) hold.overFgo = false
            }
        }
    }

    fun stop() {
        TapperService.mouseListener = null
        hold.enabled = false
        hold.replaying = false
    }

    /** A click would cut off the script's own taps, so the mouse is left alone while a script runs. */
    fun setScriptTapping(tapping: Boolean) {
        scope.launch(Dispatchers.Main.immediate) {
            hold.scriptTapping = tapping
        }
    }

    override fun onPointerInFgo(inside: Boolean) {
        // While FGA has the mouse, FGO can't know where the pointer is
        if (hold.held) return

        // An S Pen hovers too
        hold.overFgo = inside && isMouseConnected()
    }

    override fun onMouseEvent(event: MotionEvent) {
        val point = MousePoint(event.rawX, event.rawY)

        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE -> checkPointer(point)

            MotionEvent.ACTION_DOWN -> {
                checkPointer(point)

                val isClickInFgo = hold.held && hold.overFgo && event.isButtonPressed(MotionEvent.BUTTON_PRIMARY)
                press = if (isClickInFgo) MousePress(point, slop) else null
            }

            // A drag that began in FGO stays FGO's until the button is released, wherever it goes
            MotionEvent.ACTION_MOVE -> press?.moveTo(point)

            MotionEvent.ACTION_UP -> {
                press?.release((event.eventTime - event.downTime).milliseconds)?.let { replay(it) }
                press = null
            }

            MotionEvent.ACTION_CANCEL -> press = null
        }
    }

    private fun checkPointer(point: MousePoint) {
        val now = SystemClock.uptimeMillis()

        // Read again now and then, because presets change and the phone turns
        if (now - gameAreaReadAt > GAME_AREA_MAX_AGE_MILLIS) {
            gameArea = readGameArea()
            gameAreaReadAt = now
        }

        val inside = gameArea?.let {
            point.x >= it.x && point.x < it.right && point.y >= it.y && point.y < it.bottom
        } ?: false

        hold.overFgo = inside

        if (inside && hold.held && !announced) {
            announced = true
            messages.toast(context.getString(R.string.mouse_in_fgo_on))
        }
    }

    private fun readGameArea() = try {
        platformImpl.windowRegion
    } catch (e: IllegalArgumentException) {
        Timber.w(e, "The game area doesn't fit this screen")
        null
    }

    private fun replay(gesture: MouseGesture, triesLeft: Int = REPLAY_TRIES) {
        val tapper = TapperService.instance ?: return
        val path = Path()

        gesture.points.forEachIndexed { index, (x, y) ->
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        val description = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, gesture.duration.inWholeMilliseconds))
            .build()

        val id = ++lastReplay
        val sentAt = SystemClock.uptimeMillis()

        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = onReplayed(id)

            override fun onCancelled(gestureDescription: GestureDescription?) {
                // If the mouse still moves right after a click, Android drops the tap before it begins
                val hadNotBegun = SystemClock.uptimeMillis() - sentAt < NOT_BEGUN_MILLIS

                if (id == lastReplay && hold.held && hadNotBegun && triesLeft > 1) {
                    replay(gesture, triesLeft - 1)
                } else {
                    onReplayed(id)
                }
            }
        }

        Timber.d("Mouse: ${gesture.points.size} point(s) in ${gesture.duration}")

        hold.replaying = true
        if (!tapper.dispatchGesture(description, callback, null)) {
            onReplayed(id)
        }
    }

    private fun onReplayed(id: Int) {
        if (id == lastReplay) {
            hold.replaying = false
        }
    }

    private fun onHoldChanged(held: Boolean) {
        Timber.d(if (held) "Took the mouse" else "Handed the mouse back")

        press = null
        TapperService.holdsMouse = held
    }

    private fun isMouseConnected() = InputDevice.getDeviceIds().any {
        InputDevice.getDevice(it)?.supportsSource(InputDevice.SOURCE_MOUSE) == true
    }

    companion object {
        /** Older versions can't send mouse events to an accessibility service. */
        val isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        /** How long Android may take to hand the mouse back, during which it can cut off a tap. */
        const val HANDOVER_MILLIS = 150L

        private const val SLOP_DP = 8
        private const val GAME_AREA_MAX_AGE_MILLIS = 250L
        private const val REPLAY_TRIES = 3
        private const val NOT_BEGUN_MILLIS = 40L
    }
}
