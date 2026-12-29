package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.locations.LocationsProvider
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.modules.StageTracker
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.AutomataApi
import io.github.lib_automata.Location
import io.github.lib_automata.Match
import io.github.lib_automata.Pattern
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.RealScale
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration

/** Turning the phone fits a running script to a window of another size. */
class TurnedScreenTest {
    /** Finds nothing, except what [finds] says is in a region. */
    private class FakeScreen(var finds: (Region) -> Boolean = { false }) : AutomataApi {
        val cutOut = mutableListOf<Region>()

        override fun Region.getPattern(tag: String): Pattern {
            cutOut += this
            return mockk(relaxed = true)
        }

        override fun <T> useSameSnapIn(block: () -> T) = block()
        override fun <T> useColor(block: () -> T) = block()
        override fun Duration.wait(applyMultiplier: Boolean) = Unit
        override fun Location.click(times: Int) = Unit
        override fun Region.exists(image: Pattern, timeout: Duration, similarity: Double?) = finds(this)
        override fun Region.waitVanish(image: Pattern, timeout: Duration, similarity: Double?) = !finds(this)
        override fun Region.findAll(pattern: Pattern, similarity: Double?) = emptyList<Match>()
        override fun Region.isWhite() = false
        override fun Region.isBlack() = false
        override fun Region.detectText(outlinedText: Boolean, upscale: Boolean) = ""
        override fun Region.detectLightText() = ""
        override fun Map<Pattern, Region>.exists(timeout: Duration, similarity: Double?, requireAll: Boolean) = false
    }

    /** A run in a window of [windowSize]. */
    private class Run(windowSize: Size) {
        val screen = FakeScreen()
        val gameArea = RefittableGameAreaManager(windowSize) { Location() }

        private val prefs = mockk<IPreferences> {
            every { gameServer } returns GameServers.default
            every { stageCounterNew } returns false
            every { stageCounterSimilarity } returns 0.85
        }
        private val images = mockk<IImageLoader>(relaxed = true)
        private val messages = mockk<IScriptMessages>(relaxed = true)

        private val provider = LocationsProvider(
            gameAreaManager = gameArea,
            scale = RealScale(gameArea),
            prefs = prefs,
            platformImpl = mockk<PlatformImpl> { every { canLongSwipe } returns true },
            images = images,
            automataApi = screen,
            messages = messages,
        )

        val api = FgoAutomataApi(screen, prefs, images, provider, messages)
    }

    /** Every position in [places] and the groups inside it, by name. */
    private fun positions(places: Any, group: String = ""): Map<String, Any?> = places.javaClass.methods
        .filter { it.parameterCount == 0 && it.name.startsWith("get") }
        .flatMap { getter ->
            val value: Any? = getter.invoke(places)
            val name = "$group${getter.name}"

            when {
                value is Location || value is Region || value is List<*> -> listOf(name to value)

                value != null && value.javaClass.simpleName.endsWith("Locations") ->
                    positions(value, "$name.").toList()

                else -> emptyList()
            }
        }
        .toMap()

    @Test
    fun positionsAfterATurnAreThoseOfAFreshStart() {
        for (before in WINDOWS) {
            for (after in WINDOWS - before) {
                val run = Run(before)
                // Looked at first, so anything that is only worked out once has been
                positions(run.api.locations)

                assertTrue(run.gameArea.refit(after))

                val fresh = positions(Run(after).api.locations)
                assertTrue(fresh.size > 30, "only compared ${fresh.size} positions")
                assertEquals(fresh, positions(run.api.locations), "$before to $after")
            }
        }
    }

    @Test
    fun layoutsPutButtonsInDifferentPlaces() {
        assertNotEquals(positions(Run(LANDSCAPE_16_9).api.locations), positions(Run(LANDSCAPE_21_9).api.locations))
        assertFalse(Run(LANDSCAPE_16_9).gameArea.isWide)
        assertTrue(Run(LANDSCAPE_21_9).gameArea.isWide)
    }

    @Test
    fun theSameWindowKeepsTheSameLocations() {
        val run = Run(LANDSCAPE_21_9)
        val locations: Locations = run.api.locations

        assertFalse(run.gameArea.refit(LANDSCAPE_21_9))
        assertSame(locations, run.api.locations)

        run.gameArea.refit(PORTRAIT_21_9)
        assertNotSame(locations, run.api.locations)
    }

    @Test
    fun theWaveIsKeptWhenItsCounterMovedALittleInTheTurn() {
        val run = Run(LANDSCAPE_21_9)
        val state = BattleState()
        val tracker = StageTracker(run.api, state)

        tracker.checkCurrentStage()
        assertEquals(0, state.stage)

        // The counter is a pixel beside the exact spot, so only a wider look finds it
        val exactWidth = run.screen.cutOut.single().width
        run.gameArea.refit(PORTRAIT_21_9)
        run.screen.finds = { it.width > exactWidth }
        tracker.checkCurrentStage()
        assertEquals(0, state.stage)
        assertEquals(2, run.screen.cutOut.size, "the counter wasn't cut out again")

        // From then on the exact spot has to do again
        run.screen.finds = { it.width == exactWidth }
        tracker.checkCurrentStage()
        assertEquals(0, state.stage)
        assertEquals(2, run.screen.cutOut.size)
    }

    @Test
    fun aNewWaveAfterATurnStillCounts() {
        val run = Run(LANDSCAPE_21_9)
        val state = BattleState()
        val tracker = StageTracker(run.api, state)

        tracker.checkCurrentStage()
        run.gameArea.refit(PORTRAIT_21_9)
        tracker.checkCurrentStage()

        assertEquals(1, state.stage)
    }

    private companion object {
        val LANDSCAPE_16_9 = Size(2160, 1215)
        val LANDSCAPE_21_9 = Size(2160, 926)
        val PORTRAIT_21_9 = Size(1856, 796)

        // Every split preset
        val WINDOWS = listOf(1279, 1215, 928, 926, 563).map { Size(2160, it) } +
            listOf(1583, 1080, 1044, 796, 563).map { Size(1856, it) }
    }
}
