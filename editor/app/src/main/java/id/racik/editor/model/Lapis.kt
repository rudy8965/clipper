package id.racik.editor.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Gaya tulisan: dipakai untuk teks judul dan subtitle. */
enum class GayaTeks(val label: String) {
    GARIS("Garis"), KOTAK("Kotak"), BAYANGAN("Bayangan"), NEON("Neon"), KUNING("Kuning"),
}

enum class AnimasiTeks(val label: String) {
    TANPA("Tanpa"), PUDAR("Pudar"), MELETUP("Meletup"), NAIK("Naik"), KETIK("Ketik"),
}

enum class GayaSub(val label: String) { KOTAK_HITAM("Kotak hitam"), KATA_MENYALA("Kata menyala"), GARIS_TEBAL("Garis tebal") }

/** Font bawaan aplikasi (indeks ke daftar FONT di GambarLapis). */
val NAMA_FONT = listOf("Tebal", "Biasa", "Serif", "Mono", "Bulat")

/** Satu teks di atas video. Waktu dalam ms timeline. x, y = titik tengah (0..1). ukuran = tinggi huruf / lebar video. */
data class LapisTeks(
    val id: String = UUID.randomUUID().toString(),
    val teks: String,
    val mulaiMs: Long,
    val akhirMs: Long,
    val gaya: GayaTeks = GayaTeks.GARIS,
    val font: Int = 0,
    val warna: Int = 0xFFFFFFFF.toInt(),
    val ukuran: Float = 0.075f,
    val x: Float = 0.5f,
    val y: Float = 0.18f,
    val animasi: AnimasiTeks = AnimasiTeks.MELETUP,
) {
    fun keJson(): JSONObject = JSONObject().put("id", id).put("teks", teks).put("mulaiMs", mulaiMs).put("akhirMs", akhirMs)
        .put("gaya", gaya.name).put("font", font).put("warna", warna).put("ukuran", ukuran.toDouble())
        .put("x", x.toDouble()).put("y", y.toDouble()).put("animasi", animasi.name)

    companion object {
        fun dariJson(o: JSONObject) = LapisTeks(
            id = o.optString("id", UUID.randomUUID().toString()),
            teks = o.optString("teks"),
            mulaiMs = o.optLong("mulaiMs"),
            akhirMs = o.optLong("akhirMs", 3000),
            gaya = runCatching { GayaTeks.valueOf(o.optString("gaya")) }.getOrDefault(GayaTeks.GARIS),
            font = o.optInt("font"),
            warna = o.optInt("warna", 0xFFFFFFFF.toInt()),
            ukuran = o.optDouble("ukuran", 0.075).toFloat(),
            x = o.optDouble("x", 0.5).toFloat(),
            y = o.optDouble("y", 0.18).toFloat(),
            animasi = runCatching { AnimasiTeks.valueOf(o.optString("animasi")) }.getOrDefault(AnimasiTeks.MELETUP),
        )
    }
}

/** Satu baris subtitle. Waktu dalam ms timeline. */
data class BarisSub(
    val id: String = UUID.randomUUID().toString(),
    val mulaiMs: Long,
    val akhirMs: Long,
    val teks: String,
) {
    fun keJson(): JSONObject = JSONObject().put("id", id).put("mulaiMs", mulaiMs).put("akhirMs", akhirMs).put("teks", teks)

    companion object {
        fun dariJson(o: JSONObject) = BarisSub(
            o.optString("id", UUID.randomUUID().toString()), o.optLong("mulaiMs"), o.optLong("akhirMs"), o.optString("teks"),
        )
    }
}

/** Musik latar satu proyek: dipotong pas sepanjang video. */
data class MusikProyek(
    val uri: String,
    val nama: String,
    val durasiMs: Long,
    val volume: Float = 0.5f,
    val masukPelan: Boolean = true,
    val keluarPelan: Boolean = true,
    val kecilkanAsli: Boolean = false,
    /** Waktu ketukan musik (ms) hasil deteksi. */
    val ketukan: List<Long> = emptyList(),
) {
    fun keJson(): JSONObject = JSONObject().put("uri", uri).put("nama", nama).put("durasiMs", durasiMs)
        .put("volume", volume.toDouble()).put("masukPelan", masukPelan).put("keluarPelan", keluarPelan)
        .put("kecilkanAsli", kecilkanAsli)
        .put("ketukan", JSONArray().apply { ketukan.forEach { put(it) } })

    companion object {
        fun dariJson(o: JSONObject?): MusikProyek? {
            if (o == null || o.optString("uri").isBlank()) return null
            return MusikProyek(
                o.optString("uri"), o.optString("nama"), o.optLong("durasiMs"),
                o.optDouble("volume", 0.5).toFloat(), o.optBoolean("masukPelan", true),
                o.optBoolean("keluarPelan", true), o.optBoolean("kecilkanAsli"),
                o.optJSONArray("ketukan")?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList(),
            )
        }
    }
}

fun <T> JSONArray?.daftar(f: (JSONObject) -> T): List<T> =
    if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }

/** Template gaya teks siap pakai. */
data class TemplateTeks(val nama: String, val gaya: GayaTeks, val font: Int, val warna: Int, val animasi: AnimasiTeks, val ukuran: Float)

val TEMPLATE_TEKS = listOf(
    TemplateTeks("Judul klasik", GayaTeks.GARIS, 0, 0xFFFFFFFF.toInt(), AnimasiTeks.MELETUP, 0.08f),
    TemplateTeks("Kuning viral", GayaTeks.KUNING, 0, 0xFFFACC15.toInt(), AnimasiTeks.MELETUP, 0.09f),
    TemplateTeks("Neon malam", GayaTeks.NEON, 0, 0xFF5EEAD4.toInt(), AnimasiTeks.PUDAR, 0.08f),
    TemplateTeks("Neon pink", GayaTeks.NEON, 4, 0xFFFF4D9D.toInt(), AnimasiTeks.PUDAR, 0.085f),
    TemplateTeks("Kotak berita", GayaTeks.KOTAK, 0, 0xFFFFFFFF.toInt(), AnimasiTeks.NAIK, 0.06f),
    TemplateTeks("Kotak merah", GayaTeks.KOTAK, 0, 0xFFFF5A4F.toInt(), AnimasiTeks.NAIK, 0.065f),
    TemplateTeks("Mesin ketik", GayaTeks.BAYANGAN, 3, 0xFFFFFFFF.toInt(), AnimasiTeks.KETIK, 0.06f),
    TemplateTeks("Elegan", GayaTeks.BAYANGAN, 2, 0xFFFFF3D6.toInt(), AnimasiTeks.PUDAR, 0.075f),
    TemplateTeks("Santai", GayaTeks.GARIS, 4, 0xFF7DD3FC.toInt(), AnimasiTeks.NAIK, 0.075f),
    TemplateTeks("Besar tegas", GayaTeks.GARIS, 0, 0xFFFF6B3D.toInt(), AnimasiTeks.MELETUP, 0.11f),
)
