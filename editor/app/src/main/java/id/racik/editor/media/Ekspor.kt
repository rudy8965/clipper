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
import androidx.media3.effect.FrameDropEffect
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
    ) {
        berhenti = false
        val (w, h) = proyek.ukuranHasil(resolusi)
        val sequence = EditedMediaItemSequence(proyek.klip.map { keItem(it, w, h, fps, proyek.penuhi) })
        val composition = Composition.Builder(sequence)
            .experimentalSetForceAudioTrack(true)
            .build()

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
                        val uri = simpanVideoKeGaleri(ctx, keluar, proyek.nama, "Racik")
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
                    if (!berhenti) onGagal(exportException.message ?: exportException.errorCodeName)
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

    private fun keItem(k: Klip, w: Int, h: Int, fps: Int, penuhi: Boolean): EditedMediaItem {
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
        if (!k.foto) video += FrameDropEffect.createDefaultFrameDropEffect(fps.toFloat())
        video += Presentation.createForWidthAndHeight(
            w, h,
            if (penuhi) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT,
        )
        val bisu = k.foto || k.volume <= 0.001f
        if (!bisu && k.volume != 1f) {
            audio += ChannelMixingAudioProcessor().apply {
                putChannelMixingMatrix(ChannelMixingMatrix.create(1, 2).scaleBy(k.volume))
                putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(k.volume))
            }
        }
        if (!bisu) audio += suaraSeragam()
        val b = EditedMediaItem.Builder(mi.build())
            .setRemoveAudio(bisu)
            .setEffects(Effects(audio, video))
        if (k.foto) b.setFrameRate(fps)
        return b.build()
    }
}
