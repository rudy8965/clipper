package id.racik.editor.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import id.racik.editor.model.Proyek
import java.io.File
import java.io.RandomAccessFile

/**
 * Suara tambahan (rekaman, efek suara, suara overlay) disusun ke beberapa lajur. Tiap lajur satu urutan:
 * jeda sunyi lalu suara, jeda lagi, dan seterusnya. Suara yang bertumpuk ditaruh di lajur lain.
 */
@UnstableApi
object LajurSuara {
    private const val SUNYI_MS = 20_000L

    private data class Potong(val uri: String, val mulaiMs: Long, val sumberMs: Long, val panjangMs: Long, val volume: Float)

    /** Berkas WAV sunyi 20 detik (stereo 44,1 kHz), dibuat sekali. */
    fun sunyi(ctx: Context): File {
        val f = File(ctx.filesDir, "sunyi_20s.wav")
        if (f.exists() && f.length() > 1000) return f
        val n = (HZ_HASIL * SUNYI_MS / 1000).toInt()
        val data = n * 4
        val tmp = File(ctx.filesDir, "sunyi_20s.wav.part")
        RandomAccessFile(tmp, "rw").use { r ->
            r.setLength(0)
            r.write(WavTulis.kepala(data, HZ_HASIL, 2))
            r.write(ByteArray(data))
        }
        tmp.renameTo(f)
        return f
    }

    fun punyaSuara(ctx: Context, uri: String): Boolean = runCatching {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, Uri.parse(uri), null)
            (0 until ex.trackCount).any { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } finally {
            ex.release()
        }
    }.getOrDefault(false)

    fun susun(ctx: Context, p: Proyek, totalMs: Long): List<EditedMediaItemSequence> {
        val batas = totalMs - 40
        if (batas < 200) return emptyList()
        val daftar = ArrayList<Potong>()
        for (s in p.suara) if (s.volume > 0.001f) daftar += Potong(s.uri, s.mulaiMs, 0, s.panjangMs, s.volume)
        for (o in p.overlay) {
            if (o.foto || o.volume <= 0.001f) continue
            if (!punyaSuara(ctx, o.uri)) continue
            var pj = o.akhirMs - o.mulaiMs
            if (o.durasiAsliMs > 0) pj = minOf(pj, o.durasiAsliMs - o.sumberMulaiMs)
            daftar += Potong(o.uri, o.mulaiMs, o.sumberMulaiMs, pj, o.volume)
        }
        val rapi = daftar.mapNotNull {
            val m = it.mulaiMs.coerceAtLeast(0)
            val pj = minOf(it.panjangMs, batas - m)
            if (pj < 80) null else it.copy(mulaiMs = m, panjangMs = pj)
        }.sortedBy { it.mulaiMs }
        if (rapi.isEmpty()) return emptyList()

        // bagi ke lajur: masuk ke lajur pertama yang sudah selesai
        val lajur = ArrayList<MutableList<Potong>>()
        for (x in rapi) {
            val l = lajur.firstOrNull { it.last().mulaiMs + it.last().panjangMs <= x.mulaiMs }
            if (l != null) l += x else lajur += mutableListOf(x)
            if (lajur.size > 6) break
        }
        val sunyi = Uri.fromFile(sunyi(ctx)).toString()
        return lajur.take(6).map { isi ->
            val items = ArrayList<EditedMediaItem>()
            var t = 0L
            for (x in isi) {
                tambahJeda(items, sunyi, x.mulaiMs - t)
                val mi = MediaItem.Builder().setUri(x.uri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(x.sumberMs).setEndPositionMs(x.sumberMs + x.panjangMs).build()
                    ).build()
                items += EditedMediaItem.Builder(mi).setRemoveVideo(true)
                    .setEffects(Effects(suaraSeragam() + Pudar(x.volume, 0, x.panjangMs, 0, 0), emptyList())).build()
                t = x.mulaiMs + x.panjangMs
            }
            EditedMediaItemSequence(items)
        }
    }

    private fun tambahJeda(items: MutableList<EditedMediaItem>, sunyi: String, ms: Long) {
        var sisa = ms
        while (sisa >= 20) {
            val n = minOf(sisa, SUNYI_MS)
            val mi = MediaItem.Builder().setUri(sunyi)
                .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(n).build()).build()
            items += EditedMediaItem.Builder(mi).setRemoveVideo(true).setEffects(Effects(suaraSeragam(), emptyList())).build()
            sisa -= n
        }
    }
}

/** Kepala berkas WAV PCM 16 bit. */
object WavTulis {
    fun kepala(dataBytes: Int, hz: Int, kanal: Int): ByteArray {
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(kanal.toShort()).putInt(hz)
            .putInt(hz * kanal * 2).putShort((kanal * 2).toShort()).putShort(16)
        b.put("data".toByteArray()).putInt(dataBytes)
        return b.array()
    }

    fun tulis(f: File, pcm: ShortArray, hz: Int, kanal: Int) {
        val bb = java.nio.ByteBuffer.allocate(pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pcm.forEach { bb.putShort(it) }
        f.parentFile?.mkdirs()
        f.outputStream().use { it.write(kepala(pcm.size * 2, hz, kanal)); it.write(bb.array()) }
    }
}
