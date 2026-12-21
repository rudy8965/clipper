package id.racik.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.racik.editor.R

object Warna {
    val Latar = Color(0xFF0D0E12)
    val P1 = Color(0xFF17181E)
    val P2 = Color(0xFF22242C)
    val P3 = Color(0xFF2E3039)
    val Teks = Color(0xFFF4F5F7)
    val Teks2 = Color(0xFFA3A7B3)
    val Teks3 = Color(0xFF6B6F7B)
    val Aksen = Color(0xFFFF6B3D)
    val Aksen2 = Color(0xFFFF3D7F)
    val Hijau = Color(0xFF4ADE80)
    val Biru = Color(0xFF43B8D9)
    val Gradasi = Brush.horizontalGradient(listOf(Aksen, Aksen2))
    val GradasiMiring = Brush.linearGradient(listOf(Aksen, Aksen2))
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

@Composable
fun TemaRacik(isi: @Composable () -> Unit) {
    val dasar = TextStyle(fontFamily = Inter, color = Warna.Teks)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Warna.Aksen,
            secondary = Warna.Aksen2,
            background = Warna.Latar,
            surface = Warna.P1,
            surfaceVariant = Warna.P2,
            onPrimary = Color.White,
            onBackground = Warna.Teks,
            onSurface = Warna.Teks,
            onSurfaceVariant = Warna.Teks2,
        ),
        typography = Typography(
            bodyLarge = dasar, bodyMedium = dasar, bodySmall = dasar,
            titleLarge = dasar, titleMedium = dasar, titleSmall = dasar,
            labelLarge = dasar, labelMedium = dasar, labelSmall = dasar,
            headlineSmall = dasar, headlineMedium = dasar,
        ),
    ) {
        CompositionLocalProvider(LocalContentColor provides Warna.Teks, LocalTextStyle provides dasar) {
            isi()
        }
    }
}

/** Teks singkat dengan font Inter. */
@Composable
fun T(
    s: String,
    ukuran: Int = 14,
    tebal: FontWeight = FontWeight.Medium,
    warna: Color = Warna.Teks,
    modifier: Modifier = Modifier,
    rata: TextAlign? = null,
    baris: Int = 1,
) {
    Text(
        s,
        modifier = modifier,
        fontSize = ukuran.sp,
        fontWeight = tebal,
        color = warna,
        fontFamily = Inter,
        textAlign = rata,
        maxLines = baris,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Tombol pil bergradasi. */
@Composable
fun TombolUtama(
    label: String,
    modifier: Modifier = Modifier,
    tinggi: Dp = 48.dp,
    aktif: Boolean = true,
    ukuranTeks: Int = 16,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(tinggi / 2))
            .background(if (aktif) Warna.Gradasi else Brush.horizontalGradient(listOf(Warna.P3, Warna.P3)))
            .clickable(enabled = aktif, onClick = onClick)
            .padding(horizontal = 18.dp)
            .let { it },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.padding(vertical = (tinggi - 22.dp) / 2)) {
            T(label, ukuranTeks, FontWeight.ExtraBold, if (aktif) Color.White else Warna.Teks3)
        }
    }
}

/** Pilihan berbentuk kotak bulat (resolusi, fps, rasio). */
@Composable
fun Pilihan(label: String, dipilih: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (dipilih) Warna.P3 else Warna.P2)
            .border(1.8.dp, if (dipilih) Warna.Aksen else Warna.P2, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        T(label, 13, if (dipilih) FontWeight.ExtraBold else FontWeight.SemiBold, if (dipilih) Warna.Teks else Warna.Teks2)
    }
}

fun formatWaktu(ms: Long): String {
    val d = (ms.coerceAtLeast(0) / 1000)
    return "%02d:%02d".format(d / 60, d % 60)
}

fun formatDurasi(ms: Long): String {
    val d = ((ms.coerceAtLeast(0) + 500) / 1000)
    return if (d >= 3600) "%d:%02d:%02d".format(d / 3600, (d / 60) % 60, d % 60) else "%d:%02d".format(d / 60, d % 60)
}
