package io.github.fate_grand_automata.scripts

import io.github.lib_automata.CompareBy
import io.github.lib_automata.GameAreaManager
import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.Size

/**
 * The game area of a run, which [refit] can move to a window of another size without starting the run over.
 * Turning the phone does that to FGO's window.
 */
class RefittableGameAreaManager(windowSize: Size, private val offset: () -> Location) : GameAreaManager {
    @Volatile
    private var current = FgoGameAreaManager(windowSize, offset)

    @Volatile
    private var windowSize = windowSize

    /** Changes with every new window size, so positions worked out for an older one can be told apart. */
    @Volatile
    var revision = 0
        private set

    /** Whether FGO uses its wide layout, which puts its buttons in other places than the 16:9 one. */
    val isWide: Boolean get() = windowSize.isWide()

    override val scriptDimension: CompareBy get() = current.scriptDimension

    override val compareDimension: CompareBy get() = current.compareDimension

    override val gameArea: Region get() = current.gameArea

    /**
     * Only call this while nothing is searching or tapping.
     *
     * @return false if the window already had this size, in which case nothing changed
     */
    fun refit(newWindowSize: Size): Boolean {
        if (newWindowSize == windowSize) {
            return false
        }

        current = FgoGameAreaManager(newWindowSize, offset)
        windowSize = newWindowSize
        revision += 1

        return true
    }
}
