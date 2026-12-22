package id.racik.editor.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import id.racik.editor.model.BarisSub
import id.racik.editor.model.Proyek
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteOrder

/** Pustaka whisper.cpp (lihat src/main/cpp). */
object Whisper {
    @Volatile private var termuat = false

    fun muatPustaka() {
        if (!termuat) {
            System.loadLibrary("racikwhisper")
            termuat = true
        }
    }

    interface Pendengar { fun kemajuan(persen: Int) }

    @JvmStatic external fun muat(jalur: String): Long
    @JvmStatic external fun lepas(ctx: Long)
    @JvmStatic external fun batalkan()
    @JvmStatic external fun info(): String
    @JvmStatic external fun transkrip(ctx: Long, pcm: FloatArray, bahasa: String, maksHuruf: Int, pendengar: Pendengar?): ByteArray
}

class TranskripBatal : Exception("Dibatalkan")

/**
 * Subtitle otomatis: suara setiap klip video diubah jadi tulisan dengan whisper.cpp, langsung di HP.
 * Model (ggml-base-q5_1, ~57 MB) diunduh sekali ke penyimpanan aplikasi.
 */
object Transkrip {
    private const val NAMA_MODEL = "ggml-base-q5_1.bin"
    private const val URL_MODEL = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q5_1.bin"
    private const val UKURAN_MIN = 50_000_000L
    const val HZ = 16_000

    @Volatile var dibatalkan = false
        private set

    fun berkasModel(ctx: Context) = File(File(ctx.filesDir, "model"), NAMA_MODEL)
    fun modelAda(ctx: Context) = berkasModel(ctx).let { it.exists() && it.length() > UKURAN_MIN }

    fun batal() {
        dibatalkan = true
        runCatching { Whisper.batalkan() }
    }

