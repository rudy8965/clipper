package id.racik.editor.editor

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.racik.editor.data.Galeri
import id.racik.editor.media.AmbilSuara
import id.racik.editor.media.ElevenLabs
import id.racik.editor.media.Gemini
import id.racik.editor.media.Ketukan
import id.racik.editor.media.Latar
import id.racik.editor.media.LatarBaru
import id.racik.editor.media.PotongTerbaik
import id.racik.editor.media.SuaraTeks
import id.racik.editor.model.GudangTemplate
import id.racik.editor.model.JenisStiker
import id.racik.editor.model.JenisSuara
import id.racik.editor.model.Klip
import id.racik.editor.model.LapisOverlay
import id.racik.editor.model.LapisSuara
import id.racik.editor.model.TemplateVideo
import id.racik.editor.ui.Inter
import id.racik.editor.ui.T
import id.racik.editor.ui.TombolUtama
import id.racik.editor.ui.Warna
import java.io.File
import java.util.Locale

/** Kerja panjang di latar belakang dengan kemajuan dan pesan galat. */
private class Kerja4 {
    var jalan by mutableStateOf<String?>(null)
    var persen by mutableIntStateOf(-1)
    var pesan by mutableStateOf<String?>(null)
    private val h = Handler(Looper.getMainLooper())

    fun mulai(judul: String, kerja: (lapor: (String, Int) -> Unit) -> (() -> Unit)) {
        if (jalan != null) return
        jalan = judul; persen = -1; pesan = null
        Thread {
            try {
                val selesai = kerja { j, p -> h.post { jalan = j; persen = p } }
                h.post { jalan = null; selesai() }
            } catch (e: Latar.Batal) {
                h.post { jalan = null }
            } catch (e: Throwable) {
                h.post { jalan = null; pesan = e.message ?: e.javaClass.simpleName }
            }
        }.start()
    }
}

@Composable
private fun TampilKerja(k: Kerja4, onBatal: (() -> Unit)? = null): Boolean {
    val j = k.jalan
    if (j != null) {
        T(j, 14, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (k.persen >= 0) LinearProgressIndicator(progress = { k.persen / 100f }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = Warna.Aksen, trackColor = Warna.P3)
        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = Warna.Aksen, trackColor = Warna.P3)
        if (onBatal != null) { Spacer(Modifier.height(8.dp)); ChipKecil("Batal", false) { onBatal() } }
        return true
    }
    k.pesan?.let { T(it, 13, FontWeight.Medium, Warna.Aksen2, baris = 4); Spacer(Modifier.height(8.dp)) }
    return false
}

