package io.github.fate_grand_automata.scripts

import io.github.lib_automata.ExitManager
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class ExitManagerTest {
    @Test
    fun pauseDuringAWaitHoldsTheScriptBeforeItsNextStep() {
        val exitManager = ExitManager()
        val nextStep = CountDownLatch(1)

        thread(isDaemon = true) {
            exitManager.wait(300.milliseconds)
            nextStep.countDown()
        }
        // Well into the wait, so its first check has passed
        Thread.sleep(100)
        exitManager.pause()

        assertFalse(nextStep.await(800, TimeUnit.MILLISECONDS), "went on while paused")

        exitManager.resume()
        assertTrue(nextStep.await(5, TimeUnit.SECONDS), "didn't go on after resuming")
    }

    @Test
    fun resumingRunsTheActionOnceOnTheScriptsThreadBeforeItGoesOn() {
        val exitManager = ExitManager()
        val steps = CopyOnWriteArrayList<String>()

        exitManager.pause()
        val script = thread(isDaemon = true, name = "script") {
            exitManager.checkExitRequested()
            steps += "next step"
            exitManager.checkExitRequested()
        }
        exitManager.resume { steps += "refit on ${Thread.currentThread().name}" }
        script.join(5000)

        assertEquals(listOf("refit on script", "next step"), steps.toList())
    }

    @Test
    fun anActionThatDidNotRunYetSurvivesAnotherPause() {
        val exitManager = ExitManager()
        var ran = 0

        exitManager.pause()
        exitManager.resume { ran++ }
        exitManager.pause()
        exitManager.resume()
        exitManager.checkExitRequested()

        assertEquals(1, ran)
    }
}
