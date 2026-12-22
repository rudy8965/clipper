package id.racik.editor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.racik.editor.data.Galeri
import id.racik.editor.editor.EditorState
import id.racik.editor.editor.buatFotoBeku
import id.racik.editor.media.AmbilSuara
import id.racik.editor.media.ElevenLabs
import id.racik.editor.media.GagalAi
import id.racik.editor.media.Gemini
import id.racik.editor.media.Ketukan
import id.racik.editor.media.Latar
import id.racik.editor.media.LatarBaru
import id.racik.editor.media.Pengaturan
import id.racik.editor.media.PotongTerbaik
import id.racik.editor.media.SuaraTeks
import id.racik.editor.model.GudangTemplate
import id.racik.editor.model.MusikProyek
import id.racik.editor.model.TemplateVideo
import java.util.Locale
import id.racik.editor.media.EfekSuara
import id.racik.editor.media.GambarOverlay
import id.racik.editor.media.GambarSampul
import id.racik.editor.media.GambarStiker
import id.racik.editor.media.Pengekspor
import id.racik.editor.model.BentukOverlay
import id.racik.editor.model.Filter
import id.racik.editor.model.JenisStiker
import id.racik.editor.model.JenisSuara
import id.racik.editor.model.KURVA
import id.racik.editor.model.Klip
import id.racik.editor.model.LapisOverlay
import id.racik.editor.model.LapisStiker
import id.racik.editor.model.LapisSuara
import id.racik.editor.model.LapisTeks
import id.racik.editor.model.Potong
import id.racik.editor.model.Proyek
import id.racik.editor.model.Sampul
import id.racik.editor.model.Sesuaian
import id.racik.editor.model.Transisi
import id.racik.editor.model.ZoomKlip
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sqrt

/** Uji fitur tahap 4: kurangi bising, ketukan, potong terbaik, green screen, hapus latar, suara teks, template, AI tanpa kunci. */
@RunWith(AndroidJUnit4::class)
class UjiTahap4 {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ins.targetContext
    private val uji: Context = ins.context
    private val laporan = File(ctx.getExternalFilesDir(null), "laporan.txt")
    private val folderHasil = File(ctx.getExternalFilesDir(null), "hasil").apply { mkdirs() }
    private val argumen = InstrumentationRegistry.getArguments()
    private val saring = argumen.getString("saring")?.split(",")?.map { it.trim().replace("_", " ") }?.filter { it.isNotEmpty() && it != "-" }.orEmpty()
    private var lulus = 0
    private var gagal = 0

    private fun boleh(nama: String) = saring.isEmpty() || saring.any { nama.contains(it) }

    private fun catat(s: String) {
        Log.i("RACIK_UJI", s)
        laporan.appendText(s + "\n")
    }

    private fun hasil(nama: String, ok: Boolean, ket: String) {
        if (ok) lulus++ else gagal++
        catat("${if (ok) "LULUS" else "SALAH"} | $nama | $ket")
    }

