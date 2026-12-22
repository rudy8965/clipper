package id.racik.editor.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.InAppMuxer
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import id.racik.editor.LayananMassal
import id.racik.editor.R
import id.racik.editor.model.Isi
import id.racik.editor.model.Klip
import id.racik.editor.model.Posisi
import id.racik.editor.model.Rasio
import id.racik.editor.model.Resep
import id.racik.editor.model.Sudut
import id.racik.editor.model.ukuranUntuk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StatusTugas { ANTRE, JALAN, SELESAI, GAGAL }

/** Satu video hasil: satu potongan dari satu video sumber. */
data class Tugas(
    val nomor: Int,
    val sumber: Klip,
    val mulaiMs: Long,
    val akhirMs: Long,
    val bagian: Int,
    val jumlahBagian: Int,
    val status: StatusTugas = StatusTugas.ANTRE,
    val persen: Int = 0,
    val pesan: String? = null,
) {
    val judul: String get() = if (jumlahBagian > 1) "${sumber.nama} (${bagian}/$jumlahBagian)" else sumber.nama
}

data class KeadaanMassal(
    val resep: Resep,
    val tugas: List<Tugas>,
    val folder: String,
    val berjalan: Boolean = false,
    val dijeda: Boolean = false,
    val dibatalkan: Boolean = false,
    /** rata-rata lama satu tugas (ms), untuk perkiraan sisa waktu. */
    val rataMs: Long = 0,
) {
    val selesai: Int get() = tugas.count { it.status == StatusTugas.SELESAI }
    val gagal: Int get() = tugas.count { it.status == StatusTugas.GAGAL }
    val sisa: Int get() = tugas.count { it.status == StatusTugas.ANTRE || it.status == StatusTugas.JALAN }
    val tuntas: Boolean get() = sisa == 0 || dibatalkan
}

/** Menjalankan satu resep ke banyak video di HP, satu per satu, di layanan latar. */
object PemrosesMassal {
    private val _keadaan = MutableStateFlow<KeadaanMassal?>(null)
    val keadaan: StateFlow<KeadaanMassal?> = _keadaan

    private val handler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null
    private var mulaiTugas = 0L
    private var lamaTotal = 0L
    private var jumlahSelesai = 0
    private var hentikan: (() -> Unit)? = null
    private var logoCache: Pair<String, List<Bitmap>>? = null
    private var akhiranCache: Pair<String, Klip?>? = null
    private var musikCache: Pair<String, Long>? = null

    fun hitungTugas(resep: Resep, sumber: List<Klip>): List<Tugas> {
        val hasil = ArrayList<Tugas>()
        for (k in sumber) {
            val pot = resep.potongan(k.durasiAsliMs)
            pot.forEachIndexed { i, (a, b) ->
                hasil += Tugas(hasil.size, k, a, b, i + 1, pot.size)
            }
        }
        return hasil
    }

    fun mulai(ctx: Context, resep: Resep, sumber: List<Klip>) {
        if (_keadaan.value?.berjalan == true) return
        val folder = "BRINGAS/Massal_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        _keadaan.value = KeadaanMassal(resep, hitungTugas(resep, sumber), folder)
        lamaTotal = 0
        jumlahSelesai = 0
        nyalakanLayanan(ctx)
    }

    private fun nyalakanLayanan(ctx: Context) {
        val i = Intent(ctx, LayananMassal::class.java)
        ContextCompat.startForegroundService(ctx, i)
    }

    fun jeda() {
        _keadaan.value = _keadaan.value?.copy(dijeda = true)
    }

    fun lanjut(ctx: Context) {
        val k = _keadaan.value ?: return
        _keadaan.value = k.copy(dijeda = false)
        if (!k.berjalan) nyalakanLayanan(ctx)
    }

    fun batal() {
        val k = _keadaan.value ?: return
        _keadaan.value = k.copy(
            dibatalkan = true,
            tugas = k.tugas.map { if (it.status == StatusTugas.JALAN) it.copy(status = StatusTugas.ANTRE, persen = 0) else it },
        )
        handler.removeCallbacksAndMessages(null)
        transformer?.cancel()
        transformer = null
        _keadaan.value = _keadaan.value?.copy(berjalan = false)
        hentikan?.let { handler.post(it) }
        hentikan = null
    }

