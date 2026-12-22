package id.racik.editor.media

import android.content.Context
import android.net.Uri
import id.racik.editor.model.Klip
import id.racik.editor.model.Proyek
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Deteksi ketukan musik dan potong klip mengikuti ketukan. */
object Ketukan {
    private const val HZ = 16_000
    private const val HOP = 256          // 16 ms
    private const val N = 512

    /** Waktu ketukan (ms) dari awal musik sampai panjangMs. */
    fun cari(ctx: Context, uri: String, panjangMs: Long): List<Long> {
        val x = Transkrip.pcm16k(ctx, Uri.parse(uri), 0, min(panjangMs, 180_000))
        if (x.size < HZ) return emptyList()
        // amplop serangan: kenaikan energi per pita kasar (fluks)
        val nb = (x.size - N) / HOP
        val env = FloatArray(max(0, nb))
        var lalu = 0f
        for (i in 0 until nb) {
            var e = 0f
            var d = 0f
            var a = 0f
            for (j in 0 until N) {
                val v = x[i * HOP + j]
                e += v * v
                // pita rendah kasar: rata-rata bergerak
                a = 0.9f * a + 0.1f * v
                d += a * a
            }
            val nilai = sqrt(e / N) + 2f * sqrt(d / N)
            env[i] = max(0f, nilai - lalu)
            lalu = nilai
        }
        if (env.isEmpty()) return emptyList()
        // hilangkan rata-rata bergerak
        val rata = FloatArray(env.size)
        var s = 0f
        val w = 16
        for (i in env.indices) {
            s += env[i]; if (i >= w) s -= env[i - w]
            rata[i] = s / min(i + 1, w)
        }
        for (i in env.indices) env[i] = max(0f, env[i] - rata[i])
        // tempo dari autokorelasi: 70..180 BPM
        val fps = HZ.toFloat() / HOP
        val lagMin = (fps * 60f / 180f).toInt()
        val lagMax = (fps * 60f / 70f).toInt()
        var lagTerbaik = lagMin
        var nilaiTerbaik = -1f
        for (lag in lagMin..lagMax) {
            var c = 0f
            for (i in lag until env.size) c += env[i] * env[i - lag]
            // condong ke 90..140 BPM
            val bpm = 60f * fps / lag
            val bobot = 1f - 0.25f * (abs(bpm - 118f) / 60f).coerceAtMost(1f)
            c *= bobot
            if (c > nilaiTerbaik) { nilaiTerbaik = c; lagTerbaik = lag }
        }
        // fase terbaik
        var fase = 0
        var fTerbaik = -1f
        for (f in 0 until lagTerbaik) {
            var c = 0f
            var i = f
            while (i < env.size) { c += env[i]; i += lagTerbaik }
            if (c > fTerbaik) { fTerbaik = c; fase = f }
        }
        val hasil = ArrayList<Long>()
        var i = fase
        // geser tiap ketukan ke puncak terdekat (+-3 bingkai)
        while (i < env.size) {
            var p = i
            for (j in max(0, i - 3)..min(env.size - 1, i + 3)) if (env[j] > env[p]) p = j
            hasil += (p * HOP * 1000L / HZ + N * 500L / HZ)
            i += lagTerbaik
        }
        return hasil.filter { it < panjangMs }
    }

