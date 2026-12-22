package id.racik.editor.editor

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import id.racik.editor.media.GambarLapis
import id.racik.editor.media.Transkrip
import id.racik.editor.media.TranskripBatal
import id.racik.editor.model.AnimasiTeks
import id.racik.editor.model.TEMPLATE_SUB
import id.racik.editor.model.GayaTeks
import id.racik.editor.model.LapisTeks
import id.racik.editor.model.MusikProyek
import id.racik.editor.model.BentukOverlay
import id.racik.editor.media.GambarStiker
import id.racik.editor.media.GambarOverlay
import id.racik.editor.media.PratinjauOverlay
import id.racik.editor.model.NAMA_FONT
import id.racik.editor.model.TEMPLATE_TEKS
import id.racik.editor.ui.Ik
import id.racik.editor.ui.Inter
import id.racik.editor.ui.T
import id.racik.editor.ui.TombolUtama
import id.racik.editor.ui.Warna
import id.racik.editor.ui.formatWaktu
import kotlin.math.abs
import kotlin.math.roundToInt

private val WARNA_TEKS = listOf(
    0xFFFFFFFF, 0xFF111111, 0xFFFACC15, 0xFFFF6B3D, 0xFFFF4D9D, 0xFFEF4444,
    0xFF5EEAD4, 0xFF7DD3FC, 0xFF34D399, 0xFFA78BFA, 0xFFFFF3D6,
).map { it.toInt() }

/**
 * Lapisan teks dan subtitle di atas pratinjau. Ketuk teks untuk memilih, seret untuk memindah,
 * seret subtitle naik turun untuk mengatur posisinya. Ketuk tempat lain = putar/jeda.
 */
@Composable
fun LapisPratinjau(state: EditorState, modifier: Modifier, onKetukKosong: () -> Unit) {
    val ctx = LocalContext.current
    val p = state.proyek
    val t = state.waktuMs
    val onKosong by rememberUpdatedState(onKetukKosong)
    var detak by remember { mutableIntStateOf(0) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val overlayPrev = remember { PratinjauOverlay(ctx.applicationContext) { handler.post { detak++ } } }
    DisposableEffect(Unit) { onDispose { overlayPrev.lepas() } }

    /** Lapisan di titik pos: stiker, teks, lalu overlay (yang paling atas dulu). */
    fun kenaDi(x: Float, y: Float, w: Int, h: Int): Pair<Char, String>? {
        val pr = state.proyek; val wt = state.waktuMs
        GambarLapis.stikerAktif(pr, wt).lastOrNull { GambarStiker.kotak(ctx, w, h, it).contains(x, y) }?.let { return 's' to it.id }
        GambarLapis.tekstAktif(pr, wt).lastOrNull { GambarLapis.kotakTeks(ctx, w, h, it).contains(x, y) }?.let { return 't' to it.id }
        GambarLapis.overlayAktif(pr, wt).lastOrNull { it.bentuk != BentukOverlay.PENUH && GambarOverlay.kotak(w, h, it).contains(x, y) }?.let { return 'o' to it.id }
        return null
    }

    fun pilih(k: Pair<Char, String>) {
        state.lepasPilihanLapis()
        state.dipilih = null
        when (k.first) {
            's' -> { state.stikerDipilih = k.second; state.panel = Panel.STIKER }
            't' -> { state.teksDipilih = k.second; state.panel = Panel.TEKS }
            else -> { state.overlayDipilih = k.second; state.panel = Panel.OVERLAY }
        }
    }

    Canvas(
        modifier
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val kena = kenaDi(pos.x, pos.y, size.width, size.height)
                    if (kena != null) pilih(kena) else onKosong()
                }
            }
            .pointerInput(Unit) {
                var geser: Pair<Char, String>? = null
                var geserSub = false
                detectDragGestures(
                    onDragStart = { pos ->
                        val h = size.height
                        geser = kenaDi(pos.x, pos.y, size.width, h)
                        geserSub = geser == null && GambarLapis.subAktif(state.proyek, state.waktuMs) != null &&
                            abs(pos.y / h - state.proyek.subY) < 0.07f
                        geser?.let { pilih(it) }
                        if (geser != null || geserSub) state.mulaiSesi()
                    },
                    onDragEnd = { if (geser != null || geserSub) state.akhiriSesi(); geser = null; geserSub = false },
                    onDragCancel = { if (geser != null || geserSub) state.akhiriSesi(); geser = null; geserSub = false },
                ) { ch, d ->
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    val g = geser
                    val dx = d.x / w; val dy = d.y / h
                    if (g != null) {
                        ch.consume()
                        when (g.first) {
                            't' -> state.ubahTeks(g.second) { it.copy(x = (it.x + dx).coerceIn(0.05f, 0.95f), y = (it.y + dy).coerceIn(0.04f, 0.96f)) }
                            's' -> state.ubahStiker(g.second) { it.copy(x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f)) }
                            else -> state.ubahOverlay(g.second) { it.copy(x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f)) }
                        }
                    } else if (geserSub) {
                        ch.consume()
                        state.aturPosisiSub(state.proyek.subY + d.y / h)
                    }
                }
            }
    ) {
        detak
        drawIntoCanvas { c ->
            val w = size.width.toInt(); val h = size.height.toInt()
            GambarLapis.gambar(ctx, c.nativeCanvas, w, h, p, t, null, { o -> overlayPrev.bingkai(o, t) to 0 })
            val garis = android.graphics.Paint().apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 2.5f
                color = android.graphics.Color.WHITE
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)
            }
            val pilih = state.lapisDipilih
            if (pilih != null && state.panel == Panel.TEKS && t >= pilih.mulaiMs && t < pilih.akhirMs) {
                c.nativeCanvas.drawRoundRect(GambarLapis.kotakTeks(ctx, w, h, pilih), 8f, 8f, garis)
            }
            val st = p.stiker.firstOrNull { it.id == state.stikerDipilih }
            if (st != null && state.panel == Panel.STIKER && t >= st.mulaiMs && t < st.akhirMs) {
                c.nativeCanvas.drawRoundRect(GambarStiker.kotak(ctx, w, h, st), 8f, 8f, garis)
            }
            val ov = p.overlay.firstOrNull { it.id == state.overlayDipilih }
            if (ov != null && state.panel == Panel.OVERLAY && t >= ov.mulaiMs && t < ov.akhirMs) {
                c.nativeCanvas.drawRect(GambarOverlay.kotak(w, h, ov), garis)
            }
        }
    }
}

