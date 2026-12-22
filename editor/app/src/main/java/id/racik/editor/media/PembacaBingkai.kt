package id.racik.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.io.Closeable
import kotlin.math.max
import kotlin.math.min

/**
 * Membaca bingkai video berurutan (untuk overlay video saat ekspor). Bingkai diubah dari YUV ke Bitmap
 * dengan ukuran yang diperkecil, tidak lebih dari maksSisi.
 */
class PembacaBingkai(ctx: Context, uri: String, mulaiUs: Long, private val maksSisi: Int) : Closeable {
    private val ex = MediaExtractor()
    private var codec: MediaCodec? = null
    private val info = MediaCodec.BufferInfo()
    private var masukHabis = false
    private var keluarHabis = false
    private var ptsTerakhir = Long.MIN_VALUE
    private var bmp: Bitmap? = null
    private var piksel = IntArray(0)
    var putar = 0
        private set

    init {
        try {
            ex.setDataSource(ctx, Uri.parse(uri), null)
            val t = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            ex.selectTrack(t)
            val f = ex.getTrackFormat(t)
            if (f.containsKey(MediaFormat.KEY_ROTATION)) putar = f.getInteger(MediaFormat.KEY_ROTATION)
            val c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
            c.configure(f, null, null, 0)
            c.start()
            codec = c
            ex.seekTo(mulaiUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        } catch (e: Exception) {
            Log.w("BRINGAS", "overlay tidak bisa dibaca: ${e.message}")
            keluarHabis = true
        }
    }

    /** Bingkai untuk waktu sumber tUs (bingkai terakhir yang sudah lewat). */
    fun ambil(tUs: Long): Bitmap? {
        val c = codec ?: return bmp
        var jaga = 0
        while (!keluarHabis && ptsTerakhir < tUs && jaga++ < 2000) {
            if (!masukHabis) {
                val i = c.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val buf = c.getInputBuffer(i)!!
                    val n = ex.readSampleData(buf, 0)
                    if (n < 0) {
                        c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        masukHabis = true
                    } else {
                        c.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val o = c.dequeueOutputBuffer(info, 5_000)
            if (o >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) keluarHabis = true
                if (info.size > 0) {
                    if (info.presentationTimeUs >= tUs - 45_000 || bmp == null) ubah(c, o)
                    ptsTerakhir = info.presentationTimeUs
                }
                c.releaseOutputBuffer(o, false)
            }
        }
        return bmp
    }

    private fun ubah(c: MediaCodec, idx: Int) {
        val img = runCatching { c.getOutputImage(idx) }.getOrNull() ?: return
        try {
            val r = img.cropRect
            val sw = r.width(); val sh = r.height()
            val s = min(1f, maksSisi.toFloat() / max(sw, sh))
            val tw = max(2, (sw * s).toInt()); val th = max(2, (sh * s).toInt())
            var b = bmp
            if (b == null || b.width != tw || b.height != th) {
                b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                bmp = b
                piksel = IntArray(tw * th)
            }
            val py = img.planes[0]; val pu = img.planes[1]; val pv = img.planes[2]
            val yb = py.buffer; val ub = pu.buffer; val vb = pv.buffer
            val yrs = py.rowStride; val yps = py.pixelStride
            val urs = pu.rowStride; val ups = pu.pixelStride
            val vrs = pv.rowStride; val vps = pv.pixelStride
            val fx = sw.toFloat() / tw; val fy = sh.toFloat() / th
            var k = 0
            for (y in 0 until th) {
                val sy = r.top + (y * fy).toInt()
                val cy = sy / 2
                for (x in 0 until tw) {
                    val sx = r.left + (x * fx).toInt()
                    val cx = sx / 2
                    val yy = (yb.get(sy * yrs + sx * yps).toInt() and 0xFF) - 16
                    val u = (ub.get(cy * urs + cx * ups).toInt() and 0xFF) - 128
                    val v = (vb.get(cy * vrs + cx * vps).toInt() and 0xFF) - 128
                    val y1 = 1192 * max(0, yy)
                    val rr = ((y1 + 1634 * v) shr 10).coerceIn(0, 255)
                    val gg = ((y1 - 833 * v - 400 * u) shr 10).coerceIn(0, 255)
                    val bb = ((y1 + 2066 * u) shr 10).coerceIn(0, 255)
                    piksel[k++] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                }
            }
            b.setPixels(piksel, 0, tw, 0, 0, tw, th)
        } catch (e: Exception) {
            Log.w("BRINGAS", "bingkai overlay gagal: ${e.message}")
        } finally {
            img.close()
        }
    }

    override fun close() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        runCatching { ex.release() }
    }
}
