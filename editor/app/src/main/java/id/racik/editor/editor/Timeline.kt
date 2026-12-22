package id.racik.editor.editor

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import id.racik.editor.model.JenisSuara
import id.racik.editor.model.Klip
import id.racik.editor.ui.Ik
import id.racik.editor.ui.Inter
import id.racik.editor.ui.T
import id.racik.editor.ui.Warna
import kotlin.math.ceil
import kotlin.math.roundToInt

private val TINGGI_KLIP = 56.dp

@Composable
fun Timeline(
    state: EditorState,
    scroll: ScrollState,
    onTambah: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .background(Warna.Latar)
            // cubit dua jari untuk memperbesar/memperkecil timeline
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.changes.none { it.pressed }) break
                        if (ev.changes.count { it.pressed } >= 2) {
                            val z = ev.calculateZoom()
                            if (z != 1f) state.dpPerDetik = (state.dpPerDetik * z).coerceIn(6f, 360f)
                            ev.changes.forEach { it.consume() }
                        }
                    }
                }
            }
    ) {
        val setengah = maxWidth / 2
        val pps = state.dpPerDetik
        val proyek = state.proyek
        val totalDp = (proyek.durasiMs / 1000f * pps).dp

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(scroll)
        ) {
            Penggaris(totalDp, pps, Modifier.padding(start = setengah, end = setengah))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(setengah))
                proyek.klip.forEach { k ->
                    KotakKlip(
                        k = k,
                        pps = pps,
                        dipilih = state.dipilih == k.id,
                        onPilih = { state.dipilih = if (state.dipilih == k.id) null else k.id },
                        onMulai = { state.mulaiSesi() },
                        onAkhir = { state.akhiriSesi() },
                        onPangkas = { kiri, dDp -> state.pangkas(k.id, kiri, dDp / pps * 1000f) },
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .clickable(onClick = onTambah),
                    contentAlignment = Alignment.Center,
                ) { Ik("plus", 26.dp, Color(0xFF111111)) }
                Spacer(Modifier.width(setengah))
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Spacer(Modifier.width(setengah))
                proyek.klip.forEach { k -> BarisSuara(k, pps) }
                Spacer(Modifier.width(setengah))
            }
            // trek tahap 2: teks, subtitle, musik
            Spacer(Modifier.height(6.dp))
            Row {
                Spacer(Modifier.width(setengah))
                TrekPotongan(
                    totalDp, pps, warna = UNGU_TREK, gelap = false,
                    isi = proyek.teks.map { Triple(it.id, it.mulaiMs to it.akhirMs, it.teks) },
                    dipilih = state.teksDipilih,
                    kosong = "+ Teks",
                    onKetuk = { id ->
                        if (id == null) state.tambahTeks() else state.teksDipilih = id
                        state.dipilih = null
                        state.panel = Panel.TEKS
                    },
                )
                Spacer(Modifier.width(setengah))
            }
            Spacer(Modifier.height(4.dp))
            Row {
                Spacer(Modifier.width(setengah))
                TrekPotongan(
                    totalDp, pps, warna = KUNING_TREK, gelap = true,
                    isi = proyek.subtitle.map { Triple(it.id, it.mulaiMs to it.akhirMs, it.teks) },
                    dipilih = null,
                    kosong = "+ Subtitle otomatis",
                    onKetuk = { state.dipilih = null; state.panel = Panel.SUBTITLE },
                )
                Spacer(Modifier.width(setengah))
            }
            Spacer(Modifier.height(4.dp))
            Row {
                Spacer(Modifier.width(setengah))
                val m = proyek.musik
                TrekPotongan(
                    totalDp, pps, warna = HIJAU_TREK, gelap = true,
                    isi = if (m == null) emptyList() else listOf(Triple("musik", 0L to proyek.durasiMs, m.nama)),
                    dipilih = null,
                    kosong = "+ Musik",
                    onKetuk = { state.dipilih = null; state.panel = Panel.MUSIK },
                )
                Spacer(Modifier.width(setengah))
            }
            // trek tahap 3: stiker + overlay, suara tambahan
            Spacer(Modifier.height(4.dp))
            Row {
                Spacer(Modifier.width(setengah))
                TrekPotongan(
                    totalDp, pps, warna = MERAH_MUDA_TREK, gelap = false,
                    isi = proyek.overlay.map { Triple("o:" + it.id, it.mulaiMs to it.akhirMs, (if (it.foto) "Foto " else "Video ") + it.nama) } +
                        proyek.stiker.map { Triple("s:" + it.id, it.mulaiMs to it.akhirMs, it.jenis.label) },
                    dipilih = state.overlayDipilih?.let { "o:$it" } ?: state.stikerDipilih?.let { "s:$it" },
                    kosong = "+ Stiker atau overlay",
                    onKetuk = { id ->
                        state.dipilih = null
                        state.lepasPilihanLapis()
                        when {
                            id == null -> state.panel = Panel.STIKER
                            id.startsWith("o:") -> { state.overlayDipilih = id.drop(2); state.panel = Panel.OVERLAY }
                            else -> { state.stikerDipilih = id.drop(2); state.panel = Panel.STIKER }
                        }
                    },
                )
                Spacer(Modifier.width(setengah))
            }
            Spacer(Modifier.height(4.dp))
            Row {
                Spacer(Modifier.width(setengah))
                TrekPotongan(
                    totalDp, pps, warna = JINGGA_TREK, gelap = true,
                    isi = proyek.suara.map { Triple(it.id, it.mulaiMs to it.akhirMs, it.nama) },
                    dipilih = state.suaraDipilih,
                    kosong = "+ Rekam suara atau efek suara",
                    onKetuk = { id ->
                        state.dipilih = null
                        state.lepasPilihanLapis()
                        if (id != null) state.suaraDipilih = id
                        state.panel = if (id != null && proyek.suara.firstOrNull { it.id == id }?.jenis == JenisSuara.REKAMAN) Panel.REKAM else Panel.EFEK_SUARA
                    },
                )
                Spacer(Modifier.width(setengah))
            }
            Spacer(Modifier.height(8.dp))
        }

        // tombol bisukan semua suara asli
        if (proyek.klip.isNotEmpty()) {
            val bisu = state.semuaBisu()
            Column(
                Modifier
                    .padding(start = 8.dp, top = 30.dp)
                    .width(44.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Warna.P2)
                    .clickable { state.aturBisuSemua() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Ik(if (bisu) "mute" else "vol", 22.dp, if (bisu) Warna.Aksen else Warna.Teks)
                T(if (bisu) "Bisu" else "Asli", 9, FontWeight.SemiBold, Warna.Teks2)
            }
        }

        // garis putar di tengah
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 22.dp)
                .width(2.dp)
                .height(TINGGI_KLIP + 190.dp)
                .background(Color.White)
        )
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp)
                .size(9.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

val UNGU_TREK = Color(0xFF8B5CF6)
val KUNING_TREK = Color(0xFFFACC15)
val HIJAU_TREK = Color(0xFF34D399)
val MERAH_MUDA_TREK = Color(0xFFEC4899)
val JINGGA_TREK = Color(0xFFFB923C)

/** Satu trek berisi potongan berwaktu (teks, subtitle, musik). Ketuk potongan atau ruang kosong. */
@Composable
private fun TrekPotongan(
    totalDp: Dp,
    pps: Float,
    warna: Color,
    gelap: Boolean,
    isi: List<Triple<String, Pair<Long, Long>, String>>,
    dipilih: String?,
    kosong: String,
    onKetuk: (String?) -> Unit,
) {
    Box(
        Modifier
            .width(totalDp.coerceAtLeast(120.dp))
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Warna.P1)
            .clickable { onKetuk(null) }
    ) {
        if (isi.isEmpty()) {
            T(kosong, 10, FontWeight.SemiBold, warna.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
        }
        isi.forEach { (id, waktu, label) ->
            val x = (waktu.first / 1000f * pps).dp
            val w = ((waktu.second - waktu.first).coerceAtLeast(100) / 1000f * pps).dp
            Box(
                Modifier
                    .offset(x = x)
                    .width(w)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(warna)
                    .then(if (id == dipilih) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier)
                    .clickable { onKetuk(id) }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                T(label, 10, FontWeight.Bold, if (gelap) Color(0xFF1A1A1A) else Color.White)
            }
        }
    }
}

@Composable
private fun Penggaris(lebar: Dp, pps: Float, modifier: Modifier) {
    val ukur = rememberTextMeasurer()
    val gaya = remember { TextStyle(fontFamily = Inter, fontSize = 10.sp, color = Warna.Teks3, fontWeight = FontWeight.Medium) }
    // jarak label minimal ~56dp
    val jeda = listOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600).firstOrNull { it * pps >= 56f } ?: 600
    Canvas(modifier.width(lebar).height(22.dp)) {
        val pxPerDetik = pps * density
        val n = (lebar.toPx() / pxPerDetik).toInt()
        var s = 0
        while (s <= n) {
            val x = s * pxPerDetik
            val teks = "%02d:%02d".format(s / 60, s % 60)
            val hasil = ukur.measure(teks, gaya)
            drawText(hasil, topLeft = Offset(x - hasil.size.width / 2f, 2f))
            val tengah = x + jeda * pxPerDetik / 2
            if (tengah <= size.width) drawCircle(Warna.Teks3, radius = 1.4f * density, center = Offset(tengah, 9f * density))
            s += jeda
        }
    }
}

