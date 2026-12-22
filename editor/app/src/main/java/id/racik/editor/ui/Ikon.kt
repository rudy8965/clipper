package id.racik.editor.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Ikon garis buatan sendiri (24x24), sama dengan rancangan. */
object Ikon {
    private val GARIS = mapOf(
        "x" to listOf("M6 6L18 18", "M18 6L6 18"),
        "back" to listOf("M15 5l-7 7 7 7"),
        "undo" to listOf("M9 14L4 9l5-5", "M4 9h11a5 5 0 0 1 0 10h-3"),
        "redo" to listOf("M15 14l5-5-5-5", "M20 9H9a5 5 0 0 0 0 10h3"),
        "full" to listOf("M4 9V4h5", "M20 9V4h-5", "M4 15v5h5", "M20 15v5h-5"),
        "split" to listOf("M12 3v18", "M8 7H4v10h4", "M16 7h4v10h-4"),
        "speed" to listOf("M3.5 16a8.5 8.5 0 1 1 17 0", "M12 16l4.5-5.5"),
        "vol" to listOf("M4 9h4l5-4v14l-5-4H4z", "M16.5 9a4 4 0 0 1 0 6", "M19 6.5a7.5 7.5 0 0 1 0 11"),
        "mute" to listOf("M4 9h4l5-4v14l-5-4H4z", "M16 9l5 6", "M21 9l-5 6"),
        "ratio" to listOf("M4 8V4h4", "M20 8V4h-4", "M4 16v4h4", "M20 16v4h-4", "M9 8h6v8H9z"),
        "rotate" to listOf("M20 12a8 8 0 1 1-2.4-5.7", "M20 4v5h-5"),
        "dup" to listOf("M9 9h11v11H9z", "M15 9V4H4v11h5"),
        "trash" to listOf("M4 7h16", "M9 7V4h6v3", "M6 7l1 13h10l1-13"),
        "plus" to listOf("M12 5v14", "M5 12h14"),
        "check" to listOf("M5 12.5l4.5 4.5L19 7"),
        "down" to listOf("M6 9l6 6 6-6"),
        "layers" to listOf("M12 3l9 5-9 5-9-5z", "M3 13l9 5 9-5"),
        "gear" to listOf("M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", "M12 2v3", "M12 19v3", "M2 12h3", "M19 12h3", "M4.9 4.9l2.1 2.1", "M17 17l2.1 2.1", "M4.9 19.1L7 17", "M17 7l2.1-2.1"),
        "film" to listOf("M4 4h16v16H4z", "M8 4v16", "M16 4v16", "M4 8h4", "M4 12h4", "M4 16h4", "M16 8h4", "M16 12h4", "M16 16h4"),
        "user" to listOf("M12 4a4 4 0 1 0 0 8 4 4 0 0 0 0-8z", "M4 20a8 8 0 0 1 16 0"),
        "wand" to listOf("M5 19L15 9", "M14 4v3", "M19 9h3", "M17.5 5.5l2-2", "M12.5 5.5l-1-1"),
        "left" to listOf("M19 12H5", "M11 6l-6 6 6 6"),
        "right" to listOf("M5 12h14", "M13 6l6 6-6 6"),
        "order" to listOf("M7 4v16", "M3 8l4-4 4 4", "M17 20V4", "M13 16l4 4 4-4"),
        "share" to listOf("M12 4v11", "M7 9l5-5 5 5", "M5 14v6h14v-6"),
        "dots" to listOf("M5 12h.01", "M12 12h.01", "M19 12h.01"),
        "photo" to listOf("M4 5h16v14H4z", "M4 16l5-5 4 4 3-3 4 4", "M15.5 8.5h.01"),
        "edit" to listOf("M4 20h4L19 9l-4-4L4 16z", "M13 7l4 4"),
        "teks" to listOf("M5 6V4h14v2", "M12 4v16", "M9 20h6"),
        "musik" to listOf("M9 18V6l11-2v12", "M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0z", "M20 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z"),
        "cc" to listOf("M3 6h18v12H3z", "M10.5 10a2 2 0 1 0 0 4", "M16.5 10a2 2 0 1 0 0 4"),
        "search" to listOf("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z", "M16 16l4 4"),
        "filter" to listOf("M9 4a5 5 0 1 0 0 10 5 5 0 0 0 0-10z", "M15 10a5 5 0 1 0 0 10 5 5 0 0 0 0-10z"),
        "transisi" to listOf("M3 5h7v14H3z", "M14 5h7v14h-7z", "M8.5 12h7", "M13 9.5l2.5 2.5-2.5 2.5"),
        "stiker" to listOf("M5 4h14v9l-6 7H5z", "M13 20v-7h6", "M9 10h.01", "M14 10h.01"),
        "overlay" to listOf("M3 6h13v11H3z", "M10 11h11v9H10z"),
        "sliders" to listOf("M4 7h10", "M18 7h2", "M16 5v4", "M4 17h4", "M12 17h8", "M10 15v4"),
        "mic" to listOf("M9 4h6v10H9z", "M5.5 11a6.5 6.5 0 0 0 13 0", "M12 17.5V21"),
        "sfx" to listOf("M4 12h2", "M8 8v8", "M12 4v16", "M16 7v10", "M20 10v4"),
        "sampul" to listOf("M5 3h14v18H5z", "M5 15l4-4 3 3 2-2 5 5", "M8 7h8"),
        "flip" to listOf("M12 3v18", "M9 7L4 17h5z", "M15 7l5 10h-5z"),
        "crop" to listOf("M6 2v16h16", "M2 6h16v16"),
        "zoom" to listOf("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z", "M16 16l4 4", "M8 11h6", "M11 8v6"),
        "beku" to listOf("M12 3v18", "M4.5 7.5l15 9", "M19.5 7.5l-15 9", "M10 4.5l2 2 2-2", "M10 19.5l2-2 2 2"),
        "info" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 11v6", "M12 7.5h.01"),
    )
    private val ISI = mapOf(
        "play" to "M7 4.5 L19.5 12 L7 19.5 Z",
        "pause" to "M6.5 4.5h4v15h-4z M13.5 4.5h4v15h-4z",
    )
    private val cache = HashMap<String, ImageVector>()

    fun ambil(nama: String): ImageVector = cache.getOrPut(nama) {
        val b = ImageVector.Builder(
            name = nama, defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        )
        val isi = ISI[nama]
        if (isi != null) {
            b.addPath(
                pathData = addPathNodes(isi),
                fill = SolidColor(Color.White),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.5f,
                strokeLineJoin = StrokeJoin.Round,
            )
        } else {
            for (d in GARIS[nama] ?: GARIS.getValue("x")) {
                b.addPath(
                    pathData = addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = 1.9f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        b.build()
    }
}

@Composable
fun Ik(nama: String, ukuran: Dp = 24.dp, warna: Color = Warna.Teks, modifier: Modifier = Modifier) {
    Icon(Ikon.ambil(nama), contentDescription = nama, modifier = modifier.size(ukuran), tint = warna)
}
