package io.github.lucvdlee.dinnerrecipes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The app's line icons, on a 24 box. */
object Ic {
    private fun line(name: String, d: String, width: Float = 2.2f) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

    val back by lazy { line("back", "M15 5l-7 7 7 7") }
    val close by lazy { line("close", "M6 6l12 12M18 6L6 18") }
    val plus by lazy { line("plus", "M12 5v14M5 12h14") }
    val check by lazy { line("check", "M5 12.5l4.5 4.5L19 7.5", 3f) }
    val down by lazy { line("down", "M6 9l6 6 6-6") }
    val up by lazy { line("up", "M6 15l6-6 6 6") }
    val next by lazy { line("next", "M9 5l7 7-7 7") }
    val search by lazy { line("search", "M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0 -13ZM15.5 15.5L20.5 20.5", 2.4f) }
    val clock by lazy { line("clock", "M4 13a8 8 0 1 0 16 0a8 8 0 1 0 -16 0ZM12 9v4l2.5 2M9.5 2.5h5", 2f) }
    val pause by lazy { line("pause", "M9 5v14M15 5v14", 3f) }
    val play by lazy { line("play", "M8 5l11 7-11 7V5Z", 2.4f) }
}
