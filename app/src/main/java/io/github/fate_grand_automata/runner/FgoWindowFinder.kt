package io.github.fate_grand_automata.runner

import android.app.Service
import android.content.DialogInterface
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.ui.graphics.asImageBitmap
import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.imaging.DroidCvPattern
import io.github.fate_grand_automata.imaging.GreyImage
import io.github.fate_grand_automata.imaging.SplitBar
import io.github.fate_grand_automata.imaging.findSplitBar
import io.github.fate_grand_automata.imaging.withoutFrame
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.ui.highlight.HighlightManager
import io.github.fate_grand_automata.ui.offsetsAround
import io.github.fate_grand_automata.ui.runner.FgoWindowPicker
import io.github.fate_grand_automata.ui.save
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fate_grand_automata.util.FakedComposeView
import io.github.fate_grand_automata.util.showOverlayDialog
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

/** Sets the Custom game area to FGO's window in a split screen, from a screenshot and a tap of the user. */
@ServiceScoped
class FgoWindowFinder @Inject constructor(
    private val service: Service,
    private val prefsCore: PrefsCore,
    private val displayHelper: DisplayHelper,
    private val screenshotServiceHolder: ScreenshotServiceHolder,
    private val highlightManager: HighlightManager,
) {
    /** @param bar in screen pixels, which are [toScreen] times those of the screenshot */
    private class Look(val screenshot: Bitmap, val pixels: GreyImage, val toScreen: Double, val bar: SplitBar?)

    /** Call this once the launcher is closed. The game area stays as it is if the user cancels. */
    suspend fun find() = withContext(Dispatchers.Main) {
        screenshotServiceHolder.matchCurrentScreen()
        val screen = displayHelper.metrics.let { Size(it.widthPixels, it.heightPixels) }

        // Debug mode's outlines run along the bar that is looked for
        highlightManager.hide()
        val look = try {
            lookForBar(screen)
        } finally {
            highlightManager.show()
        }

        if (look == null) {
            showToast(service.getString(R.string.find_fgo_no_screenshot))
            return@withContext
        }

        val picked = pickWindow(look, screen) ?: return@withContext
        val window = if (picked.size == screen) {
            picked
        } else {
            withContext(Dispatchers.Default) { trimFrame(look, picked) }
        }
        prefsCore.gameOffsets(portrait = screen.width < screen.height).save(offsetsAround(window, screen))
        showToast(service.getString(R.string.find_fgo_done, window.width, window.height))
    }

    /** Looks a few times, because the launcher is still fading out at first. Null without a screenshot. */
    private suspend fun lookForBar(screen: Size): Look? = withContext(Dispatchers.Default) {
        var look: Look? = null

        for (attempt in 1..3) {
            delay(400.milliseconds)
            look = takeLook(screen) ?: look
            if (look?.bar != null) break
        }

        look
    }

    private fun takeLook(screen: Size): Look? = try {
        (screenshotServiceHolder.screenshotService?.takeScreenshot() as? DroidCvPattern)?.let {
            val pixels = it.toGreyImage()
            val toScreen = screen.width / it.width.toDouble()

            Look(it.asBitmap(), pixels, toScreen, findSplitBar(pixels)?.times(toScreen))
        }
    } catch (e: Exception) {
        Timber.e(e, "Couldn't look for FGO's window")
        null
    }

    /** The window stays as it was picked, to the pixel, when it has no frame. */
    private fun trimFrame(look: Look, window: Region): Region {
        val onScreenshot = Region(0, 0, look.pixels.width, look.pixels.height).clip(window * (1 / look.toScreen))
        val picture = withoutFrame(look.pixels, onScreenshot)

        return if (picture == onScreenshot) window else window.clip(picture * look.toScreen)
    }

    private suspend fun pickWindow(look: Look, screen: Size): Region? = suspendCancellableCoroutine { continuation ->
        var dialog: DialogInterface? = null
        var picked: Region? = null

        val composeView = FakedComposeView(service) {
            FgoWindowPicker(
                screenshot = look.screenshot.asImageBitmap(),
                screen = screen,
                found = look.bar,
                onPicked = {
                    picked = it
                    dialog?.dismiss()
                },
                onCancel = { dialog?.dismiss() },
            )
        }

        dialog = showOverlayDialog(service) {
            setView(composeView.view)

            setOnDismissListener {
                composeView.close()
                continuation.resume(picked)
            }
        }

        continuation.invokeOnCancellation { dialog?.dismiss() }
    }

    private fun showToast(text: String) = Toast.makeText(service, text, Toast.LENGTH_SHORT).show()
}
