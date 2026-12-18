package io.github.fate_grand_automata.ui.highlight

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.View
import io.github.lib_automata.HighlightColor
import io.github.lib_automata.Region

/**
 * What debug mode shows about the detected game area while a script runs.
 *
 * @param window the area FGA treats as FGO's window, from the game area mode and offsets
 * @param gameArea the 16:9 picture inside [window] that the scripts search in
 * @param lines text shown in the corner of [window]
 */
data class GameAreaDebugInfo(val window: Region, val gameArea: Region, val lines: List<String>)

@SuppressLint("ViewConstructor")
class HighlightView(Context: Context, val regionsToHighlight: Map<Region, HighlightColor>) : View(Context) {
    var gameAreaInfo: GameAreaDebugInfo? = null

    private val colors = HighlightColor.entries.associateWith {
        Paint().apply {
            color = when (it) {
                HighlightColor.Error -> Color.RED
                HighlightColor.Success -> Color.GREEN
                HighlightColor.Warning -> Color.YELLOW
                HighlightColor.Info -> Color.BLUE
            }
            strokeWidth = 5f
            style = Paint.Style.STROKE
        }
    }

    private val windowPaint = Paint().apply {
        color = Color.MAGENTA
        strokeWidth = 4f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(24f, 12f), 0f)
    }

    private val gameAreaPaint = Paint().apply {
        color = Color.CYAN
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
    }

    private val textBackgroundPaint = Paint().apply {
        color = Color.argb(170, 0, 0, 0)
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        gameAreaInfo?.let { drawGameAreaInfo(canvas, it) }

        for ((region, color) in regionsToHighlight) {
            canvas.drawRegion(region, colors[color] ?: continue)
        }
    }

    private fun drawGameAreaInfo(canvas: Canvas, info: GameAreaDebugInfo) {
        canvas.drawRegion(info.window, windowPaint)
        canvas.drawRegion(info.gameArea, gameAreaPaint)

        val lineHeight = textPaint.textSize * 1.25f
        val padding = 10f
        val left = info.gameArea.x + padding
        val top = info.gameArea.y + padding
        val width = info.lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f

        canvas.drawRect(
            left,
            top,
            left + width + 2 * padding,
            top + lineHeight * info.lines.size + padding,
            textBackgroundPaint,
        )
        info.lines.forEachIndexed { index, line ->
            canvas.drawText(line, left + padding, top + lineHeight * (index + 1), textPaint)
        }
    }

    private fun Canvas.drawRegion(region: Region, paint: Paint) = drawRect(
        region.x.toFloat(),
        region.y.toFloat(),
        region.right.toFloat(),
        region.bottom.toFloat(),
        paint,
    )
}
