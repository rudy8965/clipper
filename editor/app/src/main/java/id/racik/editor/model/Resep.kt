package id.racik.editor.model

import org.json.JSONObject
import java.util.UUID

enum class Isi(val label: String) { PENUHI("Penuhi layar"), MUAT("Muat (latar hitam)"), BURAM("Latar buram") }
enum class Posisi(val label: String) { ATAS("Atas"), TENGAH("Tengah"), BAWAH("Bawah") }
enum class Sudut(val label: String) { KIRI_ATAS("Kiri atas"), KANAN_ATAS("Kanan atas"), KIRI_BAWAH("Kiri bawah"), KANAN_BAWAH("Kanan bawah") }

/** Satu resep edit yang diterapkan sama ke banyak video. */
data class Resep(
    val id: String = UUID.randomUUID().toString(),
    val nama: String = "Resep baru",
    val rasio: Rasio = Rasio.R9_16,
    val isi: Isi = Isi.BURAM,
    val buangAwalMs: Long = 0,
    val buangAkhirMs: Long = 0,
    /** 0 = tanpa batas. */
    val maksMs: Long = 0,
    /** true = video panjang dibagi jadi beberapa bagian, false = ambil bagian awal saja. */
    val bagi: Boolean = false,
    val kecepatan: Float = 1f,
    val jagaNada: Boolean = true,
    val volumeAsli: Float = 1f,
    val musikUri: String? = null,
    val musikNama: String? = null,
    val volumeMusik: Float = 0.5f,
    val teksAktif: Boolean = false,
    /** true = pakai nama berkas sebagai teks. */
    val teksNamaBerkas: Boolean = false,
    val teks: String = "",
    val posisiTeks: Posisi = Posisi.ATAS,
    /** 0 kecil, 1 sedang, 2 besar. */
    val ukuranTeks: Int = 1,
    val logoUri: String? = null,
    /** true = logo berupa video yang diputar berulang. */
    val logoVideo: Boolean = false,
    val sudutLogo: Sudut = Sudut.KANAN_BAWAH,
    val ukuranLogo: Int = 1,
    /** Video penutup yang ditempel di akhir setiap hasil. */
    val akhiranUri: String? = null,
    val akhiranNama: String? = null,
    val resolusi: Int = 1080,
    val fps: Int = 30,
) {
    /** Potongan (mulai, akhir) waktu media dari satu video berdurasi dur. */
    fun potongan(dur: Long): List<Pair<Long, Long>> {
        val mulai = buangAwalMs.coerceAtMost(dur)
        val akhir = (dur - buangAkhirMs).coerceAtLeast(mulai)
        if (akhir - mulai < 300) return emptyList()
        if (maksMs <= 0) return listOf(mulai to akhir)
        val panjangMedia = (maksMs * kecepatan).toLong()
        if (akhir - mulai <= panjangMedia) return listOf(mulai to akhir)
        if (!bagi) return listOf(mulai to mulai + panjangMedia)
        val hasil = ArrayList<Pair<Long, Long>>()
        var a = mulai
        while (a < akhir) {
            val b = minOf(a + panjangMedia, akhir)
            if (b - a >= 1000 || hasil.isEmpty()) hasil += a to b
            a = b
        }
        return hasil
    }

    fun keJson(): JSONObject = JSONObject()
        .put("id", id).put("nama", nama).put("rasio", rasio.name).put("isi", isi.name)
        .put("buangAwalMs", buangAwalMs).put("buangAkhirMs", buangAkhirMs).put("maksMs", maksMs).put("bagi", bagi)
        .put("kecepatan", kecepatan.toDouble()).put("jagaNada", jagaNada)
        .put("volumeAsli", volumeAsli.toDouble()).put("musikUri", musikUri ?: "").put("musikNama", musikNama ?: "")
        .put("volumeMusik", volumeMusik.toDouble())
        .put("teksAktif", teksAktif).put("teksNamaBerkas", teksNamaBerkas).put("teks", teks)
        .put("posisiTeks", posisiTeks.name).put("ukuranTeks", ukuranTeks)
        .put("logoUri", logoUri ?: "").put("logoVideo", logoVideo).put("sudutLogo", sudutLogo.name).put("ukuranLogo", ukuranLogo)
        .put("resolusi", resolusi).put("fps", fps)
        .put("akhiranUri", akhiranUri ?: "").put("akhiranNama", akhiranNama ?: "")

    companion object {
        private inline fun <reified E : Enum<E>> enumDari(s: String?, bawaan: E): E =
            runCatching { enumValueOf<E>(s ?: "") }.getOrDefault(bawaan)

        fun dariJson(o: JSONObject) = Resep(
            id = o.optString("id", UUID.randomUUID().toString()),
            nama = o.optString("nama", "Resep"),
            rasio = enumDari(o.optString("rasio"), Rasio.R9_16),
            isi = enumDari(o.optString("isi"), Isi.BURAM),
            buangAwalMs = o.optLong("buangAwalMs"),
            buangAkhirMs = o.optLong("buangAkhirMs"),
            maksMs = o.optLong("maksMs"),
            bagi = o.optBoolean("bagi"),
            kecepatan = o.optDouble("kecepatan", 1.0).toFloat(),
            jagaNada = o.optBoolean("jagaNada", true),
            volumeAsli = o.optDouble("volumeAsli", 1.0).toFloat(),
            musikUri = o.optString("musikUri").ifBlank { null },
            musikNama = o.optString("musikNama").ifBlank { null },
            volumeMusik = o.optDouble("volumeMusik", 0.5).toFloat(),
            teksAktif = o.optBoolean("teksAktif"),
            teksNamaBerkas = o.optBoolean("teksNamaBerkas"),
            teks = o.optString("teks"),
            posisiTeks = enumDari(o.optString("posisiTeks"), Posisi.ATAS),
            ukuranTeks = o.optInt("ukuranTeks", 1),
            logoUri = o.optString("logoUri").ifBlank { null },
            logoVideo = o.optBoolean("logoVideo"),
            sudutLogo = enumDari(o.optString("sudutLogo"), Sudut.KANAN_BAWAH),
            ukuranLogo = o.optInt("ukuranLogo", 1),
            akhiranUri = o.optString("akhiranUri").ifBlank { null },
            akhiranNama = o.optString("akhiranNama").ifBlank { null },
            resolusi = o.optInt("resolusi", 1080),
            fps = o.optInt("fps", 30),
        )
    }
}

/** Ukuran video hasil untuk rasio r (lebar/tinggi): sisi pendek = res, kelipatan 2. */
fun ukuranUntuk(r: Float, res: Int): Pair<Int, Int> {
    val (w, h) = if (r <= 1f) res.toFloat() to res / r else res * r to res.toFloat()
    fun genap(v: Float) = (Math.round(v / 2f) * 2).coerceAtLeast(2)
    return genap(w) to genap(h)
}