@Composable
private fun KotakKlip(
    k: Klip,
    pps: Float,
    dipilih: Boolean,
    onPilih: () -> Unit,
    onMulai: () -> Unit,
    onAkhir: () -> Unit,
    onPangkas: (kiri: Boolean, dDp: Float) -> Unit,
) {
    val lebar = (k.tampilMs / 1000f * pps).dp
    val bentuk = RoundedCornerShape(8.dp)
    Box(Modifier.width(lebar).height(TINGGI_KLIP)) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 1.dp)
                .clip(bentuk)
                .background(Warna.P2)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onPilih,
                )
        ) {
            PitaBingkai(k, lebar, pps)
            Row(Modifier.padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!k.foto && k.kecepatan != 1f) Lencana("speed", formatKecepatan(k.kecepatan))
                if (!k.foto && k.volume <= 0.001f) Lencana("mute", null)
                if (k.rotasi != 0) Lencana("rotate", "${k.rotasi}°")
                if (k.filter != id.racik.editor.model.Filter.ASLI || !k.atur.kosong) Lencana("filter", if (k.filter != id.racik.editor.model.Filter.ASLI) k.filter.label else null)
                if (k.zoom != id.racik.editor.model.ZoomKlip.TANPA) Lencana("zoom", null)
                if (k.cermin) Lencana("flip", null)
                if (k.balikDari != null) Lencana("undo", null)
            }
        }
        if (k.transisi != id.racik.editor.model.Transisi.TANPA) {
            Box(
                Modifier.align(Alignment.CenterStart).offset(x = (-9).dp).size(18.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) { Ik("transisi", 13.dp, Color(0xFF111111)) }
        }
        if (dipilih) {
            Box(Modifier.matchParentSize().border(2.5.dp, Color.White, bentuk))
            Pegangan(Modifier.align(Alignment.CenterStart), true, onMulai, onAkhir, onPangkas)
            Pegangan(Modifier.align(Alignment.CenterEnd), false, onMulai, onAkhir, onPangkas)
        }
    }
}

