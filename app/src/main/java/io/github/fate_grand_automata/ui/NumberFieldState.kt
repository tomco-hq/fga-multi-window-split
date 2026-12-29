package io.github.fate_grand_automata.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Works out which number an open [NumberField] puts in use as its text changes: the typed one while
 * it's allowed, otherwise the one from before.
 */
class NumberDraft(private var original: Int) {
    private var inUse = original

    /**
     * Takes the number typed so far, or null if it isn't allowed. Returns the number to put in use,
     * or null if that one already is.
     */
    fun type(number: Int?): Int? {
        val next = number ?: original

        if (next == inUse) {
            return null
        }

        inUse = next

        return next
    }

    /**
     * Takes the value the screen has now. Returns true if something other than the field changed it,
     * like a reset button, and the field has to show that number instead.
     */
    fun follow(value: Int): Boolean {
        if (value == inUse) {
            return false
        }

        original = value
        inUse = value

        return true
    }
}

/**
 * The open [NumberField]s whose text isn't an allowed number, so that the screen's OK button can point
 * at them instead of going on with a number the user doesn't see.
 */
class InvalidNumbers {
    private val fields = mutableStateListOf<() -> Unit>()

    val any get() = fields.isNotEmpty()

    /** @param show scrolls to the field and opens the number pad on it */
    fun add(show: () -> Unit) {
        fields.add(show)
    }

    fun remove(show: () -> Unit) {
        fields.remove(show)
    }

    /** Takes the user to the first of them. Returns false if there are none. */
    fun showFirst(): Boolean {
        val show = fields.firstOrNull() ?: return false

        show()

        return true
    }
}

/** Provided by screens with an OK button; null where numbers are saved as they are typed. */
val LocalInvalidNumbers = staticCompositionLocalOf<InvalidNumbers?> { null }
