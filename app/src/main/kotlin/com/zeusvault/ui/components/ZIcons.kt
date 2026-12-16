package com.zeusvault.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Round-capped stroke icons, drawn from the same path data as the screen designs. */
object ZIcons {
    private val cache = HashMap<String, ImageVector>()

    private fun icon(name: String, vararg paths: String): ImageVector = cache.getOrPut(name) {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { d ->
            b.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        b.build()
    }

    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"

    private fun rect(x: Float, y: Float, w: Float, h: Float, rx: Float) =
        "M${x + rx},${y}h${w - 2 * rx}a$rx,$rx 0 0 1 $rx,$rx v${h - 2 * rx}a$rx,$rx 0 0 1 ${-rx},$rx h${-(w - 2 * rx)}a$rx,$rx 0 0 1 ${-rx},${-rx}v${-(h - 2 * rx)}a$rx,$rx 0 0 1 $rx,${-rx}z"

    val Home get() = icon("home", "M4 11l8-6 8 6v8H4z", "M10 19v-5h4v5")
    val Vault get() = icon("vault", rect(4f, 4f, 16f, 16f, 4f), circle(12f, 12f, 3f), "M12 9V7")
    val Rupee get() = icon("rupee", "M7 5h10M7 9h10M10 5c4 0 5 1.8 5 4s-2 4-5 4H8l7 6")
    val Search get() = icon("search", circle(11f, 11f, 6f), "M20 20l-4.5-4.5")
    val Person get() = icon("person", circle(12f, 9f, 3.5f), "M5 19c1.5-3 4-4.5 7-4.5s5.5 1.5 7 4.5")
    val Card get() = icon("card", rect(3f, 6f, 18f, 12f, 2f), "M3 10h18M7 15h3")
    val Shield get() = icon("shield", "M12 4l7 3v5c0 4-3 7-7 8-4-1-7-4-7-8V7z")
    val Document get() = icon("doc", "M7 4h7l4 4v12H7z", "M14 4v4h4", "M10 13h5M10 16h5")
    val Warning get() = icon("warn", "M12 4l9 16H3z", "M12 10v4M12 17v.5")
    val Eye get() = icon("eye", "M3 12s3.5-6 9-6 9 6 9 6-3.5 6-9 6-9-6-9-6z", circle(12f, 12f, 2.5f))
    val EyeOff get() = icon("eyeoff", "M3 12s3.5-6 9-6c2 0 3.7.8 5 1.8M21 12s-3.5 6-9 6c-2 0-3.7-.8-5-1.8", "M4 20L20 4")
    val Copy get() = icon("copy", rect(8f, 8f, 12f, 12f, 2f), "M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2")
    val Sun get() = icon("sun", circle(12f, 12f, 4f), "M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4")
    val Moon get() = icon("moon", "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z")
    val Fingerprint get() = icon("finger", "M8 13V6a1.5 1.5 0 0 1 3 0v5M11 11V4.5a1.5 1.5 0 0 1 3 0V11M14 11V6a1.5 1.5 0 0 1 3 0v7c0 4-2.5 7-6 7-2.5 0-4-1.5-5.5-4L4 13a1.5 1.5 0 0 1 2.5-1.5L8 13")
    val Lock get() = icon("lock", rect(5f, 11f, 14f, 9f, 2f), "M8 11V8a4 4 0 0 1 8 0v3")
    val Back get() = icon("back", "M15 5l-7 7 7 7")
    val Chevron get() = icon("chev", "M9 5l7 7-7 7")
    val Plus get() = icon("plus", "M12 5v14M5 12h14")
    val Close get() = icon("close", "M6 6l12 12M18 6L6 18")
    val Check get() = icon("check", "M5 12.5l4.5 4.5L19 7")
    val Edit get() = icon("edit", "M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4")
    val Trash get() = icon("trash", "M5 7h14M10 7V5h4v2M7 7l1 13h8l1-13")
    val Bell get() = icon("bell", "M6 16V11a6 6 0 0 1 12 0v5l2 2H4z", "M10 20a2 2 0 0 0 4 0")
    val Calendar get() = icon("cal", rect(4f, 5f, 16f, 15f, 3f), "M4 10h16M9 3v4M15 3v4")
    val Phone get() = icon("phone", "M6 4h3l2 5-2 1.5a11 11 0 0 0 4.5 4.5L15 13l5 2v3a2 2 0 0 1-2 2A16 16 0 0 1 4 6a2 2 0 0 1 2-2")
    val Mail get() = icon("mail", rect(3f, 6f, 18f, 13f, 2f), "M3 8l9 6 9-6")
    val Camera get() = icon("camera", "M4 8h3l2-3h6l2 3h3v11H4z", circle(12f, 13f, 3.5f))
    val Image get() = icon("image", rect(4f, 5f, 16f, 14f, 3f), "M4 16l5-5 4 4 3-3 4 4", circle(15f, 9f, 1.5f))
    val Share get() = icon("share", circle(6f, 12f, 2.5f), circle(18f, 6f, 2.5f), circle(18f, 18f, 2.5f), "M8.3 11l7.4-3.8M8.3 13l7.4 3.8")
    val Key get() = icon("key", circle(8f, 14f, 4f), "M11 11l8-8M16 6l2 2M14 8l2 2")
    val Pdf get() = icon("pdf", "M7 4h7l4 4v12H7z", "M14 4v4h4", "M9.5 16v-3h1.5a1.5 1.5 0 0 1 0 3")
    val Refresh get() = icon("refresh", "M20 12a8 8 0 1 1-2.3-5.7L20 8", "M20 4v4h-4")
    val List get() = icon("list", "M9 6h11M9 12h11M9 18h11", "M4.5 6h.5M4.5 12h.5M4.5 18h.5")
    val Heart get() = icon("heart", "M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.5A4 4 0 0 1 19 10c0 5.5-7 10-7 10z")
    val Family get() = icon("family", circle(8f, 8f, 3f), circle(16.5f, 9f, 2.5f), "M3 19c.8-3 2.8-5 5-5s4.2 2 5 5M13.5 17.5c.6-2 1.6-3.5 3-3.5 1.8 0 3 1.6 3.5 4")
    val Globe get() = icon("globe", circle(12f, 12f, 8f), "M4 12h16M12 4c2.5 2.5 3.5 5 3.5 8s-1 5.5-3.5 8c-2.5-2.5-3.5-5-3.5-8s1-5.5 3.5-8")
    val Bank get() = icon("bank", "M4 10l8-5 8 5", "M6 10v7M10 10v7M14 10v7M18 10v7", "M4 20h16")
    val Loan get() = icon("loan", "M4 11l8-6 8 6v8H4z", "M12 12v5M10.5 13.5c0-.8.7-1.5 1.5-1.5h1M13.5 16c0 .8-.7 1.5-1.5 1.5h-1")
    val Chart get() = icon("chart", "M4 20V10M10 20V4M16 20v-7M20 20H3")
    val Gold get() = icon("gold", "M5 18l3-8h8l3 8z", "M8 10l1.5-4h5L16 10")
    val Contacts get() = icon("contacts", rect(5f, 3f, 14f, 18f, 3f), circle(12f, 10f, 2.5f), "M8.5 17c.7-1.8 2-2.7 3.5-2.7s2.8.9 3.5 2.7")
    val Planning get() = icon("plan", rect(5f, 4f, 14f, 17f, 3f), "M9 4v-1h6v1", "M8.5 11l2 2 4-4M8.5 17h7")
    val Cart get() = icon("cart", "M4 5h2l2 10h10l2-7H7", circle(10f, 19f, 1.3f), circle(17f, 19f, 1.3f))
    val Repeat get() = icon("repeat", "M17 3l3 3-3 3", "M4 11V9a3 3 0 0 1 3-3h13", "M7 21l-3-3 3-3", "M20 13v2a3 3 0 0 1-3 3H4")
    val Handshake get() = icon("lent", "M3 12l4-4 3 2 3-3 4 4", "M7 8v8l4 3 4-3V9", "M17 11l4 1")
    val Trend get() = icon("trend", "M4 17l5-5 4 3 7-8", "M15 7h5v5")
    val Settings get() = icon("settings", circle(12f, 12f, 3f), "M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1")
    val Backup get() = icon("backup", "M12 16V4M7 9l5-5 5 5", "M5 15v4h14v-4")
    // Expense categories.
    val Food get() = icon("food", "M4 12h16a8 8 0 0 1-16 0z", "M9 8c0-1.5 1-2 1-3.5M13 8c0-1.5 1-2 1-3.5", "M8 20h8")
    val Fuel get() = icon("fuel", rect(5f, 4f, 9f, 16f, 2f), "M5 10h9", "M14 8l3 3v6a1.5 1.5 0 0 0 3 0V9l-3-3")
    val Plane get() = icon("plane", "M3 13l7-1 4-8h2l-2 8 6 1v2l-6 1 2 5h-2l-4-5-7-1z")
    val Bolt get() = icon("bolt", "M13 3L5 13h6l-1 8 8-10h-6z")
    val Gift get() = icon("gift", rect(4f, 9f, 16f, 11f, 2f), "M4 13h16M12 9v11", "M12 9c-2-4-6-4-6-1.5S10 9 12 9zM12 9c2-4 6-4 6-1.5S14 9 12 9z")
    val Film get() = icon("film", rect(4f, 5f, 16f, 14f, 2f), "M8 5v14M16 5v14M4 9h4M4 15h4M16 9h4M16 15h4")
    val Book get() = icon("book", "M5 5a2 2 0 0 1 2-2h12v16H7a2 2 0 0 0-2 2z", "M5 19a2 2 0 0 1 2-2h12")
    val Sparkle get() = icon("sparkle", "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z", "M19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z")

    val Filter get() = icon("filter", "M4 6h16M7 12h10M10 18h4")
    val Star get() = icon("star", "M12 4l2.4 5 5.6.8-4 3.9.9 5.5L12 16.6 7.1 19.2 8 13.7l-4-3.9 5.6-.8z")
    val Undo get() = icon("undo", "M9 7L4 12l5 5", "M4 12h10a6 6 0 0 1 0 12")
    val Link get() = icon("link", "M10 14a4 4 0 0 0 5.6 0l3-3a4 4 0 0 0-5.6-5.6l-1 1", "M14 10a4 4 0 0 0-5.6 0l-3 3a4 4 0 0 0 5.6 5.6l1-1")
    val Wand get() = icon("wand", "M4 20L16 8", "M15 4v2M19 8h2M18 5l1-1M13 7l4 4")
}