@Composable
private fun Pegangan(
    modifier: Modifier,
    kiri: Boolean,
    onMulai: () -> Unit,
    onAkhir: () -> Unit,
    onPangkas: (Boolean, Float) -> Unit,
) {
    val kerapatan = LocalDensity.current.density
    val pangkas by rememberUpdatedState(onPangkas)
    val mulai by rememberUpdatedState(onMulai)
    val akhir by rememberUpdatedState(onAkhir)
    Box(
        modifier
            .width(16.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(if (kiri) 8.dp else 0.dp, if (kiri) 0.dp else 8.dp, if (kiri) 0.dp else 8.dp, if (kiri) 8.dp else 0.dp))
            .background(Color.White)
            .pointerInput(kiri) {
                detectHorizontalDragGestures(
                    onDragStart = { mulai() },
                    onDragEnd = { akhir() },
                    onDragCancel = { akhir() },
                ) { change, dx ->
                    change.consume()
                    pangkas(kiri, dx / kerapatan)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(3.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1A1A1A)))
    }
}

@Composable
private fun Lencana(ikon: String, teks: String?) {
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ik(ikon, 12.dp, Color.White)
        if (teks != null) {
            Spacer(Modifier.width(2.dp))
            T(teks, 10, FontWeight.ExtraBold, Color.White)
        }
    }
}

@Composable
private fun PitaBingkai(k: Klip, lebar: Dp, pps: Float) {
    val ctx = LocalContext.current
    val uri = remember(k.uri) { Uri.parse(k.uri) }
    val n = ceil(lebar.value / 44f).toInt().coerceIn(1, 40)
    val lebarUbin = lebar / n
    Row(Modifier.fillMaxSize()) {
        repeat(n) { j ->
            val tampil = (j + 0.5f) * lebarUbin.value / pps * 1000f
            val media = if (k.foto) 0L else (k.mulaiMs + tampil * k.kecepatan).toLong()
            // dibulatkan ke 500 ms supaya gambar bisa dipakai ulang dari cache
            val bulat = (media / 500L) * 500L
            val req = remember(k.uri, bulat) {
                ImageRequest.Builder(ctx)
                    .data(uri)
                    .apply { if (!k.foto) videoFrameMillis(bulat) }
                    .size(160)
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.width(lebarUbin).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun BarisSuara(k: Klip, pps: Float) {
    val lebar = (k.tampilMs / 1000f * pps).dp
    Box(Modifier.width(lebar).height(22.dp).padding(horizontal = 1.dp)) {
        if (!k.foto) {
            val bisu = k.volume <= 0.001f
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (bisu) Warna.P1 else Color(0xFF1B2A33)),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (lebar > 70.dp) {
                    Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ik(if (bisu) "mute" else "vol", 12.dp, if (bisu) Warna.Teks3 else Warna.Biru)
                        Spacer(Modifier.width(4.dp))
                        T(if (bisu) "Bisu" else "${(k.volume * 100).roundToInt()}%", 10, FontWeight.SemiBold,
                            if (bisu) Warna.Teks3 else Warna.Biru)
                    }
                }
            }
        }
    }
}

fun formatKecepatan(s: Float): String {
    val r = (s * 10).roundToInt() / 10f
    return if (r == r.toInt().toFloat()) "${r.toInt()}x" else "${r}x"
}
