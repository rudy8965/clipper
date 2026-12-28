package id.voicestudio.app

import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Olah suara tanpa pustaka luar: WAV 16-bit mono, sambung dengan jeda, ZIP. */
object Audio {
    fun tulisWav(keluar: OutputStream, sampel: FloatArray, sampleRate: Int) {
        val data = sampel.size * 2
        val kepala = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(sampleRate); putInt(sampleRate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data)
        }
        keluar.write(kepala.array())
        val buf = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        for (s in sampel) {
            if (buf.remaining() < 2) { keluar.write(buf.array(), 0, buf.position()); buf.clear() }
            val v = (s.coerceIn(-1f, 1f) * 32767f).roundToInt()
            buf.putShort(v.toShort())
        }
        keluar.write(buf.array(), 0, buf.position())
    }

    fun tulisWav(f: File, sampel: FloatArray, sampleRate: Int) {
        f.parentFile?.mkdirs()
        f.outputStream().buffered().use { tulisWav(it, sampel, sampleRate) }
    }

    data class Wav(val sampel: FloatArray, val sampleRate: Int)

    /** Baca WAV 16-bit mono yang ditulis [tulisWav]. */
    fun bacaWav(f: File): Wav {
        val b = f.readBytes()
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        require(String(b, 0, 4) == "RIFF" && String(b, 8, 4) == "WAVE") { "bukan WAV" }
        var i = 12
        var sr = 44100
        while (i + 8 <= b.size) {
            val id = String(b, i, 4); val panjang = bb.getInt(i + 4)
            if (id == "fmt ") sr = bb.getInt(i + 12)
            if (id == "data") {
                val n = min(panjang, b.size - i - 8) / 2
                val s = FloatArray(n) { bb.getShort(i + 8 + it * 2) / 32768f }
                return Wav(s, sr)
            }
            i += 8 + panjang
        }
        error("WAV tanpa data")
    }

    fun durasi(sampel: FloatArray, sampleRate: Int) = sampel.size.toDouble() / sampleRate

    fun rms(s: FloatArray): Double = if (s.isEmpty()) 0.0 else sqrt(s.fold(0.0) { a, v -> a + v * v } / s.size)
    fun puncak(s: FloatArray): Float = s.fold(0f) { a, v -> max(a, abs(v)) }

    /** Turunkan volume kalau ada yang pecah (di atas -1 dB). */
    fun rapikan(s: FloatArray): FloatArray {
        val p = puncak(s)
        val batas = 0.89f
        if (p <= batas || p == 0f) return s
        val k = batas / p
        return FloatArray(s.size) { s[it] * k }
    }

    /** Pudar sangat singkat di ujung supaya tidak ada bunyi "klik" saat disambung. */
    fun pudar(s: FloatArray, sampleRate: Int, detik: Double = 0.008): FloatArray {
        val n = min((sampleRate * detik).toInt(), s.size / 2)
        val o = s.copyOf()
        for (i in 0 until n) { val k = i.toFloat() / n; o[i] *= k; o[o.size - 1 - i] *= k }
        return o
    }

    data class Gabungan(val sampel: FloatArray, val mulai: List<Double>)

    /** Sambung potongan dengan jeda diam. [mulai] = detik mulai tiap potongan (untuk subtitle). */
    fun gabung(potongan: List<FloatArray>, sampleRate: Int, jedaDetik: Double): Gabungan {
        val jeda = (jedaDetik * sampleRate).toInt()
        val total = potongan.sumOf { it.size } + jeda * max(0, potongan.size - 1)
        val o = FloatArray(total)
        val mulai = ArrayList<Double>()
        var pos = 0
        potongan.forEachIndexed { i, p ->
            if (i > 0) pos += jeda
            mulai += pos.toDouble() / sampleRate
            System.arraycopy(p, 0, o, pos, p.size)
            pos += p.size
        }
        return Gabungan(o, mulai)
    }

    fun waktuSrt(detik: Double): String {
        val ms = (detik * 1000).roundToInt()
        return "%02d:%02d:%02d,%03d".format(ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000)
    }

    /** Subtitle SRT dari kalimat dan waktunya. */
    fun srt(teks: List<String>, mulai: List<Double>, panjang: List<Double>): String = buildString {
        teks.forEachIndexed { i, t ->
            append(i + 1).append('\n')
            append(waktuSrt(mulai[i])).append(" --> ").append(waktuSrt(mulai[i] + panjang[i])).append('\n')
            append(PemecahNaskah.buangTag(t)).append("\n\n")
        }
    }

    fun zip(keluar: OutputStream, isi: List<Pair<String, File>>, teksTambahan: Map<String, String>) {
        ZipOutputStream(keluar.buffered()).use { z ->
            for ((nama, f) in isi) {
                z.putNextEntry(ZipEntry(nama)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            for ((nama, t) in teksTambahan) {
                z.putNextEntry(ZipEntry(nama)); z.write(t.toByteArray()); z.closeEntry()
            }
        }
    }

    /** Nama berkas aman dari nama tokoh. */
    fun namaAman(s: String) = s.replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').ifEmpty { "suara" }
}
