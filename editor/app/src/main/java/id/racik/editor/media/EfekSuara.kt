package id.racik.editor.media

import android.content.Context
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Efek suara bawaan, dibuat sendiri dengan sintesis (tanpa rekaman dari aplikasi lain).
 * Disimpan sebagai WAV mono 44,1 kHz di filesDir/sfx.
 */
object EfekSuara {
    data class Efek(val kunci: String, val nama: String, val panjangMs: Long)

    val DAFTAR = listOf(
        Efek("wus", "Wus", 900),
        Efek("ding", "Ding", 1600),
        Efek("pop", "Pop", 260),
        Efek("tepuk", "Tepuk tangan", 2600),
        Efek("tawa", "Tawa lucu", 1700),
        Efek("drum", "Drum dramatis", 2400),
        Efek("klik", "Klik kamera", 450),
    )

    private const val HZ = 44_100

    fun berkas(ctx: Context, e: Efek): File {
        val f = File(File(ctx.filesDir, "sfx").apply { mkdirs() }, "${e.kunci}_v1.wav")
        if (!f.exists() || f.length() < 100) {
            val x = buat(e.kunci, e.panjangMs)
            val pcm = ShortArray(x.size) { (x[it].coerceIn(-1f, 1f) * 30000).toInt().toShort() }
            val tmp = File(f.path + ".part")
            WavTulis.tulis(tmp, pcm, HZ, 1)
            tmp.renameTo(f)
        }
        return f
    }