    /** Tutup hasil yang sudah selesai supaya bisa mulai resep baru. */
    fun bersihkan() {
        if (_keadaan.value?.berjalan == true) return
        _keadaan.value = null
    }

    private fun ubahTugas(nomor: Int, f: (Tugas) -> Tugas) {
        val k = _keadaan.value ?: return
        _keadaan.value = k.copy(tugas = k.tugas.map { if (it.nomor == nomor) f(it) else it })
    }

    /** Dipanggil layanan di thread utama. onBerhenti dipanggil saat tidak ada tugas lagi atau dijeda/dibatalkan. */
    fun jalankan(ctx: Context, onProgres: (KeadaanMassal) -> Unit, onBerhenti: () -> Unit) {
        hentikan = onBerhenti
        val k = _keadaan.value
        if (k == null || k.dibatalkan || k.dijeda) {
            _keadaan.value = k?.copy(berjalan = false)
            onBerhenti()
            return
        }
        val berikut = k.tugas.firstOrNull { it.status == StatusTugas.ANTRE }
        if (berikut == null) {
            _keadaan.value = k.copy(berjalan = false)
            onBerhenti()
            return
        }
        _keadaan.value = k.copy(berjalan = true)
        val logo = k.resep.logoUri
        val akhiran = k.resep.akhiranUri
        val perluLogo = k.resep.logoVideo && logo != null && logoCache?.first != logo
        val perluAkhiran = akhiran != null && akhiranCache?.first != akhiran
        val perluMusik = k.resep.musikUri != null && musikCache?.first != k.resep.musikUri
        if (perluLogo || perluAkhiran || perluMusik) {
            // siapkan bingkai logo video dan info video akhiran sekali saja, di thread latar
            Thread {
                siapkan(ctx, k.resep)
                handler.post { jalankan(ctx, onProgres, onBerhenti) }
            }.start()
            return
        }
        ubahTugas(berikut.nomor) { it.copy(status = StatusTugas.JALAN, persen = 0) }
        mulaiTugas = System.currentTimeMillis()

        val lanjutkan = { jalankan(ctx, onProgres, onBerhenti) }
        try {
            kerjakan(ctx, k.resep, berikut, k.folder,
                onPersen = { p ->
                    ubahTugas(berikut.nomor) { it.copy(persen = p) }
                    _keadaan.value?.let(onProgres)
                },
                onSelesai = { catatan ->
                    lamaTotal += System.currentTimeMillis() - mulaiTugas
                    jumlahSelesai++
                    ubahTugas(berikut.nomor) { it.copy(status = StatusTugas.SELESAI, persen = 100, pesan = catatan) }
                    _keadaan.value = _keadaan.value?.copy(rataMs = lamaTotal / jumlahSelesai)
                    _keadaan.value?.let(onProgres)
                    handler.post { lanjutkan() }
                },
                onGagal = { pesan ->
                    if (_keadaan.value?.dibatalkan != true) {
                        ubahTugas(berikut.nomor) { it.copy(status = StatusTugas.GAGAL, pesan = pesan) }
                    }
                    _keadaan.value?.let(onProgres)
                    handler.post { lanjutkan() }
                },
            )
        } catch (e: Throwable) {
            ubahTugas(berikut.nomor) { it.copy(status = StatusTugas.GAGAL, pesan = e.message ?: e.javaClass.simpleName) }
            handler.post { lanjutkan() }
        }
    }

    /** Bingkai logo video dan info video akhiran. Berat, jangan di thread utama. */
    internal fun siapkan(ctx: Context, r: Resep) {
        val logo = r.logoUri
        val akhiran = r.akhiranUri
        if (r.logoVideo && logo != null && logoCache?.first != logo) logoCache = logo to ambilBingkaiLogo(ctx, Uri.parse(logo))
        if (akhiran != null && akhiranCache?.first != akhiran) {
            akhiranCache = akhiran to runCatching { id.racik.editor.data.Galeri.keKlip(ctx, Uri.parse(akhiran)) }.getOrNull()
        }
        val musik = r.musikUri
        if (musik != null && musikCache?.first != musik) musikCache = musik to durasiMedia(ctx, Uri.parse(musik))
    }

