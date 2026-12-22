package id.racik.editor.editor

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import id.racik.editor.data.Galeri
import id.racik.editor.media.Balik
import id.racik.editor.media.EfekSuara
import id.racik.editor.media.GambarSampul
import id.racik.editor.media.GambarStiker
import id.racik.editor.media.NilaiWarna
import id.racik.editor.model.BentukOverlay
import id.racik.editor.model.Filter
import id.racik.editor.model.JenisStiker
import id.racik.editor.model.JenisSuara
import id.racik.editor.model.KURVA
import id.racik.editor.model.Klip
import id.racik.editor.model.LapisSuara
import id.racik.editor.model.Potong
import id.racik.editor.model.Sampul
import id.racik.editor.model.Sesuaian
import id.racik.editor.model.TEMPLATE_TEKS
import id.racik.editor.model.Transisi
import id.racik.editor.model.ZoomKlip
import id.racik.editor.model.kecepatanKurva
import id.racik.editor.model.nilaiKurva
import id.racik.editor.ui.Ik
import id.racik.editor.ui.Inter
import id.racik.editor.ui.T
import id.racik.editor.ui.TombolUtama
import id.racik.editor.ui.Warna
import id.racik.editor.ui.formatWaktu
import java.io.File
import kotlin.math.roundToInt

/** Matriks warna perkiraan untuk pratinjau (efek sebenarnya dibuat shader saat ekspor). */
fun matriksWarna(k: Klip): android.graphics.ColorMatrix? {
    val n = NilaiWarna.dari(k)
    if (n.netral) return null
    val m = android.graphics.ColorMatrix()
    val sat = android.graphics.ColorMatrix().apply { setSaturation((1f + n.saturasi).coerceAtLeast(0f)) }
    m.postConcat(sat)
    val c = 1f + n.kontras
    val geser = (0.5f * (1 - c) + n.terang + n.bayangan * 0.08f) * 255f
    m.postConcat(android.graphics.ColorMatrix(floatArrayOf(
        c, 0f, 0f, 0f, geser + n.suhu * 0.08f * 255f,
        0f, c, 0f, 0f, geser,
        0f, 0f, c, 0f, geser - n.suhu * 0.08f * 255f,
        0f, 0f, 0f, 1f, 0f,
    )))
    if (n.kuatRona > 0f) {
        val a = n.kuatRona
        fun f(x: Float) = 1f - a + a * x * 1.6f
        m.postConcat(android.graphics.ColorMatrix().apply { setScale(f(n.rona[0]), f(n.rona[1]), f(n.rona[2]), 1f) })
    }
    return m
}

private fun filterCompose(k: Klip): ColorFilter? = matriksWarna(k)?.let {
    ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(it.array))
}

@Composable
internal fun BarisGeser(label: String, nilai: Float, rentang: ClosedFloatingPointRange<Float>, teks: String, onUbah: (Float) -> Unit, onSelesai: () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(label, 12, FontWeight.SemiBold, Warna.Teks2, modifier = Modifier.width(86.dp))
        Slider(
            value = nilai, onValueChange = onUbah, onValueChangeFinished = onSelesai, valueRange = rentang,
            colors = warnaSlider(), modifier = Modifier.weight(1f).padding(horizontal = 6.dp).height(34.dp),
        )
        T(teks, 12, FontWeight.Bold, modifier = Modifier.width(40.dp))
    }
}

private fun persen(v: Float) = (v * 100).roundToInt().let { if (it > 0) "+$it" else "$it" }

