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
import id.racik.editor.media.Balik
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

/** Uji fitur tahap 3: filter, warna, zoom, cermin, crop, transisi, stiker, overlay, balik, bekukan, kurva, suara, sampul. */
@RunWith(AndroidJUnit4::class)
class UjiTahap3 {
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
            put(MediaStore.MediaColumns.DISPLAY_NAME, "uji3_${System.nanoTime()}_$nama")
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
                File(folderHasil, "t3_" + nama.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".mp4").outputStream().use { inp.copyTo(it) }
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

    @Test
    fun tahap3() {
        catat("== BRINGAS uji tahap 3, Android ${android.os.Build.VERSION.RELEASE}")
        val polos = klip("sumber_polos.mp4")
        val belah = klip("sumber_belah.mp4")
        if (boleh("filter")) ujiFilter(polos, belah)
        if (boleh("sesuaikan")) ujiSesuaikan(polos, belah)
        if (boleh("zoom cermin crop")) ujiZoomCerminCrop(belah)
        if (boleh("transisi")) ujiTransisi()
        if (boleh("stiker")) ujiStiker(polos)
        if (boleh("overlay")) ujiOverlay(polos, belah)
        if (boleh("balik")) ujiBalik()
        if (boleh("bekukan")) ujiBekukan()
        if (boleh("kurva")) ujiKurva(polos)
        if (boleh("efek suara")) ujiEfekSuara(polos)
        if (boleh("sampul")) ujiSampul(polos)
        if (boleh("gabungan tahap 3")) ujiGabungan(polos, belah)
        catat("== HASIL TAHAP 3: $lulus lulus, $gagal gagal")
    }

    private fun potong(k: Klip, ms: Long, id: String) = k.copy(id = id, akhirMs = k.mulaiMs + ms)

    private fun ujiFilter(polos: Klip, belah: Klip) {
        val daftar = Filter.entries
        val p = Proyek(nama = "uji filter", klip = daftar.mapIndexed { i, f -> potong(polos, 700, "f$i").copy(filter = f) })
        val uri = ekspor("filter 8 pilihan", p) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        val c = daftar.indices.map { i -> bingkai(r, i * 700L + 350)?.let { warna(it, 0.5f, 0.5f) } ?: intArrayOf(0, 0, 0) }
        r.release()
        val asli = c[0]
        daftar.forEachIndexed { i, f ->
            val x = c[i]
            val d = abs(x[0] - asli[0]) + abs(x[1] - asli[1]) + abs(x[2] - asli[2])
            val ok = when (f) {
                Filter.ASLI -> abs(x[0] - 128) < 14 && abs(x[2] - 128) < 14
                Filter.HANGAT -> x[0] - x[2] > 12
                Filter.DINGIN -> x[2] - x[0] > 12
                Filter.CERAH -> terang(x) > terang(asli) + 8
                Filter.HP -> abs(x[0] - x[1]) < 10 && abs(x[1] - x[2]) < 10
                else -> d > 10
            }
            hasil("filter ${f.label}", ok, "warna ${teks(x)}, asli ${teks(asli)}")
        }
        // hitam putih pada merah/biru + kekuatan setengah
        val p2 = Proyek(nama = "uji hp", klip = listOf(belah.copy(filter = Filter.HP), belah.copy(id = "b", filter = Filter.HP, kuatFilter = 0.5f)))
        val u2 = ekspor("filter hitam putih + kekuatan", p2) ?: return
        val r2 = MediaMetadataRetriever().apply { setDataSource(ctx, u2) }
        val a = bingkai(r2, 1500)?.let { warna(it, 0.25f, 0.5f) } ?: intArrayOf(0, 0, 0)
        val b = bingkai(r2, 5500)?.let { warna(it, 0.25f, 0.5f) } ?: intArrayOf(0, 0, 0)
        r2.release()
        hasil("filter hitam putih pada merah", abs(a[0] - a[2]) < 14, "warna ${teks(a)}")
        hasil("filter kekuatan 50%", b[0] - b[2] > 30 && b[0] - b[2] < (224 - 32), "warna ${teks(b)}")
        sinkron("filter hitam putih + kekuatan", u2, 8000)
    }

