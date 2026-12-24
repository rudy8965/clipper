package id.studiovo.app

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

enum class Status { BELUM, PROSES, JADI, GAGAL }

data class Baris(
    val tokoh: String,
    val teks: String,
    val status: Status = Status.BELUM,
    val berkas: String? = null,
    val durasi: Double = 0.0,
    val galat: String? = null,
    val versi: Int = 0,
)

class VoModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val atur = app.getSharedPreferences("pengaturan", Context.MODE_PRIVATE)
    private val folder = File(app.filesDir, "vo").apply { mkdirs() }
    private val folderPotongan = File(folder, "potongan").apply { mkdirs() }

    // pengaturan
    var kunci by mutableStateOf(atur.getString("kunci", "") ?: "")
        private set
    var model by mutableStateOf(atur.getString("model", ElevenLabs.MODEL_V3) ?: ElevenLabs.MODEL_V3)
    var stabilitas by mutableStateOf(atur.getFloat("stabilitas", 0.5f))
    var kemiripan by mutableStateOf(atur.getFloat("kemiripan", 0.75f))
    var kecepatan by mutableStateOf(atur.getFloat("kecepatan", 1.0f))
    var jeda by mutableStateOf(atur.getFloat("jeda", 0.4f))
    var lewatiKeterangan by mutableStateOf(atur.getBoolean("lewati", true))

    // proyek
    var judul by mutableStateOf("vo")
    var naskah by mutableStateOf("")
    val kalimat = mutableStateListOf<Baris>()
    val tokohSuara = mutableStateMapOf<String, String>()
    var suara by mutableStateOf<List<ElevenLabs.Suara>>(emptyList())
        private set
    var kuota by mutableStateOf<ElevenLabs.Kuota?>(null)
        private set

    // proses
    var sedangJalan by mutableStateOf(false)
        private set
    var langkah by mutableStateOf(-1)
        private set
    val keteranganLangkah = mutableStateListOf("", "", "", "", "")
    var pesan by mutableStateOf<String?>(null)
    var hasil by mutableStateOf<File?>(null)
        private set
    var hasilDurasi by mutableStateOf(0.0)
        private set
    var tersimpanDi by mutableStateOf<String?>(null)
        private set
    var diputar by mutableStateOf<String?>(null)
        private set

    private var kerja: Job? = null
    private var pemutar: MediaPlayer? = null

    init {
        muatTokohSuara()
        muatProyek()
        if (kunci.isNotBlank()) viewModelScope.launch { segarkanAkun() }
    }

    // ---------- pengaturan ----------

    fun simpanKunci(baru: String) {
        kunci = baru.trim()
        atur.edit().putString("kunci", kunci).apply()
        suara = emptyList(); kuota = null
        if (kunci.isNotBlank()) viewModelScope.launch { segarkanAkun() }
    }

    fun simpanPengaturan() {
        atur.edit()
            .putString("model", model).putFloat("stabilitas", stabilitas).putFloat("kemiripan", kemiripan)
            .putFloat("kecepatan", kecepatan).putFloat("jeda", jeda).putBoolean("lewati", lewatiKeterangan)
            .apply()
    }

    private fun muatTokohSuara() {
        val s = atur.getString("tokoh_suara", "{}") ?: "{}"
        val j = JSONObject(s)
        j.keys().forEach { tokohSuara[it] = j.getString(it) }
    }

    private fun simpanTokohSuara() {
        val j = JSONObject(); tokohSuara.forEach { (k, v) -> j.put(k, v) }
        atur.edit().putString("tokoh_suara", j.toString()).apply()
    }

    suspend fun segarkanAkun(): Boolean {
        if (kunci.isBlank()) return false
        val api = ElevenLabs(kunci)
        return try {
            suara = api.daftarSuara()
            try { kuota = api.kuota() } catch (e: Exception) { kuota = null }
            true
        } catch (e: ElevenLabs.Galat) {
            pesan = if (e.kode == 401) "Kunci API ditolak ElevenLabs. Cek lagi di layar Atur." else "Tidak bisa membaca akun ElevenLabs: ${e.message}"
            false
        } catch (e: Exception) {
            pesan = "Tidak tersambung ke internet atau ElevenLabs."
            false
        }
    }

    fun namaSuara(id: String?) = suara.firstOrNull { it.id == id }?.nama ?: "Pilih suara"

    fun pilihSuara(tokoh: String, id: String) {
        tokohSuara[tokoh] = id; simpanTokohSuara()
    }

    private fun suaraNaratorBawaan(): String? =
        tokohSuara[PemecahNaskah.NARATOR]
            ?: suara.firstOrNull { it.nama.contains("Indah", true) }?.id
            ?: suara.firstOrNull { it.jenis == "female" }?.id
            ?: suara.firstOrNull()?.id

    /** Tokoh yang belum punya suara diberi suara yang belum dipakai, sesuai tebakan laki-laki/perempuan. */
    fun pasangSuara(daftar: List<String>) {
        if (suara.isEmpty()) return
        val narator = suaraNaratorBawaan()
        for (t in daftar) {
            if (tokohSuara[t] != null && suara.any { it.id == tokohSuara[t] }) continue
            val id = when (t) {
                PemecahNaskah.NARATOR, PemecahNaskah.AKU -> narator
                else -> {
                    val dipakai = tokohSuara.values.toSet() + setOfNotNull(narator)
                    val jenis = PemecahNaskah.tebakJenis(t)
                    suara.firstOrNull { it.id !in dipakai && (jenis == null || it.jenis == jenis) }?.id
                        ?: suara.firstOrNull { it.id !in dipakai }?.id
                        ?: suara.firstOrNull { jenis == null || it.jenis == jenis }?.id
                        ?: narator
                }
            }
            if (id != null) tokohSuara[t] = id
        }
        simpanTokohSuara()
    }

    fun daftarTokoh(): List<String> {
        val ada = kalimat.map { it.tokoh }.distinct()
        return listOf(PemecahNaskah.NARATOR) + ada.filter { it != PemecahNaskah.NARATOR }
    }

    // ---------- proyek ----------

    private val berkasProyek get() = File(folder, "proyek.json")

    private fun simpanProyek() {
        val j = JSONObject()
        j.put("judul", judul); j.put("naskah", naskah)
        val arr = JSONArray()
        kalimat.forEach { b ->
            arr.put(JSONObject().put("tokoh", b.tokoh).put("teks", b.teks).put("berkas", b.berkas ?: "")
                .put("durasi", b.durasi).put("versi", b.versi).put("status", if (b.status == Status.JADI) "jadi" else "belum"))
        }
        j.put("kalimat", arr)
        j.put("hasil", hasil?.absolutePath ?: "")
        berkasProyek.writeText(j.toString())
    }

    private fun muatProyek() {
        if (!berkasProyek.exists()) return
        try {
            val j = JSONObject(berkasProyek.readText())
            judul = j.optString("judul", "vo"); naskah = j.optString("naskah", "")
            val arr = j.optJSONArray("kalimat") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val f = o.optString("berkas").takeIf { it.isNotBlank() && File(it).exists() }
                kalimat += Baris(o.getString("tokoh"), o.getString("teks"),
                    if (f != null && o.optString("status") == "jadi") Status.JADI else Status.BELUM, f, o.optDouble("durasi", 0.0), null, o.optInt("versi", 0))
            }
            hasil = j.optString("hasil").takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
            hasil?.let { hasilDurasi = Mp3.durasiDetik(it) }
        } catch (e: Exception) { }
    }

    fun voBaru() {
        berhentiPutar()
        kalimat.clear(); naskah = ""; hasil = null; tersimpanDi = null; langkah = -1
        for (i in keteranganLangkah.indices) keteranganLangkah[i] = ""
        simpanProyek()
    }

    private fun judulDari(teks: String): String {
        val kata = teks.trim().split(Regex("\\s+")).take(4).joinToString("-") { it.lowercase().filter { c -> c.isLetterOrDigit() } }
        return kata.ifBlank { "vo" }.take(40)
    }

    // ---------- membuat VO ----------

    /** Satu ketukan: pecah, kenali tokoh, tambah ekspresi, buat suara, gabung, simpan. */
    fun jadikanVo(teks: String) {
        if (sedangJalan) return
        if (kunci.isBlank()) { pesan = "Isi kunci API ElevenLabs dulu di layar Atur."; return }
        if (teks.isBlank()) { pesan = "Naskahnya masih kosong. Salin narasi dulu, lalu ketuk lagi."; return }
        naskah = teks
        judul = judulDari(teks)
        kerja = viewModelScope.launch {
            sedangJalan = true; hasil = null; tersimpanDi = null
            try {
                for (i in keteranganLangkah.indices) keteranganLangkah[i] = ""
                langkah = 0
                if (suara.isEmpty() && !segarkanAkun()) return@launch
                val h = PemecahNaskah.pecah(teks, tokohSuara.keys, lewatiKeterangan)
                kalimat.clear()
                h.kalimat.forEach { kalimat += Baris(it.tokoh, it.teks) }
                keteranganLangkah[0] = "${kalimat.size} kalimat"
                langkah = 1
                keteranganLangkah[1] = h.tokoh.joinToString(", ")
                langkah = 2
                val tag = kalimat.mapNotNull { Regex("^\\[([^\\]]+)\\]").find(it.teks)?.value }
                keteranganLangkah[2] = if (tag.isEmpty()) "tidak ada" else tag.groupingBy { it }.eachCount().entries.joinToString(", ") { "${it.key} ${it.value}" }
                pasangSuara(h.tokoh)
                simpanProyek()
                langkah = 3
                if (!buatSemua()) return@launch
                langkah = 4
                gabungDanSimpan()
                langkah = 5
            } finally {
                sedangJalan = false
                simpanProyek()
                segarkanKuota()
            }
        }
    }

    fun berhenti() { kerja?.cancel(); sedangJalan = false }

    private suspend fun segarkanKuota() {
        if (kunci.isBlank()) return
        try { kuota = ElevenLabs(kunci).kuota() } catch (e: Exception) { }
    }

    private fun kunciCache(b: Baris, suaraId: String, mdl: String): String {
        val s = listOf(mdl, suaraId, stabilitas, kemiripan, kecepatan, b.teks, b.versi).joinToString("|")
        return MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private var modelDipakai: String? = null
    private var kecepatanDitolak = false

    /** Membuat suara semua kalimat yang belum jadi. Mengembalikan false kalau berhenti karena galat. */
    private suspend fun buatSemua(): Boolean {
        val total = kalimat.size
        var gagal = 0
        for (i in kalimat.indices) {
            if (!currentCoroutineContext().isActive) return false
            if (kalimat[i].status == Status.JADI && kalimat[i].berkas?.let { File(it).exists() } == true) {
                keteranganLangkah[3] = "${i + 1} dari $total"; continue
            }
            keteranganLangkah[3] = "${i + 1} dari $total"
            val ok = buatSatuKalimat(i)
            if (!ok) {
                gagal++
                val g = kalimat[i].galat ?: ""
                if (g.contains("quota", true) || g.contains("kuota", true) || g.contains("ditolak", true)) {
                    pesan = g; return false
                }
            }
        }
        if (gagal > 0) { pesan = "$gagal kalimat gagal dibuat. Ketuk ikon ulang di kalimat itu untuk mencoba lagi."; return false }
        return true
    }

    private suspend fun buatSatuKalimat(i: Int): Boolean {
        val b = kalimat[i]
        val suaraId = tokohSuara[b.tokoh] ?: suaraNaratorBawaan()
        if (suaraId == null) { kalimat[i] = b.copy(status = Status.GAGAL, galat = "Belum ada suara di akunmu"); return false }
        val api = ElevenLabs(kunci)
        var mdl = modelDipakai ?: model
        kalimat[i] = b.copy(status = Status.PROSES, galat = null)
        var percobaan = 0
        while (true) {
            val teks = if (mdl == ElevenLabs.MODEL_V3) b.teks else PemecahNaskah.buangTag(b.teks)
            val f = File(folderPotongan, kunciCache(b, suaraId, mdl) + ".mp3")
            try {
                if (!f.exists()) {
                    api.bicara(suaraId, teks, mdl, stabilitas, kemiripan, kecepatan,
                        kalimat.getOrNull(i - 1)?.teks?.let { PemecahNaskah.buangTag(it) },
                        kalimat.getOrNull(i + 1)?.teks?.let { PemecahNaskah.buangTag(it) },
                        f, pakaiKecepatan = !kecepatanDitolak)
                }
                kalimat[i] = kalimat[i].copy(status = Status.JADI, berkas = f.absolutePath, durasi = Mp3.durasiDetik(f), galat = null)
                return true
            } catch (e: ElevenLabs.Galat) {
                val m = (e.message ?: "").lowercase()
                when {
                    e.kode == 401 -> { kalimat[i] = kalimat[i].copy(status = Status.GAGAL, galat = "Kunci API ditolak. Cek di layar Atur."); return false }
                    m.contains("quota") || m.contains("credits") -> {
                        kalimat[i] = kalimat[i].copy(status = Status.GAGAL, galat = "Kuota ElevenLabs bulan ini habis atau tidak cukup."); return false
                    }
                    !kecepatanDitolak && m.contains("speed") -> { kecepatanDitolak = true }
                    mdl == ElevenLabs.MODEL_V3 && (e.kode == 400 || e.kode == 403 || e.kode == 422) && (m.contains("model") || m.contains("v3") || m.contains("access")) -> {
                        mdl = ElevenLabs.MODEL_V2; modelDipakai = mdl
                        pesan = "Model Eleven v3 tidak tersedia untuk akunmu, jadi aku pakai Multilingual v2 (tanpa tag ekspresi)."
                    }
                    (e.kode == 429 || e.kode >= 500) && percobaan < 4 -> { percobaan++; delay(3000L * percobaan) }
                    else -> { kalimat[i] = kalimat[i].copy(status = Status.GAGAL, galat = e.message); return false }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                kalimat[i] = kalimat[i].copy(status = Status.BELUM); throw e
            } catch (e: Exception) {
                if (percobaan < 2) { percobaan++; delay(2000) } else {
                    kalimat[i] = kalimat[i].copy(status = Status.GAGAL, galat = "Sambungan terputus. Coba lagi."); return false
                }
            }
        }
    }

    /** Membuat ulang satu kalimat dengan versi baru (hasil sedikit berbeda). */
    fun buatUlang(i: Int) {
        if (sedangJalan || i !in kalimat.indices) return
        kerja = viewModelScope.launch {
            sedangJalan = true
            try {
                kalimat[i] = kalimat[i].copy(versi = kalimat[i].versi + 1, status = Status.BELUM)
                if (suara.isEmpty() && !segarkanAkun()) return@launch
                pasangSuara(daftarTokoh())
                if (buatSatuKalimat(i)) {
                    putar(kalimat[i].berkas)
                    hasil = null; tersimpanDi = null
                }
            } finally { sedangJalan = false; simpanProyek(); segarkanKuota() }
        }
    }

    fun buatYangBelum() {
        if (sedangJalan) return
        kerja = viewModelScope.launch {
            sedangJalan = true
            try {
                if (suara.isEmpty() && !segarkanAkun()) return@launch
                pasangSuara(daftarTokoh())
                langkah = 3
                if (buatSemua()) { langkah = 4; gabungDanSimpan(); langkah = 5 }
            } finally { sedangJalan = false; simpanProyek(); segarkanKuota() }
        }
    }

    fun ubahTeks(i: Int, teks: String) {
        if (i !in kalimat.indices || teks.isBlank()) return
        kalimat[i] = kalimat[i].copy(teks = teks.trim(), status = Status.BELUM, berkas = null); hasil = null; tersimpanDi = null; simpanProyek()
    }

    fun ubahTokoh(i: Int, tokoh: String) {
        if (i !in kalimat.indices || tokoh.isBlank()) return
        kalimat[i] = kalimat[i].copy(tokoh = tokoh.trim(), status = Status.BELUM, berkas = null)
        pasangSuara(daftarTokoh()); hasil = null; tersimpanDi = null; simpanProyek()
    }

    fun gantiSuaraTokoh(tokoh: String, id: String) {
        pilihSuara(tokoh, id)
        for (i in kalimat.indices) if (kalimat[i].tokoh == tokoh) kalimat[i] = kalimat[i].copy(status = Status.BELUM, berkas = null)
        hasil = null; tersimpanDi = null; simpanProyek()
    }

    fun sisipTag(i: Int, tag: String) {
        if (i !in kalimat.indices) return
        val t = kalimat[i].teks
        val baru = when (tag) {
            "jeda" -> if (t.endsWith("...")) t else t.trimEnd('.', ',') + "..."
            "TEKANAN" -> {
                val kata = t.split(" ")
                val idx = kata.indices.maxByOrNull { kata[it].trim('.', ',', '!', '?').length } ?: 0
                kata.mapIndexed { j, w -> if (j == idx) w.uppercase() else w }.joinToString(" ")
            }
            else -> if (t.startsWith(tag)) t else "$tag ${t.replace(Regex("^\\[[^\\]]+\\]\\s*"), "")}"
        }
        ubahTeks(i, baru)
    }

    // ---------- hasil ----------

    private suspend fun gabungDanSimpan() {
        val potongan = kalimat.mapNotNull { it.berkas?.let { p -> File(p) }?.takeIf { f -> f.exists() } }
        if (potongan.size != kalimat.size || potongan.isEmpty()) { pesan = "Masih ada kalimat yang belum jadi."; return }
        val keluar = File(folder, "$judul.mp3")
        withContext(Dispatchers.IO) {
            val mono = ctx.assets.open("diam_mono.mp3").readBytes()
            val st = ctx.assets.open("diam_stereo.mp3").readBytes()
            keluar.outputStream().use { Mp3.gabung(potongan, jeda.toDouble(), mono, st, it) }
        }
        hasil = keluar
        hasilDurasi = withContext(Dispatchers.IO) { Mp3.durasiDetik(keluar) }
        tersimpanDi = simpanKeUnduhan(keluar, "$judul.mp3", null)
        keteranganLangkah[4] = tersimpanDi ?: "gagal menyimpan"
    }

    fun gabungLagi() {
        if (sedangJalan) return
        kerja = viewModelScope.launch {
            sedangJalan = true
            try { gabungDanSimpan() } finally { sedangJalan = false; simpanProyek() }
        }
    }

    /** Menyimpan ke Download/VO lewat MediaStore. Mengembalikan jalur yang dibaca orang, atau null. */
    private suspend fun simpanKeUnduhan(f: File, nama: String, subfolder: String?): String? = withContext(Dispatchers.IO) {
        try {
            val relatif = Environment.DIRECTORY_DOWNLOADS + "/VO" + (subfolder?.let { "/$it" } ?: "")
            val nilai = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nama)
                put(MediaStore.Downloads.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Downloads.RELATIVE_PATH, relatif)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, nilai) ?: return@withContext null
            ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            "$relatif/$nama"
        } catch (e: Exception) { null }
    }

    fun simpanPerKalimat() {
        viewModelScope.launch {
            var n = 0
            kalimat.forEachIndexed { i, b ->
                val f = b.berkas?.let { File(it) }?.takeIf { it.exists() } ?: return@forEachIndexed
                val nama = "%02d-%s.mp3".format(i + 1, b.tokoh.lowercase().filter { it.isLetterOrDigit() })
                if (simpanKeUnduhan(f, nama, judul) != null) n++
            }
            pesan = "$n potongan disimpan di Download/VO/$judul."
        }
    }

    fun bagikan(context: Context) {
        val f = hasil ?: return
        val uri = FileProvider.getUriForFile(context, context.packageName + ".berkas", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mpeg"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(i, "Bagikan VO"))
    }

    // ---------- pemutar ----------

    fun putar(jalur: String?) {
        berhentiPutar()
        if (jalur == null || !File(jalur).exists()) return
        try {
            pemutar = MediaPlayer().apply {
                setDataSource(jalur)
                setOnCompletionListener { diputar = null }
                prepare(); start()
            }
            diputar = jalur
        } catch (e: Exception) { pesan = "Suara tidak bisa diputar." }
    }

    fun berhentiPutar() {
        try { pemutar?.stop() } catch (e: Exception) { }
        pemutar?.release(); pemutar = null; diputar = null
    }

    fun posisiPutar(): Int = try { pemutar?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    fun geserPutar(ms: Int) { try { pemutar?.let { it.seekTo((it.currentPosition + ms).coerceIn(0, it.duration)) } } catch (e: Exception) { } }

    /** Contoh suara tokoh dari pratinjau ElevenLabs (tidak memakai kuota). */
    fun cobaSuaraTokoh(tokoh: String) {
        val id = tokohSuara[tokoh] ?: return
        val s = suara.firstOrNull { it.id == id } ?: return
        val url = s.contoh ?: run { pesan = "Suara ini tidak punya contoh."; return }
        viewModelScope.launch {
            val f = File(folder, "contoh-$id.mp3")
            try { if (!f.exists()) ElevenLabs(kunci).unduh(url, f); putar(f.absolutePath) } catch (e: Exception) { pesan = "Contoh suara tidak bisa diunduh." }
        }
    }

    override fun onCleared() { berhentiPutar(); super.onCleared() }
}