@Composable
internal fun Ubin(label: String, dipilih: Boolean, lebar: Int = 64, onClick: () -> Unit, isi: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width((lebar + 6).dp)) {
        Box(
            Modifier.size(lebar.dp).clip(RoundedCornerShape(12.dp)).background(Warna.P2)
                .border(2.dp, if (dipilih) Warna.Aksen else Color.Transparent, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { isi() }
        Spacer(Modifier.height(4.dp))
        T(label, 10, if (dipilih) FontWeight.Bold else FontWeight.SemiBold, if (dipilih) Warna.Teks else Warna.Teks2)
    }
}

// ---------------- filter dan warna ----------------

@Composable
fun PanelFilter(state: EditorState, k: Klip, onTutup: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    KerangkaPanel("Filter", if (k.filter != Filter.ASLI) k.filter.label else null, onTutup) {
        Tab(listOf("Filter", "Sesuaikan"), tab) { tab = it }
        Spacer(Modifier.height(10.dp))
        if (tab == 0) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Filter.entries.forEach { f ->
                    Ubin(f.label, k.filter == f, onClick = { state.ubahTampilan(k.id) { it.copy(filter = f, kuatFilter = if (f == it.filter) it.kuatFilter else 1f) } }) {
                        AsyncImage(
                            model = Uri.parse(k.uri), contentDescription = null, contentScale = ContentScale.Crop,
                            colorFilter = filterCompose(k.copy(filter = f, kuatFilter = 1f, atur = Sesuaian())),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (k.filter != Filter.ASLI) {
                BarisGeser("Kekuatan", k.kuatFilter, 0f..1f, "${(k.kuatFilter * 100).roundToInt()}", { v ->
                    state.mulaiSesi(); state.ubahTampilan(k.id) { it.copy(kuatFilter = v) }
                }, { state.akhiriSesi() })
            }
        } else {
            val a = k.atur
            fun ubah(f: (Sesuaian) -> Sesuaian) { state.mulaiSesi(); state.ubahTampilan(k.id) { it.copy(atur = f(it.atur)) } }
            Column(Modifier.height(190.dp).verticalScrollKecil()) {
                BarisGeser("Kecerahan", a.kecerahan, -1f..1f, persen(a.kecerahan), { v -> ubah { it.copy(kecerahan = v) } }, { state.akhiriSesi() })
                BarisGeser("Kontras", a.kontras, -1f..1f, persen(a.kontras), { v -> ubah { it.copy(kontras = v) } }, { state.akhiriSesi() })
                BarisGeser("Saturasi", a.saturasi, -1f..1f, persen(a.saturasi), { v -> ubah { it.copy(saturasi = v) } }, { state.akhiriSesi() })
                BarisGeser("Suhu warna", a.suhu, -1f..1f, persen(a.suhu), { v -> ubah { it.copy(suhu = v) } }, { state.akhiriSesi() })
                BarisGeser("Bayangan", a.bayangan, -1f..1f, persen(a.bayangan), { v -> ubah { it.copy(bayangan = v) } }, { state.akhiriSesi() })
                BarisGeser("Ketajaman", a.ketajaman, 0f..1f, persen(a.ketajaman), { v -> ubah { it.copy(ketajaman = v) } }, { state.akhiriSesi() })
            }
            if (!a.kosong) ChipKecil("Atur ulang", false) { state.ubahTampilan(k.id) { it.copy(atur = Sesuaian()) } }
        }
        Spacer(Modifier.height(8.dp))
        ChipKecil("Pakai ke semua klip", false) { state.tampilanKeSemua(k) }
    }
}

@Composable
internal fun Modifier.verticalScrollKecil(): Modifier = this.verticalScroll(rememberScrollState())

// ---------------- transisi ----------------

private fun ikonTransisi(t: Transisi) = when (t) {
    Transisi.TANPA -> "x"
    Transisi.PUDAR -> "layers"
    Transisi.HITAM -> "pause"
    Transisi.KEDIP -> "wand"
    Transisi.GESER_KIRI -> "left"
    Transisi.GESER_ATAS -> "share"
    Transisi.ZOOM -> "zoom"
    Transisi.PUTAR -> "rotate"
}

@Composable
fun PanelTransisi(state: EditorState, k: Klip, onTutup: () -> Unit) {
    val i = state.proyek.klip.indexOfFirst { it.id == k.id }
    KerangkaPanel("Transisi", if (k.transisi != Transisi.TANPA) k.transisi.label else null, onTutup) {
        if (i <= 0) {
            T("Transisi ada di sambungan antar klip. Pilih klip kedua atau sesudahnya, atau ketuk tanda sambungan di timeline.", 13, FontWeight.Medium, Warna.Teks2, baris = 3)
            return@KerangkaPanel
        }
        T("Di antara klip $i dan ${i + 1}", 12, FontWeight.Medium, Warna.Teks2)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Transisi.entries.forEach { t ->
                Ubin(t.label, k.transisi == t, onClick = { state.aturTransisi(k.id, t, k.transisiMs) }) {
                    Ik(ikonTransisi(t), 26.dp, if (k.transisi == t) Warna.Aksen else Warna.Teks)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BarisGeser("Lama", k.transisiMs / 1000f, 0.2f..1.5f, "%.1fs".format(k.transisiMs / 1000f), { v ->
            state.mulaiSesi(); state.ubahKlip(k.id) { it.copy(transisiMs = (v * 1000).toLong()) }
        }, { state.akhiriSesi() })
        Spacer(Modifier.height(6.dp))
        ChipKecil("Pakai ke semua sambungan", false) { state.transisiKeSemua(k.transisi, k.transisiMs) }
    }
}

// ---------------- stiker ----------------

@Composable
fun PanelStiker(state: EditorState, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    val grup = listOf("Semua") + JenisStiker.entries.filter { it != JenisStiker.GAMBAR }.map { it.grup }.distinct()
    var tab by remember { mutableIntStateOf(0) }
    val ambil = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            state.tambahStiker(JenisStiker.GAMBAR, uri.toString())
        }
    }
    val st = state.proyek.stiker.firstOrNull { it.id == state.stikerDipilih }
    KerangkaPanel("Stiker", st?.jenis?.label, onTutup) {
        if (st != null) {
            BarisGeser("Ukuran", st.ukuran, 0.08f..0.9f, "${(st.ukuran * 100).roundToInt()}", { v ->
                state.mulaiSesi(); state.ubahStiker(st.id) { it.copy(ukuran = v) }
            }, { state.akhiriSesi() })
            BarisGeser("Putar", st.putar, -180f..180f, "${st.putar.roundToInt()}°", { v ->
                state.mulaiSesi(); state.ubahStiker(st.id) { it.copy(putar = v) }
            }, { state.akhiriSesi() })
            val dur = state.proyek.durasiMs
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Saklar("Bergoyang", st.goyang) { b -> state.ubahStiker(st.id) { it.copy(goyang = b) } }
                ChipKecil("3 detik", st.akhirMs - st.mulaiMs == 3000L) { state.ubahStiker(st.id) { it.copy(akhirMs = (it.mulaiMs + 3000).coerceAtMost(dur)) } }
                ChipKecil("Sampai akhir", st.akhirMs >= dur) { state.ubahStiker(st.id) { it.copy(akhirMs = dur) } }
                ChipKecil("Hapus", false) { state.hapusStiker(st.id) }
                ChipKecil("Stiker lain", false) { state.stikerDipilih = null }
            }
            T("Seret stiker di video untuk memindahkannya.", 11, FontWeight.Medium, Warna.Teks3)
            return@KerangkaPanel
        }
        Tab(grup, tab) { tab = it }
        Spacer(Modifier.height(8.dp))
        val daftar = JenisStiker.entries.filter { it != JenisStiker.GAMBAR && (tab == 0 || it.grup == grup[tab]) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            daftar.forEach { j ->
                Ubin(j.label, false, onClick = { state.tambahStiker(j) }) {
                    Canvas(Modifier.size(50.dp)) {
                        drawIntoCanvas { c -> GambarStiker.contoh(c.nativeCanvas, size.width, j) }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ChipKecil("Stiker dari foto sendiri (PNG)", false) { ambil.launch(arrayOf("image/*")) }
    }
}

// ---------------- overlay ----------------

@Composable
fun PanelOverlay(state: EditorState, onTambah: () -> Unit, onTutup: () -> Unit) {
    val o = state.proyek.overlay.firstOrNull { it.id == state.overlayDipilih }
    KerangkaPanel("Overlay", null, onTutup) {
        if (o == null) {
            T("Video atau foto di atas video utama, misalnya wajah reaksi di pojok.", 13, FontWeight.Medium, Warna.Teks2, baris = 2)
            Spacer(Modifier.height(10.dp))
            TombolUtama("Tambah overlay", Modifier.fillMaxWidth(), tinggi = 46.dp) { onTambah() }
            if (state.proyek.overlay.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.proyek.overlay.forEachIndexed { i, x -> ChipKecil("Overlay ${i + 1}", false) { state.overlayDipilih = x.id } }
                }
            }
            return@KerangkaPanel
        }
        T("Bentuk", 12, FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentukOverlay.entries.forEach { b -> ChipKecil(b.label, o.bentuk == b) { state.ubahOverlay(o.id) { it.copy(bentuk = b) } } }
        }
        Spacer(Modifier.height(4.dp))
        if (o.bentuk != BentukOverlay.PENUH) {
            BarisGeser("Ukuran", o.lebar, 0.15f..1f, "${(o.lebar * 100).roundToInt()}", { v ->
                state.mulaiSesi(); state.ubahOverlay(o.id) { it.copy(lebar = v) }
            }, { state.akhiriSesi() })
        }
        BarisGeser("Tembus", o.tembus, 0.1f..1f, "${(o.tembus * 100).roundToInt()}%", { v ->
            state.mulaiSesi(); state.ubahOverlay(o.id) { it.copy(tembus = v) }
        }, { state.akhiriSesi() })
        if (!o.foto) {
            BarisGeser("Suara", o.volume, 0f..1f, "${(o.volume * 100).roundToInt()}", { v ->
                state.mulaiSesi(); state.ubahOverlay(o.id) { it.copy(volume = v) }
            }, { state.akhiriSesi() })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            if (o.bentuk != BentukOverlay.PENUH) Saklar("Bingkai putih", o.bingkai) { b -> state.ubahOverlay(o.id) { it.copy(bingkai = b) } }
            ChipKecil("Hapus", false) { state.hapusOverlay(o.id) }
            ChipKecil("Tambah lagi", false) { onTambah() }
        }
        BagianOverlayTahap4(state, o)
        T("Seret overlay di video untuk memindahkannya.", 11, FontWeight.Medium, Warna.Teks3)
    }
}

// ---------------- alat klip ----------------

private class A(val ikon: String, val label: String, val aktif: Boolean, val aksi: () -> Unit)

private sealed interface Kerja {
    data class Jalan(val judul: String, val persen: Int) : Kerja
    data class Gagal(val pesan: String) : Kerja
}

@Composable
fun PanelAlat(state: EditorState, k: Klip, onJeda: () -> Unit, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    val handler = remember { Handler(Looper.getMainLooper()) }
    var kerja by remember { mutableStateOf<Kerja?>(null) }
    DisposableEffect(Unit) { onDispose { if (kerja is Kerja.Jalan) Balik.batalkan() } }

    fun balik() {
        if (k.foto) return
        if (k.balikDari != null) {
            // batal balik: kembali ke video asli
            val asli = Galeri.keKlip(ctx, Uri.parse(k.balikDari))
            if (asli != null) state.gantiKlip(k.id, k.copy(uri = asli.uri, durasiAsliMs = asli.durasiAsliMs, mulaiMs = 0, akhirMs = asli.durasiAsliMs, balikDari = null, nama = asli.nama))
            return
        }
        if (k.grupKurva != null) { kerja = Kerja.Gagal("Hapus kurva kecepatan dulu sebelum membalik video."); return }
        onJeda()
        kerja = Kerja.Jalan("Membalik video", 0)
        val app = ctx.applicationContext
        Thread {
            try {
                val baru = Balik.jalankan(app, k) { p -> handler.post { if (kerja is Kerja.Jalan) kerja = Kerja.Jalan("Membalik video", p) } }
                handler.post { state.gantiKlip(k.id, baru); kerja = null }
            } catch (e: Balik.Batal) {
                handler.post { kerja = null }
            } catch (e: Throwable) {
                handler.post { kerja = Kerja.Gagal("Video ini tidak bisa dibalik: ${e.message ?: e.javaClass.simpleName}") }
            }
        }.start()
    }

    fun bekukan() {
        onJeda()
        val app = ctx.applicationContext
        val p = state.proyek
        val t = state.waktuMs
        kerja = Kerja.Jalan("Mengambil bingkai", 50)
        Thread {
            val foto = buatFotoBeku(app, p, t)
            handler.post {
                if (foto == null) kerja = Kerja.Gagal("Bingkai tidak bisa diambil di titik ini.")
                else { state.sisipBeku(foto); kerja = null }
            }
        }.start()
    }

    KerangkaPanel("Alat klip", null, onTutup) {
        when (val kj = kerja) {
            is Kerja.Jalan -> {
                T(kj.judul, 14, FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { kj.persen / 100f }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = Warna.Aksen, trackColor = Warna.P3)
                Spacer(Modifier.height(8.dp))
                ChipKecil("Batal", false) { Balik.batalkan() }
                return@KerangkaPanel
            }
            is Kerja.Gagal -> { T(kj.pesan, 13, FontWeight.Medium, Warna.Aksen2, baris = 3); Spacer(Modifier.height(8.dp)) }
            null -> {}
        }
        val alat = listOf(
            A("zoom", "Zoom halus", k.zoom != ZoomKlip.TANPA) {
                val urut = ZoomKlip.entries
                val baru = urut[(urut.indexOf(k.zoom) + 1) % urut.size]
                state.ubahTampilan(k.id) { it.copy(zoom = baru) }
            },
            A("speed", "Kurva cepat", k.grupKurva != null) { if (k.foto) kerja = Kerja.Gagal("Kurva kecepatan hanya untuk video.") else state.panel = Panel.KURVA },
            A("crop", "Crop", !k.potong.kosong) { state.panel = Panel.POTONG },
            A("undo", if (k.balikDari != null) "Batal balik" else "Balik", k.balikDari != null) { if (k.foto) kerja = Kerja.Gagal("Foto tidak bisa dibalik.") else balik() },
            A("beku", "Bekukan", false) { bekukan() },
            A("flip", "Cermin", k.cermin) { state.ubahTampilan(k.id) { it.copy(cermin = !it.cermin) } },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            alat.forEach { a -> Ubin(a.label, a.aktif, onClick = a.aksi) { Ik(a.ikon, 26.dp, if (a.aktif) Warna.Aksen else Warna.Teks) } }
        }
        Spacer(Modifier.height(8.dp))
        T("Zoom halus: ${k.zoom.label} (ketuk lagi untuk ganti). Bekukan menyisipkan gambar diam 2 detik di garis putar.", 11, FontWeight.Medium, Warna.Teks3, baris = 3)
        BagianKlipTahap4(state, k, onJeda)
    }
}

/** Ambil bingkai di garis putar dan simpan sebagai foto (JPEG) untuk klip beku 2 detik. */
fun buatFotoBeku(ctx: android.content.Context, p: id.racik.editor.model.Proyek, t: Long): Klip? {
    var awal = 0L
    var bmp: Bitmap? = null
    for (k in p.klip) {
        if (t < awal + k.tampilMs || k == p.klip.last()) {
            val lokal = (t - awal).coerceIn(0, k.tampilMs)
            bmp = if (k.foto) id.racik.editor.media.CacheGambar.baca(ctx, Uri.parse(k.uri), 1920)
            else GambarSampul.bingkaiVideo(ctx, k.uri, (k.mulaiMs + (lokal * k.kecepatan).toLong()).coerceAtMost(k.akhirMs - 1) * 1000, 1920)
            break
        }
        awal += k.tampilMs
    }
    val b = bmp ?: return null
    val f = File(File(ctx.filesDir, "beku").apply { mkdirs() }, "beku_${System.currentTimeMillis()}.jpg")
    f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    return Klip(
        uri = Uri.fromFile(f).toString(), foto = true, mime = "image/jpeg", durasiAsliMs = 2000,
        mulaiMs = 0, akhirMs = 2000, lebar = b.width, tinggi = b.height, nama = "Beku",
    )
}

// ---------------- kurva kecepatan ----------------

@Composable
private fun GambarKurva(titik: List<Float>, warna: Color, modifier: Modifier) {
    Canvas(modifier) {
        val n = 40
        var lalu: Offset? = null
        for (i in 0..n) {
            val f = i.toFloat() / n
            val v = nilaiKurva(titik, f)
            val o = Offset(size.width * f, size.height * (1f - v))
            lalu?.let { drawLine(warna, it, o, strokeWidth = 2.2.dp.toPx()) }
            lalu = o
        }
    }
}

@Composable
fun PanelKurva(state: EditorState, k: Klip, onTutup: () -> Unit) {
    var kustom by remember { mutableStateOf(if (k.kurva == "Kustom") k.titikKurva else listOf(0.5f, 0.7f, 0.4f, 0.6f, 0.3f, 0.5f)) }
    val grup = state.proyek.klip.filter { k.grupKurva != null && it.grupKurva == k.grupKurva }
    val panjangSumber = if (grup.isEmpty()) k.panjangMs else grup.last().akhirMs - grup.first().mulaiMs
    val sekarang = if (grup.isEmpty()) k.tampilMs else grup.sumOf { it.tampilMs }
    KerangkaPanel("Kurva kecepatan", k.kurva, onTutup) {
        T("${formatWaktu(panjangSumber)} → ${formatWaktu(sekarang)}", 12, FontWeight.SemiBold, Warna.Teks2)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Ubin("Tanpa", k.grupKurva == null, onClick = { state.hapusKurva(k.id) }) { Ik("x", 22.dp) }
            KURVA.forEach { (nama, titik) ->
                Ubin(nama, k.kurva == nama, onClick = { state.pasangKurva(k.id, nama, titik) }) {
                    GambarKurva(titik, if (k.kurva == nama) Warna.Aksen else Warna.Teks2, Modifier.size(46.dp, 40.dp))
                }
            }
            Ubin("Kustom", k.kurva == "Kustom", onClick = { state.pasangKurva(k.id, "Kustom", kustom) }) {
                GambarKurva(kustom, if (k.kurva == "Kustom") Warna.Aksen else Warna.Teks2, Modifier.size(46.dp, 40.dp))
            }
        }
        if (k.kurva == "Kustom") {
            Spacer(Modifier.height(8.dp))
            T("Atur 6 titik (kiri = awal klip). Atas = cepat, bawah = lambat.", 11, FontWeight.Medium, Warna.Teks3)
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                kustom.forEachIndexed { i, v ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Slider(
                            value = v,
                            onValueChange = { nv -> kustom = kustom.toMutableList().also { it[i] = nv } },
                            onValueChangeFinished = { state.pasangKurva(k.id, "Kustom", kustom) },
                            colors = warnaSlider(),
                            modifier = Modifier.width(90.dp).height(40.dp).padding(top = 30.dp)
                                .graphicsPutar(),
                        )
                        Spacer(Modifier.height(32.dp))
                        T(id.racik.editor.editor.formatKecepatan(kecepatanKurva(v)), 10, FontWeight.Bold, Warna.Teks2)
                    }
                }
            }
        }
    }
}

private fun Modifier.graphicsPutar(): Modifier = this.graphicsLayer { rotationZ = -90f }

// ---------------- crop ----------------

@Composable
fun PanelPotong(state: EditorState, k: Klip, onTutup: () -> Unit) {
    val c = k.potong
    fun atur(f: (Potong) -> Potong) { state.mulaiSesi(); state.ubahTampilan(k.id) { it.copy(potong = f(it.potong)) } }
    KerangkaPanel("Crop", null, onTutup) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            ChipKecil("Asli", c.kosong) { state.ubahTampilan(k.id) { it.copy(potong = Potong()) } }
            fun tengah(rasio: Float): Potong {
                val r = k.lebar.toFloat() / k.tinggi.coerceAtLeast(1)
                return if (r > rasio) { val s = (1f - rasio / r) / 2f; Potong(s, 0f, s, 0f) } else { val s = (1f - r / rasio) / 2f; Potong(0f, s, 0f, s) }
            }
            ChipKecil("9:16", false) { state.ubahTampilan(k.id) { it.copy(potong = tengah(9f / 16f)) } }
            ChipKecil("1:1", false) { state.ubahTampilan(k.id) { it.copy(potong = tengah(1f)) } }
            ChipKecil("4:5", false) { state.ubahTampilan(k.id) { it.copy(potong = tengah(4f / 5f)) } }
            ChipKecil("16:9", false) { state.ubahTampilan(k.id) { it.copy(potong = tengah(16f / 9f)) } }
        }
        Spacer(Modifier.height(6.dp))
        BarisGeser("Kiri", c.kiri, 0f..0.45f, persen(c.kiri).removePrefix("+"), { v -> atur { it.copy(kiri = v) } }, { state.akhiriSesi() })
        BarisGeser("Kanan", c.kanan, 0f..0.45f, persen(c.kanan).removePrefix("+"), { v -> atur { it.copy(kanan = v) } }, { state.akhiriSesi() })
        BarisGeser("Atas", c.atas, 0f..0.45f, persen(c.atas).removePrefix("+"), { v -> atur { it.copy(atas = v) } }, { state.akhiriSesi() })
        BarisGeser("Bawah", c.bawah, 0f..0.45f, persen(c.bawah).removePrefix("+"), { v -> atur { it.copy(bawah = v) } }, { state.akhiriSesi() })
    }
}