    /** Penapis pita (biquad) sederhana. */
    private class Pita(var hz: Float, val q: Float) {
        private var x1 = 0f; private var x2 = 0f; private var y1 = 0f; private var y2 = 0f
        fun proses(x: Float): Float {
            val w = 2 * PI * hz / HZ
            val a = (sin(w) / (2 * q)).toFloat()
            val c = cos(w).toFloat()
            val a0 = 1 + a
            val y = ((a * x) - (a * x2) - (-2 * c) * y1 - (1 - a) * y2) / a0
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    private fun normal(x: FloatArray, puncak: Float = 0.9f): FloatArray {
        var m = 1e-6f
        for (v in x) m = maxOf(m, kotlin.math.abs(v))
        for (i in x.indices) x[i] = x[i] / m * puncak
        // ujung dihaluskan 5 ms supaya tidak ada letupan
        val n = minOf(x.size / 2, HZ / 200)
        for (i in 0 until n) { val g = i.toFloat() / n; x[i] *= g; x[x.size - 1 - i] *= g }
        return x
    }

    fun buat(kunci: String, ms: Long): FloatArray {
        val n = (HZ * ms / 1000).toInt()
        val x = FloatArray(n)
        val acak = Random(7)
        when (kunci) {
            "wus" -> {
                val f = Pita(400f, 2.2f)
                for (i in 0 until n) {
                    val t = i.toFloat() / n
                    f.hz = 300f + 2600f * sin(PI * t).toFloat() * (1 - 0.4f * t)
                    val env = sin(PI * t).toFloat().let { it * it }
                    x[i] = f.proses(acak.nextFloat() * 2 - 1) * env
                }
            }
            "ding" -> {
                val dasar = 1568.0
                for (i in 0 until n) {
                    val t = i.toDouble() / HZ
                    val a = minOf(1.0, t / 0.002)
                    x[i] = (a * (sin(2 * PI * dasar * t) * exp(-t * 2.6) +
                        0.45 * sin(2 * PI * dasar * 2.76 * t) * exp(-t * 5.0) +
                        0.2 * sin(2 * PI * dasar * 5.4 * t) * exp(-t * 9.0))).toFloat()
                }
            }
            "pop" -> {
                var fase = 0.0
                for (i in 0 until n) {
                    val t = i.toDouble() / HZ
                    val f = 180 + 900 * exp(-t * 40)
                    fase += 2 * PI * f / HZ
                    x[i] = (sin(fase) * exp(-t * 22) + (if (t < 0.004) (acak.nextFloat() * 2 - 1) * 0.4 else 0.0)).toFloat()
                }
            }
            "tepuk" -> {
                val f = Pita(1700f, 1.1f)
                val bunyi = FloatArray(n)
                val jumlah = 70
                repeat(jumlah) {
                    // lebih rapat di tengah
                    val u = acak.nextFloat()
                    val pos = (0.5f + (u - 0.5f) * (0.6f + 0.4f * acak.nextFloat())) * 0.92f
                    val mulai = (pos * n).toInt()
                    val keras = 0.5f + acak.nextFloat() * 0.5f
                    val lama = (HZ * 0.03f).toInt()
                    for (j in 0 until lama) {
                        val k = mulai + j
                        if (k >= n) break
                        bunyi[k] += (acak.nextFloat() * 2 - 1) * keras * exp(-j / (HZ * 0.006f))
                    }
                }
                for (i in 0 until n) {
                    val t = i.toFloat() / n
                    val env = minOf(1f, t * 6f) * minOf(1f, (1 - t) * 4f)
                    x[i] = f.proses(bunyi[i]) * env
                }
            }
            "tawa" -> {
                // "ha ha ha ha": denyut suara melewati formant vokal a, nada turun
                val f1 = Pita(800f, 5f); val f2 = Pita(1250f, 6f); val f3 = Pita(2600f, 8f)
                val suku = 5
                val panjangSuku = n / suku
                var fase = 0.0
                for (i in 0 until n) {
                    val s = i / panjangSuku
                    val d = (i % panjangSuku).toFloat() / panjangSuku
                    val nada = 290.0 - s * 22 - d * 30
                    fase += nada / HZ
                    val gergaji = (2 * (fase - kotlin.math.floor(fase)) - 1).toFloat()
                    val napas = (acak.nextFloat() * 2 - 1) * 0.35f
                    val env = if (d < 0.68f) sin(PI * d / 0.68).toFloat() else 0f
                    val hembus = if (d < 0.12f) (1 - d / 0.12f) else 0f
                    val sumber = gergaji * env + napas * (env * 0.3f + hembus)
                    x[i] = f1.proses(sumber) + 0.6f * f2.proses(sumber) + 0.25f * f3.proses(sumber)
                }
            }
            "drum" -> {
                val pukul = listOf(0.0 to 0.55, 0.42 to 0.55, 0.84 to 1.5)
                for ((mulai, panjang) in pukul) {
                    var fase = 0.0
                    val akhir = pukul.last().first == mulai
                    val a = (mulai * HZ).toInt()
                    val m = (panjang * HZ).toInt()
                    for (j in 0 until m) {
                        val k = a + j
                        if (k >= n) break
                        val t = j.toDouble() / HZ
                        val f = (if (akhir) 52.0 else 68.0) + 70 * exp(-t * 18)
                        fase += 2 * PI * f / HZ
                        val badan = sin(fase) * exp(-t * (if (akhir) 2.2 else 6.0))
                        val pukulan = (acak.nextFloat() * 2 - 1) * exp(-t * 90) * 0.5
                        val gaung = if (akhir) 0.35 * sin(2 * PI * 41.2 * t) * exp(-t * 1.6) else 0.0
                        x[k] += (badan + pukulan + gaung).toFloat()
                    }
                }
            }
            "klik" -> {
                val f = Pita(3800f, 1.4f)
                for (i in 0 until n) {
                    val t = i.toFloat() / HZ
                    var v = 0f
                    if (t < 0.012f) v += (acak.nextFloat() * 2 - 1) * exp(-t * 420)
                    val t2 = t - 0.11f
                    if (t2 in 0f..0.016f) v += (acak.nextFloat() * 2 - 1) * 0.8f * exp(-t2 * 300)
                    if (t in 0.015f..0.1f) v += (acak.nextFloat() * 2 - 1) * 0.06f
                    x[i] = f.proses(v) + v * 0.3f
                }
            }
        }
        return normal(x)
    }
}
