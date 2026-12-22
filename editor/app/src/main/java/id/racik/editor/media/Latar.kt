package id.racik.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import id.racik.editor.model.Klip
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/** Latar pengganti setelah orang dipisahkan dari latarnya. */
enum class LatarBaru(val label: String) { BURAM("Buram"), HITAM("Hitam"), PUTIH("Putih"), HIJAU("Hijau (green screen)"), GAMBAR("Gambar") }

/**
 * Hapus latar orang tanpa green screen: tiap bingkai dipisahkan dengan model pemisah orang di HP (ML Kit),
 * lalu latarnya diganti. Hasilnya video baru di filesDir/latar, suara asli disalin apa adanya.
 */
object Latar {
    class Batal : Exception()
    @Volatile private var batal = false
    fun batalkan() { batal = true }
    const val MAKS_MS = 60_000L

    fun jalankan(ctx: Context, k: Klip, latar: LatarBaru, gambarUri: String?, onKemajuan: (Int) -> Unit): Klip {
        batal = false
        val mulai = k.mulaiMs * 1000
        val akhir = min(k.akhirMs, k.mulaiMs + MAKS_MS) * 1000
        val keluar = File(File(ctx.filesDir, "latar").apply { mkdirs() }, "latar_${System.currentTimeMillis()}.mp4")
        val uri = Uri.parse(k.uri)
        val ex = MediaExtractor().apply { setDataSource(ctx, uri, null) }
        val tv = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
        val fv = ex.getTrackFormat(tv)
        ex.selectTrack(tv)
        val putar = if (fv.containsKey(MediaFormat.KEY_ROTATION)) fv.getInteger(MediaFormat.KEY_ROTATION) else 0
        val fps = runCatching { fv.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(30).coerceIn(10, 60)
        val dec = MediaCodec.createDecoderByType(fv.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(fv, null, null, 0); dec.start()

        val segmen = Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.STREAM_MODE).build())
        val gambarLatar = if (latar == LatarBaru.GAMBAR && gambarUri != null) CacheGambar.baca(ctx, Uri.parse(gambarUri), 1920) else null

        var enc: MediaCodec? = null
        var w = 0; var h = 0
        val muxer = MediaMuxer(keluar.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trekV = -1; var trekA = -1; var muxMulai = false
        val antre = ArrayList<Triple<Int, ByteBuffer, MediaCodec.BufferInfo>>()
        val info = MediaCodec.BufferInfo()
        val totalUs = (akhir - mulai).coerceAtLeast(1)

        // trek suara disalin apa adanya
        val exA = MediaExtractor().apply { setDataSource(ctx, uri, null) }
        val ta = (0 until exA.trackCount).firstOrNull { exA.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        if (ta != null) { exA.selectTrack(ta); trekA = muxer.addTrack(exA.getTrackFormat(ta)) }

        var piksel = IntArray(0)
        var ptsKeluar = 0L

        fun tulisV(buf: ByteBuffer, inf: MediaCodec.BufferInfo) {
            if (inf.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0 || inf.size == 0) return
            val salin = ByteBuffer.allocateDirect(inf.size)
            buf.position(inf.offset); buf.limit(inf.offset + inf.size); salin.put(buf); salin.flip()
            val i2 = MediaCodec.BufferInfo().apply { set(0, inf.size, inf.presentationTimeUs, inf.flags) }
            if (muxMulai) muxer.writeSampleData(trekV, salin, i2) else antre += Triple(0, salin, i2)
        }

        fun kuras(akhirAlir: Boolean) {
            val e = enc ?: return
            var jaga = 0
            while (jaga++ < 3000) {
                val o = e.dequeueOutputBuffer(info, if (akhirAlir) 10_000 else 0)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    trekV = muxer.addTrack(e.outputFormat); muxer.start(); muxMulai = true
                    antre.forEach { muxer.writeSampleData(trekV, it.second, it.third) }; antre.clear()
                } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!akhirAlir) return }
                else if (o >= 0) {
                    tulisV(e.getOutputBuffer(o)!!, info)
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    e.releaseOutputBuffer(o, false)
                    if (eos) return
                }
            }
        }