    private fun ujiSesuaikan(polos: Klip, belah: Klip) {
        val kasus = listOf(
            "kecerahan +" to Sesuaian(kecerahan = 0.8f),
            "kecerahan -" to Sesuaian(kecerahan = -0.8f),
            "kontras +" to Sesuaian(kontras = 0.8f),
            "suhu hangat" to Sesuaian(suhu = 1f),
            "suhu dingin" to Sesuaian(suhu = -1f),
            "bayangan +" to Sesuaian(bayangan = 1f),
            "ketajaman" to Sesuaian(ketajaman = 1f),
        )
        val p = Proyek(nama = "uji sesuaikan", klip = kasus.mapIndexed { i, (_, a) -> potong(polos, 700, "s$i").copy(atur = a) } +
            potong(belah, 700, "sat").copy(atur = Sesuaian(saturasi = -1f)))
        val uri = ekspor("sesuaikan warna", p) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        kasus.forEachIndexed { i, (nama, _) ->
            val x = bingkai(r, i * 700L + 350)?.let { warna(it, 0.5f, 0.5f) } ?: intArrayOf(0, 0, 0)
            val ok = when (nama) {
                "kecerahan +" -> terang(x) > 160
                "kecerahan -" -> terang(x) < 96
                "kontras +" -> abs(terang(x) - 128) < 20
                "suhu hangat" -> x[0] - x[2] > 25
                "suhu dingin" -> x[2] - x[0] > 25
                "bayangan +" -> terang(x) > 140
                else -> abs(terang(x) - 128) < 20
            }
            hasil("sesuaikan $nama", ok, "warna ${teks(x)}")
        }
        val s = bingkai(r, kasus.size * 700L + 350)?.let { warna(it, 0.25f, 0.5f) } ?: intArrayOf(0, 0, 0)
        r.release()
        hasil("sesuaikan saturasi -100", abs(s[0] - s[2]) < 14, "merah jadi ${teks(s)}")
        sinkron("sesuaikan warna", uri, (kasus.size + 1) * 700L)
    }

    private fun ujiZoomCerminCrop(belah: Klip) {
        val bingkaiK = klip("sumber_bingkai.mp4")
        val p = Proyek(
            nama = "uji zoom", klip = listOf(
                bingkaiK.copy(zoom = ZoomKlip.MASUK),
                belah.copy(id = "c", cermin = true),
                belah.copy(id = "k", potong = Potong(kiri = 0.5f)),
                belah.copy(id = "g", zoom = ZoomKlip.KIRI),
            )
        )
        val uri = ekspor("zoom cermin crop", p) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        val awal = bingkai(r, 100)?.let { warna(it, 0.02f, 0.5f, 3) } ?: intArrayOf(0, 0, 0)
        val akhir = bingkai(r, 3850)?.let { warna(it, 0.02f, 0.5f, 3) } ?: intArrayOf(0, 0, 0)
        hasil("zoom halus masuk", terang(awal) > 200 && terang(akhir) < 170, "tepi kiri awal ${teks(awal)} (bingkai putih), akhir ${teks(akhir)} (sudah diperbesar)")
        val cKiri = bingkai(r, 6000)?.let { warna(it, 0.25f, 0.5f) } ?: intArrayOf(0, 0, 0)
        val cKanan = bingkai(r, 6000)?.let { warna(it, 0.75f, 0.5f) } ?: intArrayOf(0, 0, 0)
        hasil("cermin", biru(cKiri) && merah(cKanan), "kiri ${teks(cKiri)} harus biru, kanan ${teks(cKanan)} harus merah")
        val k1 = bingkai(r, 10000)?.let { warna(it, 0.1f, 0.5f) } ?: intArrayOf(0, 0, 0)
        val k2 = bingkai(r, 10000)?.let { warna(it, 0.9f, 0.5f) } ?: intArrayOf(0, 0, 0)
        hasil("crop kiri 50%", biru(k1) && biru(k2), "kiri ${teks(k1)}, kanan ${teks(k2)} (harus biru semua)")
        // geser kiri: batas merah/biru bergerak
        fun batas(b: Bitmap): Float {
            val y = b.height / 2
            for (x in 0 until b.width) if (Color.blue(b.getPixel(x, y)) > Color.red(b.getPixel(x, y))) return x.toFloat() / b.width
            return 1f
        }
        val g1 = bingkai(r, 12100)?.let { batas(it) } ?: 0f
        val g2 = bingkai(r, 15850)?.let { batas(it) } ?: 0f
        r.release()
        hasil("zoom geser kiri", abs(g1 - g2) > 0.05f, "batas warna dari ${"%.2f".format(g1)} ke ${"%.2f".format(g2)}")
        sinkron("zoom cermin crop", uri, 16000)
    }

