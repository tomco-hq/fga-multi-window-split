package io.github.fate_grand_automata.accessibility

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class MousePressTest {
    private val start = MousePoint(500f, 300f)
    private val press = MousePress(start, slop = 20f)

    @Test
    fun `a click is a short tap`() {
        assertThat(press.release(120.milliseconds))
            .isEqualTo(MouseGesture(listOf(start), MousePress.tap))
    }

    @Test
    fun `a click that slips a little stays where it was pressed`() {
        press.moveTo(MousePoint(512f, 309f))

        assertThat(press.release(120.milliseconds))
            .isEqualTo(MouseGesture(listOf(start), MousePress.tap))
    }

    @Test
    fun `a hold lasts as long as the button was down`() {
        assertThat(press.release(900.milliseconds))
            .isEqualTo(MouseGesture(listOf(start), 900.milliseconds))
    }

    @Test
    fun `a very long hold is cut short`() {
        assertThat(press.release(20.seconds).duration).isEqualTo(MousePress.longest)
    }

    @Test
    fun `a drag follows the mouse, also back to where it began`() {
        val away = MousePoint(500f, 200f)
        val nearlyBack = MousePoint(500f, 295f)

        press.moveTo(MousePoint(500f, 290f))
        press.moveTo(away)
        press.moveTo(nearlyBack)

        assertThat(press.release(700.milliseconds))
            .isEqualTo(MouseGesture(listOf(start, away, nearlyBack), 700.milliseconds))
    }

    @Test
    fun `a quick drag still takes long enough to be seen`() {
        press.moveTo(MousePoint(500f, 100f))

        assertThat(press.release(10.milliseconds).duration).isEqualTo(MousePress.shortestDrag)
    }
}
