package io.github.fate_grand_automata.runner

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.imaging.ImageReaderScreenshotService
import io.github.fate_grand_automata.imaging.MediaProjectionMirror
import io.github.fate_grand_automata.imaging.ScreencapScreenshotService
import io.github.fate_grand_automata.imaging.ScreencapSource
import io.github.fate_grand_automata.prefs.core.GameAreaMode
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.root.RootScreencapSource
import io.github.fate_grand_automata.root.SuperUser
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.shizuku.ShizukuConnection
import io.github.fate_grand_automata.shizuku.ShizukuScreencapSource
import io.github.fate_grand_automata.shizuku.ShizukuScreenshotService
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fate_grand_automata.util.StorageProvider
import io.github.lib_automata.ColorManager
import io.github.lib_automata.Location
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.RealScale
import io.github.lib_automata.ResizedScreenshotProvider
import io.github.lib_automata.ScreenshotService
import io.github.lib_automata.Size
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

@ServiceScoped
class ScreenshotServiceHolder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val prefs: IPreferences,
    private val storageProvider: StorageProvider,
    private val display: DisplayHelper,
    private val colorManager: ColorManager,
    private val mediaProjectionManager: MediaProjectionManager,
    private val platformImpl: PlatformImpl,
    private val shizukuConnection: ShizukuConnection,
    private val prefsCore: PrefsCore,
) : AutoCloseable {
    var screenshotService: ScreenshotService? = null
        private set

    /** The game area size that screenshots were scaled for, shown by debug mode. */
    var preparedGameSize: Size? = null
        private set

    /** The scale from screen to screenshot pixels, or null when screenshots are full size. */
    var preparedScale: Double? = null
        private set

    /** The screen size screenshots were prepared for. */
    private var preparedScreenSize: Size? = null

    /** What screenshots need for the screen as it is now. */
    private data class Plan(val screen: Size, val gameSize: Size, val scale: Double?, val density: Int) {
        // Mirrored displays render straight at this size, screencap gets resized to it
        val scaledSize get() = screen * (scale ?: 1.0)
        val scaledDensity get() = (density / (scale ?: 1.0)).roundToInt()
    }

    private fun currentScreen() = display.metrics.let { Size(it.widthPixels, it.heightPixels) }

    /** False once the screen has turned or the phone was folded, until [matchCurrentScreen]. */
    fun isForCurrentScreen() = screenshotService == null || currentScreen() == preparedScreenSize

    private fun plan(): Plan {
        val metrics = display.metrics
        val screen = currentScreen()
        val gameSize = gameSize(screen)
        val scale = RealScale(
            gameAreaManager = FgoGameAreaManager(
                gameSize,
                offset = { Location() },
            ),
        ).screenToImage

        return Plan(screen, gameSize, scale, metrics.densityDpi)
    }

    private fun remember(plan: Plan) {
        Timber.i("Screenshot scale ${plan.scale} for game area ${plan.gameSize} on screen ${plan.screen}")
        preparedScreenSize = plan.screen
        preparedGameSize = plan.gameSize
        preparedScale = plan.scale
    }

    fun prepareScreenshotService() {
        val plan = plan()
        remember(plan)

        screenshotService = try {
            when {
                prefs.useShizuku -> ShizukuScreenshotService(
                    context,
                    storageProvider,
                    shizukuConnection,
                    colorManager,
                    plan.scaledSize,
                    fallback = { screencapService(ShizukuScreencapSource(shizukuConnection), plan.scale) },
                )

                prefs.useRootForScreenshots -> screencapService(RootScreencapSource(SuperUser()), plan.scale)

                else -> mediaProjectionService(plan.scaledSize, plan.scaledDensity)
            }
        } catch (e: Exception) {
            Timber.e(e, "Error preparing screenshot service")
            null
        }
    }

    /**
     * Makes screenshots fit the screen and game area as they are now, after the screen turned, the
     * phone was folded or the offsets were changed. Nothing happens when they already fit.
     *
     * Screen capture consent can only be used once on Android 14+, so its mirror is resized in place.
     * Shizuku and root can simply start over.
     *
     * @return true if screenshots were changed
     */
    fun matchCurrentScreen(): Boolean {
        val current = screenshotService ?: return false
        val plan = plan()

        if (plan.screen == preparedScreenSize && plan.gameSize == preparedGameSize) {
            return false
        }

        if (prefs.useShizuku || prefs.useRootForScreenshots) {
            current.close()
            screenshotService = null
            prepareScreenshotService()

            return true
        }

        val resized = (current as? ImageReaderScreenshotService)?.resize(plan.scaledSize, plan.scaledDensity) == true

        if (resized) {
            remember(plan)
        } else {
            Timber.e("Couldn't resize screenshots for ${plan.screen}")
        }

        return resized
    }

    /**
     * The size of the game area the scripts will use on [screen].
     *
     * The scripts scale their search regions from the Custom game area, so screenshots have to be
     * scaled from that same area. Scaling them from the whole screen instead makes every image match
     * at the wrong size whenever the game area is much smaller than the screen, as with FGO in the
     * top half of a split screen. Landscape and portrait have their own offsets.
     */
    private fun gameSize(screen: Size): Size {
        if (prefsCore.gameAreaMode.get() != GameAreaMode.Custom) {
            return screen
        }

        val offsets = prefsCore.gameOffsets(portrait = screen.width < screen.height)
        val width = screen.width - offsets.left.get() - offsets.right.get()
        val height = screen.height - offsets.top.get() - offsets.bottom.get()

        return if (width > 0 && height > 0) Size(width, height) else screen
    }

    private fun screencapService(source: ScreencapSource, scale: Double?): ScreenshotService {
        val service = ScreencapScreenshotService(source, colorManager)

        return if (scale != null) {
            ResizedScreenshotProvider(service, scale, platformImpl)
        } else {
            service
        }
    }

    private fun mediaProjectionService(scaledSize: Size, scaledDensity: Int): ScreenshotService? {
        // Cloning the Intent allows reuse.
        // Otherwise, the Intent gets consumed and MediaProjection cannot be started multiple times.
        val token = ScriptRunnerService.mediaProjectionToken?.clone() as Intent

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // not allowed to reuse tokens on Android 14
            ScriptRunnerService.mediaProjectionToken = null
        }

        val mediaProjection =
            mediaProjectionManager.getMediaProjection(Activity.RESULT_OK, token)

        if (mediaProjection == null) {
            Timber.e("MediaProjection is null, cannot prepare screenshot service")

            return null
        }

        return ImageReaderScreenshotService(
            colorManager,
            MediaProjectionMirror(context, mediaProjection, scaledSize, scaledDensity, storageProvider),
        )
    }

    override fun close() {
        screenshotService?.close()
        screenshotService = null
    }
}