    private fun ujiTransisi() {
        val merahK = klip("sumber_merah.mp4")
        val biruK = klip("sumber_biru.mp4")
        Transisi.entries.filter { it != Transisi.TANPA }.forEach { t ->
            val p = Proyek(nama = "uji transisi", klip = listOf(merahK, biruK.copy(id = "b", transisi = t, transisiMs = 1000)))
            val nama = "transisi ${t.label}"
            val uri = ekspor(nama, p) ?: return@forEach
            val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
            val sebelum = bingkai(r, 1800)?.let { warna(it, 0.5f, 0.5f) } ?: intArrayOf(0, 0, 0)
            val tengah = bingkai(r, 2500)
            val sesudah = bingkai(r, 3500)?.let { warna(it, 0.5f, 0.5f) } ?: intArrayOf(0, 0, 0)
            val m = tengah?.let { warna(it, 0.5f, 0.5f) } ?: intArrayOf(0, 0, 0)
            val ok = when (t) {
                Transisi.PUDAR, Transisi.ZOOM, Transisi.PUTAR -> m[0] > 50 && m[2] > 50
                Transisi.HITAM -> terang(m) < 50
                Transisi.KEDIP -> terang(m) > 190
                Transisi.GESER_KIRI -> tengah != null && merah(warna(tengah, 0.25f, 0.5f)) && biru(warna(tengah, 0.75f, 0.5f))
                Transisi.GESER_ATAS -> tengah != null && merah(warna(tengah, 0.5f, 0.25f)) && biru(warna(tengah, 0.5f, 0.75f))
                Transisi.TANPA -> true
            }
            val ket = if (tengah != null && (t == Transisi.GESER_KIRI || t == Transisi.GESER_ATAS))
                "kiri/atas ${teks(warna(tengah, 0.25f, 0.25f))}, kanan/bawah ${teks(warna(tengah, 0.75f, 0.75f))}" else "tengah ${teks(m)}"
            r.release()
            hasil(nama, ok && merah(sebelum) && biru(sesudah), "$ket, sebelum ${teks(sebelum)}, sesudah ${teks(sesudah)}")
            sinkron(nama, uri, 4000)
        }
    }

    private fun ujiStiker(polos: Klip) {
        val jenis = JenisStiker.entries.filter { it != JenisStiker.GAMBAR }
        val logo = keGaleri("foto.jpg").toString()
        val st = jenis.mapIndexed { i, j -> LapisStiker(jenis = j, mulaiMs = i * 500L, akhirMs = i * 500L + 500, x = 0.5f, y = 0.4f, ukuran = 0.4f, goyang = i % 2 == 0) } +
            LapisStiker(jenis = JenisStiker.GAMBAR, uri = logo, mulaiMs = jenis.size * 500L, akhirMs = jenis.size * 500L + 500, x = 0.5f, y = 0.4f, ukuran = 0.5f)
        val total = st.last().akhirMs
        val klipList = ArrayList<Klip>()
        var t = 0L; var n = 0
        while (t < total) { klipList += polos.copy(id = "p${n++}"); t += polos.tampilMs }
        val p = Proyek(nama = "uji stiker", klip = klipList, stiker = st)
        val uri = ekspor("stiker", p) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        st.forEach { s ->
            val b = bingkai(r, s.mulaiMs + 380) ?: run { hasil("stiker ${s.jenis.label}", false, "bingkai kosong"); return@forEach }
            val f = beda(b, GambarStiker.kotak(ctx, 720, 1280, s), Color.rgb(128, 128, 128))
            hasil("stiker ${s.jenis.label}", f > 0.08f, "isi kotak ${"%.2f".format(f)} (harus > 0,08)")
        }
        val sesudah = bingkai(r, total + 300)
        r.release()
        if (sesudah != null) {
            val f = beda(sesudah, GambarStiker.kotak(ctx, 720, 1280, st.last()), Color.rgb(128, 128, 128))
            hasil("stiker hilang setelah waktunya", f < 0.01f, "isi ${"%.3f".format(f)}")
        }
        sinkron("stiker", uri, klipList.sumOf { it.tampilMs })
    }