// ---------------- rekam suara ----------------

@Composable
fun PanelRekam(state: EditorState, onPutar: (Boolean) -> Unit, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    var perekam by remember { mutableStateOf<MediaRecorder?>(null) }
    var berkas by remember { mutableStateOf<File?>(null) }
    var mulaiTimeline by remember { mutableLongStateOf(0L) }
    var mulaiJam by remember { mutableLongStateOf(0L) }
    var lama by remember { mutableLongStateOf(0L) }
    var pesan by remember { mutableStateOf<String?>(null) }
    val izin = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) pesan = "Izin mikrofon dibutuhkan untuk merekam suara."
    }

    fun berhenti(simpan: Boolean) {
        val r = perekam ?: return
        perekam = null
        onPutar(false)
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val f = berkas
        val ms = System.currentTimeMillis() - mulaiJam
        if (simpan && ok && f != null && ms > 300) {
            val n = state.proyek.suara.count { it.jenis == JenisSuara.REKAMAN } + 1
            state.tambahSuara(LapisSuara(uri = Uri.fromFile(f).toString(), nama = "Rekaman $n", jenis = JenisSuara.REKAMAN, mulaiMs = mulaiTimeline, panjangMs = ms))
        } else f?.delete()
    }

    fun mulai() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            izin.launch(Manifest.permission.RECORD_AUDIO); return
        }
        val f = File(File(ctx.filesDir, "rekaman").apply { mkdirs() }, "rekaman_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(128_000)
            r.setAudioChannels(1)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release(); pesan = "Mikrofon tidak bisa dipakai: ${e.message}"; return
        }
        berkas = f; perekam = r; pesan = null
        mulaiTimeline = state.waktuMs
        mulaiJam = System.currentTimeMillis()
        onPutar(true)
    }

    LaunchedEffect(perekam) {
        while (perekam != null) { lama = System.currentTimeMillis() - mulaiJam; kotlinx.coroutines.delay(100) }
    }
    DisposableEffect(Unit) { onDispose { berhenti(true) } }

    val terpilih = state.proyek.suara.firstOrNull { it.id == state.suaraDipilih && it.jenis == JenisSuara.REKAMAN }
    KerangkaPanel("Rekam suara", if (perekam != null) formatWaktu(lama) else null, onTutup) {
        pesan?.let { T(it, 13, FontWeight.Medium, Warna.Aksen2, baris = 2); Spacer(Modifier.height(6.dp)) }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(if (perekam != null) Color(0xFFEF4444) else Warna.P2)
                    .border(3.dp, Color(0xFFEF4444), CircleShape)
                    .clickable { if (perekam != null) berhenti(true) else mulai() },
                contentAlignment = Alignment.Center,
            ) {
                if (perekam != null) Box(Modifier.size(24.dp).clip(RoundedCornerShape(5.dp)).background(Color.White))
                else Ik("mic", 30.dp, Color(0xFFEF4444))
            }
            Spacer(Modifier.height(6.dp))
            T(if (perekam != null) "Ketuk untuk berhenti" else "Ketuk untuk mulai merekam di garis putar", 12, FontWeight.Medium, Warna.Teks2)
        }
        if (terpilih != null && perekam == null) {
            Spacer(Modifier.height(8.dp))
            BarisGeser(terpilih.nama, terpilih.volume, 0f..1.5f, "${(terpilih.volume * 100).roundToInt()}", { v ->
                state.mulaiSesi(); state.ubahSuara(terpilih.id) { it.copy(volume = v) }
            }, { state.akhiriSesi() })
            ChipKecil("Hapus ${terpilih.nama}", false) { state.hapusSuara(terpilih.id) }
        }
    }
}