    private fun durasiMedia(ctx: Context, uri: Uri): Long {
        val m = android.media.MediaMetadataRetriever()
        return try {
            m.setDataSource(ctx, uri)
            m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            runCatching { m.release() }
        }
    }

    /**
     * Ekspor satu tugas. Harus dipanggil di thread utama.
     * maksPercobaan: batas coba ulang bertahap (0 = tanpa coba ulang, dipakai uji).
     * hasilUji: kalau diisi, berkas hasil diserahkan ke sini, tidak disimpan ke galeri.
     */
    internal fun kerjakan(
        ctx: Context,
        r: Resep,
        t: Tugas,
        folder: String,
        onPersen: (Int) -> Unit,
        onSelesai: (String?) -> Unit,
        onGagal: (String) -> Unit,
        percobaan: Int = 0,
        maksPercobaan: Int = 4,
        batasMacetMs: Long = 90_000L,
        hasilUji: ((File) -> Unit)? = null,
    ) {
        // Tiap percobaan ulang membuang satu kelompok fitur, supaya ketahuan mana yang membuat macet:
        // 1: muxer bawaan Media3; 2: tanpa penurun fps, trek suara paksa dan musik;
        // 3: tanpa akhiran dan logo video; 4: tanpa latar buram, kecepatan, teks dan logo.
        val aman = percobaan >= 2
        val tanpaEkstra = percobaan >= 3
        val polos = percobaan >= 4
        val catatan = when {
            polos -> "Selesai tanpa latar buram, kecepatan, teks dan logo"
            tanpaEkstra -> "Selesai tanpa akhiran dan logo video"
            aman -> "Selesai tanpa musik latar"
            else -> null
        }
        val k = t.sumber
        val rasio = if (r.rasio == Rasio.ASLI) k.rasio else r.rasio.w.toFloat() / r.rasio.h
        val (w, h) = ukuranUntuk(rasio, r.resolusi)

        // video utama
        val mi = MediaItem.Builder().setUri(k.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(t.mulaiMs).setEndPositionMs(t.akhirMs).build()
            ).build()
        val video = ArrayList<Effect>()
        val audio = ArrayList<AudioProcessor>()
        if (!polos && r.kecepatan != 1f) {
            video += SpeedChangeEffect(r.kecepatan)
            audio += SonicAudioProcessor().apply {
                setSpeed(r.kecepatan)
                setPitch(if (r.jagaNada) 1f else r.kecepatan)
            }
        }
        if (!aman) video += FrameDropEffect.createDefaultFrameDropEffect(r.fps.toFloat())
        val isi = if (polos && r.isi == Isi.BURAM) Isi.MUAT else r.isi
        video += tataLetak(isi, w, h, k.rasio)
        val lapisan = if (polos) null else gambarLapisan(ctx, r, t, w, h)
        val bingkaiLogo = if (r.logoVideo && !tanpaEkstra) logoCache?.takeIf { it.first == r.logoUri }?.second.orEmpty() else emptyList()
        if (bingkaiLogo.isNotEmpty()) {
            video += OverlayEffect(ImmutableList.of<TextureOverlay>(LogoBergerak(bingkaiLogo, 12f, lapisan, w, h, kotakLogo(r, w, h, bingkaiLogo[0]))))
        } else if (lapisan != null) {
            video += OverlayEffect(ImmutableList.of<TextureOverlay>(BitmapOverlay.createStaticBitmapOverlay(lapisan)))
        }
        val bisu = r.volumeAsli <= 0.001f
        if (!bisu && r.volumeAsli != 1f) audio += pengeras(r.volumeAsli)
        audio += suaraSeragam()
        val utama = EditedMediaItem.Builder(mi)
            .setRemoveAudio(bisu)
            .setEffects(Effects(audio, video))
            .build()

        val utamaDaftar = arrayListOf(utama)
        val infoAkhiran = akhiranCache?.takeIf { it.first == r.akhiranUri }?.second
        val pakaiAkhiran = !tanpaEkstra && r.akhiranUri != null && infoAkhiran != null && !infoAkhiran.foto
        if (pakaiAkhiran && infoAkhiran != null) {
            val efekAkhiran = ArrayList<Effect>()
            efekAkhiran += FrameDropEffect.createDefaultFrameDropEffect(r.fps.toFloat())
            efekAkhiran += tataLetak(isi, w, h, infoAkhiran.rasio)
            utamaDaftar += EditedMediaItem.Builder(MediaItem.fromUri(r.akhiranUri))
                .setEffects(Effects(suaraSeragam(), efekAkhiran))
                .build()
        }
        val urutan = ArrayList<EditedMediaItemSequence>()
        urutan += EditedMediaItemSequence(utamaDaftar)
        val musik = r.musikUri
        if (!aman && musik != null && r.volumeMusik > 0.001f) {
            // Musik dipotong pas sepanjang hasil. Urutan berulang (looping) Media3 mengikuti panjang video
            // sebelum dipercepat, sehingga suara hasil jadi lebih panjang dari videonya.
            val dipercepat = !polos && r.kecepatan != 1f
            val panjangUtama = if (dipercepat) ((t.akhirMs - t.mulaiMs) / r.kecepatan).toLong() else t.akhirMs - t.mulaiMs
            val panjangAkhiran = if (pakaiAkhiran) infoAkhiran?.durasiAsliMs ?: 0L else 0L
            val total = panjangUtama + panjangAkhiran - 40
            val durMusik = musikCache?.takeIf { it.first == musik }?.second ?: 0L
            fun potongMusik(sampai: Long) = EditedMediaItem.Builder(
                MediaItem.Builder().setUri(musik)
                    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(sampai).build())
                    .build()
            )
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(pengeras(r.volumeMusik)) + suaraSeragam(), emptyList()))
                .build()
            if (durMusik >= 500 && total > 0) {
                val daftar = ArrayList<EditedMediaItem>()
                var sisa = total
                while (sisa > 0 && daftar.size < 500) {
                    val n = minOf(durMusik, sisa)
                    if (n < 100) break
                    daftar += potongMusik(n)
                    sisa -= n
                }
                if (daftar.isNotEmpty()) urutan += EditedMediaItemSequence(daftar)
            } else {
                val m = EditedMediaItem.Builder(MediaItem.fromUri(musik))
                    .setRemoveVideo(true)
                    .setEffects(Effects(listOf(pengeras(r.volumeMusik)) + suaraSeragam(), emptyList()))
                    .build()
                urutan += EditedMediaItemSequence(listOf(m), true)
            }
        }
        val composition = Composition.Builder(urutan)
            .experimentalSetForceAudioTrack(!aman)
            .build()

        val bitrate = (w.toLong() * h * r.fps * 0.15).toInt().coerceIn(2_000_000, 60_000_000)
        val keluar = File(File(ctx.cacheDir, "massal").apply { mkdirs() }, "t${t.nomor}_${System.currentTimeMillis()}.mp4")
        val pembangun = Transformer.Builder(ctx)
        if (percobaan >= 1) pembangun.setMuxerFactory(InAppMuxer.Factory.Builder().build())
        // HP lambat bisa butuh lebih dari 10 detik per sampel; lebih dari 60 detik dianggap macet
        pembangun.setMaxDelayBetweenMuxerSamplesMs(60_000L)
        class Pendengar : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                handler.removeCallbacksAndMessages(null)
                transformer = null
                if (hasilUji != null) {
                    hasilUji(keluar)
                    onSelesai(catatan)
                    return
                }
                try {
                    simpanVideoKeGaleri(ctx, keluar, t.judul, folder)
                    keluar.delete()
                    onSelesai(catatan)
                } catch (e: Exception) {
                    keluar.delete()
                    onGagal("Gagal disimpan ke galeri: ${e.message}")
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                gagalAtauUlang(pesanGalat(exportException))
            }

            fun gagalAtauUlang(pesan: String) {
                handler.removeCallbacksAndMessages(null)
                transformer = null
                keluar.delete()
                if (percobaan < maksPercobaan && _keadaan.value?.dibatalkan != true) {
                    // coba lagi dengan pengaturan yang lebih aman
                    handler.post {
                        kerjakan(ctx, r, t, folder, onPersen, onSelesai, onGagal, percobaan + 1, maksPercobaan, batasMacetMs, hasilUji)
                    }
                } else {
                    onGagal(pesan)
                }
            }

            /** Penjaga macet: kemajuan tidak berubah terlalu lama. */
            val tik = object : Runnable {
                val holder = ProgressHolder()
                var terakhirPersen = -1
                var sejak = System.currentTimeMillis()
                override fun run() {
                    val x = transformer ?: return
                    val p = if (x.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) holder.progress else terakhirPersen
                    val sekarang = System.currentTimeMillis()
                    if (p != terakhirPersen) {
                        terakhirPersen = p
                        sejak = sekarang
                        if (p >= 0) onPersen(p)
                    } else if (sekarang - sejak > batasMacetMs) {
                        x.cancel()
                        gagalAtauUlang("Macet di ${maxOf(p, 0)}% (tidak maju ${batasMacetMs / 1000} detik)")
                        return
                    }
                    handler.postDelayed(this, 400)
                }
            }
        }
        val pendengar = Pendengar()
        val tr = pembangun
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(ctx)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                    .setEnableFallback(true)
                    .build()
            )
            .addListener(pendengar)
            .build()
        transformer = tr
        tr.start(composition, keluar.absolutePath)
        handler.post(pendengar.tik)
    }

    /** Efek tata letak ke ukuran hasil w x h; a = rasio lebar/tinggi video sumber. */
    private fun tataLetak(isi: Isi, w: Int, h: Int, a: Float): List<Effect> = when (isi) {
        Isi.PENUHI -> listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
        Isi.MUAT -> listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT))
        Isi.BURAM -> {
            // bingkai diregangkan memenuhi layar lalu diburamkan; video asli ditaruh utuh di tengah
            val b = w.toFloat() / h
            val sx = if (a >= b) 1f else a / b
            val sy = if (a >= b) b / a else 1f
            listOf(
                Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_STRETCH_TO_FIT),
                LatarBuram(sx, sy, w.toFloat() / h),
            )
        }
    }

    private fun pesanGalat(e: Throwable): String {
        val bagian = ArrayList<String>()
        var x: Throwable? = e
        while (x != null && bagian.size < 4) {
            val m = (x.message ?: x.javaClass.simpleName).trim()
            if (m.isNotEmpty() && bagian.none { it == m }) bagian += m
            x = x.cause
        }
        return bagian.joinToString(" · ").take(300)
    }

    /** Ulangi video yang gagal. */
    fun ulangiGagal(ctx: Context) {
        val k = _keadaan.value ?: return
        if (k.berjalan) return
        _keadaan.value = k.copy(
            dibatalkan = false, dijeda = false,
            tugas = k.tugas.map { if (it.status == StatusTugas.GAGAL) it.copy(status = StatusTugas.ANTRE, persen = 0, pesan = null) else it },
        )
        nyalakanLayanan(ctx)
    }

    private fun pengeras(v: Float): AudioProcessor = ChannelMixingAudioProcessor().apply {
        putChannelMixingMatrix(ChannelMixingMatrix.create(1, 2).scaleBy(v))
        putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(v))
    }

    /** Teks judul dan logo digambar di satu bitmap transparan seukuran video. */
    fun gambarLapisan(ctx: Context, r: Resep, t: Tugas?, w: Int, h: Int): Bitmap? {
        val teks = when {
            !r.teksAktif -> ""
            r.teksNamaBerkas -> t?.judul ?: "Nama berkas"
            else -> r.teks
        }.trim()
        val logo = if (r.logoVideo) null else r.logoUri?.let { bacaGambar(ctx, Uri.parse(it), (w * 0.4f).toInt()) }
        if (teks.isEmpty() && logo == null) return null

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (teks.isNotEmpty()) gambarTeks(ctx, c, teks, r, w, h)
        if (logo != null) {
            c.drawBitmap(logo, null, kotakLogo(r, w, h, logo), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            logo.recycle()
        }
        return bmp
    }

    private fun kotakLogo(r: Resep, w: Int, h: Int, contoh: Bitmap): RectF {
        val lebar = w * listOf(0.12f, 0.18f, 0.26f)[r.ukuranLogo.coerceIn(0, 2)]
        val tinggi = lebar * contoh.height / contoh.width.coerceAtLeast(1)
        val tepi = w * 0.045f
        val x = if (r.sudutLogo == Sudut.KIRI_ATAS || r.sudutLogo == Sudut.KIRI_BAWAH) tepi else w - tepi - lebar
        val y = if (r.sudutLogo == Sudut.KIRI_ATAS || r.sudutLogo == Sudut.KANAN_ATAS) h * 0.06f else h - h * 0.06f - tinggi
        return RectF(x, y, x + lebar, y + tinggi)
    }

    /** Bingkai logo video: maksimal 6 detik pertama, 12 bingkai per detik, lebar 360 px. */
    fun ambilBingkaiLogo(ctx: Context, uri: Uri): List<Bitmap> {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, uri)
            val dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val n = ((minOf(dur, 6000L) * 12) / 1000).toInt().coerceIn(1, 72)
            (0 until n).mapNotNull { j ->
                val t = j * 1_000_000L / 12
                val b = r.getFrameAtTime(t, android.media.MediaMetadataRetriever.OPTION_CLOSEST) ?: return@mapNotNull null
                if (b.width <= 360) b else {
                    val kecil = Bitmap.createScaledBitmap(b, 360, (360f * b.height / b.width).toInt().coerceAtLeast(1), true)
                    b.recycle()
                    kecil
                }
            }
        } catch (e: Exception) {
            emptyList()
        } finally {
            runCatching { r.release() }
        }
    }

    /** Logo video: tiap pergantian bingkai digambar ulang ke salah satu dari dua kanvas seukuran video. */
    private class LogoBergerak(
        private val bingkai: List<Bitmap>,
        private val fpsLogo: Float,
        private val dasar: Bitmap?,
        w: Int,
        h: Int,
        private val kotak: RectF,
    ) : BitmapOverlay() {
        private val kanvas = arrayOf(
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
        )
        private val cat = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private var terakhir = -1
        private var giliran = 0

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val i = ((presentationTimeUs.coerceAtLeast(0) / 1_000_000.0 * fpsLogo).toLong() % bingkai.size).toInt()
            if (i != terakhir) {
                giliran = 1 - giliran
                val b = kanvas[giliran]
                b.eraseColor(Color.TRANSPARENT)
                val c = Canvas(b)
                dasar?.let { c.drawBitmap(it, 0f, 0f, null) }
                c.drawBitmap(bingkai[i], null, kotak, cat)
                terakhir = i
            }
            return kanvas[giliran]
        }
    }

    private fun gambarTeks(ctx: Context, c: Canvas, teks: String, r: Resep, w: Int, h: Int) {
        val ukuran = w * listOf(0.045f, 0.06f, 0.08f)[r.ukuranTeks.coerceIn(0, 2)]
        val cat = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = ukuran
            typeface = ResourcesCompat.getFont(ctx, R.font.inter_extrabold)
        }
        val lebarMaks = (w * 0.84f).toInt()
        val tata = if (Build.VERSION.SDK_INT >= 23) {
            StaticLayout.Builder.obtain(teks, 0, teks.length, cat, lebarMaks)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(3)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
        } else {
            @Suppress("DEPRECATION")
            StaticLayout(teks, cat, lebarMaks, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false)
        }
        var lebarIsi = 0f
        for (i in 0 until tata.lineCount) lebarIsi = maxOf(lebarIsi, tata.getLineWidth(i))
        val pad = ukuran * 0.45f
        val kotakW = lebarIsi + pad * 2
        val kotakH = tata.height + pad * 2
        val tengahY = when (r.posisiTeks) {
            Posisi.ATAS -> h * 0.14f
            Posisi.TENGAH -> h * 0.5f
            Posisi.BAWAH -> h * 0.78f
        }
        val kiri = (w - kotakW) / 2
        val atas = tengahY - kotakH / 2
        val latar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
        c.drawRoundRect(RectF(kiri, atas, kiri + kotakW, atas + kotakH), ukuran * 0.35f, ukuran * 0.35f, latar)
        c.save()
        c.translate((w - lebarMaks) / 2f, atas + pad)
        tata.draw(c)
        c.restore()
    }

    fun bacaGambar(ctx: Context, uri: Uri, maks: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (o.outWidth / (s * 2) >= maks) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
    }.getOrNull()
}