    /** Unduh model sekali. onProgres(persen). */
    fun unduhModel(ctx: Context, onProgres: (Int) -> Unit): File {
        val tujuan = berkasModel(ctx)
        if (modelAda(ctx)) return tujuan
        tujuan.parentFile?.mkdirs()
        val sementara = File(tujuan.parentFile, "$NAMA_MODEL.part")
        var url = URL(URL_MODEL)
        var sambung: HttpURLConnection
        var lompat = 0
        while (true) {
            sambung = url.openConnection() as HttpURLConnection
            sambung.instanceFollowRedirects = false
            sambung.connectTimeout = 20_000
            sambung.readTimeout = 30_000
            val kode = sambung.responseCode
            if (kode in 300..399 && lompat < 6) {
                val lok = sambung.getHeaderField("Location") ?: break
                url = URL(url, lok)
                sambung.disconnect()
                lompat++
                continue
            }
            if (kode != 200) throw IllegalStateException("Gagal mengunduh model suara (kode $kode)")
            break
        }
        val total = sambung.contentLengthLong
        sambung.inputStream.use { inp ->
            sementara.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var n: Int
                var dapat = 0L
                var terakhir = -1
                while (inp.read(buf).also { n = it } > 0) {
                    if (dibatalkan) throw TranskripBatal()
                    out.write(buf, 0, n)
                    dapat += n
                    if (total > 0) {
                        val p = (dapat * 100 / total).toInt()
                        if (p != terakhir) { terakhir = p; onProgres(p) }
                    }
                }
            }
        }
        sambung.disconnect()
        if (sementara.length() < UKURAN_MIN) {
            sementara.delete()
            throw IllegalStateException("Model suara tidak lengkap, coba lagi")
        }
        if (!sementara.renameTo(tujuan)) throw IllegalStateException("Model suara gagal disimpan")
        return tujuan
    }

    /** Suara satu potongan media (mulaiMs..akhirMs) menjadi PCM mono 16 kHz float. */
    fun pcm16k(ctx: Context, uri: Uri, mulaiMs: Long, akhirMs: Long): FloatArray {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        var jalur = -1
        var fmt: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { jalur = i; fmt = f; break }
        }
        if (jalur < 0 || fmt == null) { ex.release(); return FloatArray(0) }
        ex.selectTrack(jalur)
        ex.seekTo(mulaiMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val mime = fmt.getString(MediaFormat.KEY_MIME)!!
        val dec = MediaCodec.createDecoderByType(mime)
        dec.configure(fmt, null, null, 0)
        dec.start()
        var hz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var kanal = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val mono = ArrayList<FloatArray>()
        var totalMono = 0
        val info = MediaCodec.BufferInfo()
        var habisMasuk = false
        var habisKeluar = false
        val akhirUs = akhirMs * 1000
        val mulaiUs = mulaiMs * 1000
        try {
            while (!habisKeluar) {
                if (dibatalkan) throw TranskripBatal()
                if (!habisMasuk) {
                    val ib = dec.dequeueInputBuffer(10_000)
                    if (ib >= 0) {
                        val buf = dec.getInputBuffer(ib)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0 || ex.sampleTime > akhirUs) {
                            dec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            habisMasuk = true
                        } else {
                            dec.queueInputBuffer(ib, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val ob = dec.dequeueOutputBuffer(info, 10_000)
                when {
                    ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = dec.outputFormat
                        hz = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        kanal = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    ob >= 0 -> {
                        if (info.size > 0 && info.presentationTimeUs + 1 >= mulaiUs && info.presentationTimeUs <= akhirUs) {
                            val sb = dec.getOutputBuffer(ob)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                            val n = info.size / 2 / kanal
                            val m = FloatArray(n)
                            for (j in 0 until n) {
                                var s = 0f
                                for (c in 0 until kanal) s += sb.get(j * kanal + c)
                                m[j] = s / kanal / 32768f
                            }
                            mono += m
                            totalMono += n
                        }
                        dec.releaseOutputBuffer(ob, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) habisKeluar = true
                    }
                }
            }
        } finally {
            runCatching { dec.stop() }
            dec.release()
            ex.release()
        }
        // gabung lalu turunkan ke 16 kHz (rata-rata per jendela, cukup untuk suara)
        val semua = FloatArray(totalMono)
        var o = 0
        for (m in mono) { System.arraycopy(m, 0, semua, o, m.size); o += m.size }
        if (hz == HZ) return semua
        val n = (semua.size.toLong() * HZ / hz).toInt()
        val hasil = FloatArray(n)
        val rasio = hz.toDouble() / HZ
        for (i in 0 until n) {
            val a = (i * rasio).toInt()
            val b = minOf(semua.size, ((i + 1) * rasio).toInt().coerceAtLeast(a + 1))
            var s = 0f
            for (j in a until b) s += semua[j]
            hasil[i] = s / (b - a)
        }
        return hasil
    }

    /**
     * Buat subtitle untuk seluruh proyek. bahasa: "id", "en" atau "auto".
     * onTahap(keterangan, persen) dipanggil dari thread pemanggil.
     */
    fun jalankan(ctx: Context, p: Proyek, bahasa: String, onTahap: (String, Int) -> Unit): List<BarisSub> {
        dibatalkan = false
        if (!modelAda(ctx)) {
            onTahap("Mengunduh model suara (sekali saja)", 0)
            unduhModel(ctx) { onTahap("Mengunduh model suara (sekali saja)", it) }
        }
        onTahap("Menyiapkan", 0)
        Whisper.muatPustaka()
        val w = Whisper.muat(berkasModel(ctx).absolutePath)
        if (w == 0L) {
            berkasModel(ctx).delete()
            throw IllegalStateException("Model suara rusak, coba lagi supaya diunduh ulang")
        }
        try {
            val hasil = ArrayList<BarisSub>()
            val klipSuara = p.klip.withIndex().filter { !it.value.foto && it.value.volume > 0.001f }
            if (klipSuara.isEmpty()) return emptyList()
            var awal = 0L
            val awalKlip = p.klip.map { k -> awal.also { awal += k.tampilMs } }
            klipSuara.forEachIndexed { urut, (i, k) ->
                if (dibatalkan) throw TranskripBatal()
                val label = if (klipSuara.size > 1) "Mendengarkan klip ${urut + 1} dari ${klipSuara.size}" else "Mendengarkan suara video"
                onTahap(label, 0)
                val pcm = pcm16k(ctx, Uri.parse(k.uri), k.mulaiMs, k.akhirMs)
                if (pcm.size < HZ / 2) return@forEachIndexed
                val mentah = Whisper.transkrip(w, pcm, bahasa, 42, object : Whisper.Pendengar {
                    override fun kemajuan(persen: Int) = onTahap(label, persen)
                })
                if (dibatalkan) throw TranskripBatal()
                val teks = String(mentah, Charsets.UTF_8)
                Log.i("RacikWhisper", "klip $i: $teks")
                for (baris in teks.lines()) {
                    val b = baris.split('\t')
                    if (b.size < 3) continue
                    val t0 = b[0].toLongOrNull() ?: continue
                    val t1 = b[1].toLongOrNull() ?: continue
                    val isi = rapikan(b.subList(2, b.size).joinToString(" "))
                    if (isi.isEmpty()) continue
                    val mulai = awalKlip[i] + (t0 / k.kecepatan).toLong()
                    val akhir = awalKlip[i] + (minOf(t1, k.panjangMs) / k.kecepatan).toLong()
                    if (akhir - mulai < 120) continue
                    hasil += BarisSub(mulaiMs = mulai, akhirMs = akhir.coerceAtMost(awalKlip[i] + k.tampilMs), teks = isi)
                }
            }
            return gabungPendek(hasil.sortedBy { it.mulaiMs })
        } finally {
            Whisper.lepas(w)
        }
    }

    /** Buang tanda khusus whisper seperti [Musik] atau (tertawa) dan spasi berlebih. */
    fun rapikan(s: String): String = s
        .replace(Regex("\\[[^\\]]*\\]"), " ")
        .replace(Regex("\\([^)]*\\)"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('-', ' ')

    /** Gabungkan potongan yang terlalu pendek (sepatah kata) dengan baris sebelumnya bila muat. */
    private fun gabungPendek(d: List<BarisSub>): List<BarisSub> {
        val hasil = ArrayList<BarisSub>()
        for (b in d) {
            val akhir = hasil.lastOrNull()
            if (akhir != null && b.teks.length <= 8 && akhir.teks.length + b.teks.length < 46 && b.mulaiMs - akhir.akhirMs < 400) {
                hasil[hasil.lastIndex] = akhir.copy(akhirMs = b.akhirMs, teks = akhir.teks + " " + b.teks)
            } else {
                // hindari tumpang tindih
                val mulai = if (akhir != null) maxOf(b.mulaiMs, akhir.akhirMs) else b.mulaiMs
                if (b.akhirMs - mulai >= 120) hasil += b.copy(mulaiMs = mulai)
            }
        }
        return hasil
    }
}
