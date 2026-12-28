package id.voicestudio.app

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

enum class Status { ANTRE, PROSES, JADI, GAGAL }

class Baris(val no: Int, val tokoh: String, val teks: String) {
    var status by mutableStateOf(Status.ANTRE)
    var berkas by mutableStateOf<File?>(null)
    var durasi by mutableStateOf(0.0)
    var benih by mutableStateOf(no.toLong())
    var galat by mutableStateOf<String?>(null)
}

class VsModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = app.getSharedPreferences("pengaturan", Context.MODE_PRIVATE)
    private val jalurMesin = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var mesin: Mesin? = null

    var mesinSiap by mutableStateOf(false); private set
    var galatMesin by mutableStateOf<String?>(null); private set
    var naratorTersedia by mutableStateOf<List<String>>(emptyList()); private set

    var naskah by mutableStateOf(prefs.getString("naskah", "") ?: ""); private set
    var kalimat by mutableStateOf<List<Kalimat>>(emptyList()); private set
    var tokoh by mutableStateOf<List<String>>(emptyList()); private set
    val pilihan = mutableStateMapOf<String, String>()
    val kecepatan = mutableStateMapOf<String, Float>()
    var jeda by mutableStateOf(prefs.getFloat("jeda", 0.4f))
    var langkah by mutableStateOf(prefs.getInt("langkah", 8))

    val baris = mutableStateListOf<Baris>()
    var sedangJalan by mutableStateOf(false); private set
    var selesai by mutableStateOf(0); private set
    var waktuProses by mutableStateOf(0.0); private set
    var gabungan by mutableStateOf<File?>(null); private set
    var gabunganDurasi by mutableStateOf(0.0); private set
    var pesan by mutableStateOf<String?>(null)
    var diputar by mutableStateOf<String?>(null); private set
    var contohDibuat by mutableStateOf<String?>(null); private set

    private var kerja: Job? = null
    private var pemutar: MediaPlayer? = null
    private val folderHasil get() = File(ctx.filesDir, "hasil")

    init {
        ubahNaskah(naskah)
        viewModelScope.launch {
            val awal = System.currentTimeMillis()
            try {
                val m = withContext(jalurMesin) { Mesin.muat(ctx) }
                mesin = m
                naratorTersedia = Mesin.daftarNarator(ctx)
                mesinSiap = true
                Log.i(TAG, "mesin siap ${System.currentTimeMillis() - awal} ms, narator $naratorTersedia, ${m.sampleRate} Hz")
                aturBawaan()
            } catch (e: Throwable) {
                galatMesin = e.message ?: e.toString()
                Log.e(TAG, "mesin gagal", e)
            }
        }
    }

    fun ubahNaskah(t: String) {
        naskah = t
        prefs.edit().putString("naskah", t).apply()
        val h = PemecahNaskah.pecah(t)
        kalimat = h.kalimat
        tokoh = h.tokoh.filter { nama -> h.kalimat.any { it.tokoh == nama } }
        aturBawaan()
    }

    private fun aturBawaan() {
        if (naratorTersedia.isEmpty()) return
        val awal = Narator.bawaan(tokoh, naratorTersedia)
        for (t in tokoh) {
            if (t !in pilihan) pilihan[t] = prefs.getString("suara_$t", null)?.takeIf { it in naratorTersedia } ?: awal.getValue(t)
            if (t !in kecepatan) kecepatan[t] = prefs.getFloat("cepat_$t", 1.0f)
        }
    }

    fun pilihSuara(t: String, kode: String) { pilihan[t] = kode; prefs.edit().putString("suara_$t", kode).apply() }
    fun aturKecepatan(t: String, v: Float) { kecepatan[t] = v; prefs.edit().putFloat("cepat_$t", v).apply() }
    fun aturJeda(v: Float) { jeda = v; prefs.edit().putFloat("jeda", v).apply() }
    fun aturLangkah(v: Int) { langkah = v; prefs.edit().putInt("langkah", v).apply() }

    /** Kecepatan dasar mesin 1,05 (anjuran resmi) dikali pengaturan tokoh. */
    private fun kecepatanMesin(t: String) = 1.05f * (kecepatan[t] ?: 1f)

    private fun buat(m: Mesin, teks: String, kode: String, cepat: Float, benih: Long): FloatArray {
        val s = m.bacakan(Teks.untukMesin(teks), m.gaya(kode), cepat, langkah, benih)
        return Audio.pudar(Audio.rapikan(s), m.sampleRate)
    }

    fun dengarContoh(kode: String, t: String) {
        val m = mesin ?: return
        viewModelScope.launch {
            contohDibuat = kode
            try {
                val f = File(ctx.cacheDir, "contoh/$kode.wav")
                withContext(jalurMesin) {
                    val s = buat(m, "Halo, aku pencerita untuk video Arga. Malam itu, rumah terasa sangat sepi.", kode, kecepatanMesin(t), 7L)
                    Audio.tulisWav(f, s, m.sampleRate)
                }
                putarBerkas(f, "contoh:$kode")
            } catch (e: Throwable) {
                pesan = "Contoh suara gagal: ${e.message}"
            } finally { contohDibuat = null }
        }
    }

    fun buatSemua() {
        val m = mesin ?: return
        if (kalimat.isEmpty()) return
        berhenti()
        kerja?.cancel()
        folderHasil.deleteRecursively(); folderHasil.mkdirs()
        baris.clear()
        kalimat.forEachIndexed { i, k -> baris += Baris(i + 1, k.tokoh, k.teks) }
        gabungan = null
        selesai = 0
        sedangJalan = true
        kerja = viewModelScope.launch {
            val awal = System.currentTimeMillis()
            for (b in baris.toList()) prosesBaris(m, b)
            waktuProses = (System.currentTimeMillis() - awal) / 1000.0
            buatGabungan(m)
            sedangJalan = false
            Log.i(TAG, "selesai ${baris.size} kalimat dalam $waktuProses dtk, gabungan $gabunganDurasi dtk")
        }
    }

    private suspend fun prosesBaris(m: Mesin, b: Baris) {
        b.status = Status.PROSES
        try {
            val kode = pilihan[b.tokoh] ?: naratorTersedia.first()
            val f = File(folderHasil, "%02d_%s.wav".format(b.no, Audio.namaAman(b.tokoh)))
            val dur = withContext(jalurMesin) {
                val s = buat(m, b.teks, kode, kecepatanMesin(b.tokoh), b.benih)
                Audio.tulisWav(f, s, m.sampleRate)
                Audio.durasi(s, m.sampleRate)
            }
            b.berkas = f; b.durasi = dur; b.status = Status.JADI; b.galat = null
        } catch (e: Throwable) {
            Log.e(TAG, "kalimat ${b.no} gagal", e)
            b.status = Status.GAGAL; b.galat = e.message ?: e.toString()
        }
        selesai = baris.count { it.status == Status.JADI || it.status == Status.GAGAL }
    }

    /** Buat ulang satu kalimat dengan intonasi lain. */
    fun ulangi(no: Int) {
        val m = mesin ?: return
        val b = baris.firstOrNull { it.no == no } ?: return
        if (sedangJalan) return
        berhenti()
        b.benih = b.benih + 1000
        sedangJalan = true
        viewModelScope.launch {
            prosesBaris(m, b)
            buatGabungan(m)
            sedangJalan = false
        }
    }

    private suspend fun buatGabungan(m: Mesin) = withContext(jalurMesin) {
        val jadi = baris.filter { it.status == Status.JADI && it.berkas != null }
        if (jadi.isEmpty()) { gabungan = null; return@withContext }
        val potong = jadi.map { Audio.bacaWav(it.berkas!!).sampel }
        val g = Audio.gabung(potong, m.sampleRate, jeda.toDouble())
        val f = File(folderHasil, "gabungan.wav")
        Audio.tulisWav(f, g.sampel, m.sampleRate)
        File(folderHasil, "subtitle.srt").writeText(Audio.srt(jadi.map { it.teks }, g.mulai, jadi.map { it.durasi }))
        File(folderHasil, "waktu.csv").writeText(buildString {
            append("no,tokoh,narator,mulai,durasi,teks\n")
            jadi.forEachIndexed { i, b ->
                append("${b.no},${b.tokoh},${pilihan[b.tokoh]},${"%.3f".format(java.util.Locale.US, g.mulai[i])},${"%.3f".format(java.util.Locale.US, b.durasi)},\"${b.teks.replace("\"", "'")}\"\n")
            }
        })
        gabunganDurasi = Audio.durasi(g.sampel, m.sampleRate)
        gabungan = f
    }

    // ---- putar ----
    fun putar(no: Int) { baris.firstOrNull { it.no == no }?.berkas?.let { putarBerkas(it, "baris:$no") } }
    fun putarGabungan() { gabungan?.let { putarBerkas(it, "gabungan") } }

    private fun putarBerkas(f: File, kunci: String) {
        if (diputar == kunci) { berhenti(); return }
        berhenti()
        try {
            pemutar = MediaPlayer().apply {
                setDataSource(f.path)
                setOnCompletionListener { berhenti() }
                prepare(); start()
            }
            diputar = kunci
        } catch (e: Exception) {
            pesan = "Tidak bisa memutar: ${e.message}"
        }
    }

    fun berhenti() {
        pemutar?.let { runCatching { it.stop() }; it.release() }
        pemutar = null
        diputar = null
    }

    // ---- simpan ----
    private fun namaDasar() = "vo_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())

    private fun keDownload(nama: String, mime: String, tulis: (java.io.OutputStream) -> Unit): String {
        val nilai = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, nama)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VoiceStudio")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val cr = ctx.contentResolver
        val uri: Uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, nilai) ?: error("tidak bisa membuat berkas")
        cr.openOutputStream(uri)!!.use(tulis)
        cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        return "Download/VoiceStudio/$nama"
    }

    var tersimpanDi by mutableStateOf<String?>(null); private set

    fun simpan(jenis: String, bagikan: Boolean = false) {
        val g = gabungan ?: return
        val m = mesin ?: return
        viewModelScope.launch {
            try {
                val dasar = namaDasar()
                val (f, mime) = withContext(jalurMesin) {
                    val keluar = File(ctx.cacheDir, "keluar").apply { deleteRecursively(); mkdirs() }
                    when (jenis) {
                        "m4a" -> File(keluar, "$dasar.m4a").also { M4a.tulis(it, Audio.bacaWav(g).sampel, m.sampleRate) } to "audio/mp4"
                        "wav" -> File(keluar, "$dasar.wav").also { g.copyTo(it, true) } to "audio/wav"
                        else -> File(keluar, "$dasar.zip").also { z ->
                            val isi = baris.filter { it.status == Status.JADI && it.berkas != null }.map { it.berkas!!.name to it.berkas!! } +
                                listOf("gabungan.wav" to g)
                            z.outputStream().use {
                                Audio.zip(it, isi, mapOf(
                                    "subtitle.srt" to File(folderHasil, "subtitle.srt").readText(),
                                    "waktu.csv" to File(folderHasil, "waktu.csv").readText(),
                                    "naskah.txt" to naskah,
                                ))
                            }
                        } to "application/zip"
                    }
                }
                if (bagikan) {
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".berkas", f)
                    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(i, "Bagikan VO").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    val tempat = withContext(jalurMesin) { keDownload(f.name, mime) { o -> f.inputStream().use { it.copyTo(o) } } }
                    tersimpanDi = tempat
                    pesan = "Tersimpan di $tempat"
                    Log.i(TAG, "tersimpan $tempat ${f.length()} byte")
                }
            } catch (e: Throwable) {
                Log.e(TAG, "simpan gagal", e)
                pesan = "Gagal menyimpan: ${e.message}"
            }
        }
    }

    override fun onCleared() {
        berhenti()
        mesin?.close()
        jalurMesin.close()
    }

    companion object { const val TAG = "VOICESTUDIO" }
}
