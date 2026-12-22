package id.racik.editor.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import com.google.common.collect.ImmutableList
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import id.racik.editor.model.Klip
import id.racik.editor.model.Proyek
import id.racik.editor.model.Transisi
import id.racik.editor.model.ZoomKlip
import java.io.File

/** Merakit proyek menjadi satu MP4 (H.264 + AAC) dengan Media3 Transformer, lalu menyimpannya ke galeri. */
class Pengekspor(private val ctx: Context) {
    private var transformer: Transformer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var berhenti = false

    fun mulai(
        proyek: Proyek,
        resolusi: Int,
        fps: Int,
        onProgres: (Int) -> Unit,
        onSelesai: (Uri) -> Unit,
        onGagal: (String) -> Unit,
        percobaan: Int = 0,
    ) {
        if (percobaan == 0) berhenti = false
        val (w, h) = proyek.ukuranHasil(resolusi)
        val composition = susun(ctx, proyek, w, h, fps)

        val bitrate = (w.toLong() * h * fps * 0.15).toInt().coerceIn(2_000_000, 60_000_000)
        val encoder = DefaultEncoderFactory.Builder(ctx)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
            .setEnableFallback(true)
            .build()

        val keluar = File(File(ctx.cacheDir, "ekspor").apply { mkdirs() }, "racik_${System.currentTimeMillis()}.mp4")

        val t = Transformer.Builder(ctx)
            .setMaxDelayBetweenMuxerSamplesMs(androidx.media3.common.C.TIME_UNSET)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoder)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacksAndMessages(null)
                    transformer = null
                    try {
                        val uri = simpanVideoKeGaleri(ctx, keluar, proyek.nama, "BRINGAS")
                        keluar.delete()
                        onSelesai(uri)
                    } catch (e: Exception) {
                        onGagal("Video jadi, tapi gagal disimpan ke galeri: ${e.message}")
                    }
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    handler.removeCallbacksAndMessages(null)
                    transformer = null
                    keluar.delete()
                    if (berhenti) return
                    // galat kodek di HP kadang hanya sesaat (kodek sedang dipakai aplikasi lain): coba lagi
                    if (percobaan < 2) {
                        handler.postDelayed({
                            if (!berhenti) mulai(proyek, resolusi, fps, onProgres, onSelesai, onGagal, percobaan + 1)
                        }, 1500)
                    } else onGagal(exportException.message ?: exportException.errorCodeName)
                }
            })
            .build()
        transformer = t
        try {
            t.start(composition, keluar.absolutePath)
        } catch (e: Exception) {
            transformer = null
            onGagal(e.message ?: "Gagal memulai ekspor")
            return
        }

        val holder = ProgressHolder()
        val tik = object : Runnable {
            override fun run() {
                val tr = transformer ?: return
                if (tr.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgres(holder.progress)
                handler.postDelayed(this, 250)
            }
        }
        handler.post(tik)
    }

    fun batal() {
        berhenti = true
        handler.removeCallbacksAndMessages(null)
        transformer?.cancel()
        transformer = null
    }

    companion object {
        /** Susun proyek menjadi Composition: klip, musik latar, suara tambahan, lapisan teks/subtitle/stiker/overlay/sampul. */
        fun susun(ctx: Context, proyek: Proyek, w: Int, h: Int, fps: Int): Composition {
            val m = proyek.musik
            val redam = if (m != null && m.kecilkanAsli) 0.35f else 1f
            val urutan = ArrayList<EditedMediaItemSequence>()
            val sesi = Any()
            val klip = proyek.klip
            val items = klip.mapIndexed { i, k ->
                // posisi klip di grup kurva kecepatan, supaya zoom halus berlanjut di semua potongan
                var off = 0L
                var tot = k.tampilMs
                if (k.grupKurva != null) {
                    var a = i
                    while (a > 0 && klip[a - 1].grupKurva == k.grupKurva) a--
                    var b = i
                    while (b < klip.lastIndex && klip[b + 1].grupKurva == k.grupKurva) b++
                    off = (a until i).sumOf { klip[it].tampilMs }
                    tot = (a..b).sumOf { klip[it].tampilMs }
                }
                val berikut = klip.getOrNull(i + 1)
                val simpanAkhir = berikut != null && berikut.transisi != Transisi.TANPA
                keItem(k, w, h, fps, proyek.penuhi, redam, sesi, i, off, tot, simpanAkhir)
            }
            urutan += EditedMediaItemSequence(items)
            val total = proyek.durasiMs
            if (m != null && m.volume > 0.001f && m.durasiMs >= 500 && total > 0) {
                // musik dijajar sepanjang video, tanpa urutan berulang (lihat Massal.kt)
                val panjang = total - 40
                val daftar = ArrayList<EditedMediaItem>()
                var offset = 0L
                while (offset < panjang && daftar.size < 500) {
                    val n = minOf(m.durasiMs, panjang - offset)
                    if (n < 100) break
                    val mi = MediaItem.Builder().setUri(m.uri)
                        .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(n).build())
                        .build()
                    val proses = suaraSeragam() + Pudar(
                        m.volume, offset, panjang,
                        if (m.masukPelan) minOf(1500L, panjang / 4) else 0L,
                        if (m.keluarPelan) minOf(2000L, panjang / 4) else 0L,
                    )
                    daftar += EditedMediaItem.Builder(mi).setRemoveVideo(true).setEffects(Effects(proses, emptyList())).build()
                    offset += n
                }
                if (daftar.isNotEmpty()) urutan += EditedMediaItemSequence(daftar)
            }
            urutan += LajurSuara.susun(ctx, proyek, total)
            val b = Composition.Builder(urutan).experimentalSetForceAudioTrack(true)
            if (GambarLapis.adaLapisan(proyek)) {
                b.setEffects(
                    Effects(
                        emptyList(),
                        listOf<Effect>(OverlayEffect(ImmutableList.of<TextureOverlay>(LapisanProyek(ctx.applicationContext, proyek, w, h)))),
                    )
                )
            }
            return b.build()
        }

        private fun keItem(
            k: Klip, w: Int, h: Int, fps: Int, penuhi: Boolean, redam: Float,
            sesi: Any, indeks: Int, offsetMs: Long, totalMs: Long, simpanAkhir: Boolean,
        ): EditedMediaItem {
            val mi = MediaItem.Builder().setUri(k.uri)
            if (k.foto) {
                mi.setImageDurationMs(k.panjangMs).setMimeType(k.mime)
            } else {
                mi.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(k.mulaiMs)
                        .setEndPositionMs(k.akhirMs)
                        .build()
                )
            }

            val video = ArrayList<Effect>()
            val audio = ArrayList<AudioProcessor>()
            if (!k.foto && k.kecepatan != 1f) {
                video += SpeedChangeEffect(k.kecepatan)
                audio += SonicAudioProcessor().apply {
                    setSpeed(k.kecepatan)
                    setPitch(if (k.jagaNada) 1f else k.kecepatan)
                }
            }
            if (k.rotasi % 360 != 0) {
                // derajat positif Media3 = berlawanan jarum jam; tombol Putar memutar searah jarum jam
                video += ScaleAndRotateTransformation.Builder().setRotationDegrees(-k.rotasi.toFloat()).build()
            }
            val c = k.potong
            if (!c.kosong) {
                video += Crop(-1f + 2f * c.kiri, 1f - 2f * c.kanan, -1f + 2f * c.bawah, 1f - 2f * c.atas)
            }
            if (!k.foto) video += FrameDropEffect.createDefaultFrameDropEffect(fps.toFloat())
            video += Presentation.createForWidthAndHeight(
                w, h,
                if (penuhi) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT,
            )
            val warna = NilaiWarna.dari(k)
            val transisi = if (indeks > 0) k.transisi else Transisi.TANPA
            if (!warna.netral || k.zoom != ZoomKlip.TANPA || k.cermin || transisi != Transisi.TANPA || simpanAkhir) {
                video += EfekKlip(warna, k.zoom, k.cermin, transisi, k.transisiMs.coerceIn(100, 2000), offsetMs, totalMs, sesi, indeks, simpanAkhir)
            }
            val bisu = k.foto || k.volume <= 0.001f
            val vol = k.volume * redam
            if (!bisu && vol != 1f) {
                audio += ChannelMixingAudioProcessor().apply {
                    putChannelMixingMatrix(ChannelMixingMatrix.create(1, 2).scaleBy(vol))
                    putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(vol))
                }
            }
            if (!bisu) audio += suaraSeragam()
            if (!bisu && k.kurangiBising) audio += Bersih()
            val b = EditedMediaItem.Builder(mi.build())
                .setRemoveAudio(bisu)
                .setEffects(Effects(audio, video))
            if (k.foto) b.setFrameRate(fps)
            return b.build()
        }
    }
}
