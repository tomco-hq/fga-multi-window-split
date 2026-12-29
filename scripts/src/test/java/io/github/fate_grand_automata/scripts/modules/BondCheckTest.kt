package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals

class BondCheckTest {
    private var enabled = true
    private var switch = false

    private val switchPrefs = mockk<IPreferences> {
        every { bondCheckEnabled } answers { enabled }
        every { bondCheck } answers { switch }
        every { bondCheck = any() } answers { switch = firstArg() }
    }

    private val scanner = BondScanner(
        mockk<IFgoAutomataApi> {
            every { prefs } returns switchPrefs
        },
    )

    /** The bond screens of a few runs, seen twice each as the first tap doesn't always close it. */
    private fun checksInRuns(runs: Int) = List(runs * 2) { scanner.takeRequest() }.count { it }

    @Test
    fun checksOnlyOnceHoweverManyRunsFollow() {
        switch = true

        assertEquals(1, checksInRuns(20))
        assertEquals(false, switch)
    }

    @Test
    fun neverChecksWithoutBeingAsked() {
        assertEquals(0, checksInRuns(20))
    }

    @Test
    fun neverChecksWhileTheSettingIsOff() {
        switch = true
        enabled = false

        assertEquals(0, checksInRuns(20))
        assertEquals(false, switch)
    }

    @Test
    fun checksOnceMoreWhenAskedAgain() {
        switch = true
        checksInRuns(3)
        switch = true

        assertEquals(1, checksInRuns(3))
    }
}
