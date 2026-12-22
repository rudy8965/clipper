package id.racik.editor.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import id.racik.editor.model.Klip
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * Membalik potongan video (diputar mundur), gambar dan suara. Hasilnya berkas MP4 baru di filesDir/balik.
 * Gambar: dibaca per bagian dari belakang (bagian = rentang antar keyframe), bingkai disimpan sebagai YUV,
 * lalu dikodekan ulang dengan urutan terbalik. Suara: PCM dibalik lalu dikodekan AAC.
 */
object Balik {
    class Batal : Exception()

    @Volatile private var batal = false
    fun batalkan() { batal = true }

    const val MAKS_MS = 60_000L

    private class Bingkai(val pts: Long, val data: ByteArray)

    /** Balik klip k. onKemajuan 0..100. Kembalikan klip baru yang menunjuk berkas hasil. */
    fun jalankan(ctx: Context, k: Klip, onKemajuan: (Int) -> Unit): Klip {
        batal = false
        val mulai = k.mulaiMs * 1000
        val akhir = min(k.akhirMs, k.mulaiMs + MAKS_MS) * 1000
        val folder = File(ctx.filesDir, "balik").apply { mkdirs() }
        val keluar = File(folder, "balik_${System.currentTimeMillis()}.mp4")
        val uri = Uri.parse(k.uri)

        val exV = MediaExtractor().apply { setDataSource(ctx, uri, null) }
        val tv = (0 until exV.trackCount).first { exV.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
        val fv = exV.getTrackFormat(tv)
        exV.selectTrack(tv)
        val putar = if (fv.containsKey(MediaFormat.KEY_ROTATION)) fv.getInteger(MediaFormat.KEY_ROTATION) else 0

        // titik-titik keyframe di rentang
        val kunci = ArrayList<Long>()
        exV.seekTo(mulai, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        while (true) {
            val t = exV.sampleTime
            if (t < 0 || t >= akhir) break
            if (exV.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) kunci += t
            exV.advance()
        }
        if (kunci.isEmpty()) kunci += 0L

        val dec = MediaCodec.createDecoderByType(fv.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(fv, null, null, 0)
        dec.start()

        var enc: MediaCodec? = null
        var w = 0; var h = 0
        val muxer = MediaMuxer(keluar.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer.setOrientationHint(putar)
        var trekV = -1; var trekA = -1
        var muxMulai = false
        val antreA = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>()
        val antreV = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>()
        val info = MediaCodec.BufferInfo()
        val totalUs = (akhir - mulai).coerceAtLeast(1)
        var keluarPts = 0L
        val fps = if (fv.containsKey(MediaFormat.KEY_FRAME_RATE)) runCatching { fv.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(30) else 30
        val langkah = 1_000_000L / fps.coerceIn(10, 60)

        // suara dikerjakan dulu (cepat) supaya trek suara siap sebelum muxer mulai
        val suara = runCatching { suaraTerbalik(ctx, uri, mulai, akhir) }.getOrNull()
        var encA: MediaCodec? = null
        if (suara != null) {
            val fa = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, suara.hz, suara.kanal).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            encA = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply { configure(fa, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start() }
        }

        fun mulaiMuxer() {
            if (muxMulai || trekV < 0 || (encA != null && trekA < 0)) return
            muxer.start(); muxMulai = true
            antreV.forEach { muxer.writeSampleData(trekV, it.first, it.second) }; antreV.clear()
            antreA.forEach { muxer.writeSampleData(trekA, it.first, it.second) }; antreA.clear()
        }

        fun tulis(trek: () -> Int, antre: MutableList<Pair<ByteBuffer, MediaCodec.BufferInfo>>, buf: ByteBuffer, inf: MediaCodec.BufferInfo) {
            if (inf.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0 || inf.size == 0) return
            val salin = ByteBuffer.allocateDirect(inf.size)
            buf.position(inf.offset); buf.limit(inf.offset + inf.size)
            salin.put(buf); salin.flip()
            val i2 = MediaCodec.BufferInfo().apply { set(0, inf.size, inf.presentationTimeUs, inf.flags) }
            if (muxMulai) muxer.writeSampleData(trek(), salin, i2) else antre += salin to i2
        }

        fun kurasV(akhirAlir: Boolean) {
            val e = enc ?: return
            var jaga = 0
            while (jaga++ < 3000) {
                val o = e.dequeueOutputBuffer(info, if (akhirAlir) 10_000 else 0)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    trekV = muxer.addTrack(e.outputFormat); mulaiMuxer()
                } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!akhirAlir) return
                } else if (o >= 0) {
                    tulis({ trekV }, antreV, e.getOutputBuffer(o)!!, info)
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    e.releaseOutputBuffer(o, false)
                    if (eos) return
                }
            }
        }

        fun kodekan(b: Bingkai) {
            val e = enc ?: return
            while (true) {
                val i = e.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val img = e.getInputImage(i)!!
                    tulisYuv(img, b.data, w, h)
                    e.queueInputBuffer(i, 0, w * h * 3 / 2, keluarPts, 0)
                    keluarPts += langkah
                    break
                }
                kurasV(false)
            }
            kurasV(false)
        }

        try {
            // dari bagian terakhir ke yang pertama
            for (bi in kunci.indices.reversed()) {
                if (batal) throw Batal()
                val dari = kunci[bi]
                val sampai = if (bi + 1 < kunci.size) kunci[bi + 1] else akhir
                val bingkai = ArrayList<Bingkai>()
                dec.flush()
                exV.seekTo(dari, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                var masukHabis = false
                var keluarHabis = false
                while (!keluarHabis) {
                    if (!masukHabis) {
                        val i = dec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val t = exV.sampleTime
                            if (t < 0 || t >= sampai + 200_000) {
                                dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); masukHabis = true
                            } else {
                                val n = exV.readSampleData(dec.getInputBuffer(i)!!, 0)
                                dec.queueInputBuffer(i, 0, n, t, 0); exV.advance()
                            }
                        }
                    }
                    val o = dec.dequeueOutputBuffer(info, 10_000)
                    if (o >= 0) {
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) keluarHabis = true
                        val pts = info.presentationTimeUs
                        if (info.size > 0 && pts >= max(dari, mulai) && pts < sampai && pts < akhir) {
                            val img = dec.getOutputImage(o)
                            if (img != null) {
                                val r = img.cropRect
                                if (enc == null) {
                                    w = r.width() and 1.inv(); h = r.height() and 1.inv()
                                    val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                                        setInteger(MediaFormat.KEY_BIT_RATE, (w.toLong() * h * fps * 0.2).toInt().coerceIn(2_000_000, 40_000_000))
                                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                                    }
                                    enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                                        configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start()
                                    }
                                }
                                bingkai += Bingkai(pts, bacaYuv(img, w, h))
                                img.close()
                            }
                        }
                        dec.releaseOutputBuffer(o, false)
                    }
                }
                bingkai.sortBy { it.pts }
                for (b in bingkai.asReversed()) kodekan(b)
                onKemajuan((((akhir - dari).toFloat() / totalUs) * 90).toInt().coerceIn(0, 90))
            }
            // akhiri video
            enc?.let { e ->
                while (true) {
                    val i = e.dequeueInputBuffer(10_000)
                    if (i >= 0) { e.queueInputBuffer(i, 0, 0, keluarPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM); break }
                    kurasV(false)
                }
                kurasV(true)
            } ?: error("Video tidak bisa dibaca")

            // suara
            if (encA != null && suara != null) {
                val a = encA!!
                var pos = 0
                val total = suara.pcm.size
                var habis = false
                var selesai = false
                while (!selesai) {
                    if (!habis) {
                        val i = a.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val buf = a.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
                            buf.clear()
                            val n = min((buf.capacity() / 2) / suara.kanal * suara.kanal, total - pos)
                            val pts = (pos / suara.kanal).toLong() * 1_000_000 / suara.hz
                            if (n <= 0) { a.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM); habis = true }
                            else {
                                for (j in 0 until n) buf.putShort(suara.pcm[pos + j])
                                a.queueInputBuffer(i, 0, n * 2, pts, 0); pos += n
                            }
                        }
                    }
                    val o = a.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { trekA = muxer.addTrack(a.outputFormat); mulaiMuxer() }
                    else if (o >= 0) {
                        tulis({ trekA }, antreA, a.getOutputBuffer(o)!!, info)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) selesai = true
                        a.releaseOutputBuffer(o, false)
                    }
                }
            }
            if (!muxMulai) { encA = null; mulaiMuxer() }
            onKemajuan(100)
        } catch (e: Throwable) {
            runCatching { dec.release() }; runCatching { enc?.release() }; runCatching { encA?.release() }
            runCatching { if (muxMulai) muxer.stop() }; runCatching { muxer.release() }
            runCatching { exV.release() }
            keluar.delete()
            throw e
        }
        runCatching { dec.stop() }; dec.release()
        runCatching { enc?.stop() }; enc?.release()
        runCatching { encA?.stop() }; encA?.release()
        muxer.stop(); muxer.release()
        exV.release()

        val dur = keluarPts / 1000
        return k.copy(
            uri = Uri.fromFile(keluar).toString(), mime = "video/mp4",
            durasiAsliMs = dur, mulaiMs = 0, akhirMs = dur,
            balikDari = k.balikDari ?: k.uri,
            nama = k.nama + " (balik)",
        )
    }

    /** Salin bidang YUV gambar ke I420 rapat. */
    private fun bacaYuv(img: android.media.Image, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h * 3 / 2)
        val r = img.cropRect
        val p = img.planes
        var k = 0
        val y = p[0].buffer; val yrs = p[0].rowStride; val yps = p[0].pixelStride
        for (row in 0 until h) {
            val dasar = (r.top + row) * yrs + r.left * yps
            if (yps == 1) { y.position(dasar); y.get(out, k, w); k += w }
            else for (col in 0 until w) out[k++] = y.get(dasar + col * yps)
        }
        for (bid in 1..2) {
            val b = p[bid].buffer; val rs = p[bid].rowStride; val ps = p[bid].pixelStride
            for (row in 0 until h / 2) {
                val dasar = (r.top / 2 + row) * rs + (r.left / 2) * ps
                for (col in 0 until w / 2) out[k++] = b.get(dasar + col * ps)
            }
        }
        return out
    }

    private fun tulisYuv(img: android.media.Image, data: ByteArray, w: Int, h: Int) {
        val p = img.planes
        var k = 0
        val y = p[0].buffer; val yrs = p[0].rowStride; val yps = p[0].pixelStride
        for (row in 0 until h) {
            if (yps == 1) { y.position(row * yrs); y.put(data, k, w); k += w }
            else for (col in 0 until w) y.put(row * yrs + col * yps, data[k++])
        }
        for (bid in 1..2) {
            val b = p[bid].buffer; val rs = p[bid].rowStride; val ps = p[bid].pixelStride
            for (row in 0 until h / 2) for (col in 0 until w / 2) b.put(row * rs + col * ps, data[k++])
        }
    }

    private class Pcm(val pcm: ShortArray, val hz: Int, val kanal: Int)

    /** Suara rentang [mulai, akhir) diubah ke PCM 16 bit, lalu dibalik per bingkai suara. */
    private fun suaraTerbalik(ctx: Context, uri: Uri, mulai: Long, akhir: Long): Pcm? {
        val ex = MediaExtractor().apply { setDataSource(ctx, uri, null) }
        try {
            val t = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            val f = ex.getTrackFormat(t)
            ex.selectTrack(t)
            ex.seekTo(mulai, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val dec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
            dec.configure(f, null, null, 0); dec.start()
            var hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var kanal = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val hasil = java.io.ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var masukHabis = false
            var keluarHabis = false
            while (!keluarHabis) {
                if (batal) throw Batal()
                if (!masukHabis) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val st = ex.sampleTime
                        if (st < 0 || st >= akhir) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); masukHabis = true }
                        else { val n = ex.readSampleData(dec.getInputBuffer(i)!!, 0); dec.queueInputBuffer(i, 0, n, st, 0); ex.advance() }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    hz = dec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE); kanal = dec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (o >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) keluarHabis = true
                    if (info.size > 0) {
                        val buf = dec.getOutputBuffer(o)!!
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val arr = ByteArray(info.size); buf.get(arr)
                        // buang bagian sebelum 'mulai'
                        val bps = 2 * kanal
                        val lewat = ((mulai - info.presentationTimeUs).coerceAtLeast(0) * hz / 1_000_000).toInt() * bps
                        if (lewat < arr.size) hasil.write(arr, lewat, arr.size - lewat)
                    }
                    dec.releaseOutputBuffer(o, false)
                }
            }
            dec.stop(); dec.release()
            val bytes = hasil.toByteArray()
            val sb = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).asShortBuffer()
            val n = sb.remaining() / kanal * kanal
            val maks = ((akhir - mulai) * hz / 1_000_000).toInt() * kanal
            val pakai = min(n, maks)
            val pcm = ShortArray(pakai)
            sb.get(pcm, 0, pakai)
            // balik per bingkai (semua kanal tetap berurutan)
            val bingkai = pakai / kanal
            val balik = ShortArray(pakai)
            for (i in 0 until bingkai) for (c in 0 until kanal) balik[i * kanal + c] = pcm[(bingkai - 1 - i) * kanal + c]
            return if (bingkai < 100) null else Pcm(balik, hz, kanal)
        } finally {
            ex.release()
        }
    }
}