// ---------------- efek suara ----------------

@Composable
fun PanelEfekSuara(state: EditorState, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    var pemutar by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { pemutar?.release() } }
    fun dengar(f: File) {
        pemutar?.release()
        pemutar = runCatching { MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() } }.getOrNull()
    }
    val terpilih = state.proyek.suara.firstOrNull { it.id == state.suaraDipilih && it.jenis == JenisSuara.EFEK }
    KerangkaPanel("Efek suara", terpilih?.nama, onTutup) {
        if (terpilih != null) {
            BarisGeser("Volume", terpilih.volume, 0f..1.5f, "${(terpilih.volume * 100).roundToInt()}", { v ->
                state.mulaiSesi(); state.ubahSuara(terpilih.id) { it.copy(volume = v) }
            }, { state.akhiriSesi() })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipKecil("Pindah ke garis putar", false) { state.ubahSuara(terpilih.id) { it.copy(mulaiMs = state.waktuMs) } }
                ChipKecil("Hapus", false) { state.hapusSuara(terpilih.id) }
                ChipKecil("Efek lain", false) { state.suaraDipilih = null }
            }
            return@KerangkaPanel
        }
        Column(Modifier.height(200.dp).verticalScrollKecil()) {
            EfekSuara.DAFTAR.forEach { e ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Warna.P2)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Warna.P3).clickable { dengar(EfekSuara.berkas(ctx, e)) }, contentAlignment = Alignment.Center) {
                        Ik("play", 16.dp)
                    }
                    Spacer(Modifier.width(10.dp))
                    T(e.nama, 13, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    T(formatWaktu(e.panjangMs), 11, FontWeight.Medium, Warna.Teks3)
                    Spacer(Modifier.width(10.dp))
                    ChipKecil("Pakai", false) {
                        val f = EfekSuara.berkas(ctx, e)
                        state.tambahSuara(LapisSuara(uri = Uri.fromFile(f).toString(), nama = e.nama, jenis = JenisSuara.EFEK, mulaiMs = state.waktuMs, panjangMs = e.panjangMs))
                    }
                }
            }
        }
    }
}