@Composable
internal fun Tab(labels: List<String>, aktif: Int, onPilih: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, l ->
            Box(
                Modifier.clip(RoundedCornerShape(15.dp)).background(if (i == aktif) Warna.P3 else Color.Transparent)
                    .clickable { onPilih(i) }.padding(horizontal = 12.dp, vertical = 7.dp)
            ) { T(l, 13, if (i == aktif) FontWeight.Bold else FontWeight.Medium, if (i == aktif) Warna.Teks else Warna.Teks2) }
        }
    }
}

/** Kotak contoh gaya: teks digambar dengan penggambar yang sama seperti hasil video. */
@Composable
private fun ContohTeks(lt: LapisTeks, label: String, dipilih: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp)) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF3A3F4B))
                .border(2.dp, if (dipilih) Warna.Aksen else Color.Transparent, RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { c ->
                    GambarLapis.gambarSatu(ctx, c.nativeCanvas, size.width.toInt(), size.height.toInt(),
                        lt.copy(teks = "Aa", x = 0.5f, y = 0.5f, ukuran = 0.34f))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        T(label, 10, FontWeight.SemiBold, Warna.Teks2)
    }
}

@Composable
fun PanelTeks(state: EditorState, onTutup: () -> Unit) {
    DisposableEffect(Unit) {
        state.mulaiSesi()
        onDispose { state.akhiriSesi() }
    }
    val lt = state.lapisDipilih
    var tab by remember { mutableIntStateOf(0) }
    KerangkaPanel("Teks", null, onTutup) {
        if (lt == null) {
            T("Pilih teks di timeline atau buat yang baru.", 13, FontWeight.Medium, Warna.Teks2)
            Spacer(Modifier.height(12.dp))
            TombolUtama("Teks baru", Modifier.fillMaxWidth(), tinggi = 46.dp) { state.tambahTeks() }
            return@KerangkaPanel
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = lt.teks,
                onValueChange = { v -> state.ubahTeks(lt.id) { it.copy(teks = v.take(200)) } },
                textStyle = TextStyle(fontFamily = Inter, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Warna.Teks),
                cursorBrush = SolidColor(Warna.Aksen),
                maxLines = 3,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Warna.P2)
                    .border(1.5.dp, Warna.Aksen, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Warna.P2).clickable { state.hapusTeks(lt.id) },
                contentAlignment = Alignment.Center) { Ik("trash", 22.dp, Warna.Teks2) }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Warna.P2).clickable { state.tambahTeks() },
                contentAlignment = Alignment.Center) { Ik("plus", 22.dp, Warna.Teks2) }
        }
        Spacer(Modifier.height(10.dp))
        Tab(listOf("Template", "Gaya", "Font", "Warna", "Animasi", "Waktu"), tab) { tab = it }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.heightIn(min = 84.dp)) {
            when (tab) {
                0 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TEMPLATE_TEKS.forEach { tpl ->
                        val contoh = state.pakaiTemplate(lt, tpl)
                        val sama = lt.gaya == tpl.gaya && lt.font == tpl.font && lt.warna == tpl.warna && lt.animasi == tpl.animasi
                        ContohTeks(contoh, tpl.nama, sama) { state.ubahTeks(lt.id) { state.pakaiTemplate(it, tpl) } }
                    }
                }
                1 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    GayaTeks.entries.forEach { g ->
                        ContohTeks(lt.copy(gaya = g), g.label, lt.gaya == g) { state.ubahTeks(lt.id) { it.copy(gaya = g) } }
                    }
                }
                2 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    NAMA_FONT.forEachIndexed { i, n ->
                        ContohTeks(lt.copy(font = i), n, lt.font == i) { state.ubahTeks(lt.id) { it.copy(font = i) } }
                    }
                }
                3 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WARNA_TEKS.forEach { wn ->
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(Color(wn))
                                .border(3.dp, if (lt.warna == wn) Warna.Aksen else Warna.P3, CircleShape)
                                .clickable { state.ubahTeks(lt.id) { it.copy(warna = wn) } }
                        )
                    }
                }
                4 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimasiTeks.entries.forEach { a ->
                        ChipKecil(a.label, lt.animasi == a) { state.ubahTeks(lt.id) { it.copy(animasi = a) } }
                    }
                }
                else -> {
                    val dur = state.proyek.durasiMs.coerceAtLeast(1000)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T("Mulai ${formatWaktu(lt.mulaiMs)}", 12, FontWeight.SemiBold, Warna.Teks2, Modifier.width(92.dp))
                            Slider(
                                value = lt.mulaiMs.toFloat(),
                                onValueChange = { v ->
                                    state.ubahTeks(lt.id) {
                                        val lama = it.akhirMs - it.mulaiMs
                                        val m = v.toLong().coerceIn(0, dur - 300)
                                        it.copy(mulaiMs = m, akhirMs = (m + lama).coerceAtMost(dur))
                                    }
                                },
                                valueRange = 0f..dur.toFloat(), colors = warnaSlider(), modifier = Modifier.weight(1f),
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val lama = lt.akhirMs - lt.mulaiMs
                            T("Lama ${"%.1f".format(lama / 1000f)} dtk", 12, FontWeight.SemiBold, Warna.Teks2, Modifier.width(92.dp))
                            Slider(
                                value = lama.toFloat(),
                                onValueChange = { v -> state.ubahTeks(lt.id) { it.copy(akhirMs = (it.mulaiMs + v.toLong()).coerceIn(it.mulaiMs + 300, dur)) } },
                                valueRange = 300f..maxOf(301f, (dur - lt.mulaiMs).toFloat()), colors = warnaSlider(), modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChipKecil("Mulai di garis putar", false) {
                                state.ubahTeks(lt.id) {
                                    val lama2 = it.akhirMs - it.mulaiMs
                                    val m = state.waktuMs.coerceIn(0, dur - 300)
                                    it.copy(mulaiMs = m, akhirMs = (m + lama2).coerceAtMost(dur))
                                }
                            }
                            ChipKecil("Sepanjang video", lt.mulaiMs == 0L && lt.akhirMs >= dur) {
                                state.ubahTeks(lt.id) { it.copy(mulaiMs = 0, akhirMs = dur) }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Ukuran", 12, FontWeight.SemiBold, Warna.Teks2)
            Slider(
                value = lt.ukuran,
                onValueChange = { v -> state.ubahTeks(lt.id) { it.copy(ukuran = v) } },
                valueRange = 0.03f..0.16f, colors = warnaSlider(), modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            T("${(lt.ukuran * 1000).roundToInt()}", 12, FontWeight.Bold)
        }
        T("Seret teks di video untuk memindahkannya.", 11, FontWeight.Medium, Warna.Teks3)
    }
}

private sealed interface Proses {
    data class Jalan(val tahap: String, val persen: Int) : Proses
    data class Gagal(val pesan: String) : Proses
}

@Composable
private fun ContohSub(indeks: Int, dipilih: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(108.dp)) {
        Box(
            Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF4B7FA3))
                .border(2.dp, if (dipilih) Warna.Aksen else Color.Transparent, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { c ->
                    val s = size.width / 300f
                    c.nativeCanvas.save()
                    c.nativeCanvas.scale(s, s)
                    GambarLapis.gambarContohSub(ctx, c.nativeCanvas, 300, (size.height / s).toInt(), indeks, "kamu coba ini")
                    c.nativeCanvas.restore()
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        T(TEMPLATE_SUB[indeks].nama, 10, FontWeight.SemiBold, if (dipilih) Warna.Teks else Warna.Teks2)
    }
}

/** 16 template subtitle, digeser ke samping, dua baris. */
@Composable
private fun DaftarTemplateSub(dipilih: Int, onPilih: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (kol in 0 until (TEMPLATE_SUB.size + 1) / 2) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in listOf(kol * 2, kol * 2 + 1)) if (i < TEMPLATE_SUB.size) ContohSub(i, dipilih == i) { onPilih(i) }
            }
        }
    }
}