@Composable
private fun Kolom(nilai: String, petunjuk: String, baris: Int = 1, onUbah: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Warna.P2).padding(10.dp)) {
        if (nilai.isEmpty()) T(petunjuk, 13, FontWeight.Medium, Warna.Teks3, baris = baris)
        BasicTextField(
            value = nilai, onValueChange = onUbah,
            textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = Inter, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(Warna.Aksen), singleLine = baris == 1, minLines = baris,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun lajurBaru(ctx: android.content.Context, f: File, nama: String, jenis: JenisSuara, mulai: Long): LapisSuara {
    val u = Uri.fromFile(f)
    val d = AmbilSuara.durasiMs(ctx, u).coerceAtLeast(300)
    return LapisSuara(uri = u.toString(), nama = nama, jenis = jenis, mulaiMs = mulai, panjangMs = d)
}

// ---------------- AI dan otomatis ----------------

@Composable
fun PanelAI(state: EditorState, onJeda: () -> Unit, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    val kerja = remember { Kerja4() }
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Suara teks", "Potong terbaik", "Ikut ketukan", "Tiru suara", "Terjemah", "Gambar AI", "Video AI")
    KerangkaPanel("AI dan otomatis", null, onTutup) {
        if (TampilKerja(kerja)) return@KerangkaPanel
        Tab(tabs, tab) { tab = it; kerja.pesan = null }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(max = 230.dp).verticalScrollKecil()) {
            when (tab) {
                0 -> TabSuaraTeks(state, kerja)
                1 -> TabPotongTerbaik(state, kerja, onJeda)
                2 -> TabKetukan(state, kerja)
                3 -> TabTiru(state, kerja)
                4 -> TabTerjemah(state, kerja)
                5 -> TabGambar(state, kerja)
                else -> TabVideo(state, kerja)
            }
        }
    }
}

@Composable
private fun TabSuaraTeks(state: EditorState, kerja: Kerja4) {
    val ctx = LocalContext.current
    var teks by remember { mutableStateOf("") }
    var mesin by remember { mutableIntStateOf(0) }
    var nada by remember { mutableStateOf(1f) }
    var laju by remember { mutableStateOf(1f) }
    var bahasa by remember { mutableStateOf("id") }
    var suara by remember { mutableStateOf<List<ElevenLabs.Suara>>(emptyList()) }
    var pilihSuara by remember { mutableStateOf<String?>(null) }
    Kolom(teks, "Tulis kalimat yang akan diucapkan", 3) { teks = it }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        if (state.proyek.subtitle.isNotEmpty()) ChipKecil("Ambil dari subtitle", false) { teks = state.proyek.subtitle.joinToString(" ") { it.teks } }
        ChipKecil("Suara HP (gratis)", mesin == 0) { mesin = 0 }
        ChipKecil("ElevenLabs", mesin == 1) { mesin = 1 }
    }
    Spacer(Modifier.height(6.dp))
    if (mesin == 0) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipKecil("Indonesia", bahasa == "id") { bahasa = "id" }
            ChipKecil("Inggris", bahasa == "en") { bahasa = "en" }
        }
        BarisGeser("Nada", nada, 0.5f..2f, "%.1f".format(nada), { nada = it })
        BarisGeser("Laju", laju, 0.5f..2f, "%.1f".format(laju), { laju = it })
    } else {
        if (suara.isEmpty()) ChipKecil("Muat daftar suara ElevenLabs", false) {
            kerja.mulai("Memuat suara") { _ -> val d = ElevenLabs.daftarSuara(ctx.applicationContext); { suara = d; pilihSuara = d.firstOrNull()?.id } }
        } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            suara.forEach { s -> ChipKecil(s.nama, pilihSuara == s.id) { pilihSuara = s.id } }
        }
    }
    Spacer(Modifier.height(8.dp))
    TombolUtama("Buat suara di garis putar", Modifier.fillMaxWidth(), tinggi = 44.dp, aktif = teks.isNotBlank() && (mesin == 0 || pilihSuara != null)) {
        val app = ctx.applicationContext
        val t = state.waktuMs
        val isi = teks
        kerja.mulai("Membuat suara") { _ ->
            val f = if (mesin == 0) SuaraTeks.buat(app, isi, if (bahasa == "id") Locale("id", "ID") else Locale.US, nada, laju)
            else ElevenLabs.bicara(app, isi, pilihSuara!!)
            val ls = lajurBaru(app, f, "Suara: " + isi.take(18), JenisSuara.SUARA_TEKS, t);
            { state.tambahSuara(ls) }
        }
    }
}

@Composable
private fun TabPotongTerbaik(state: EditorState, kerja: Kerja4, onJeda: () -> Unit) {
    val ctx = LocalContext.current
    T("Bagian yang paling ramai suaranya (bicara, tertawa, sorak) dipilih dan disusun jadi video pendek. Bisa diurungkan.", 12, FontWeight.Medium, Warna.Teks2, baris = 3)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15_000L to "15 detik", 30_000L to "30 detik", 60_000L to "60 detik").forEach { (ms, label) ->
            ChipKecil(label, false) {
                onJeda()
                val p = state.proyek
                val app = ctx.applicationContext
                kerja.mulai("Mencari bagian terbaik") { lapor ->
                    val hasil = PotongTerbaik.pilih(app, p, ms) { lapor("Mencari bagian terbaik", it) };
                    { if (hasil.isNotEmpty()) { state.ubah(state.proyek.copy(klip = hasil)); state.waktuMs = 0 } }
                }
            }
        }
    }
}

