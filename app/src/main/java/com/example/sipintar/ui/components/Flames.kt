package com.example.sipintar.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser

/** Paths from the repair and pause canvases, drawn in their 150x190 viewBox. */
object FlamePaths {
    const val OUTER = "M75 8c8 30 44 50 44 98a44 44 0 0 1-88 0c0-26 14-38 22-56 4 14 10 20 16 22-2-26 2-46 6-64z"
    const val INNER = "M77 70c6 18 26 30 26 54a28 28 0 0 1-56 0c0-14 8-22 12-32 4 8 8 12 12 12-2-12 2-24 6-34z"
    const val CRACK = "M82 40l-10 30 14 14-12 26 8 18"
    const val SLEEPY_EYES = "M55 120q8 6 16 0M85 120q8 6 16 0"
    const val SLEEPY_MOUTH = "M66 140q12 8 24 0"
    const val VIEW_W = 150f
    const val VIEW_H = 190f

    private val cache = HashMap<String, Path>()

    fun path(d: String): Path = cache.getOrPut(d) { PathParser().parsePathString(d).toPath() }
}

/** Draws [d] scaled from the 150x190 flame viewBox to this canvas. */
fun DrawScope.flamePath(d: String, color: Color, strokeWidth: Float? = null) {
    val sx = size.width / FlamePaths.VIEW_W
    val sy = size.height / FlamePaths.VIEW_H
    scale(sx, sy, pivot = androidx.compose.ui.geometry.Offset.Zero) {
        if (strokeWidth == null) {
            drawPath(FlamePaths.path(d), color)
        } else {
            drawPath(FlamePaths.path(d), color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