@Composable
fun PanelSubtitle(state: EditorState, onTutup: () -> Unit, onLompat: (Long) -> Unit) {
    val ctx = LocalContext.current
    val p = state.proyek
    var bahasa by remember { mutableStateOf("id") }
    var proses by remember { mutableStateOf<Proses?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    DisposableEffect(Unit) { onDispose { if (proses is Proses.Jalan) Transkrip.batal() } }

    fun mulai() {
        val proyek = state.proyek
        val app = ctx.applicationContext
        proses = Proses.Jalan("Menyiapkan", 0)
        Thread {
            try {
                val hasil = Transkrip.jalankan(app, proyek, bahasa) { tahap, persen -> handler.post { if (proses is Proses.Jalan) proses = Proses.Jalan(tahap, persen) } }
                handler.post {
                    if (hasil.isEmpty()) proses = Proses.Gagal("Tidak ada suara yang terdengar jelas di video ini.")
                    else { state.aturSubtitle(hasil); proses = null; tab = 0 }
                }
            } catch (e: TranskripBatal) {
                handler.post { proses = null }
            } catch (e: Throwable) {
                handler.post { proses = Proses.Gagal(e.message ?: e.javaClass.simpleName) }
            }
        }.start()
    }

    KerangkaPanel(if (p.subtitle.isEmpty()) "Subtitle otomatis" else "Subtitle · ${p.subtitle.size} baris", null, onTutup) {
        when (val pr = proses) {
            is Proses.Jalan -> {
                T(pr.tahap, 14, FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { pr.persen / 100f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = Warna.Aksen, trackColor = Warna.P3,
                )
                Spacer(Modifier.height(6.dp))
                T("${pr.persen}% · biarkan aplikasi tetap terbuka", 12, FontWeight.Medium, Warna.Teks2)
                Spacer(Modifier.height(12.dp))
                ChipKecil("Batal", false) { Transkrip.batal() }
                return@KerangkaPanel
            }
            is Proses.Gagal -> {
                T(pr.pesan, 13, FontWeight.Medium, Warna.Aksen2, baris = 3)
                Spacer(Modifier.height(10.dp))
            }
            null -> {}
        }
        if (p.subtitle.isEmpty()) {
            T("Suara di video diubah jadi tulisan, langsung di HP.", 13, FontWeight.Medium, Warna.Teks2, baris = 2)
            Spacer(Modifier.height(10.dp))
            T("Bahasa", 13, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipKecil("Indonesia", bahasa == "id") { bahasa = "id" }
                ChipKecil("Inggris", bahasa == "en") { bahasa = "en" }
                ChipKecil("Otomatis", bahasa == "auto") { bahasa = "auto" }
            }
            Spacer(Modifier.height(10.dp))
            T("Template subtitle", 13, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            DaftarTemplateSub(p.templateSub) { state.aturTemplateSub(it) }
            Spacer(Modifier.height(12.dp))
            if (!Transkrip.modelAda(ctx)) {
                T("Pertama kali: model suara sekitar 57 MB diunduh sekali.", 11, FontWeight.Medium, Warna.Teks3, baris = 2)
                Spacer(Modifier.height(6.dp))
            }
            TombolUtama("Buat subtitle", Modifier.fillMaxWidth(), tinggi = 48.dp, aktif = p.klip.any { !it.foto }) { mulai() }
            return@KerangkaPanel
        }
        Tab(listOf("Baris", "Template"), tab) { tab = it }
        Spacer(Modifier.height(8.dp))
        if (tab == 1) {
            DaftarTemplateSub(p.templateSub) { state.aturTemplateSub(it) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Posisi", 12, FontWeight.SemiBold, Warna.Teks2)
                Slider(
                    value = p.subY, onValueChange = { state.aturPosisiSub(it) }, valueRange = 0.1f..0.92f,
                    colors = warnaSlider(), modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipKecil("Buat ulang", false) { state.aturSubtitle(emptyList()) }
            }
            return@KerangkaPanel
        }
        T("Ketuk tulisan untuk membetulkan kata yang salah.", 12, FontWeight.Medium, Warna.Teks2)
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.heightIn(max = 230.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(p.subtitle, key = { it.id }) { b ->
                val aktif = state.waktuMs >= b.mulaiMs && state.waktuMs < b.akhirMs
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (aktif) Warna.P3 else Warna.P2)
                        .border(1.5.dp, if (aktif) Warna.Aksen else Warna.P2, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T("${formatWaktu(b.mulaiMs)} – ${formatWaktu(b.akhirMs)}", 11, FontWeight.SemiBold,
                            if (aktif) Color(0xFFFACC15) else Warna.Teks3, Modifier.clickable { onLompat(b.mulaiMs + 10) })
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.size(26.dp).clip(CircleShape).clickable { state.hapusBaris(b.id) }, contentAlignment = Alignment.Center) {
                            Ik("trash", 16.dp, Warna.Teks3)
                        }
                    }
                    BasicTextField(
                        value = b.teks,
                        onValueChange = { v -> state.ubahBaris(b.id, v.take(120)) },
                        textStyle = TextStyle(fontFamily = Inter, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Warna.Teks),
                        cursorBrush = SolidColor(Warna.Aksen),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

data class LaguHp(val uri: Uri, val judul: String, val durasiMs: Long)

private fun muatLagu(ctx: Context): List<LaguHp> {
    val hasil = ArrayList<LaguHp>()
    val kol = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DURATION)
    runCatching {
        ctx.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, kol, "${MediaStore.Audio.Media.DURATION} > 3000", null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext() && hasil.size < 500) {
                val id = c.getLong(0)
                hasil += LaguHp(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id), c.getString(1) ?: "Lagu", c.getLong(2))
            }
        }
    }
    return hasil
}

private fun durasi(ctx: Context, uri: Uri): Long = runCatching {
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(ctx, uri)
        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } finally { r.release() }
}.getOrDefault(0L)

private fun namaBerkas(ctx: Context, uri: Uri): String = runCatching {
    ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull() ?: "Musik"

@Composable
fun PanelMusik(state: EditorState, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        state.mulaiSesi()
        onDispose { state.akhiriSesi() }
    }
    val izinAudio = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var punyaIzin by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, izinAudio) == PackageManager.PERMISSION_GRANTED) }
    var lagu by remember { mutableStateOf<List<LaguHp>>(emptyList()) }
    var cari by remember { mutableStateOf("") }
    var putar by remember { mutableStateOf<Uri?>(null) }
    val pemutar = remember { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(Unit) { onDispose { pemutar[0]?.release(); pemutar[0] = null } }
    LaunchedEffect(punyaIzin) { if (punyaIzin) lagu = muatLagu(ctx) }
    val minta = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { punyaIzin = it }

    fun pakai(uri: Uri, nama: String, dur: Long) {
        pemutar[0]?.release(); pemutar[0] = null; putar = null
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val lama = state.proyek.musik
        state.aturMusik(
            MusikProyek(uri.toString(), nama, if (dur > 0) dur else durasi(ctx, uri),
                volume = lama?.volume ?: 0.5f, masukPelan = lama?.masukPelan ?: true,
                keluarPelan = lama?.keluarPelan ?: true, kecilkanAsli = lama?.kecilkanAsli ?: false)
        )
    }
    val pilihBerkas = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pakai(uri, namaBerkas(ctx, uri), durasi(ctx, uri))
    }

    fun dengar(u: Uri) {
        pemutar[0]?.release(); pemutar[0] = null
        if (putar == u) { putar = null; return }
        putar = u
        pemutar[0] = runCatching { MediaPlayer.create(ctx, u)?.apply { start() } }.getOrNull()
    }

    val m = state.proyek.musik
    KerangkaPanel("Musik", m?.nama, onTutup) {
        if (m != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Volume", 12, FontWeight.SemiBold, Warna.Teks2)
                Slider(
                    value = m.volume, onValueChange = { v -> state.aturMusik(m.copy(volume = (v * 100).roundToInt() / 100f)) },
                    colors = warnaSlider(), modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                T("${(m.volume * 100).roundToInt()}%", 12, FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Saklar("Masuk pelan", m.masukPelan) { state.aturMusik(m.copy(masukPelan = it)) }
                Saklar("Keluar pelan", m.keluarPelan) { state.aturMusik(m.copy(keluarPelan = it)) }
                Saklar("Kecilkan suara asli", m.kecilkanAsli) { state.aturMusik(m.copy(kecilkanAsli = it)) }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipKecil("Hapus musik", false) { state.aturMusik(null) }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipKecil("Pilih file musik", false) { pilihBerkas.launch(arrayOf("audio/*")) }
            ChipKecil("Suara dari video lain", false) { pilihBerkas.launch(arrayOf("video/*")) }
        }
        Spacer(Modifier.height(8.dp))
        if (!punyaIzin) {
            TombolUtama("Tampilkan lagu di HP", Modifier.fillMaxWidth(), tinggi = 44.dp) { minta.launch(izinAudio) }
            return@KerangkaPanel
        }
        BasicTextField(
            value = cari, onValueChange = { cari = it },
            textStyle = TextStyle(fontFamily = Inter, fontSize = 14.sp, color = Warna.Teks),
            cursorBrush = SolidColor(Warna.Aksen), singleLine = true,
            decorationBox = { isi ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ik("search", 18.dp, Warna.Teks3)
                    Spacer(Modifier.width(8.dp))
                    Box { if (cari.isEmpty()) T("Cari lagu di HP", 14, FontWeight.Medium, Warna.Teks3); isi() }
                }
            },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Warna.P2).padding(horizontal = 14.dp, vertical = 10.dp),
        )
        Spacer(Modifier.height(6.dp))
        val tampil = lagu.filter { cari.isBlank() || it.judul.contains(cari, true) }
        if (tampil.isEmpty()) T("Belum ada lagu di HP.", 12, FontWeight.Medium, Warna.Teks3)
        LazyColumn(Modifier.heightIn(max = 190.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(tampil, key = { it.uri.toString() }) { l ->
                val dipakai = m?.uri == l.uri.toString()
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (dipakai) Warna.P3 else Warna.P2)
                        .border(1.5.dp, if (dipakai) Warna.Aksen else Warna.P2, RoundedCornerShape(12.dp)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(if (putar == l.uri) Warna.Aksen else Warna.P3).clickable { dengar(l.uri) },
                        contentAlignment = Alignment.Center,
                    ) { Ik(if (putar == l.uri) "pause" else "play", 16.dp, Color.White) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        T(l.judul, 13, FontWeight.Bold)
                        T(formatWaktu(l.durasiMs), 11, FontWeight.Medium, Warna.Teks2)
                    }
                    if (!dipakai) {
                        Box(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(Warna.Aksen).clickable { pakai(l.uri, l.judul, l.durasiMs) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) { T("Pakai", 12, FontWeight.ExtraBold, Color.White) }
                    } else Ik("check", 20.dp, Warna.Aksen)
                }
            }
        }
    }
}

@Composable
internal fun Saklar(label: String, nyala: Boolean, onUbah: (Boolean) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Warna.P2).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, 12, FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        Switch(checked = nyala, onCheckedChange = onUbah, colors = warnaSwitch())
    }
}