@Composable
private fun TabKetukan(state: EditorState, kerja: Kerja4) {
    val ctx = LocalContext.current
    val m = state.proyek.musik
    if (m == null) { T("Pasang musik dulu lewat tombol Musik, lalu kembali ke sini.", 13, FontWeight.Medium, Warna.Teks2, baris = 2); return }
    if (m.ketukan.isEmpty()) {
        T("Ketukan musik dicari otomatis, lalu pergantian klip dipotong tepat di ketukan.", 12, FontWeight.Medium, Warna.Teks2, baris = 2)
        Spacer(Modifier.height(8.dp))
        TombolUtama("Cari ketukan musik", Modifier.fillMaxWidth(), tinggi = 44.dp) {
            val app = ctx.applicationContext
            kerja.mulai("Mendengarkan musik") { _ ->
                val k = Ketukan.cari(app, m.uri, m.durasiMs);
                { if (k.isEmpty()) kerja.pesan = "Ketukan tidak terdengar jelas di musik ini." else state.aturMusik(m.copy(ketukan = k)) }
            }
        }
        return
    }
    val jarak = if (m.ketukan.size > 1) (m.ketukan.last() - m.ketukan.first()) / (m.ketukan.size - 1) else 0
    T("${m.ketukan.size} ketukan, sekitar ${if (jarak > 0) 60_000 / jarak else 0} ketukan per menit", 13, FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    T("Ganti klip setiap:", 12, FontWeight.SemiBold, Warna.Teks2)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 2, 4, 8).forEach { n -> ChipKecil("$n ketukan", false) { state.ubah(Ketukan.potongKlip(state.proyek, m.ketukan, n)) } }
    }
    Spacer(Modifier.height(6.dp))
    ChipKecil("Cari ulang", false) { state.aturMusik(m.copy(ketukan = emptyList())) }
}

@Composable
private fun TabTiru(state: EditorState, kerja: Kerja4) {
    val ctx = LocalContext.current
    var nama by remember { mutableStateOf("Suaraku") }
    val k = state.klipDipilih ?: state.proyek.klip.firstOrNull { !it.foto }
    T("Suara dari klip yang dipilih (sebaiknya 30 detik atau lebih, satu orang, tanpa musik) dikirim ke ElevenLabs untuk ditiru. Hasilnya muncul di daftar suara ElevenLabs di tab Suara teks. Fitur ini butuh paket berbayar ElevenLabs.", 12, FontWeight.Medium, Warna.Teks2, baris = 5)
    Spacer(Modifier.height(6.dp))
    Kolom(nama, "Nama suara") { nama = it }
    Spacer(Modifier.height(8.dp))
    TombolUtama("Tiru suara dari klip ini", Modifier.fillMaxWidth(), tinggi = 44.dp, aktif = k != null && !k.foto && nama.isNotBlank()) {
        val app = ctx.applicationContext
        val kk = k!!
        val n = nama
        kerja.mulai("Mengirim suara ke ElevenLabs") { _ ->
            val f = AmbilSuara.potong(app, kk.uri, kk.mulaiMs, minOf(kk.akhirMs, kk.mulaiMs + 120_000))
            ElevenLabs.tiru(app, n, f)
            f.delete();
            { kerja.pesan = "Suara \"$n\" sudah siap. Pakai di tab Suara teks, pilihan ElevenLabs." }
        }
    }
}

