package io.github.fate_grand_automata.scripts.models

import io.github.fate_grand_automata.scripts.models.battle.PauseAfterTurn
import kotlin.test.Test
import kotlin.test.assertEquals

class PauseAfterTurnTest {
    private enum class Screen { Command, Animation, Result }

    private enum class Did { Played, Paused, WentOn, Waited }

    /** Goes through the screens as AutoBattle's loop does, with the switch turned on or off in between. */
    private class Script {
        private val pauseAfterTurn = PauseAfterTurn()
        var switch = false

        fun look(screen: Screen): Did {
            pauseAfterTurn.onLook(switch)

            return when {
                screen == Screen.Animation -> Did.Waited

                pauseAfterTurn.onTurnOver() -> {
                    switch = false
                    Did.Paused
                }

                screen == Screen.Command -> {
                    pauseAfterTurn.onTurnStarted()
                    Did.Played
                }

                else -> Did.WentOn
            }
        }

        fun look(vararg screens: Screen) = screens.map { look(it) }
    }

    private val script = Script()

    @Test
    fun withoutTheSwitchItNeverPauses() {
        assertEquals(
            listOf(Did.Played, Did.Waited, Did.Played, Did.Waited, Did.WentOn, Did.Played),
            script.look(
                Screen.Command,
                Screen.Animation,
                Screen.Command,
                Screen.Animation,
                Screen.Result,
                Screen.Command,
            ),
        )
    }

    @Test
    fun pausesOnceWhenTheNextTurnCouldStart() {
        script.look(Screen.Command, Screen.Animation)
        script.switch = true

        assertEquals(
            listOf(Did.Waited, Did.Paused, Did.Played, Did.Waited, Did.Played),
            script.look(Screen.Animation, Screen.Command, Screen.Command, Screen.Animation, Screen.Command),
        )
    }

    @Test
    fun askedForWhileTheTurnIsBeingPlayed() {
        // Playing the turn is one step of the loop, so the switch can be on before the first look after it
        script.look(Screen.Command)
        script.switch = true

        assertEquals(listOf(Did.Waited, Did.Paused), script.look(Screen.Animation, Screen.Command))
    }

    @Test
    fun aCommandScreenThatIsUpWhenResumingIsPlayedFirst() {
        script.look(Screen.Command, Screen.Animation)
        // The turn ended while the box was open
        script.switch = true

        assertEquals(
            listOf(Did.Played, Did.Waited, Did.Paused),
            script.look(Screen.Command, Screen.Animation, Screen.Command),
        )
    }

    @Test
    fun askedForAgainAtThePausePlaysOneMoreTurn() {
        script.look(Screen.Command, Screen.Animation)
        script.switch = true
        script.look(Screen.Animation, Screen.Command)
        script.switch = true

        assertEquals(
            listOf(Did.Played, Did.Waited, Did.Paused),
            script.look(Screen.Command, Screen.Animation, Screen.Command),
        )
    }

    @Test
    fun aTurnThatEndsTheBattlePausesOnTheResult() {
        script.look(Screen.Command, Screen.Animation)
        script.switch = true

        assertEquals(
            listOf(Did.Waited, Did.Paused, Did.WentOn, Did.WentOn, Did.Played),
            script.look(Screen.Animation, Screen.Result, Screen.Result, Screen.Result, Screen.Command),
        )
    }

    @Test
    fun askedForBetweenBattlesPausesAfterTheFirstTurn() {
        script.look(Screen.Command, Screen.Animation, Screen.Result)
        script.switch = true

        assertEquals(
            listOf(Did.WentOn, Did.Waited, Did.Played, Did.Waited, Did.Paused),
            script.look(Screen.Result, Screen.Animation, Screen.Command, Screen.Animation, Screen.Command),
        )
    }

    @Test
    fun turningTheSwitchOffAgainCancelsIt() {
        script.look(Screen.Command, Screen.Animation)
        script.switch = true
        script.look(Screen.Animation)
        script.switch = false

        assertEquals(listOf(Did.Waited, Did.Played), script.look(Screen.Animation, Screen.Command))
    }
}
