package id.racik.editor

import android.content.ContentValues
import android.content.Context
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
import id.racik.editor.media.Pengekspor
import id.racik.editor.media.PemrosesMassal
import id.racik.editor.media.Tugas
import id.racik.editor.model.Isi
import id.racik.editor.model.Klip
import id.racik.editor.model.Posisi
import id.racik.editor.model.Proyek
import id.racik.editor.model.Rasio
import id.racik.editor.model.Resep
import id.racik.editor.model.Sudut
import id.racik.editor.model.ukuranUntuk
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Menguji semua fitur ekspor (edit massal dan editor) di perangkat sungguhan atau emulator.
 * Media uji dibuat oleh editor/uji/buat_media.sh dan dimasukkan ke galeri seperti video pilihan pengguna.
 * Laporan: logcat tag RACIK_UJI dan berkas laporan.txt di folder files aplikasi.
 */
@RunWith(AndroidJUnit4::class)
class UjiFitur {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ins.targetContext
    private val uji: Context = ins.context
    private val folderHasil = File(ctx.getExternalFilesDir(null), "hasil").apply { mkdirs() }
    private val laporan = File(ctx.getExternalFilesDir(null), "laporan.txt")
    private var lulus = 0
    private var gagal = 0

    // uji dibagi ke beberapa emulator: -e grup N -e jumlahGrup M
    private val argumen = InstrumentationRegistry.getArguments()
    private val grup = argumen.getString("grup")?.toIntOrNull() ?: 0
    private val jumlahGrup = argumen.getString("jumlahGrup")?.toIntOrNull() ?: 1
    private val saring = argumen.getString("saring")?.split(",")?.map { it.trim().replace("_", " ") }?.filter { it.isNotEmpty() && it != "-" }.orEmpty()
    private var urutan = 0
    private fun giliranku(nama: String): Boolean {
        if (saring.isNotEmpty() && saring.none { nama.contains(it) }) return false
        return (urutan++ % jumlahGrup) == grup
    }

    private fun catat(s: String) {
        Log.i("RACIK_UJI", s)
        laporan.appendText(s + "\n")
    }