    private fun ujiOverlay(polos: Klip, belah: Klip) {
        val ov = LapisOverlay(uri = belah.uri, foto = false, nama = "belah", lebarAsli = belah.lebar, tinggiAsli = belah.tinggi,
            mulaiMs = 500, akhirMs = 3500, durasiAsliMs = belah.durasiAsliMs, x = 0.5f, y = 0.5f, lebar = 0.6f, bentuk = BentukOverlay.LINGKARAN, volume = 1f)
        val foto = klip("foto.jpg")
        val ovFoto = LapisOverlay(uri = foto.uri, foto = true, nama = "foto", lebarAsli = foto.lebar, tinggiAsli = foto.tinggi,
            mulaiMs = 5500, akhirMs = 7000, bentuk = BentukOverlay.PENUH, tembus = 0.5f)
        val p = Proyek(nama = "uji overlay", klip = listOf(polos.copy(volume = 0f), polos.copy(id = "b", volume = 0f)), overlay = listOf(ov, ovFoto))
        val uri = ekspor("overlay video + foto", p) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        val b = bingkai(r, 2000)
        if (b != null) {
            val kotak = GambarOverlay.kotak(720, 1280, ov)
            val kiri = warna(b, (kotak.left + kotak.width() * 0.3f) / 720f, 0.5f)
            val kanan = warna(b, (kotak.left + kotak.width() * 0.7f) / 720f, 0.5f)
            val sudut = warna(b, (kotak.left + 8) / 720f, (kotak.top + 8) / 1280f, 3)
            hasil("overlay video lingkaran", merah(kiri) && biru(kanan) && abs(terang(sudut) - 128) < 25,
                "kiri ${teks(kiri)}, kanan ${teks(kanan)}, sudut luar lingkaran ${teks(sudut)}")
        } else hasil("overlay video lingkaran", false, "bingkai kosong")
        val sebelum = bingkai(r, 200)?.let { warna(it, 0.4f, 0.5f) } ?: intArrayOf(0, 0, 0)
        hasil("overlay belum tampil sebelum waktunya", abs(terang(sebelum) - 128) < 15, "warna ${teks(sebelum)}")
        val f = bingkai(r, 6200)
        if (f != null) {
            val d = beda(f, RectF(0f, 0f, 720f, 1280f), Color.rgb(128, 128, 128))
            hasil("overlay foto penuh tembus 50%", d > 0.05f, "bagian berubah ${"%.2f".format(d)}")
        }
        r.release()
        val (aMasuk, aSunyi) = rms(uri, listOf(1000L to 3000L, 4000L to 5000L)).let { it[0] to it[1] }
        hasil("overlay suara", aMasuk > 0.02f && aSunyi < 0.01f, "keras saat overlay ${"%.3f".format(aMasuk)}, sesudahnya ${"%.4f".format(aSunyi)}")
        sinkron("overlay video + foto", uri, 10000)
    }

    private fun ujiBalik() {
        for (nama in listOf("sumber_gradasi.mp4", "sumber_gradasi_hp.mp4")) {
            val k = klip(nama)
            val label = if (nama.contains("hp")) "balik video HP" else "balik video"
            val baru = try {
                Balik.jalankan(ctx, k) { }
            } catch (e: Throwable) {
                hasil(label, false, "galat ${e.javaClass.simpleName}: ${e.message}"); continue
            }
            val rotAsli = MediaMetadataRetriever().run {
                setDataSource(ctx, Uri.parse(k.uri))
                val x = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                release(); x
            }
            val r = MediaMetadataRetriever().apply { setDataSource(ctx, Uri.parse(baru.uri)) }
            val awal = bingkai(r, 100)?.let { terang(warna(it, 0.5f, 0.5f)) } ?: -1
            val akhir = bingkai(r, baru.durasiAsliMs - 150)?.let { terang(warna(it, 0.5f, 0.5f)) } ?: -1
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            r.release()
            val (v, a) = trek(Uri.parse(baru.uri))
            hasil(label, awal > 200 && akhir < 60 && abs(baru.durasiAsliMs - 4000) < 300 && a > 0 && rot == rotAsli && (k.lebar > k.tinggi) == (baru.lebar > baru.tinggi),
                "terang awal $awal (harus terang), akhir $akhir (harus gelap), panjang ${baru.durasiAsliMs} ms, video $v, suara $a, rotasi $rot (asli $rotAsli)")
            val p = Proyek(nama = "uji balik", klip = listOf(baru))
            val uri = ekspor("$label diekspor", p) ?: continue
            sinkron("$label diekspor", uri, baru.tampilMs)
        }
    }

