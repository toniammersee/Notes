package de.toniammersee.notes.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun ic(vararg d: String, fill: Boolean = false) = ImageVector.Builder("i", 24.dp, 24.dp, 24f, 24f).apply {
    d.forEach { addPath(addPathNodes(it), fill = if (fill) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
}.build()

/** Eigener Strichsatz mit einheitlicher Linienstärke */
object I {
    val back = ic("M15 5l-7 7 7 7"); val next = ic("M9 5l7 7-7 7"); val down = ic("M6 9l6 6 6-6"); val close = ic("M6 6l12 12M18 6L6 18"); val plus = ic("M12 5v14M5 12h14"); val minus = ic("M5 12h14"); val check = ic("M5 12.5l4.5 4.5L19 7.5")
    val home = ic("M4 11l8-7 8 7v8.5a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 19.500z", "M9.500 21v-6h5v6")
    val book = ic("M7 3h11a1.500 1.500 0 0 1 1.500 1.500v15A1.500 1.500 0 0 1 18 21H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", "M9 3v18")
    val books = ic("M4 4h4v16H4z", "M8 4h4v16H8z", "M13.500 5.200l3.800-1 4 15-3.800 1z")
    val star = ic("M12 3.500l2.600 5.400 5.900.8-4.300 4.100 1 5.900-5.200-2.800-5.200 2.800 1-5.900L3.500 9.700l5.900-.8z"); val starOn = ic("M12 3.500l2.600 5.400 5.900.8-4.300 4.100 1 5.900-5.200-2.800-5.200 2.800 1-5.900L3.500 9.700l5.900-.8z", fill = true)
    val trash = ic("M4 6.500h16", "M9 6.500V4.500a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2", "M6 6.500l1 13a1.500 1.500 0 0 0 1.500 1.500h7a1.500 1.500 0 0 0 1.500-1.500l1-13", "M10 11v6M14 11v6")
    val search = ic("M10.500 4a6.500 6.500 0 1 0 0 13 6.500 6.500 0 0 0 0-13z", "M15.500 15.500L20.500 20.500")
    val gear = ic("M4 7h9M18 7h2M4 17h2M11 17h9", "M15.500 4.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5z", "M8.500 14.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5z")
    val cards = ic("M4 8.500h12a1.500 1.500 0 0 1 1.500 1.500v8a1.500 1.500 0 0 1-1.500 1.500H4A1.500 1.500 0 0 1 2.500 18v-8A1.500 1.500 0 0 1 4 8.500z", "M6.500 5.500h13A1.500 1.500 0 0 1 21 7v8.500"); val grade = ic("M4 20h16", "M7 20v-6M12 20V9M17 20V4")
    val pen = ic("M4 20l1.200-5L16.500 3.700a1.700 1.700 0 0 1 2.400 0l1.400 1.400a1.700 1.700 0 0 1 0 2.400L9 18.800z", "M14 6.200l3.800 3.800"); val marker = ic("M8.500 13.500L15 4.500l5 3.800-6.700 9z", "M8.500 13.500l-1.500 4 2 1.500 4.300-1.700", "M3 21.500h12")
    val eraser = ic("M8.500 19.500l-4.300-4.300a1.700 1.700 0 0 1 0-2.400l8.600-8.600a1.700 1.700 0 0 1 2.400 0l4.600 4.600a1.700 1.700 0 0 1 0 2.400l-8.300 8.300z", "M8.500 8.500l7 7", "M8.500 19.500h11"); val lasso = ic("M12 4c5 0 8.500 2.500 8.500 5.800S17 15.500 12 15.500 3.500 13 3.500 9.800 7 4 12 4z", "M7 14.500c-1.500 1-1.500 3 .3 3.300 1.500.2 1.700 1.700.7 3.200")
    val shape = ic("M4 4h9v9H4z", "M15 9.200a6 6 0 1 1-5.800 5.800"); val text = ic("M5 7V4.500h14V7", "M12 4.500v15", "M9 19.500h6"); val laser = ic("M12 9.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5z", "M12 3v3M12 18v3M3 12h3M18 12h3M5.600 5.600l2.100 2.100M16.300 16.300l2.100 2.100M18.400 5.600l-2.100 2.100M7.700 16.300l-2.100 2.100")
    val hand = ic("M8 12.500V6a1.500 1.500 0 0 1 3 0v5M11 10.500V4.500a1.500 1.500 0 0 1 3 0v6M14 10.800V6a1.500 1.500 0 0 1 3 0v6M17 12v-2a1.500 1.500 0 0 1 3 0v4.500c0 4-2.500 6.500-6.500 6.500-3 0-4.500-1-6-3.300L4.400 13.500c-.8-1.500 1-2.600 2.100-1.400L8 14")
    val ruler = ic("M3 18.500L12 5.500l9 13z", "M9 18.500v-1.800M12 18.500v-2.600M15 18.500v-1.800"); val undo = ic("M8.500 5L4 9.500 8.500 14", "M4 9.500h10a5.500 5.500 0 0 1 0 11h-3"); val redo = ic("M15.500 5L20 9.500 15.500 14", "M20 9.500H10a5.500 5.500 0 0 0 0 11h3")
    val mic = ic("M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3z", "M5.500 11a6.500 6.500 0 0 0 13 0", "M12 17.500V21"); val stop = ic("M7 7h10v10H7z", fill = true); val play = ic("M8 5.500l10 6.500-10 6.500z", fill = true); val pause = ic("M8 6v12M16 6v12")
    val split = ic("M4 5h16v14H4z", "M12 5v14"); val pages = ic("M4 4h6.500v7H4zM13.500 4H20v7h-6.500zM4 14h6.500v6H4zM13.500 14H20v6h-6.500z"); val more = ic(*listOf(5, 12, 19).map { "M${it - .7} 12a.7 .7 0 1 0 1.4 0a.7 .7 0 1 0-1.4 0z" }.toTypedArray(), fill = true); val share = ic("M12 15V3.500M7.500 8L12 3.500 16.500 8", "M5 12.500V19a1.500 1.500 0 0 0 1.500 1.500h11A1.500 1.500 0 0 0 19 19v-6.500")
    val image = ic("M4 5h16v14H4z", "M4 16l4.500-4.500 4 4 3-3L20 17", "M15.500 8.500v.01"); val camera = ic("M4 8h3.500L9 5.500h6L16.500 8H20v11H4z", "M12 10a3.200 3.200 0 1 0 0 6.400 3.200 3.200 0 0 0 0-6.400z"); val table = ic("M4 5h16v14H4zM4 10h16M4 14.500h16M10 5v14"); val graph = ic("M4 4v16h16", "M6.500 16c3 0 3.500-9 6-9s2.500 6 6.500 3"); val formula = ic("M18 5H7l6 7-6 7h11"); val calc = ic("M6 3.500h12v17H6z", "M9 7.500h6M9 12v.01M12 12v.01M15 12v.01M9 16v.01M12 16v.01M15 16v.01")
    val copy = ic("M9 9h11v11H9z", "M15 9V4H4v11h5"); val pdf = ic("M6 3h8l4.500 4.500V21H6z", "M14 3v5h4.500"); val mark = ic("M7 4h10v16l-5-4-5 4z"); val markOn = ic("M7 4h10v16l-5-4-5 4z", fill = true); val cloud = ic("M7 18.500a4 4 0 0 1-.500-8 5.500 5.500 0 0 1 10.700-1.200A4.600 4.600 0 0 1 17 18.500z"); val warn = ic("M12 4l9 16H3z", "M12 10v4.500M12 17.200v.01"); val clock = ic("M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17z", "M12 7.500V12l3 2"); val moon = ic("M20 14.500A8 8 0 1 1 9.500 4a6.500 6.500 0 0 0 10.500 10.500z"); val wave = ic("M3 14c3-7 5-7 6-2s3 5 5-1 4-4 7 1"); val list = ic("M8 6h12M8 12h12M8 18h12M4 6v.01M4 12v.01M4 18v.01"); val qr = ic("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2M20 14v2M14 20h2M19 19h1v1"); val palette = ic("M12 3.500a8.500 8.500 0 1 0 0 17c1.500 0 1.800-1.200 1.200-2.200-.8-1.400 0-2.800 1.600-2.800H17a3.500 3.500 0 0 0 3.500-3.500c0-4.700-3.800-8.500-8.500-8.500z", "M7.500 12v.01M9.500 8v.01M14.500 8v.01")
}