        fun olah(img: android.media.Image, pts: Long) {
            // YUV -> ARGB, lalu diputar tegak supaya model mengenali orang
            val r = img.cropRect
            val sw = r.width(); val sh = r.height()
            val s = min(1f, 1280f / max(sw, sh))
            val tw = max(2, (sw * s).toInt()) and 1.inv(); val th = max(2, (sh * s).toInt()) and 1.inv()
            if (piksel.size != tw * th) piksel = IntArray(tw * th)
            yuvKeArgb(img, r, tw, th, piksel)
            var bmp = Bitmap.createBitmap(piksel, tw, th, Bitmap.Config.ARGB_8888)
            if (putar != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(putar.toFloat()) }, true)
            val bw = bmp.width and 1.inv(); val bh = bmp.height and 1.inv()
            if (enc == null) {
                w = bw; h = bh
                val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                    setInteger(MediaFormat.KEY_BIT_RATE, (w.toLong() * h * fps * 0.2).toInt().coerceIn(2_000_000, 30_000_000))
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply { configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start() }
            }
            val mask = Tasks.await(segmen.process(InputImage.fromBitmap(bmp, 0)))
            val mw = mask.width; val mh = mask.height
            val mb = mask.buffer.order(ByteOrder.nativeOrder()).asFloatBuffer()
            // latar
            val hasil = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(hasil)
            when (latar) {
                LatarBaru.BURAM -> {
                    val kecil = Bitmap.createScaledBitmap(bmp, max(2, w / 16), max(2, h / 16), true)
                    c.drawBitmap(kecil, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                }
                LatarBaru.HITAM -> c.drawColor(0xFF000000.toInt())
                LatarBaru.PUTIH -> c.drawColor(0xFFFFFFFF.toInt())
                LatarBaru.HIJAU -> c.drawColor(0xFF00FF00.toInt())
                LatarBaru.GAMBAR -> {
                    c.drawColor(0xFF000000.toInt())
                    gambarLatar?.let { g ->
                        val sk = max(w.toFloat() / g.width, h.toFloat() / g.height)
                        val gw = g.width * sk; val gh = g.height * sk
                        c.drawBitmap(g, null, RectF((w - gw) / 2, (h - gh) / 2, (w + gw) / 2, (h + gh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                }
            }
            // campur orang di atas latar sesuai keyakinan mask
            val depan = IntArray(w * h); bmp.getPixels(depan, 0, w, 0, 0, w, h)
            val bel = IntArray(w * h); hasil.getPixels(bel, 0, w, 0, 0, w, h)
            for (y in 0 until h) {
                val my = (y * mh / h).coerceIn(0, mh - 1)
                for (x in 0 until w) {
                    val mx = (x * mw / w).coerceIn(0, mw - 1)
                    var a = mb.get(my * mw + mx)
                    a = ((a - 0.35f) / 0.4f).coerceIn(0f, 1f)
                    val i = y * w + x
                    if (a >= 0.999f) bel[i] = depan[i]
                    else if (a > 0.001f) {
                        val p = depan[i]; val q = bel[i]
                        val rr = (((p shr 16) and 255) * a + ((q shr 16) and 255) * (1 - a)).toInt()
                        val gg = (((p shr 8) and 255) * a + ((q shr 8) and 255) * (1 - a)).toInt()
                        val bb = ((p and 255) * a + (q and 255) * (1 - a)).toInt()
                        bel[i] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    }
                }
            }
            // ke encoder (YUV)
            val e = enc!!
            while (true) {
                val ii = e.dequeueInputBuffer(10_000)
                if (ii >= 0) {
                    argbKeYuv(e.getInputImage(ii)!!, bel, w, h)
                    e.queueInputBuffer(ii, 0, w * h * 3 / 2, pts, 0)
                    break
                }
                kuras(false)
            }
            kuras(false)
        }

        try {
            ex.seekTo(mulai, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var masukHabis = false; var keluarHabis = false
            while (!keluarHabis) {
                if (batal) throw Batal()
                if (!masukHabis) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val t = ex.sampleTime
                        if (t < 0 || t >= akhir) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); masukHabis = true }
                        else { val n = ex.readSampleData(dec.getInputBuffer(i)!!, 0); dec.queueInputBuffer(i, 0, n, t, 0); ex.advance() }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) keluarHabis = true
                    val pts = info.presentationTimeUs
                    if (info.size > 0 && pts >= mulai && pts < akhir) {
                        dec.getOutputImage(o)?.let { img ->
                            try { olah(img, pts - mulai) } finally { img.close() }
                        }
                        ptsKeluar = pts - mulai
                        onKemajuan(((pts - mulai) * 95 / totalUs).toInt().coerceIn(0, 95))
                    }
                    dec.releaseOutputBuffer(o, false)
                }
            }
            val e = enc ?: error("Video tidak bisa dibaca")
            while (true) {
                val ii = e.dequeueInputBuffer(10_000)
                if (ii >= 0) { e.queueInputBuffer(ii, 0, 0, ptsKeluar + 1, MediaCodec.BUFFER_FLAG_END_OF_STREAM); break }
                kuras(false)
            }
            kuras(true)
            // salin suara
            if (ta != null && muxMulai) {
                exA.seekTo(mulai, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val buf = ByteBuffer.allocate(1 shl 20)
                val ia = MediaCodec.BufferInfo()
                while (true) {
                    val t = exA.sampleTime
                    if (t < 0 || t >= akhir) break
                    val n = exA.readSampleData(buf, 0)
                    if (n < 0) break
                    if (t >= mulai) {
                        ia.set(0, n, t - mulai, if (exA.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                        muxer.writeSampleData(trekA, buf, ia)
                    }
                    exA.advance()
                }
            }
            onKemajuan(100)
        } catch (t: Throwable) {
            runCatching { dec.release() }; runCatching { enc?.release() }
            runCatching { if (muxMulai) muxer.stop() }; runCatching { muxer.release() }
            runCatching { ex.release() }; runCatching { exA.release() }; runCatching { segmen.close() }
            keluar.delete()
            throw t
        }
        runCatching { dec.stop() }; dec.release()
        runCatching { enc?.stop() }; enc?.release()
        muxer.stop(); muxer.release()
        ex.release(); exA.release(); segmen.close()
        val dur = (akhir - mulai) / 1000
        return k.copy(
            uri = Uri.fromFile(keluar).toString(), mime = "video/mp4", durasiAsliMs = dur, mulaiMs = 0, akhirMs = dur,
            lebar = w, tinggi = h, rotasi = k.rotasi, latarDari = k.latarDari ?: k.uri, nama = k.nama + " (latar baru)",
        )
    }

    private fun yuvKeArgb(img: android.media.Image, r: android.graphics.Rect, tw: Int, th: Int, out: IntArray) {
        val py = img.planes[0]; val pu = img.planes[1]; val pv = img.planes[2]
        val yb = py.buffer; val ub = pu.buffer; val vb = pv.buffer
        val fx = r.width().toFloat() / tw; val fy = r.height().toFloat() / th
        var k = 0
        for (y in 0 until th) {
            val sy = r.top + (y * fy).toInt(); val cy = sy / 2
            for (x in 0 until tw) {
                val sx = r.left + (x * fx).toInt(); val cx = sx / 2
                val yy = (yb.get(sy * py.rowStride + sx * py.pixelStride).toInt() and 0xFF) - 16
                val u = (ub.get(cy * pu.rowStride + cx * pu.pixelStride).toInt() and 0xFF) - 128
                val v = (vb.get(cy * pv.rowStride + cx * pv.pixelStride).toInt() and 0xFF) - 128
                val y1 = 1192 * max(0, yy)
                val rr = ((y1 + 1634 * v) shr 10).coerceIn(0, 255)
                val gg = ((y1 - 833 * v - 400 * u) shr 10).coerceIn(0, 255)
                val bb = ((y1 + 2066 * u) shr 10).coerceIn(0, 255)
                out[k++] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
    }

    private fun argbKeYuv(img: android.media.Image, px: IntArray, w: Int, h: Int) {
        val p = img.planes
        val y = p[0].buffer; val yrs = p[0].rowStride; val yps = p[0].pixelStride
        val u = p[1].buffer; val urs = p[1].rowStride; val ups = p[1].pixelStride
        val v = p[2].buffer; val vrs = p[2].rowStride; val vps = p[2].pixelStride
        for (j in 0 until h) for (i in 0 until w) {
            val c = px[j * w + i]
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            y.put(j * yrs + i * yps, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte())
            if (j % 2 == 0 && i % 2 == 0) {
                u.put((j / 2) * urs + (i / 2) * ups, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte())
                v.put((j / 2) * vrs + (i / 2) * vps, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte())
            }
        }
    }
}

/** Green screen: piksel yang dekat dengan warna kunci dibuat tembus. Untuk overlay. */
object KunciWarna {
    fun terapkan(src: Bitmap, warna: Int, kuat: Float): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val kr = (warna shr 16) and 255; val kg = (warna shr 8) and 255; val kb = warna and 255
        // jarak warna di ruang kroma (Cb, Cr) supaya bayangan pada latar hijau ikut hilang
        val kcb = -0.169f * kr - 0.331f * kg + 0.5f * kb
        val kcr = 0.5f * kr - 0.419f * kg - 0.081f * kb
        val batasDalam = 20f + kuat * 60f
        val batasLuar = batasDalam + 30f
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            val cb = -0.169f * r - 0.331f * g + 0.5f * b
            val cr = 0.5f * r - 0.419f * g - 0.081f * b
            val d = kotlin.math.sqrt((cb - kcb) * (cb - kcb) + (cr - kcr) * (cr - kcr))
            val a = ((d - batasDalam) / (batasLuar - batasDalam)).coerceIn(0f, 1f)
            if (a < 1f) {
                // kurangi tumpahan warna hijau di tepi
                var gg = g
                if (kg > kr && kg > kb) gg = min(g, max(r, b))
                px[i] = ((a * ((c ushr 24) and 255)).toInt() shl 24) or (r shl 16) or (gg shl 8) or b
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