    /**
     * Potong klip supaya tiap pergantian klip jatuh tepat di ketukan. Tiap klip mendapat setiap ketukan ke-n
     * (atau lebih sedikit kalau klipnya pendek). Awal tiap klip tetap, ujungnya dipangkas.
     */
    fun potongKlip(p: Proyek, ketukan: List<Long>, setiap: Int): Proyek {
        if (ketukan.size < 2 || p.klip.isEmpty()) return p
        val titik = (listOf(0L) + ketukan.filter { it > 150 }).distinct()
        var idx = 0
        val hasil = ArrayList<Klip>()
        for (k in p.klip) {
            if (idx >= titik.lastIndex) { hasil += k; continue }
            val awal = titik[idx]
            var langkah = setiap
            var cocok: Int? = null
            while (langkah >= 1) {
                val j = idx + langkah
                if (j <= titik.lastIndex) {
                    val butuh = titik[j] - awal
                    val bisa = if (k.foto) Long.MAX_VALUE else ((k.durasiAsliMs - k.mulaiMs) / k.kecepatan).toLong()
                    if (butuh <= bisa && butuh >= Klip.MIN_MS) { cocok = j; break }
                }
                langkah--
            }
            if (cocok == null) { hasil += k; idx = titik.lastIndex; continue }
            val tampil = titik[cocok] - awal
            hasil += if (k.foto) k.copy(mulaiMs = 0, akhirMs = tampil) else k.copy(akhirMs = k.mulaiMs + (tampil * k.kecepatan).toLong())
            idx = cocok
        }
        return p.copy(klip = hasil)
    }
}

/** Potong otomatis bagian terbaik: bagian yang paling ramai suaranya (orang bicara, tertawa, sorak) dipilih. */
object PotongTerbaik {
    private const val HZ = 16_000

    /** Kembalikan daftar klip baru sepanjang kira-kira targetMs. */
    fun pilih(ctx: Context, p: Proyek, targetMs: Long, onKemajuan: (Int) -> Unit = {}): List<Klip> {
        data class Calon(val klip: Klip, val mulai: Long, val akhir: Long, val nilai: Float, val urut: Int)
        val calon = ArrayList<Calon>()
        val panjangBagian = when {
            targetMs <= 15_000 -> 3000L
            targetMs <= 30_000 -> 4000L
            else -> 5000L
        }
        p.klip.forEachIndexed { ki, k ->
            onKemajuan(ki * 90 / p.klip.size.coerceAtLeast(1))
            if (k.foto) {
                calon += Calon(k, 0, min(k.panjangMs, panjangBagian), 0.3f, ki * 10_000)
                return@forEachIndexed
            }
            val x = runCatching { Transkrip.pcm16k(ctx, Uri.parse(k.uri), k.mulaiMs, k.akhirMs) }.getOrDefault(FloatArray(0))
            val jendela = 500L
            val n = (k.panjangMs / jendela).toInt()
            val rms = FloatArray(n) { i ->
                val a = (i * jendela * HZ / 1000).toInt(); val b = min(x.size, ((i + 1) * jendela * HZ / 1000).toInt())
                var s = 0.0
                for (j in a until b) s += x[j] * x[j]
                if (b > a) sqrt(s / (b - a)).toFloat() else 0f
            }
            val maks = rms.maxOrNull()?.takeIf { it > 1e-4f } ?: 1f
            val per = (panjangBagian / jendela).toInt().coerceAtLeast(1)
            var i = 0
            while (i + per <= n || (i == 0 && n > 0)) {
                val ujung = min(n, i + per)
                var jum = 0f; var ubah = 0f
                for (j in i until ujung) { jum += rms[j] / maks; if (j > i) ubah += abs(rms[j] - rms[j - 1]) / maks }
                val nilai = jum / (ujung - i) + 0.5f * ubah / (ujung - i)
                val mulai = k.mulaiMs + i * jendela
                calon += Calon(k, mulai, min(k.akhirMs, mulai + per * jendela), nilai, ki * 10_000 + i)
                i += per
            }
        }
        onKemajuan(95)
        val terpilih = ArrayList<Calon>()
        var total = 0L
        for (c in calon.sortedByDescending { it.nilai }) {
            if (total >= targetMs) break
            terpilih += c
            total += ((c.akhir - c.mulai) / (if (c.klip.foto) 1f else c.klip.kecepatan)).toLong()
        }
        onKemajuan(100)
        return terpilih.sortedBy { it.urut }.map { c ->
            if (c.klip.foto) c.klip.copy(id = java.util.UUID.randomUUID().toString(), mulaiMs = 0, akhirMs = c.akhir - c.mulai)
            else c.klip.copy(id = java.util.UUID.randomUUID().toString(), mulaiMs = c.mulai, akhirMs = c.akhir, grupKurva = null, kurva = null)
        }
    }
}
