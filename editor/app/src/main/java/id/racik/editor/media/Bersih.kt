package id.racik.editor.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kurangi bising: pengurangan spektrum dengan perkiraan bising dari nilai terendah per frekuensi
 * (bising yang tetap, seperti desis, dengung kipas atau angin pelan, ditekan; suara orang tetap).
 * PCM 16 bit, dipasang sesudah suaraSeragam. Panjang dan waktu suara tidak berubah.
 */
@UnstableApi
class Bersih : BaseAudioProcessor() {
    private companion object {
        const val N = 1024
        const val HOP = N / 2
        const val BIN = N / 2 + 1
        const val LANTAI = 0.1f
        const val LEBIH = 1.8f
    }

    private var kanal = 2
    private val jendela = FloatArray(N) { sqrt(0.5f * (1 - cos(2 * PI * it / N)).toFloat()) }
    private lateinit var masuk: Array<FloatArray>     // penampung masukan per kanal (N)
    private lateinit var tumpuk: Array<FloatArray>    // penjumlahan tumpang tindih per kanal (N)
    private var isi = 0                               // sampel baru di penampung (0..HOP)
    private var buangAwal = 0
    private var totalMasuk = 0L
    private var totalKeluar = 0L
    private lateinit var halus: FloatArray            // daya halus per bin (gabungan kanal)
    private lateinit var minimum: FloatArray
    private lateinit var minSementara: FloatArray
    private lateinit var bising: FloatArray
    private lateinit var gainLalu: Array<FloatArray>
    private var bingkaiKe = 0
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private var siap = false

    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(f)
        kanal = f.channelCount
        return f
    }

    override fun onFlush() {
        masuk = Array(kanal) { FloatArray(N) }
        tumpuk = Array(kanal) { FloatArray(N) }
        // awali dengan N-HOP nol supaya bingkai pertama menutup sampel pertama; keluaran awal sebanyak itu dibuang
        isi = N - HOP
        buangAwal = N - HOP
        totalMasuk = 0; totalKeluar = 0
        halus = FloatArray(BIN); minimum = FloatArray(BIN) { Float.MAX_VALUE }
        minSementara = FloatArray(BIN) { Float.MAX_VALUE }; bising = FloatArray(BIN)
        gainLalu = Array(kanal) { FloatArray(BIN) { 1f } }
        bingkaiKe = 0
        siap = true
    }

    override fun onReset() { siap = false }

    private val keluarSementara = java.io.ByteArrayOutputStream()

    override fun queueInput(b: ByteBuffer) {
        if (!siap) onFlush()
        val sb = b.order(ByteOrder.nativeOrder())
        while (sb.remaining() >= 2 * kanal) {
            val pos = isi
            for (c in 0 until kanal) masuk[c][pos] = sb.short / 32768f
            isi++
            totalMasuk++
            if (isi == N) proses()
        }
        kirim()
    }

    override fun onQueueEndOfStream() {
        if (!siap) onFlush()
        // isi nol sampai semua sampel masukan keluar
        var jaga = 0
        while (totalKeluar < totalMasuk && jaga++ < 10 * N) {
            for (c in 0 until kanal) masuk[c][isi] = 0f
            isi++
            if (isi == N) proses()
        }
        kirim()
    }

    private fun kirim() {
        val data = keluarSementara.toByteArray()
        if (data.isEmpty()) return
        keluarSementara.reset()
        val out = replaceOutputBuffer(data.size)
        out.put(data)
        out.flip()
    }

    /** Satu bingkai: FFT tiap kanal, perkirakan bising, kurangi, IFFT, tumpang tindih, keluarkan HOP sampel. */
    private fun proses() {
        val daya = Array(kanal) { FloatArray(BIN) }
        val spekRe = Array(kanal) { FloatArray(BIN) }
        val spekIm = Array(kanal) { FloatArray(BIN) }
        for (c in 0 until kanal) {
            for (i in 0 until N) { re[i] = masuk[c][i] * jendela[i]; im[i] = 0f }
            fft(re, im, false)
            for (k in 0 until BIN) {
                spekRe[c][k] = re[k]; spekIm[c][k] = im[k]
                daya[c][k] = re[k] * re[k] + im[k] * im[k]
            }
        }
        // perkiraan bising: minimum daya halus selama ~1,5 dtk (2 blok x 64 bingkai)
        for (k in 0 until BIN) {
            var p = 0f
            for (c in 0 until kanal) p += daya[c][k]
            p /= kanal
            halus[k] = if (bingkaiKe == 0) p else 0.85f * halus[k] + 0.15f * p
            minSementara[k] = min(minSementara[k], halus[k])
            bising[k] = min(minimum[k], minSementara[k])
        }
        bingkaiKe++
        if (bingkaiKe % 64 == 0) {
            for (k in 0 until BIN) { minimum[k] = minSementara[k]; minSementara[k] = halus[k] }
        }
        for (c in 0 until kanal) {
            for (k in 0 until BIN) {
                val p = daya[c][k]
                var g = if (p <= 1e-12f) LANTAI else max(LANTAI, 1f - LEBIH * bising[k] / p)
                // halus terhadap waktu supaya tidak berdesir
                g = 0.6f * g + 0.4f * gainLalu[c][k]
                gainLalu[c][k] = g
                re[k] = spekRe[c][k] * g; im[k] = spekIm[c][k] * g
            }
            for (k in BIN until N) { re[k] = re[N - k]; im[k] = -im[N - k] }
            fft(re, im, true)
            for (i in 0 until N) tumpuk[c][i] += re[i] * jendela[i]
        }
        // HOP sampel pertama sudah lengkap
        val bb = ByteBuffer.allocate(HOP * kanal * 2).order(ByteOrder.nativeOrder())
        var n = 0
        for (i in 0 until HOP) {
            if (buangAwal > 0) { buangAwal--; continue }
            if (totalKeluar >= totalMasuk) break
            for (c in 0 until kanal) bb.putShort((tumpuk[c][i] * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            totalKeluar++
            n++
        }
        keluarSementara.write(bb.array(), 0, n * kanal * 2)
        // geser
        for (c in 0 until kanal) {
            System.arraycopy(tumpuk[c], HOP, tumpuk[c], 0, N - HOP)
            java.util.Arrays.fill(tumpuk[c], N - HOP, N, 0f)
            System.arraycopy(masuk[c], HOP, masuk[c], 0, N - HOP)
        }
        isi = N - HOP
    }

    /** FFT radix-2 di tempat. */
    private fun fft(x: FloatArray, y: FloatArray, balik: Boolean) {
        val n = x.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = x[i]; x[i] = x[j]; x[j] = t; t = y[i]; y[i] = y[j]; y[j] = t }
        }
        var len = 2
        while (len <= n) {
            val sudut = 2 * PI / len * (if (balik) 1 else -1)
            val wr = cos(sudut).toFloat(); val wi = sin(sudut).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ar = x[i + k]; val ai = y[i + k]
                    val br = x[i + k + len / 2] * cr - y[i + k + len / 2] * ci
                    val bi = x[i + k + len / 2] * ci + y[i + k + len / 2] * cr
                    x[i + k] = ar + br; y[i + k] = ai + bi
                    x[i + k + len / 2] = ar - br; y[i + k + len / 2] = ai - bi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
        if (balik) for (i in 0 until n) { x[i] /= n; y[i] /= n }
    }
}