    private fun ujiBekukan() {
        val k = klip("sumber_gradasi.mp4")
        val st = EditorState(Proyek(nama = "uji beku", klip = listOf(k))) { }
        st.waktuMs = 2000
        val foto = buatFotoBeku(ctx, st.proyek, 2000)
        if (foto == null) { hasil("bekukan", false, "bingkai tidak terambil"); return }
        ins.runOnMainSync { st.sisipBeku(foto) }
        val p = st.proyek
        hasil("bekukan susunan", p.klip.size == 3 && p.klip[1].foto && p.durasiMs == k.tampilMs + 2000, "${p.klip.size} klip, ${p.durasiMs} ms (harus ${k.tampilMs + 2000})")
        val uri = ekspor("bekukan", p) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        val a = bingkai(r, 2300)?.let { terang(warna(it, 0.5f, 0.5f)) } ?: -1
        val b = bingkai(r, 3700)?.let { terang(warna(it, 0.5f, 0.5f)) } ?: -1
        val c = bingkai(r, 5800)?.let { terang(warna(it, 0.5f, 0.5f)) } ?: -1
        r.release()
        hasil("bekukan gambar diam", abs(a - b) < 8 && a in 90..170 && c > b + 40, "di 2,3 dtk $a, di 3,7 dtk $b (harus sama), di 5,8 dtk $c (lanjut terang)")
        sinkron("bekukan", uri, 6000)
    }

    private fun ujiKurva(polos: Klip) {
        KURVA.forEach { (nama, titik) ->
            val st = EditorState(Proyek(nama = "uji kurva", klip = listOf(polos))) { }
            ins.runOnMainSync { st.pasangKurva(polos.id, nama, titik) }
            val p0 = st.proyek
            val potongan = p0.klip.size
            // zoom dipasang ke semua potongan
            ins.runOnMainSync { st.ubahTampilan(st.proyek.klip[0].id) { it.copy(zoom = ZoomKlip.MASUK) } }
            val p = st.proyek
            val semuaZoom = p.klip.all { it.zoom == ZoomKlip.MASUK }
            val uri = ekspor("kurva $nama", p) ?: return@forEach
            hasil("kurva $nama susunan", potongan == 8 && semuaZoom, "$potongan potongan, zoom di semua = $semuaZoom, panjang ${p.durasiMs} ms")
            sinkron("kurva $nama", uri, p.durasiMs)
            ins.runOnMainSync { st.hapusKurva(st.proyek.klip[0].id) }
            hasil("kurva $nama dihapus", st.proyek.klip.size == 1 && st.proyek.durasiMs == polos.tampilMs, "${st.proyek.klip.size} klip, ${st.proyek.durasiMs} ms")
        }
    }

    private fun ujiEfekSuara(polos: Klip) {
        EfekSuara.DAFTAR.forEach { e ->
            val f = EfekSuara.berkas(ctx, e)
            val ms = (f.length() - 44) / 2 * 1000 / 44100
            hasil("efek suara ${e.nama} berkas", abs(ms - e.panjangMs) < 30 && f.length() > 1000, "$ms ms dari ${e.panjangMs} ms")
        }
        // tiga efek, dua bertumpuk (harus masuk lajur berbeda) + rekaman suara (dipakai berkas musik)
        val ding = EfekSuara.DAFTAR.first { it.kunci == "ding" }
        val tepuk = EfekSuara.DAFTAR.first { it.kunci == "tepuk" }
        val rekaman = keGaleri("musik.m4a").toString()
        val suara = listOf(
            LapisSuara(uri = Uri.fromFile(EfekSuara.berkas(ctx, ding)).toString(), nama = "Ding", jenis = JenisSuara.EFEK, mulaiMs = 1000, panjangMs = ding.panjangMs),
            LapisSuara(uri = Uri.fromFile(EfekSuara.berkas(ctx, tepuk)).toString(), nama = "Tepuk", jenis = JenisSuara.EFEK, mulaiMs = 1500, panjangMs = tepuk.panjangMs),
            LapisSuara(uri = rekaman, nama = "Rekaman 1", jenis = JenisSuara.REKAMAN, mulaiMs = 6000, panjangMs = 2500, volume = 0.8f),
        )
        val p = Proyek(nama = "uji suara", klip = listOf(polos.copy(volume = 0f), polos.copy(id = "b", volume = 0f)), suara = suara)
        val uri = ekspor("efek suara + rekaman", p) ?: return
        val k = rms(uri, listOf(0L to 900L, 1100L to 1400L, 2000L to 3000L, 4600L to 5800L, 6500L to 8000L, 8800L to 9800L))
        hasil("efek suara di waktunya", k[0] < 0.005f && k[1] > 0.02f && k[2] > 0.02f && k[3] < 0.01f && k[4] > 0.02f && k[5] < 0.01f,
            "sunyi ${"%.4f".format(k[0])}, ding ${"%.3f".format(k[1])}, tepuk ${"%.3f".format(k[2])}, jeda ${"%.4f".format(k[3])}, rekaman ${"%.3f".format(k[4])}, akhir ${"%.4f".format(k[5])}")
        sinkron("efek suara + rekaman", uri, 10000)
    }

