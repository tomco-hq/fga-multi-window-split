package io.github.fate_grand_automata.imaging

/** The brightness of every pixel from 0 to 255, row by row. */
class GreyImage(val width: Int, val height: Int, private val pixels: ByteArray) {
    operator fun get(x: Int, y: Int) = pixels[y * width + x].toInt() and 0xFF
}