// ---------------- sampul ----------------

@Composable
fun PanelSampul(state: EditorState, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    val handler = remember { Handler(Looper.getMainLooper()) }
    val sp = state.proyek.sampul ?: Sampul(waktuMs = state.waktuMs)
    var judul by remember { mutableStateOf(sp.judul) }
    var gambar by remember { mutableStateOf<Bitmap?>(null) }
    var pesan by remember { mutableStateOf<String?>(null) }
    val ambil = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            state.aturSampul(sp.copy(uri = uri.toString()))
        }
    }
    val p = state.proyek
    LaunchedEffect(p.sampul, p.rasio, p.klip.size) {
        val proyek = state.proyek
        if (proyek.sampul == null) { gambar = null; return@LaunchedEffect }
        val app = ctx.applicationContext
        val (w, h) = proyek.ukuranHasil(540)
        Thread { val b = runCatching { GambarSampul.buat(app, proyek, w, h) }.getOrNull(); handler.post { gambar = b } }.start()
    }
    KerangkaPanel("Sampul", null, onTutup) {
        Row {
            Box(Modifier.width(76.dp).height(120.dp).clip(RoundedCornerShape(10.dp)).background(Warna.P2), contentAlignment = Alignment.Center) {
                val g = gambar
                if (g != null) Image(g.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                else T("Belum ada", 10, FontWeight.Medium, Warna.Teks3)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                ChipKecil("Pakai bingkai di garis putar", p.sampul != null && sp.uri.isBlank()) { state.aturSampul(sp.copy(uri = "", waktuMs = state.waktuMs, judul = judul)) }
                Spacer(Modifier.height(6.dp))
                ChipKecil("Dari galeri", sp.uri.isNotBlank()) { ambil.launch(arrayOf("image/*")) }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Warna.P2).padding(10.dp)) {
                    if (judul.isEmpty()) T("Tambah judul", 13, FontWeight.Medium, Warna.Teks3)
                    BasicTextField(
                        value = judul,
                        onValueChange = { judul = it; if (p.sampul != null) state.aturSampul(sp.copy(judul = it)) },
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = Inter, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(Warna.Aksen), singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TEMPLATE_TEKS.forEachIndexed { i, t -> ChipKecil(t.nama, sp.gaya == i) { state.aturSampul(sp.copy(gaya = i, judul = judul)) } }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Saklar("Tempel di awal video", sp.tempelDiAwal) { b -> state.aturSampul(sp.copy(tempelDiAwal = b, judul = judul)) }
            ChipKecil("Simpan sampul", false) {
                val proyek = state.proyek.copy(sampul = sp.copy(judul = judul))
                val app = ctx.applicationContext
                Thread {
                    val (w, h) = proyek.ukuranHasil()
                    val b = runCatching { GambarSampul.buat(app, proyek, w, h) }.getOrNull()
                    val ok = b != null && simpanGambarKeGaleri(app, b, proyek.nama)
                    handler.post { pesan = if (ok) "Sampul tersimpan di galeri (Pictures/BRINGAS)." else "Sampul gagal disimpan." }
                }.start()
            }
            if (p.sampul != null) ChipKecil("Hapus", false) { state.aturSampul(null) }
        }
        pesan?.let { Spacer(Modifier.height(6.dp)); T(it, 12, FontWeight.Medium, Warna.Teks2) }
    }
}

fun simpanGambarKeGaleri(ctx: android.content.Context, b: Bitmap, nama: String): Boolean = runCatching {
    val bersih = nama.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
    val berkas = "BRINGAS_sampul_${bersih}_${System.currentTimeMillis() % 100_000_000}.png"
    if (Build.VERSION.SDK_INT >= 29) {
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, berkas)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/BRINGAS")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        v.clear(); v.put(MediaStore.Images.Media.IS_PENDING, 0)
        ctx.contentResolver.update(uri, v, null, null)
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "BRINGAS").apply { mkdirs() }
        val f = File(dir, berkas)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        android.media.MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf("image/png"), null)
    }
    true
}.getOrDefault(false)