    private fun ujiSampul(polos: Klip) {
        val p = Proyek(nama = "uji sampul", klip = listOf(polos),
            sampul = Sampul(waktuMs = 1000, judul = "LIBURAN SERU", gaya = 1, tempelDiAwal = true))
        val b = GambarSampul.buat(ctx, p, 720, 1280)
        hasil("sampul dibuat", b != null && b.width == 720, "ukuran ${b?.width}x${b?.height}")
        val uri = ekspor("sampul ditempel", p) ?: return
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        val zona = RectF(60f, 560f, 660f, 720f)
        val awal = bingkai(r, 0)?.let { beda(it, zona, Color.rgb(128, 128, 128)) } ?: 0f
        val nanti = bingkai(r, 1500)?.let { beda(it, zona, Color.rgb(128, 128, 128)) } ?: 1f
        r.release()
        hasil("sampul di bingkai pertama", awal > 0.05f && nanti < 0.01f, "judul di awal ${"%.2f".format(awal)}, di 1,5 dtk ${"%.3f".format(nanti)}")
        sinkron("sampul ditempel", uri, 5000)
        val disimpan = id.racik.editor.editor.simpanGambarKeGaleri(ctx, b!!, "uji")
        hasil("sampul disimpan ke galeri", disimpan, "")
    }

    private fun ujiGabungan(polos: Klip, belah: Klip) {
        val merahK = klip("sumber_merah.mp4")
        val biruK = klip("sumber_biru.mp4")
        val st = EditorState(Proyek(nama = "uji gabungan 3", klip = listOf(merahK.copy(filter = Filter.SINEMA, zoom = ZoomKlip.MASUK), biruK.copy(id = "b", transisi = Transisi.PUDAR), belah.copy(id = "c", cermin = true, transisi = Transisi.GESER_KIRI)))) { }
        ins.runOnMainSync { st.pasangKurva("c", "Montage", KURVA.getValue("Montage")) }
        val ding = EfekSuara.DAFTAR.first { it.kunci == "pop" }
        val p = st.proyek.copy(
            teks = listOf(LapisTeks(teks = "Judul", mulaiMs = 0, akhirMs = 3000, y = 0.15f)),
            stiker = listOf(LapisStiker(jenis = JenisStiker.WOW, mulaiMs = 1000, akhirMs = 4000)),
            overlay = listOf(LapisOverlay(uri = polos.uri, foto = false, lebarAsli = polos.lebar, tinggiAsli = polos.tinggi, mulaiMs = 500, akhirMs = 4500, durasiAsliMs = polos.durasiAsliMs)),
            suara = listOf(LapisSuara(uri = Uri.fromFile(EfekSuara.berkas(ctx, ding)).toString(), nama = "Pop", jenis = JenisSuara.EFEK, mulaiMs = 2000, panjangMs = ding.panjangMs)),
            sampul = Sampul(waktuMs = 500, judul = "Gabungan"),
            templateSub = 3,
            subtitle = listOf(id.racik.editor.model.BarisSub(mulaiMs = 500, akhirMs = 2500, teks = "semua fitur jalan bareng")),
        )
        val uri = ekspor("gabungan tahap 3", p, 1080) ?: return
        sinkron("gabungan tahap 3", uri, p.durasiMs)
    }
}
