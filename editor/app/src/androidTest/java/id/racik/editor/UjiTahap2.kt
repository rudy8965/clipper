package id.racik.editor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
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
import id.racik.editor.media.GambarLapis
import id.racik.editor.media.Pengekspor
import id.racik.editor.media.Transkrip
import id.racik.editor.model.AnimasiTeks
import id.racik.editor.model.BarisSub
import id.racik.editor.model.TEMPLATE_SUB
import id.racik.editor.model.Klip
import id.racik.editor.model.LapisTeks
import id.racik.editor.model.MusikProyek
import id.racik.editor.model.Proyek
import id.racik.editor.model.TEMPLATE_TEKS
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Uji fitur tahap 2: teks + template, subtitle, musik, subtitle otomatis. Laporan sama seperti UjiFitur. */
@RunWith(AndroidJUnit4::class)
class UjiTahap2 {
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
            nama.endsWith(".mp3") -> "audio/mpeg"
            else -> "audio/mp4"
        }
        val (koleksi, dir) = if (mime.startsWith("video")) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MOVIES
        else MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MUSIC
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "uji2_${System.nanoTime()}_$nama")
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
                File(folderHasil, nama.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".mp4").outputStream().use { inp.copyTo(it) }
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

    /** Bagian piksel di kotak r yang berbeda jelas dari warna latar (pojok kiri atas). */
    private fun beda(b: Bitmap, r: RectF): Float {
        val latar = b.getPixel(4, 4)
        fun k(c: Int) = intArrayOf((c shr 16) and 255, (c shr 8) and 255, c and 255)
        val l = k(latar)
        var n = 0; var tot = 0
        val x0 = r.left.toInt().coerceIn(0, b.width - 1); val x1 = r.right.toInt().coerceIn(0, b.width - 1)
        val y0 = r.top.toInt().coerceIn(0, b.height - 1); val y1 = r.bottom.toInt().coerceIn(0, b.height - 1)
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                val p = k(b.getPixel(x, y))
                if (abs(p[0] - l[0]) + abs(p[1] - l[1]) + abs(p[2] - l[2]) > 90) n++
                tot++
                x += 3
            }
            y += 3
        }
        return if (tot == 0) 0f else n.toFloat() / tot
    }

    private fun bingkai(r: MediaMetadataRetriever, tMs: Long): Bitmap? = r.getFrameAtTime(tMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)

    @Test
    fun tahap2() {
        catat("== Racik uji tahap 2, Android ${android.os.Build.VERSION.RELEASE}")
        val polos = klip("sumber_polos.mp4")    // 5 dtk abu-abu
        val musik = keGaleri("musik.mp3").toString() // 5 dtk

        if (boleh("teks template")) ujiTemplate(polos)
        if (boleh("subtitle tampil")) ujiSubtitle(polos)
        if (boleh("musik")) ujiMusik(polos, musik)
        if (boleh("subtitle otomatis")) ujiOtomatis()
        if (boleh("gabungan tahap 2")) ujiGabungan(polos, musik)
        catat("== HASIL TAHAP 2: $lulus lulus, $gagal gagal")
    }

    /** 10 template, masing-masing 0,8 dtk di tengah layar, di proyek 2 klip (teks pindah klip). */
    private fun ujiTemplate(polos: Klip) {
        val k2 = polos.copy(id = "b")
        val teks = TEMPLATE_TEKS.mapIndexed { i, tpl ->
            LapisTeks(teks = "Uji ${tpl.nama}", mulaiMs = i * 800L, akhirMs = i * 800L + 800, gaya = tpl.gaya, font = tpl.font,
                warna = tpl.warna, animasi = tpl.animasi, ukuran = tpl.ukuran, x = 0.5f, y = 0.4f)
        }
        val p = Proyek(nama = "uji teks", klip = listOf(polos, k2), teks = teks)
        val uri = ekspor("teks template", p) ?: return
        val (vMs, aMs) = trek(uri)
        val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
        val w = 720; val h = 1280
        teks.forEachIndexed { i, lt ->
            val b = bingkai(r, lt.mulaiMs + 600) ?: run { hasil("teks template ${TEMPLATE_TEKS[i].nama}", false, "bingkai kosong"); return@forEachIndexed }
            val kotak = GambarLapis.kotakTeks(ctx, w, h, lt)
            val f = beda(b, kotak)
            hasil("teks template ${TEMPLATE_TEKS[i].nama}", f > 0.04f, "isi kotak teks ${"%.2f".format(f)} (harus > 0,04) di ${lt.mulaiMs + 600} ms")
        }
        val akhir = bingkai(r, 9200)
        if (akhir != null) {
            val f = beda(akhir, GambarLapis.kotakTeks(ctx, w, h, teks.last()))
            hasil("teks template hilang setelah waktunya", f < 0.01f, "isi ${"%.3f".format(f)} (harus < 0,01) di 9200 ms")
        }
        r.release()
        hasil("teks template durasi", abs(vMs - 10000) < 400 && abs(aMs - vMs) < 400, "video $vMs ms, suara $aMs ms")
    }

    private fun ujiSubtitle(polos: Klip) {
        TEMPLATE_SUB.forEachIndexed { g, tpl ->
            val sub = listOf(
                BarisSub(mulaiMs = 300, akhirMs = 1800, teks = "akhirnya sampai juga di pantai ini"),
                BarisSub(mulaiMs = 2600, akhirMs = 4200, teks = "airnya jernih banget lihat deh"),
            )
            val p = Proyek(nama = "uji sub", klip = listOf(polos), subtitle = sub, templateSub = g, subY = 0.74f)
            val nama = "subtitle tampil ${tpl.nama}"
            val uri = ekspor(nama, p) ?: return@forEachIndexed
            val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
            val zona = RectF(36f, 1280 * 0.74f - 70, 684f, 1280 * 0.74f + 70)
            val ada1 = bingkai(r, 1000)?.let { beda(it, zona) } ?: 0f
            val jeda = bingkai(r, 2200)?.let { beda(it, zona) } ?: 1f
            val ada2 = bingkai(r, 3500)?.let { beda(it, zona) } ?: 0f
            r.release()
            hasil(nama, ada1 > 0.03f && ada2 > 0.03f && jeda < 0.01f,
                "baris 1 ${"%.2f".format(ada1)}, jeda ${"%.3f".format(jeda)}, baris 2 ${"%.2f".format(ada2)}")
        }
    }

    private fun ujiMusik(polos: Klip, musik: String) {
        val m = MusikProyek(musik, "musik.mp3", 5041, volume = 0.6f, masukPelan = true, keluarPelan = true, kecilkanAsli = true)
        // proyek 10 dtk, musik 5 dtk: harus diulang dan dipotong pas
        val p = Proyek(nama = "uji musik", klip = listOf(polos, polos.copy(id = "b")), musik = m)
        val uri = ekspor("musik diulang + pudar + redam", p) ?: return
        val (v, a) = trek(uri)
        hasil("musik diulang + pudar + redam", abs(v - 10000) < 400 && abs(a - v) < 400, "video $v ms, suara $a ms")
        val bisu = Proyek(nama = "uji musik bisu", klip = listOf(polos.copy(volume = 0f)), musik = m.copy(kecilkanAsli = false))
        val uri2 = ekspor("musik pada video bisu", bisu) ?: return
        val (v2, a2) = trek(uri2)
        hasil("musik pada video bisu", abs(v2 - 5000) < 400 && abs(a2 - v2) < 400, "video $v2 ms, suara $a2 ms")
        val cepat = Proyek(nama = "uji musik cepat", klip = listOf(polos.copy(kecepatan = 2f), polos.copy(id = "c")), musik = m)
        val uri3 = ekspor("musik + klip dipercepat", cepat) ?: return
        val (v3, a3) = trek(uri3)
        hasil("musik + klip dipercepat", abs(v3 - 7500) < 400 && abs(a3 - v3) < 400, "video $v3 ms, suara $a3 ms")
    }

    private fun ujiOtomatis() {
        val ada = runCatching { uji.assets.open("uji/sumber_bicara.mp4").close() }.isSuccess
        if (!ada) { hasil("subtitle otomatis", false, "media uji suara tidak ada (espeak-ng)"); return }
        val k = klip("sumber_bicara.mp4")
        val p = Proyek(nama = "uji otomatis", klip = listOf(k))
        val mulai = System.currentTimeMillis()
        var tahap = ""
        val baris = try {
            Transkrip.jalankan(ctx, p, "id") { t, _ -> if (t != tahap) { tahap = t; catat("   $t") } }
        } catch (e: Throwable) {
            hasil("subtitle otomatis", false, "galat: ${e.javaClass.simpleName}: ${e.message}")
            return
        }
        val detik = (System.currentTimeMillis() - mulai) / 1000
        val semua = baris.joinToString(" | ") { "${it.mulaiMs}-${it.akhirMs} ${it.teks}" }
        catat("   hasil: $semua")
        val kata = baris.joinToString(" ") { it.teks }.lowercase()
        val kenal = listOf("selamat", "pagi", "pantai", "keluarga", "jernih", "ombak", "jumpa").count { kata.contains(it) }
        val urut = baris.zipWithNext().all { (a, b) -> a.akhirMs <= b.mulaiMs + 5 }
        val dalam = baris.all { it.mulaiMs >= 0 && it.akhirMs <= k.tampilMs + 50 && it.akhirMs > it.mulaiMs }
        hasil("subtitle otomatis", baris.isNotEmpty() && kenal >= 3 && urut && dalam,
            "${baris.size} baris, $kenal/7 kata dikenali, urut=$urut, waktu sah=$dalam, ${detik}s")
        // kedua kalinya model tidak diunduh lagi
        hasil("subtitle otomatis model tersimpan", Transkrip.modelAda(ctx), "berkas model ${Transkrip.berkasModel(ctx).length() / 1_000_000} MB")
        // klip dipercepat 2x: waktu subtitle ikut menyusut
        val cepat = Proyek(nama = "uji otomatis cepat", klip = listOf(k.copy(kecepatan = 2f)))
        val b2 = runCatching { Transkrip.jalankan(ctx, cepat, "id") { _, _ -> } }.getOrDefault(emptyList())
        hasil("subtitle otomatis klip 2x", b2.isNotEmpty() && b2.all { it.akhirMs <= k.tampilMs / 2 + 80 },
            "${b2.size} baris, akhir ${b2.lastOrNull()?.akhirMs} ms dari ${k.tampilMs / 2} ms")
    }

    private fun ujiGabungan(polos: Klip, musik: String) {
        val p = Proyek(
            nama = "uji gabungan", klip = listOf(polos.copy(kecepatan = 1.5f), polos.copy(id = "b", rotasi = 90)),
            teks = listOf(
                LapisTeks(teks = "Judul", mulaiMs = 0, akhirMs = 8333, animasi = AnimasiTeks.KETIK, y = 0.15f),
                LapisTeks(teks = "Bawah", mulaiMs = 4000, akhirMs = 6000, animasi = AnimasiTeks.NAIK, y = 0.9f),
            ),
            subtitle = listOf(BarisSub(mulaiMs = 500, akhirMs = 3000, teks = "halo semua")),
            musik = MusikProyek(musik, "musik.mp3", 5041),
        )
        val uri = ekspor("gabungan tahap 2", p, 1080) ?: return
        val (v, a) = trek(uri)
        hasil("gabungan tahap 2", abs(v - 8333) < 400 && abs(a - v) < 400, "video $v ms, suara $a ms")
    }
}
