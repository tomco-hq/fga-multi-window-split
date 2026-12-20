package io.github.fate_grand_automata.ui

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlin.test.Test

class ParseTypedNumberTest {
    @Test
    fun `plain digits in range give the value`() {
        assertThat(parseTypedNumber("928", 0..2160)).isEqualTo(928)
    }

    @Test
    fun `range ends are accepted`() {
        assertThat(parseTypedNumber("0", 0..2160)).isEqualTo(0)
        assertThat(parseTypedNumber("2160", 0..2160)).isEqualTo(2160)
    }

    @Test
    fun `surrounding spaces and leading zeros are fine`() {
        assertThat(parseTypedNumber(" 0928 ", 0..2160)).isEqualTo(928)
    }

    @Test
    fun `empty text is refused`() {
        assertThat(parseTypedNumber("", 0..2160)).isNull()
        assertThat(parseTypedNumber("   ", 0..2160)).isNull()
    }

    @Test
    fun `symbols from the number pad are refused`() {
        assertThat(parseTypedNumber("-5", 0..2160)).isNull()
        assertThat(parseTypedNumber("9.5", 0..2160)).isNull()
        assertThat(parseTypedNumber("1,000", 0..2160)).isNull()
    }

    @Test
    fun `values outside the range are refused, not clamped`() {
        assertThat(parseTypedNumber("9280", 0..2160)).isNull()
        assertThat(parseTypedNumber("0", 1..999)).isNull()
    }

    @Test
    fun `more digits than any range is refused without overflowing`() {
        assertThat(parseTypedNumber("99999999999", 0..Int.MAX_VALUE)).isNull()
    }

    @Test
    fun `values snap to the nearest step from the start of the range`() {
        assertThat(parseTypedNumber("333", 50..2000, step = 10)).isEqualTo(330)
        assertThat(parseTypedNumber("335", 50..2000, step = 10)).isEqualTo(340)
        assertThat(parseTypedNumber("57", 5..200, step = 5)).isEqualTo(55)
    }

    @Test
    fun `snapping never leaves the range`() {
        assertThat(parseTypedNumber("99", 0..99, step = 10)).isEqualTo(99)
    }
}
