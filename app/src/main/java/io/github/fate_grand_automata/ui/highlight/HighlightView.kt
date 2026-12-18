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
 * @param lines text shown in the debug info pane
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        gameAreaInfo?.let { drawGameAreaInfo(canvas, it) }

        for ((region, color) in regionsToHighlight) {
            canvas.drawRegion(region, colors[color] ?: continue)
        }
    }

    // The lines go in HighlightManager's info pane, which can be dragged out of the way
    private fun drawGameAreaInfo(canvas: Canvas, info: GameAreaDebugInfo) {
        canvas.drawRegion(info.window, windowPaint)
        canvas.drawRegion(info.gameArea, gameAreaPaint)
    }

    private fun Canvas.drawRegion(region: Region, paint: Paint) = drawRect(
        region.x.toFloat(),
        region.y.toFloat(),
        region.right.toFloat(),
        region.bottom.toFloat(),
        paint,
    )
}