@Composable
private fun TabTerjemah(state: EditorState, kerja: Kerja4) {
    val ctx = LocalContext.current
    var bahasa by remember { mutableStateOf("en") }
    val k = state.klipDipilih ?: state.proyek.klip.firstOrNull { !it.foto }
    T("Suara klip yang dipilih diterjemahkan oleh ElevenLabs dengan suara mirip aslinya. Suara asli klip dibisukan dan suara terjemahan dipasang di tempat yang sama. Gerak bibir tidak ikut berubah.", 12, FontWeight.Medium, Warna.Teks2, baris = 4)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        listOf("en" to "Inggris", "id" to "Indonesia", "ms" to "Melayu", "ja" to "Jepang", "ko" to "Korea", "zh" to "Mandarin", "ar" to "Arab", "es" to "Spanyol", "hi" to "Hindi")
            .forEach { (kode, label) -> ChipKecil(label, bahasa == kode) { bahasa = kode } }
    }
    Spacer(Modifier.height(8.dp))
    TombolUtama("Terjemahkan suara klip ini", Modifier.fillMaxWidth(), tinggi = 44.dp, aktif = k != null && !k.foto) {
        val app = ctx.applicationContext
        val kk = k!!
        val idx = state.proyek.klip.indexOfFirst { it.id == kk.id }
        val awal = state.awalKlip(idx.coerceAtLeast(0))
        val b = bahasa
        kerja.mulai("Mengirim suara ke ElevenLabs") { lapor ->
            val f = AmbilSuara.potong(app, kk.uri, kk.mulaiMs, kk.akhirMs)
            val hasil = ElevenLabs.terjemah(app, f, b) { lapor(it, -1) }
            f.delete()
            val ls = lajurBaru(app, hasil, "Terjemah ${b.uppercase()}", JenisSuara.TERJEMAH, awal);
            {
                state.ubah(state.proyek.copy(klip = state.proyek.klip.map { if (it.id == kk.id) it.copy(volume = 0f) else it }, suara = state.proyek.suara + ls))
            }
        }
    }
}

@Composable
private fun PilihRasio(rasio: String, onPilih: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("9:16", "1:1", "16:9").forEach { r -> ChipKecil(r, rasio == r) { onPilih(r) } }
    }
}

@Composable
private fun TabGambar(state: EditorState, kerja: Kerja4) {
    val ctx = LocalContext.current
    var perintah by remember { mutableStateOf("") }
    var rasio by remember { mutableStateOf("9:16") }
    var hasil by remember { mutableStateOf<File?>(null) }
    Kolom(perintah, "Ceritakan gambar yang kamu mau, misalnya: pantai saat senja dengan perahu nelayan", 3) { perintah = it }
    Spacer(Modifier.height(6.dp))
    PilihRasio(rasio) { rasio = it }
    Spacer(Modifier.height(8.dp))
    val h = hasil
    if (h != null) {
        T("Gambar sudah jadi.", 13, FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipKecil("Tambah sebagai klip", false) {
                Galeri.keKlip(ctx, Uri.fromFile(h))?.let { state.tambahKlip(listOf(it)) }; hasil = null
            }
            ChipKecil("Tambah sebagai stiker", false) { state.tambahStiker(JenisStiker.GAMBAR, Uri.fromFile(h).toString()); hasil = null }
        }
        Spacer(Modifier.height(6.dp))
    }
    TombolUtama("Buat gambar dengan Gemini", Modifier.fillMaxWidth(), tinggi = 44.dp, aktif = perintah.isNotBlank()) {
        val app = ctx.applicationContext
        val p = perintah; val r = rasio
        kerja.mulai("Gemini sedang menggambar") { _ -> val f = Gemini.gambar(app, p, r); { hasil = f } }
    }
}

