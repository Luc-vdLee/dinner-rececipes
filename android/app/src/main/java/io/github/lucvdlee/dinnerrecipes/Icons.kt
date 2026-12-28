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
    val clock by lazy { line("clock", "M4 13a8 8 0 1 0 16 0a8 8 0 1 0 -16 0ZM12 9v4l2.5 2M9.5 2.5h5", 2f) }
    val bag by lazy { line("bag", "M5 8h14l1 12H4L5 8ZM9 8V6.5a3 3 0 0 1 6 0V8", 2f) }
    val pot by lazy { line("pot", "M5 10h14v7a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3v-7ZM2.5 12H5M19 12h2.5M8 10V8h8v2M12 8V6", 2f) }
}