    private fun keGaleri(nama: String): Uri {
        val mime = when {
            nama.endsWith(".mp4") -> "video/mp4"
            nama.endsWith(".png") -> "image/png"
            nama.endsWith(".jpg") -> "image/jpeg"
            nama.endsWith(".mp3") -> "audio/mpeg"
            else -> "audio/mp4"
        }
        val (koleksi, dir) = when {
            mime.startsWith("video") -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MOVIES
            mime.startsWith("image") -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_PICTURES
            else -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MUSIC
        }
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "uji4_${System.nanoTime()}_$nama")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/RacikUji")
        }
        val uri = ctx.contentResolver.insert(koleksi, cv) ?: error("MediaStore menolak $nama")
        ctx.contentResolver.openOutputStream(uri)!!.use { out -> uji.assets.open("uji/$nama").use { it.copyTo(out) } }
        return uri
    }

    private fun klip(nama: String): Klip = Galeri.keKlip(ctx, keGaleri(nama)) ?: error("gagal membaca $nama")

    private fun ekspor(nama: String, p: Proyek, res: Int = 720): Uri? {
        val selesai = CountDownLatch(1)
        var uri: Uri? = null
        var galat: String? = null
        val e = Pengekspor(ctx)
        val mulai = System.currentTimeMillis()
        ins.runOnMainSync {
            e.mulai(p, res, 30, onProgres = {}, onSelesai = { uri = it; selesai.countDown() }, onGagal = { galat = it; selesai.countDown() })
        }
        if (!selesai.await(10, TimeUnit.MINUTES)) {
            ins.runOnMainSync { e.batal() }
            hasil(nama, false, "MACET: ekspor tidak selesai 10 menit")
            return null
        }
        if (galat != null || uri == null) {
            hasil(nama, false, "GAGAL ekspor: $galat")
            return null
        }
        catat("   ekspor $nama ${(System.currentTimeMillis() - mulai) / 1000}s")
        runCatching {
            ctx.contentResolver.openInputStream(uri!!)!!.use { inp ->
                File(folderHasil, "t4_" + nama.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".mp4").outputStream().use { inp.copyTo(it) }
            }
        }
        return uri
    }

    private fun trek(uri: Uri): Pair<Long, Long> {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        var v = -1L; var a = -1L
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            val d = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000 else -1
            if (f.getString(MediaFormat.KEY_MIME)!!.startsWith("video")) v = d else a = d
        }
        ex.release()
        return v to a
    }

    private fun sinkron(nama: String, uri: Uri, harap: Long) {
        val (v, a) = trek(uri)
        hasil("$nama durasi", abs(v - harap) < 450 && abs(a - v) < 400, "video $v ms (harus $harap), suara $a ms")
    }

    private fun bingkai(r: MediaMetadataRetriever, tMs: Long): Bitmap? = r.getFrameAtTime(tMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)

    /** Rata-rata warna (r, g, b) di sekitar titik fx, fy (pecahan). */
    private fun warna(b: Bitmap, fx: Float, fy: Float, jari: Int = 6): IntArray {
        val cx = (fx * b.width).toInt().coerceIn(jari, b.width - 1 - jari)
        val cy = (fy * b.height).toInt().coerceIn(jari, b.height - 1 - jari)
        var r = 0; var g = 0; var bl = 0; var n = 0
        for (y in cy - jari..cy + jari) for (x in cx - jari..cx + jari) {
            val c = b.getPixel(x, y); r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++
        }
        return intArrayOf(r / n, g / n, bl / n)
    }

    private fun teks(c: IntArray) = "(${c[0]},${c[1]},${c[2]})"
    private fun merah(c: IntArray) = c[0] > 140 && c[2] < 110
    private fun biru(c: IntArray) = c[2] > 140 && c[0] < 110
    private fun terang(c: IntArray) = (c[0] + c[1] + c[2]) / 3

    /** Bagian piksel di kotak r yang berbeda jelas dari warna acuan. */
    private fun beda(b: Bitmap, r: RectF, acuan: Int): Float {
        fun k(c: Int) = intArrayOf((c shr 16) and 255, (c shr 8) and 255, c and 255)
        val l = k(acuan)
        var n = 0; var tot = 0
        var y = r.top.toInt().coerceIn(0, b.height - 1)
        while (y <= r.bottom.toInt().coerceIn(0, b.height - 1)) {
            var x = r.left.toInt().coerceIn(0, b.width - 1)
            while (x <= r.right.toInt().coerceIn(0, b.width - 1)) {
                val p = k(b.getPixel(x, y))
                if (abs(p[0] - l[0]) + abs(p[1] - l[1]) + abs(p[2] - l[2]) > 90) n++
                tot++
                x += 3
            }
            y += 3
        }
        return if (tot == 0) 0f else n.toFloat() / tot
    }

    /** Keras suara (RMS 0..1) hasil ekspor di tiap jendela waktu. */
    private fun rms(uri: Uri, jendela: List<Pair<Long, Long>>): List<Float> {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        val t = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio") }
        val f = ex.getTrackFormat(t)
        ex.selectTrack(t)
        val dec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(f, null, null, 0); dec.start()
        val jum = DoubleArray(jendela.size); val n = LongArray(jendela.size)
        val info = MediaCodec.BufferInfo()
        var hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); var kanal = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var masuk = false; var keluar = false
        while (!keluar) {
            if (!masuk) {
                val i = dec.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val sz = ex.readSampleData(dec.getInputBuffer(i)!!, 0)
                    if (sz < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); masuk = true }
                    else { dec.queueInputBuffer(i, 0, sz, ex.sampleTime, 0); ex.advance() }
                }
            }
            val o = dec.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { hz = dec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE); kanal = dec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
            else if (o >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) keluar = true
                val buf = dec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                buf.position(info.offset); buf.limit(info.offset + info.size)
                val sb = buf.asShortBuffer()
                var idx = 0
                while (sb.hasRemaining()) {
                    val v = sb.get() / 32768.0
                    val ms = info.presentationTimeUs / 1000 + (idx / kanal) * 1000L / hz
                    jendela.forEachIndexed { j, (a, b) -> if (ms in a until b) { jum[j] += v * v; n[j]++ } }
                    idx++
                }
                dec.releaseOutputBuffer(o, false)
            }
        }
        dec.stop(); dec.release(); ex.release()
        return jum.indices.map { if (n[it] == 0L) 0f else sqrt(jum[it] / n[it]).toFloat() }
    }

    private fun lewat(nama: String, ket: String) = catat("LEWAT | $nama | $ket")

    @Test
    fun tahap4() {
        catat("== BRINGAS uji tahap 4, Android ${android.os.Build.VERSION.RELEASE}")
        val polos = klip("sumber_polos.mp4")
        if (boleh("kurangi bising")) ujiBising()
        if (boleh("ketukan")) ujiKetukan(polos)
        if (boleh("potong terbaik")) ujiTerbaik(polos)
        if (boleh("green screen")) ujiGreen(polos)
        if (boleh("hapus latar")) ujiLatar()
        if (boleh("suara teks")) ujiSuaraTeks(polos)
        if (boleh("template")) ujiTemplate(polos)
        if (boleh("ai tanpa kunci")) ujiTanpaKunci()
        catat("== HASIL TAHAP 4: $lulus lulus, $gagal gagal")
    }

    private fun ujiBising() {
        val k = klip("sumber_bising.mp4")
        val jendela = listOf(1200L to 1900L, 3200L to 3900L, 200L to 900L, 2200L to 2900L)
        val u1 = ekspor("tanpa kurangi bising", Proyek(nama = "b1", klip = listOf(k))) ?: return
        val u2 = ekspor("kurangi bising", Proyek(nama = "b2", klip = listOf(k.copy(id = "b", kurangiBising = true)))) ?: return
        val a = rms(u1, jendela); val b = rms(u2, jendela)
        val sunyiA = (a[0] + a[1]) / 2; val sunyiB = (b[0] + b[1]) / 2
        val bunyiA = (a[2] + a[3]) / 2; val bunyiB = (b[2] + b[3]) / 2
        hasil("kurangi bising", sunyiB < sunyiA * 0.5f && bunyiB > bunyiA * 0.6f,
            "bising saat diam ${"%.4f".format(sunyiA)} -> ${"%.4f".format(sunyiB)}, nada ${"%.3f".format(bunyiA)} -> ${"%.3f".format(bunyiB)}")
        sinkron("kurangi bising", u2, k.tampilMs)
    }

    private fun ujiKetukan(polos: Klip) {
        val m = keGaleri("musik_ketukan.mp3").toString()
        val k = Ketukan.cari(ctx, m, 12_000)
        val jarak = k.zipWithNext { a, b -> b - a }
        val rata = if (jarak.isEmpty()) 0 else jarak.average().toInt()
        hasil("ketukan terdeteksi", k.size in 20..26 && abs(rata - 500) < 25, "${k.size} ketukan, jarak rata-rata $rata ms (harus 500)")
        val p = Proyek(nama = "uji ketukan", klip = listOf(polos, polos.copy(id = "b"), polos.copy(id = "c")),
            musik = MusikProyek(m, "ketukan", 12_000, ketukan = k))
        val q = Ketukan.potongKlip(p, k, 2)
        val titik = listOf(0L) + k.filter { it > 150 }
        val harap = listOf(titik[2] - titik[0], titik[4] - titik[2], titik[6] - titik[4])
        val dapat = q.klip.map { it.tampilMs }
        hasil("potong ikut ketukan", dapat.zip(harap).all { (a, b) -> abs(a - b) <= 2 }, "klip $dapat, harus $harap")
        val u = ekspor("potong ikut ketukan", q) ?: return
        sinkron("potong ikut ketukan", u, q.durasiMs)
    }

    private fun ujiTerbaik(polos: Klip) {
        val bising = klip("sumber_bising.mp4")
        val p = Proyek(nama = "uji terbaik", klip = listOf(polos, bising, polos.copy(id = "c")))
        val hasilK = PotongTerbaik.pilih(ctx, p, 6000)
        val tot = hasilK.sumOf { it.tampilMs }
        hasil("potong terbaik", hasilK.isNotEmpty() && tot in 6000..10000, "${hasilK.size} potongan, total $tot ms")
        if (hasilK.isEmpty()) return
        val u = ekspor("potong terbaik", p.copy(klip = hasilK)) ?: return
        sinkron("potong terbaik", u, tot)
    }

    private fun ujiGreen(polos: Klip) {
        val h = klip("sumber_hijau.mp4")
        val o = LapisOverlay(uri = h.uri, foto = false, lebarAsli = h.lebar, tinggiAsli = h.tinggi, mulaiMs = 0, akhirMs = 4000,
            durasiAsliMs = h.durasiAsliMs, bentuk = BentukOverlay.PENUH, kunciWarna = 0xFF00FF00.toInt(), volume = 0f)
        val u = ekspor("green screen", Proyek(nama = "uji green", klip = listOf(polos), overlay = listOf(o))) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, u) }
        val b = bingkai(r, 2000)
        r.release()
        if (b == null) { hasil("green screen", false, "bingkai kosong"); return }
        val sudut = warna(b, 0.1f, 0.1f); val tengah = warna(b, 0.5f, 0.5f)
        hasil("green screen", abs(sudut[1] - 128) < 25 && abs(sudut[0] - 128) < 25 && merah(tengah), "sudut ${teks(sudut)} (harus abu-abu), tengah ${teks(tengah)} (harus merah)")
        sinkron("green screen", u, polos.tampilMs)
    }

    private fun ujiLatar() {
        val k = klip("sumber_belah.mp4")
        val baru = try {
            Latar.jalankan(ctx, k, LatarBaru.HIJAU, null) {}
        } catch (e: Throwable) { hasil("hapus latar", false, "galat ${e.javaClass.simpleName}: ${e.message}"); return }
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, Uri.parse(baru.uri)) }
        val b = bingkai(r, 1000)
        r.release()
        val c = b?.let { warna(it, 0.2f, 0.5f) } ?: intArrayOf(0, 0, 0)
        val (v, a) = trek(Uri.parse(baru.uri))
        // tanpa orang di gambar, seluruh latar diganti hijau
        hasil("hapus latar", c[1] > 180 && c[0] < 90 && abs(v - 4000) < 300 && a > 0, "warna ${teks(c)} (harus hijau), video $v ms, suara $a ms")
        val u = ekspor("hapus latar diekspor", Proyek(nama = "uji latar", klip = listOf(baru))) ?: return
        sinkron("hapus latar diekspor", u, baru.tampilMs)
    }

    private fun ujiSuaraTeks(polos: Klip) {
        val f = try {
            SuaraTeks.buat(ctx, "Halo semua, ini suara dari teks.", Locale("id", "ID"), 1f, 1f)
        } catch (e: SuaraTeks.Gagal) {
            // emulator uji mungkin tidak punya suara bahasa Indonesia
            runCatching { SuaraTeks.buat(ctx, "Hello everyone, this is text to speech.", Locale.US, 1f, 1f) }.getOrElse {
                lewat("suara teks", "mesin suara emulator tidak tersedia: ${e.message}"); return
            }
        }
        val d = AmbilSuara.durasiMs(ctx, Uri.fromFile(f))
        hasil("suara teks berkas", d in 800..10_000, "$d ms")
        val ls = LapisSuara(uri = Uri.fromFile(f).toString(), nama = "suara", jenis = JenisSuara.SUARA_TEKS, mulaiMs = 500, panjangMs = d)
        val u = ekspor("suara teks", Proyek(nama = "uji tts", klip = listOf(polos.copy(volume = 0f)), suara = listOf(ls))) ?: return
        val k = rms(u, listOf(0L to 400L, 600L to minOf(500L + d, 4800L)))
        hasil("suara teks terdengar", k[0] < 0.005f && k[1] > 0.01f, "sebelum ${"%.4f".format(k[0])}, saat bicara ${"%.3f".format(k[1])}")
    }

    private fun ujiTemplate(polos: Klip) {
        val dasar = Proyek(nama = "uji template", klip = listOf(polos, polos.copy(id = "b"), polos.copy(id = "c")))
        TemplateVideo.BAWAAN.forEach { t ->
            val p = t.pasang(dasar)
            val ok = p.klip.drop(1).all { it.transisi == t.transisi } && p.klip[0].transisi == Transisi.TANPA &&
                p.klip.all { it.filter == t.filter } && p.teks.size == t.teks.size && p.stiker.size == t.stiker.size && p.templateSub == t.templateSub
            hasil("template ${t.nama} dipasang", ok, "filter ${p.klip[0].filter.label}, transisi ${p.klip[1].transisi.label}, ${p.teks.size} teks, ${p.stiker.size} stiker")
        }
        val t = TemplateVideo.BAWAAN.first { it.nama == "Promo produk" }
        val u = ekspor("template Promo produk", t.pasang(dasar)) ?: return
        sinkron("template Promo produk", u, dasar.durasiMs)
        // simpan template sendiri lalu pasang
        val milik = TemplateVideo.dariProyek("Punyaku", t.pasang(dasar))
        GudangTemplate.simpan(ctx, milik)
        val dibaca = GudangTemplate.semua(ctx).firstOrNull { it.id == milik.id }
        val p2 = dibaca?.pasang(dasar)
        hasil("template sendiri", p2 != null && p2.klip[1].transisi == t.transisi && p2.teks.size == 1, "dibaca ${dibaca != null}, transisi ${p2?.klip?.get(1)?.transisi}")
        GudangTemplate.hapus(ctx, milik.id)
    }

    private fun ujiTanpaKunci() {
        Pengaturan.simpan(ctx, "", "", "", "")
        val a = runCatching { ElevenLabs.daftarSuara(ctx) }.exceptionOrNull()
        val b = runCatching { Gemini.gambar(ctx, "kucing", "1:1") }.exceptionOrNull()
        hasil("ai tanpa kunci", a is GagalAi && b is GagalAi && a.message!!.contains("belum diisi") && b.message!!.contains("belum diisi"),
            "ElevenLabs: ${a?.message}; Gemini: ${b?.message}")
    }
}
