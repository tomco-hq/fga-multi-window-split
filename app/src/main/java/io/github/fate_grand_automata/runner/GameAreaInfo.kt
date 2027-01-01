package io.github.fate_grand_automata.runner

import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.scripts.isWide
import io.github.fate_grand_automata.scripts.widerThan
import io.github.fate_grand_automata.ui.highlight.GameAreaDebugInfo
import io.github.fate_grand_automata.ui.highlight.HighlightManager
import io.github.lib_automata.GameAreaManager
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.Region
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Draws the window and game area a run will use, with their sizes, so a wrong offset or an overlay that
 * wasn't restarted after changing one is visible at a glance.
 */
@ServiceScoped
class GameAreaInfo @Inject constructor(
    private val platformImpl: PlatformImpl,
    private val screenshotServiceHolder: ScreenshotServiceHolder,
    private val highlightManager: HighlightManager,
) {
    /**
     * @param waitsForResume whether a run is paused. Its screenshots are only fitted when it resumes, so until
     * then it's no problem that they have another size.
     */
    fun show(gameAreaManager: GameAreaManager, waitsForResume: Boolean) {
        val window = platformImpl.windowRegion
        val gameArea = gameAreaManager.gameArea
        val preparedSize = screenshotServiceHolder.preparedGameSize

        // Rounded to whole ninths, which is how FGO's layouts are told apart. The next line says which one
        // applies, since a window just under 21:9 rounds to 21:9 but is still stretched.
        val ninths = (window.width * 9.0 / window.height).roundToInt()

        val lines = buildList {
            add("Window (dashed): ${window.width} × ${window.height} at ${window.x}, ${window.y}, about $ninths:9")
            add(layoutText(window))
            add(gameAreaText(gameArea, window))
            if (preparedSize != null && preparedSize != window.size && !waitsForResume) {
                add("! Screenshots are set up for ${preparedSize.width} × ${preparedSize.height}: restart the overlay")
            }
        }

        Timber.i("Game area debug info: ${lines.joinToString(" | ")}")
        highlightManager.showGameAreaInfo(GameAreaDebugInfo(window, gameArea, lines))
    }

    private fun layoutText(window: Region) = when {
        window.size.widerThan(21, 9) -> "FGO shows 21:9 with blue side bars"
        window.size.isWide() -> "FGO stretches to fill the window"
        window.width * 9 == window.height * 16 -> "FGO fills it exactly"
        window.size.widerThan(16, 9) -> "FGO shows 16:9 with blue side bars"
        else -> "FGO shows 16:9 with bars above and below"
    }

    private fun gameAreaText(gameArea: Region, window: Region) = if (gameArea == window) {
        "Game area (cyan): the whole window"
    } else {
        "Game area (cyan): ${gameArea.width} × ${gameArea.height} at ${gameArea.x}, ${gameArea.y}"
    }
}