@Composable
private fun TabVideo(state: EditorState, kerja: Kerja4) {
    val ctx = LocalContext.current
    var perintah by remember { mutableStateOf("") }
    var rasio by remember { mutableStateOf("9:16") }
    Kolom(perintah, "Ceritakan video yang kamu mau, misalnya: kucing oranye berlari di sawah pagi hari", 3) { perintah = it }
    Spacer(Modifier.height(6.dp))
    PilihRasio(rasio) { rasio = it }
    Spacer(Modifier.height(6.dp))
    T("Pembuatan video bisa beberapa menit dan memakai kuota berbayar Gemini.", 11, FontWeight.Medium, Warna.Teks3, baris = 2)
    Spacer(Modifier.height(8.dp))
    TombolUtama("Buat video dengan Gemini", Modifier.fillMaxWidth(), tinggi = 44.dp, aktif = perintah.isNotBlank()) {
        val app = ctx.applicationContext
        val p = perintah; val r = rasio
        kerja.mulai("Gemini sedang membuat video") { lapor ->
            val f = Gemini.video(app, p, r) { lapor(it, -1) }
            val k = Galeri.keKlip(app, Uri.fromFile(f)) ?: throw IllegalStateException("Video dari Gemini tidak bisa dibaca.");
            { state.tambahKlip(listOf(k)) }
        }
    }
}

// ---------------- template video ----------------

@Composable
fun PanelTemplate(state: EditorState, onTutup: () -> Unit) {
    val ctx = LocalContext.current
    var milik by remember { mutableStateOf(GudangTemplate.semua(ctx)) }
    var nama by remember { mutableStateOf("") }
    var pesan by remember { mutableStateOf<String?>(null) }
    KerangkaPanel("Template video", null, onTutup) {
        T("Ketuk template untuk memasang filter, transisi, zoom, judul, gaya subtitle, stiker dan sampul sekaligus. Bisa diurungkan.", 12, FontWeight.Medium, Warna.Teks2, baris = 3)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(max = 200.dp).verticalScrollKecil(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (TemplateVideo.BAWAAN + milik).forEach { t ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Warna.P2)
                        .clickable { state.ubah(t.pasang(state.proyek)); pesan = "Template \"${t.nama}\" dipasang." }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        T(t.nama, 14, FontWeight.Bold)
                        T(t.keterangan.ifBlank { "Template buatanmu" }, 11, FontWeight.Medium, Warna.Teks2)
                    }
                    if (!t.bawaan) ChipKecil("Hapus", false) { GudangTemplate.hapus(ctx, t.id); milik = GudangTemplate.semua(ctx) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Kolom(nama, "Nama template baru") { nama = it } }
            Spacer(Modifier.width(8.dp))
            ChipKecil("Simpan gaya ini", false) {
                if (nama.isNotBlank()) {
                    GudangTemplate.simpan(ctx, TemplateVideo.dariProyek(nama.trim(), state.proyek))
                    milik = GudangTemplate.semua(ctx); pesan = "Template \"${nama.trim()}\" tersimpan."; nama = ""
                }
            }
        }
        pesan?.let { Spacer(Modifier.height(6.dp)); T(it, 12, FontWeight.Medium, Warna.Teks2) }
    }
}

// ---------------- tambahan alat klip dan overlay ----------------

