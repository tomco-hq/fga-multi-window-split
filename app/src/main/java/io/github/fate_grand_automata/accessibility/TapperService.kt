package io.github.fate_grand_automata.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import timber.log.Timber

class TapperService : AccessibilityService() {
    companion object {
        private val mServiceStarted = mutableStateOf(false)
        val serviceStarted: State<Boolean> = mServiceStarted

        var instance: TapperService? = null
            private set(value) {
                field = value
                mServiceStarted.value = value != null
            }

        private const val APP_EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        private const val POINTER_EVENTS =
            AccessibilityEvent.TYPE_VIEW_HOVER_ENTER or AccessibilityEvent.TYPE_VIEW_HOVER_EXIT

        /** Set while a mouse should work in FGO. Without it, this service hears nothing about the mouse. */
        var mouseListener: MouseListener? = null
            set(value) {
                field = value
                instance?.applyServiceInfo()
            }

        /** While true, Android sends every mouse event to [mouseListener] and none to the apps. */
        var holdsMouse = false
            set(value) {
                field = value
                instance?.applyServiceInfo()
            }
    }

    interface MouseListener {
        /** FGO's report that a pointer entered or left it. FGO only notices while [holdsMouse] is false. */
        fun onPointerInFgo(inside: Boolean)

        fun onMouseEvent(event: MotionEvent)
    }

    override fun onServiceConnected() {
        Timber.i("Accessibility Service bound to system")

        applyServiceInfo()

        instance = this

        super.onServiceConnected()
    }

    private fun applyServiceInfo() {
        val info = serviceInfo ?: return

        // We only want events from FGO
        info.packageNames = GameServers.packageNames.keys.toTypedArray()
        info.eventTypes = if (mouseListener == null) APP_EVENTS else APP_EVENTS or POINTER_EVENTS

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.motionEventSources = if (holdsMouse) InputDevice.SOURCE_MOUSE else 0
        }

        serviceInfo = info
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Timber.i("Accessibility Service unbind")
        Toast.makeText(this, "FGA Accessibility stopped", Toast.LENGTH_SHORT).show()
        instance = null

        return super.onUnbind(intent)
    }

    /**
     * The server of the last FGO app seen in the foreground, or null if none has been seen yet.
     * Only packages in [GameServers.packageNames] are detected, so unlisted FGO versions and FGO
     * running inside an app cloner leave this null.
     */
    var detectedFgoServer: GameServer? = null
        private set

    /**
     * This method is called on any subscribed [AccessibilityEvent] in tapper_service.xml.
     *
     * When the app in the foreground changes, this method will check if the foreground app is one
     * of the FGO APKs.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val foregroundAppName = event.packageName?.toString()
                    ?: return

                GameServers.fromPackageName(foregroundAppName)?.let { server ->
                    Timber.d("Detected FGO: $server")

                    detectedFgoServer = server
                }
            }

            AccessibilityEvent.TYPE_VIEW_HOVER_ENTER -> mouseListener?.onPointerInFgo(true)

            AccessibilityEvent.TYPE_VIEW_HOVER_EXIT -> mouseListener?.onPointerInFgo(false)

            else -> {}
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onMotionEvent(event: MotionEvent) {
        mouseListener?.onMouseEvent(event)
    }

    override fun onInterrupt() {}
}
