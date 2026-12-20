package io.github.fate_grand_automata.util

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.view.ContextThemeWrapper

val overlayType: Int
    get() {
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

fun Context.dayNightThemed() = ContextThemeWrapper(this, androidx.appcompat.R.style.Theme_AppCompat_DayNight_Dialog)

/**
 * Shows an [AlertDialog] as an overlay window, so a service can show it over other apps.
 *
 * @param acceptsTyping lets the dialog open the keyboard. AlertDialog blocks the keyboard when its
 * content has no EditText at creation, and a Compose text field doesn't count as one.
 */
fun showOverlayDialog(
    context: Context,
    acceptsTyping: Boolean = false,
    builder: AlertDialog.Builder.() -> Unit,
): AlertDialog {
    val alertDialog = AlertDialog.Builder(context.dayNightThemed())
        .apply(builder)
        .create()

    alertDialog.window?.setType(overlayType)
    alertDialog.show()

    if (acceptsTyping) {
        // The keyboard block is set while show() builds the content, so it is lifted afterwards.
        alertDialog.window?.apply {
            clearFlags(
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            )
            @Suppress("DEPRECATION")
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    return alertDialog
}

/**
 * Used with MediaProjection so that we only get landscape images,
 * since the frame size can't be changed during a projection.
 */
fun DisplayMetrics.makeLandscape() = apply {
    // Retrieve images in Landscape
    if (heightPixels > widthPixels) {
        val temp = widthPixels
        widthPixels = heightPixels
        heightPixels = temp
    }
}