/** Hapus latar orang + kurangi bising, dipasang di panel Edit klip. */
@Composable
fun BagianKlipTahap4(state: EditorState, k: Klip, onJeda: () -> Unit) {
    val ctx = LocalContext.current
    val kerja = remember { Kerja4() }
    var latar by remember { mutableStateOf(LatarBaru.BURAM) }
    var gambar by remember { mutableStateOf<String?>(null) }
    val ambil = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            gambar = u.toString(); latar = LatarBaru.GAMBAR
        }
    }
    if (TampilKerja(kerja) { Latar.batalkan() }) return
    if (!k.foto) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Saklar("Kurangi bising", k.kurangiBising) { b -> state.ubahTampilan(k.id) { it.copy(kurangiBising = b) } }
        }
        Spacer(Modifier.height(8.dp))
        T("Hapus latar orang", 12, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            LatarBaru.entries.forEach { l -> ChipKecil(l.label, latar == l) { if (l == LatarBaru.GAMBAR) ambil.launch(arrayOf("image/*")) else latar = l } }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipKecil(if (k.latarDari != null) "Ganti latar lagi" else "Hapus latar", false) {
                if (k.grupKurva != null) { kerja.pesan = "Hapus kurva kecepatan dulu."; return@ChipKecil }
                onJeda()
                val app = ctx.applicationContext
                val sumber = if (k.latarDari != null) k.copy(uri = k.latarDari, latarDari = null) else k
                val l = latar; val g = gambar
                kerja.mulai("Memisahkan orang dari latar") { lapor ->
                    val baru = Latar.jalankan(app, sumber, l, g) { lapor("Memisahkan orang dari latar", it) };
                    { state.gantiKlip(k.id, baru.copy(latarDari = k.latarDari ?: k.uri)) }
                }
            }
            if (k.latarDari != null) ChipKecil("Kembalikan latar asli", false) {
                val asli = Galeri.keKlip(ctx, Uri.parse(k.latarDari))
                if (asli != null) state.gantiKlip(k.id, k.copy(uri = asli.uri, durasiAsliMs = asli.durasiAsliMs, mulaiMs = 0, akhirMs = asli.durasiAsliMs, lebar = asli.lebar, tinggi = asli.tinggi, latarDari = null, nama = asli.nama))
            }
        }
    }
}

/** Green screen dan hapus latar untuk overlay. */
@Composable
fun BagianOverlayTahap4(state: EditorState, o: LapisOverlay) {
    val ctx = LocalContext.current
    val kerja = remember { Kerja4() }
    if (TampilKerja(kerja) { Latar.batalkan() }) return
    Spacer(Modifier.height(6.dp))
    T("Green screen", 12, FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        ChipKecil("Mati", o.kunciWarna == 0) { state.ubahOverlay(o.id) { it.copy(kunciWarna = 0) } }
        ChipKecil("Hijau", o.kunciWarna == 0xFF00FF00.toInt()) { state.ubahOverlay(o.id) { it.copy(kunciWarna = 0xFF00FF00.toInt()) } }
        ChipKecil("Biru", o.kunciWarna == 0xFF0000FF.toInt()) { state.ubahOverlay(o.id) { it.copy(kunciWarna = 0xFF0000FF.toInt()) } }
        if (!o.foto) ChipKecil("Hapus latar orang", false) {
            val app = ctx.applicationContext
            val k = Klip(uri = o.uri, foto = false, mime = "video/mp4", durasiAsliMs = o.durasiAsliMs, mulaiMs = o.sumberMulaiMs,
                akhirMs = minOf(o.durasiAsliMs, o.sumberMulaiMs + (o.akhirMs - o.mulaiMs)).coerceAtLeast(o.sumberMulaiMs + 100), lebar = o.lebarAsli, tinggi = o.tinggiAsli)
            kerja.mulai("Memisahkan orang dari latar") { lapor ->
                val baru = Latar.jalankan(app, k, LatarBaru.HIJAU, null) { lapor("Memisahkan orang dari latar", it) };
                {
                    state.ubahOverlay(o.id) {
                        it.copy(uri = baru.uri, sumberMulaiMs = 0, durasiAsliMs = baru.durasiAsliMs, lebarAsli = baru.lebar, tinggiAsli = baru.tinggi,
                            kunciWarna = 0xFF00FF00.toInt(), bentuk = id.racik.editor.model.BentukOverlay.PENUH, bingkai = false)
                    }
                }
            }
        }
    }
    if (o.kunciWarna != 0) {
        BarisGeser("Kekuatan", o.kunciKuat, 0f..1f, "${(o.kunciKuat * 100).toInt()}", { v ->
            state.mulaiSesi(); state.ubahOverlay(o.id) { it.copy(kunciKuat = v) }
        }, { state.akhiriSesi() })
    }
}
