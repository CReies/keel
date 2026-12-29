package io.creies.keel.core.design.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Built the first time it is used. */
internal fun drawn(path: String) = lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}

/** The few drawings the app needs, the same ones as the web. */
object Icons {
    val Camera by drawn("M4 8h3l1.6-2.5h6.8L17 8h3a1 1 0 0 1 1 1v9.5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1ZM12 17a3.6 3.6 0 1 0 0-7.2 3.6 3.6 0 0 0 0 7.2Z")
    val Mic by drawn("M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3ZM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21")
    val Send by drawn("M12 19V5M6 11l6-6 6 6")
    val Gallery by drawn("M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1ZM4.5 17l4.5-5 3.5 3.5L15 13l4.5 4.5M15 9h.01")
    val Paper by drawn("M7 3.5h6.5L18.5 8.5v11a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1ZM13.5 3.5v5h5M9 13h6M9 16.5h4")
    val Back by drawn("M19 12H5M11 6l-6 6 6 6")
    val Close by drawn("M6 6l12 12M18 6L6 18")
    /** The one of `web/public/icon.svg`. */
    val Hull by drawn("M4.5 6h15M4.5 6c0 5.25 3 8.25 7.5 9c4.5-.75 7.5-3.75 7.5-9M12 6v12")
    val Eye by drawn("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12ZM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z")
    val EyeOff by drawn("M4 4l16 16M9.9 5.7A9 9 0 0 1 12 5.5C18 5.5 21.5 12 21.5 12a17 17 0 0 1-3 3.7M6.2 7.7A16 16 0 0 0 2.5 12S6 18.5 12 18.5a9 9 0 0 0 4-1M9.9 9.9a3 3 0 0 0 4.2 4.2")
    val Down by drawn("M7 10l5 5 5-5")
    val Check by drawn("M5 12.5l4.5 4.5L19 7.5")
    val User by drawn("M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM4.5 20.5c.7-3.5 3.7-5.5 7.5-5.5s6.8 2 7.5 5.5")
    val Contrast by drawn("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17ZM12 3.5v17M12 8h5.5M12 12h8.5M12 16h7.5")
    val Disks by drawn("M12 3.5c4.4 0 7.5 1.2 7.5 2.7S16.4 9 12 9 4.5 7.7 4.5 6.2 7.6 3.5 12 3.5ZM4.5 6.2v11.6c0 1.5 3.1 2.7 7.5 2.7s7.5-1.2 7.5-2.7V6.2M4.5 12c0 1.5 3.1 2.7 7.5 2.7s7.5-1.2 7.5-2.7")
    val Server by drawn("M4.5 4.5h15v6h-15ZM4.5 13.5h15v6h-15ZM8 7.5h.01M8 16.5h.01M12 7.5h4M12 16.5h4")
    val Plug by drawn("M9 3.5v5M15 3.5v5M6.5 8.5h11v3a5.5 5.5 0 0 1-11 0ZM12 17v3.5")
    val Browser by drawn("M4.5 5h15a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1ZM3.5 9.5h17M7 7.3h.01M10 7.3h.01")
}
