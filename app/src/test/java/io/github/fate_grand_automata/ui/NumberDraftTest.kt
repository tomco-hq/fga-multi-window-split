package io.github.fate_grand_automata.ui

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlin.test.Test

class NumberDraftTest {
    @Test
    fun `every allowed number is put in use as it is typed`() {
        val draft = NumberDraft(5)

        assertThat(draft.type(1)).isEqualTo(1)
        assertThat(draft.type(12)).isEqualTo(12)
        assertThat(draft.type(120)).isEqualTo(120)
    }

    @Test
    fun `a number already in use is not passed on again`() {
        val draft = NumberDraft(5)

        assertThat(draft.type(5)).isNull()
        assertThat(draft.type(12)).isEqualTo(12)
        assertThat(draft.type(12)).isNull()
    }

    @Test
    fun `a number that isn't allowed brings the old one back, not the part typed before it`() {
        val draft = NumberDraft(5)

        draft.type(928)

        assertThat(draft.type(null)).isEqualTo(5)
        assertThat(draft.type(null)).isNull()
    }

    @Test
    fun `an allowed number after one that isn't is put in use`() {
        val draft = NumberDraft(5)

        assertThat(draft.type(null)).isNull()
        assertThat(draft.type(50)).isEqualTo(50)
    }

    @Test
    fun `the field keeps its text when the value is the one it passed on`() {
        val draft = NumberDraft(5)

        assertThat(draft.follow(5)).isFalse()

        draft.type(12)

        assertThat(draft.follow(12)).isFalse()
    }

    @Test
    fun `a value set by something else replaces the text and becomes the old number`() {
        val draft = NumberDraft(5)

        draft.type(12)

        assertThat(draft.follow(9)).isTrue()
        assertThat(draft.follow(9)).isFalse()

        draft.type(7)

        assertThat(draft.type(null)).isEqualTo(9)
    }
}