    /** Masukkan aset uji ke MediaStore, kembalikan content uri seperti dari galeri. */
    private fun keGaleri(nama: String): Uri {
        val mime = when {
            nama.endsWith(".mp4") -> "video/mp4"
            nama.endsWith(".mp3") -> "audio/mpeg"
            nama.endsWith(".m4a") -> "audio/mp4"
            nama.endsWith(".png") -> "image/png"
            else -> "image/jpeg"
        }
        val (koleksi, dir) = when {
            mime.startsWith("video") -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MOVIES
            mime.startsWith("audio") -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MUSIC
            else -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_PICTURES
        }
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "uji_${System.nanoTime()}_$nama")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/RacikUji")
        }
        val uri = ctx.contentResolver.insert(koleksi, cv) ?: error("MediaStore menolak $nama")
        ctx.contentResolver.openOutputStream(uri)!!.use { out -> uji.assets.open("uji/$nama").use { it.copyTo(out) } }
        return uri
    }

    data class Info(val durMs: Long, val w: Int, val h: Int, val suara: Boolean, val hz: Int, val kanal: Int, val videoMs: Long = -1, val suaraMs: Long = -1)

    private fun periksa(uri: Uri): Info {
        val r = MediaMetadataRetriever()
        r.setDataSource(ctx, uri)
        val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1
        var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: -1
        var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: -1
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        if (rot % 180 != 0) { val t = w; w = h; h = t }
        r.release()
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        var suara = false; var hz = 0; var kanal = 0; var videoMs = -1L; var suaraMs = -1L
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            val d = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000 else -1L
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                suara = true
                hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                kanal = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                suaraMs = d
            } else if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                videoMs = d
            }
        }
        ex.release()
        return Info(dur, w, h, suara, hz, kanal, videoMs, suaraMs)
    }

    /** Satu kasus edit massal. maksPercobaan 0 = jalur pertama saja, supaya kelihatan fitur mana yang rusak. */
    private fun kasus(
        nama: String,
        resep: Resep,
        sumber: Klip,
        harapDurMs: Long,
        harapSuara: Boolean = true,
        maksPercobaan: Int = 0,
        harapJumlah: Int = 1,
    ) {
        if (!giliranku(nama)) return
        PemrosesMassal.siapkan(ctx, resep)
        val tugas = PemrosesMassal.hitungTugas(resep, listOf(sumber))
        if (tugas.size != harapJumlah) {
            gagal++
            catat("GAGAL | $nama | jumlah potongan ${tugas.size}, seharusnya $harapJumlah")
            return
        }
        val (ew, eh) = ukuranUntuk(if (resep.rasio == Rasio.ASLI) sumber.rasio else resep.rasio.w.toFloat() / resep.rasio.h, resep.resolusi)
        for (t in tugas) {
            val label = if (tugas.size > 1) "$nama [${t.bagian}/${t.jumlahBagian}]" else nama
            val harap = if (tugas.size > 1) ((t.akhirMs - t.mulaiMs) / resep.kecepatan).toLong() else harapDurMs
            jalankanTugas(label, resep, t, ew, eh, harap, harapSuara, maksPercobaan)
        }
    }

    private fun jalankanTugas(nama: String, resep: Resep, t: Tugas, ew: Int, eh: Int, harapDurMs: Long, harapSuara: Boolean, maksPercobaan: Int) {
        val selesai = CountDownLatch(1)
        var persen = 0
        var hasil: File? = null
        var catatan: String? = null
        var galat: String? = null
        val mulai = System.currentTimeMillis()
        ins.runOnMainSync {
            try {
                PemrosesMassal.kerjakan(
                    ctx, resep, t, "RacikUji",
                    onPersen = { persen = it },
                    onSelesai = { catatan = it; selesai.countDown() },
                    onGagal = { galat = it; selesai.countDown() },
                    maksPercobaan = maksPercobaan,
                    batasMacetMs = 60_000L,
                    hasilUji = { f -> hasil = f },
                )
            } catch (e: Throwable) {
                galat = "pengecualian: ${e.javaClass.simpleName}: ${e.message}"
                selesai.countDown()
            }
        }
        val tepat = selesai.await(8, TimeUnit.MINUTES)
        val detik = (System.currentTimeMillis() - mulai) / 1000
        if (!tepat) {
            gagal++
            catat("MACET | $nama | tidak selesai 8 menit, terakhir $persen%")
            return
        }
        val f = hasil
        if (galat != null || f == null) {
            gagal++
            catat("GAGAL | $nama | ${detik}s | di $persen% | ${galat ?: "tanpa berkas"}")
            return
        }
        val simpan = File(folderHasil, nama.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".mp4")
        f.copyTo(simpan, overwrite = true)
        f.delete()
        val info = periksa(Uri.fromFile(simpan))
        val masalah = ArrayList<String>()
        val turun = info.w < ew && abs(info.w.toFloat() / info.h - ew.toFloat() / eh) < 0.02f
        if ((info.w != ew || info.h != eh) && !turun) masalah += "ukuran ${info.w}x${info.h}, seharusnya ${ew}x$eh"
        if (abs(info.durMs - harapDurMs) > 600) masalah += "durasi ${info.durMs} ms, seharusnya $harapDurMs"
        if (info.suara && info.suaraMs > 0 && info.videoMs > 0 && abs(info.suaraMs - info.videoMs) > 400) masalah += "suara ${info.suaraMs} ms vs video ${info.videoMs} ms"
        if (info.suara != harapSuara) masalah += if (harapSuara) "tidak ada suara" else "ada suara padahal bisu"
        val ket = "${detik}s | ${info.w}x${info.h} ${info.durMs}ms (video ${info.videoMs}, suara ${info.suaraMs}) ${if (info.suara) "${info.hz}Hz/${info.kanal}ch" else "bisu"}" +
            (if (turun) " | resolusi diturunkan encoder HP" else "") +
            (catatan?.let { " | catatan: $it" } ?: "")
        if (masalah.isEmpty()) {
            lulus++
            catat("LULUS | $nama | $ket")
        } else {
            gagal++
            catat("SALAH | $nama | $ket | ${masalah.joinToString("; ")}")
        }
    }

    private fun klip(uri: Uri): Klip = Galeri.keKlip(ctx, uri) ?: error("gagal membaca $uri")

    @Test
    fun semuaFitur() {
        laporan.delete()
        folderHasil.listFiles()?.forEach { it.delete() }
        catat("== Racik uji fitur grup ${grup + 1}/$jumlahGrup, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MODEL}")

        val clipper = klip(keGaleri("sumber_clipper.mp4"))   // 9 s, 1080x1920, 96 kHz
        val lanskap = klip(keGaleri("sumber_lanskap.mp4"))   // 8 s, 1280x720, 44,1 kHz
        val hp = klip(keGaleri("sumber_hp.mp4"))             // 8 s, diputar 90, 48 kHz
        val bisu = klip(keGaleri("sumber_bisu.mp4"))         // 8 s, tanpa suara
        val musikMp3 = keGaleri("musik.mp3").toString()
        val musikM4a = keGaleri("musik.m4a").toString()
        val logo = keGaleri("logo.png").toString()
        val logoVideo = keGaleri("logo_video.mp4").toString()
        val akhiran = keGaleri("akhiran.mp4").toString()        // 4 s
        val akhiranBisu = keGaleri("akhiran_bisu.mp4").toString() // 3 s
        catat("sumber: clipper ${clipper.lebar}x${clipper.tinggi} ${clipper.durasiAsliMs}ms; hp ${hp.lebar}x${hp.tinggi}")

        val dasar = Resep(isi = Isi.PENUHI, resolusi = 1080)

        catat("-- edit massal, satu fitur per kasus (tanpa coba ulang)")
        kasus("dasar penuhi", dasar, clipper, 9000)
        kasus("isi muat", dasar.copy(isi = Isi.MUAT), lanskap, 8000)
        kasus("isi buram lanskap", dasar.copy(isi = Isi.BURAM), lanskap, 8000)
        kasus("isi buram clipper", dasar.copy(isi = Isi.BURAM), clipper, 9000)
        kasus("rekaman HP diputar", dasar.copy(isi = Isi.BURAM), hp, 8000)
        kasus("video tanpa suara", dasar, bisu, 8000, harapSuara = true)
        kasus("rasio 1:1", dasar.copy(rasio = Rasio.R1_1, isi = Isi.BURAM), clipper, 9000)
        kasus("rasio 16:9", dasar.copy(rasio = Rasio.R16_9, isi = Isi.MUAT), clipper, 9000)
        kasus("rasio 4:5", dasar.copy(rasio = Rasio.R4_5), lanskap, 8000)
        kasus("rasio asli", dasar.copy(rasio = Rasio.ASLI), lanskap, 8000)
        kasus("resolusi 720 fps 24", dasar.copy(resolusi = 720, fps = 24), clipper, 9000)
        kasus("resolusi 1440 fps 60", dasar.copy(resolusi = 1440, fps = 60), lanskap, 8000)
        kasus("buang awal 1 dtk akhir 2 dtk", dasar.copy(buangAwalMs = 1000, buangAkhirMs = 2000), clipper, 6000)
        kasus("batas 4 dtk ambil awal", dasar.copy(maksMs = 4000), clipper, 4000)
        kasus("batas 3 dtk dibagi", dasar.copy(maksMs = 3000, bagi = true), clipper, 3000, harapJumlah = 3)
        kasus("kecepatan 1,5x jaga nada", dasar.copy(kecepatan = 1.5f), clipper, 6000)
        kasus("kecepatan 0,75x nada ikut", dasar.copy(kecepatan = 0.75f, jagaNada = false), lanskap, 10667)
        kasus("kecepatan 2x", dasar.copy(kecepatan = 2f), clipper, 4500)
        kasus("volume asli 50%", dasar.copy(volumeAsli = 0.5f), clipper, 9000)
        kasus("suara asli dibisukan", dasar.copy(volumeAsli = 0f), clipper, 9000, harapSuara = true)
        kasus("musik mp3 diulang", dasar.copy(musikUri = musikMp3, volumeMusik = 0.5f), clipper, 9000)
        kasus("musik m4a", dasar.copy(musikUri = musikM4a), lanskap, 8000)
        kasus("musik + suara asli bisu", dasar.copy(musikUri = musikMp3, volumeAsli = 0f), clipper, 9000)
        kasus("musik + video tanpa suara", dasar.copy(musikUri = musikMp3), bisu, 8000)
        kasus("teks atas", dasar.copy(teksAktif = true, teks = "Judul uji Racik", posisiTeks = Posisi.ATAS), clipper, 9000)
        kasus("teks nama berkas bawah besar", dasar.copy(teksAktif = true, teksNamaBerkas = true, posisiTeks = Posisi.BAWAH, ukuranTeks = 2), clipper, 9000)
        kasus("logo gambar", dasar.copy(logoUri = logo, sudutLogo = Sudut.KANAN_ATAS), clipper, 9000)
        kasus("logo gambar + teks", dasar.copy(logoUri = logo, teksAktif = true, teks = "Halo"), clipper, 9000)
        kasus("logo video", dasar.copy(logoUri = logoVideo, logoVideo = true), clipper, 9000)
        kasus("logo video + teks", dasar.copy(logoUri = logoVideo, logoVideo = true, teksAktif = true, teks = "Halo"), lanskap, 8000)
        kasus("akhiran video", dasar.copy(akhiranUri = akhiran), clipper, 13000)
        kasus("akhiran video lanskap tanpa suara", dasar.copy(akhiranUri = akhiranBisu), clipper, 12000)
        kasus("akhiran pada video tanpa suara", dasar.copy(akhiranUri = akhiran), bisu, 12000)
        kasus("akhiran + kecepatan 1,5x", dasar.copy(akhiranUri = akhiran, kecepatan = 1.5f), clipper, 10000)
        kasus("akhiran + musik", dasar.copy(akhiranUri = akhiran, musikUri = musikMp3), clipper, 13000)

        catat("-- edit massal, gabungan seperti resep sungguhan")
        val lengkap = Resep(
            isi = Isi.BURAM, kecepatan = 1.2f, volumeAsli = 0.8f, musikUri = musikMp3, volumeMusik = 0.4f,
            teksAktif = true, teksNamaBerkas = true, logoUri = logoVideo, logoVideo = true, akhiranUri = akhiran,
        )
        val k12 = dasar.copy(kecepatan = 1.2f)
        kasus("gabung kecepatan 1,2x", k12, clipper, 7528)
        kasus("gabung kecepatan 1,2x + akhiran", k12.copy(akhiranUri = akhiran), clipper, 7528 + 4000)
        kasus("gabung kecepatan 1,2x + musik", k12.copy(musikUri = musikMp3), clipper, 7528)
        kasus("gabung kecepatan 1,2x + akhiran + musik", k12.copy(akhiranUri = akhiran, musikUri = musikMp3), clipper, 7528 + 4000)
        kasus("gabung akhiran + musik + volume 0,8", dasar.copy(akhiranUri = akhiran, musikUri = musikMp3, volumeAsli = 0.8f), clipper, 9033 + 4000)
        kasus("gabung buram + akhiran + musik", dasar.copy(isi = Isi.BURAM, akhiranUri = akhiran, musikUri = musikMp3), clipper, 9033 + 4000)
        kasus("gabung akhiran + logo video", dasar.copy(akhiranUri = akhiran, logoUri = logoVideo, logoVideo = true), clipper, 9033 + 4000)
        kasus("gabung akhiran + teks", dasar.copy(akhiranUri = akhiran, teksAktif = true, teksNamaBerkas = true), clipper, 9033 + 4000)
        kasus("gabung kecepatan 1,2x + akhiran + teks", k12.copy(akhiranUri = akhiran, teksAktif = true, teks = "Halo"), clipper, 7528 + 4000)
        kasus("semua fitur, clipper", lengkap, clipper, 7500 + 4000)
        kasus("semua fitur, lanskap", lengkap, lanskap, 6667 + 4000)
        kasus("semua fitur, rekaman HP", lengkap, hp, 6667 + 4000)
        kasus("semua fitur, logo gambar", lengkap.copy(logoUri = logo, logoVideo = false), clipper, 7500 + 4000)
        kasus("semua fitur dengan coba ulang", lengkap, clipper, 7500 + 4000, maksPercobaan = 4)

        catat("-- editor satu proyek")
        val foto = klip(keGaleri("foto.jpg"))
        proyek("editor dasar", Proyek(nama = "uji", klip = listOf(clipper)), 1080, 30, 9000)
        proyek(
            "editor potong + kecepatan + volume + putar",
            Proyek(nama = "uji", klip = listOf(
                clipper.copy(mulaiMs = 1000, akhirMs = 5000, kecepatan = 2f),
                lanskap.copy(volume = 0.3f, rotasi = 90),
                hp.copy(mulaiMs = 2000, akhirMs = 6000, kecepatan = 0.5f, jagaNada = false),
            )), 1080, 30, 2000 + 8000 + 8000,
        )
        proyek("editor foto + video, 1:1 muat", Proyek(nama = "uji", rasio = Rasio.R1_1, penuhi = false, klip = listOf(foto, bisu)), 720, 30, foto.panjangMs + 8000)
        proyek("editor 16:9 fps 60", Proyek(nama = "uji", rasio = Rasio.R16_9, klip = listOf(lanskap, clipper)), 1080, 60, 17000)

        catat("== HASIL: $lulus lulus, $gagal gagal")
    }

    private fun proyek(nama: String, p: Proyek, res: Int, fps: Int, harapDurMs: Long) {
        if (!giliranku(nama)) return
        val selesai = CountDownLatch(1)
        var uri: Uri? = null
        var galat: String? = null
        var persen = 0
        val mulai = System.currentTimeMillis()
        val e = Pengekspor(ctx)
        ins.runOnMainSync {
            e.mulai(p, res, fps, onProgres = { persen = it }, onSelesai = { uri = it; selesai.countDown() }, onGagal = { galat = it; selesai.countDown() })
        }
        if (!selesai.await(8, TimeUnit.MINUTES)) {
            ins.runOnMainSync { e.batal() }
            gagal++
            catat("MACET | $nama | terakhir $persen%")
            return
        }
        val detik = (System.currentTimeMillis() - mulai) / 1000
        val u = uri
        if (galat != null || u == null) {
            gagal++
            catat("GAGAL | $nama | ${detik}s | di $persen% | $galat")
            return
        }
        val (ew, eh) = p.ukuranHasil(res)
        val info = periksa(u)
        runCatching {
            ctx.contentResolver.openInputStream(u)!!.use { inp ->
                File(folderHasil, nama.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".mp4").outputStream().use { inp.copyTo(it) }
            }
        }
        val masalah = ArrayList<String>()
        if (info.w != ew || info.h != eh) masalah += "ukuran ${info.w}x${info.h}, seharusnya ${ew}x$eh"
        if (abs(info.durMs - harapDurMs) > 700) masalah += "durasi ${info.durMs} ms, seharusnya $harapDurMs"
        if (info.suara && info.suaraMs > 0 && info.videoMs > 0 && abs(info.suaraMs - info.videoMs) > 400) masalah += "suara ${info.suaraMs} ms vs video ${info.videoMs} ms"
        val ket = "${detik}s | ${info.w}x${info.h} ${info.durMs}ms (video ${info.videoMs}, suara ${info.suaraMs})"
        if (masalah.isEmpty()) { lulus++; catat("LULUS | $nama | $ket") } else { gagal++; catat("SALAH | $nama | $ket | ${masalah.joinToString("; ")}") }
    }
}
